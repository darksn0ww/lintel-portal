@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package io.github.darksn0ww.lintel

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalView
import android.os.SystemClock
import android.app.ActivityOptions
import android.content.Context
import androidx.compose.ui.input.key.onPreviewKeyEvent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.media.tv.TvContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.LocalDateTime
import java.time.ZonedDateTime

internal fun launch(ctx: Context, intent: Intent) {
    runCatching { ctx.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/**
 * Straight to what's playing, if the app says where that is (its media session's own shortcut);
 * otherwise just open the app.
 */
private fun openPlayer(ctx: Context, now: NowPlaying) {
    val shortcut = now.controller.sessionActivity
    val opened = shortcut != null && runCatching {
        // From Android 14 the sender has to say the app may use this screen's right to open things.
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else {
            null
        }
        shortcut.send(ctx, 0, null, null, null, null, options)
    }.isSuccess
    Log.i("DashboardPlaying", "Open ${now.pkg}: ${if (opened) "its now playing shortcut" else "the app"}")
    if (!opened) launchPackage(ctx, now.pkg)
}

private fun launchPackage(ctx: Context, pkg: String) {
    launchIntentFor(ctx.packageManager, pkg)?.let { launch(ctx, it) }
}

private fun launchInput(ctx: Context, id: String) {
    runCatching {
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(id))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Scroll only as far as needed to reveal the focused item (TV default pivots it to 30%). */
private class MinimalScroll(private val margin: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // margin leaves room for the focused tile's scale-up and the label under it
        val trailing = offset + size + margin
        // The same headroom above, for row titles and the padding over the widgets.
        val leading = offset - margin
        return when {
            leading >= 0f && trailing <= containerSize -> 0f
            leading < 0f -> leading
            else -> minOf(trailing - containerSize, leading)
        }
    }
}

// ---------- Screen ----------

/** The soonest the calendars are read again because the screen woke. */
private const val WAKE_REFRESH_GAP = 2 * 60_000L

@Composable
fun Dashboard(homePresses: StateFlow<Int>) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    var config by remember { mutableStateOf(Config()) }
    LaunchedEffect(resumeTick) {
        val c = withContext(Dispatchers.IO) { Config.load(ctx) }
        if (c != config) config = c
        twelveHour = c.twelveHourClock
    }

    var foundPlace by remember { mutableStateOf("") }
    val weather by produceState<Weather?>(null, config.loaded, config.autoLocation, config.homeLocation, config.homeAssistant, config.latitude, config.longitude) {
        if (!config.loaded) return@produceState
        var found: Place? = null
        var homeAt = 0L
        var homeTries = 0
        while (true) {
            runCatching {
                withContext(Dispatchers.IO) {
                    // Home Assistant's home zone, looked at again hourly. If it can't be reached the last
                    // answer stands, then the typed coordinates (or the automatic lookup, if that is on).
                    if (config.homeLocation && System.currentTimeMillis() - homeAt > 60 * 60_000L) {
                        val ha = config.homeAssistant?.takeIf { it.connected }
                        val home = runCatching { ha?.let { HomeZone.from(HomeAssistant(it.url, it.token).find(HomeZone.ENTITY)) } }.getOrNull()
                        if (home != null) { found = home; homeAt = System.currentTimeMillis() }
                    }
                    if (config.autoLocation && found == null) found = Locator.find()
                    WeatherApi.fetch(found?.latitude ?: config.latitude, found?.longitude ?: config.longitude)
                }
            }.onSuccess {
                // "home" with no town typed: for the first few minutes, rather than London's weather, none.
                val noPlaceYet = config.homeLocation && homeAt == 0L && homeTries < 15 && config.place.isBlank() && found == null
                if (!noPlaceYet) {
                    foundPlace = found?.name.orEmpty()
                    value = it
                }
            }
            // Home Assistant not answering yet (the TV often starts first): try it again soon, for a while.
            val waitingForHome = config.homeLocation && homeAt == 0L && homeTries++ < 15
            delay(if (value == null || waitingForHome) 60_000L else 15 * 60_000L)
        }
    }

    // Back on the home screen, or the screen waking: the calendars are read again then, not up to a quarter of an
    // hour later. Not if they were read in the last two minutes, so waking it again and again doesn't hammer the feeds.
    val calendarWake = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(resumeTick) { calendarWake.trySend(Unit) }
    val events by produceState(emptyList<CalEvent>(), config.loaded, config.calendars, config.calendarRefreshOnWake) {
        if (!config.loaded) return@produceState
        val last = mutableMapOf<String, List<CalEvent>>()
        while (true) {
            val result = withContext(Dispatchers.IO) {
                // From midnight, so the calendar screen also lists what has already happened today.
                val today = ZonedDateTime.now().let { it.toLocalDate().atStartOfDay(it.zone) }
                Calendars.fetchAll(config.calendars, today, today.plusDays(31), last)
            }
            value = result.events
            // Try again soon after a failure, for instance at boot before the network is up.
            val fetchedAt = SystemClock.elapsedRealtime()
            val wait = 60_000L * if (result.failed == 0) 15 else if (result.events.isEmpty()) 1 else 5
            while (true) {
                val left = fetchedAt + wait - SystemClock.elapsedRealtime()
                if (left <= 0 || withTimeoutOrNull(left) { calendarWake.receive() } == null) break
                if (config.calendarRefreshOnWake && SystemClock.elapsedRealtime() - fetchedAt >= WAKE_REFRESH_GAP) break
            }
        }
    }

    // The second calendar: there only during its schedule (if it has one) and, if it has a location, only while
    // Home Assistant says you are there. "Away" is believed after a few minutes, so a stray reading from the
    // phone's location doesn't make it come and go. Asked again straight away on coming back (from an app, or
    // the screen waking), not up to a minute later.
    val presenceCheck = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(resumeTick) { presenceCheck.trySend(Unit) }
    val altEvents by produceState<List<CalEvent>?>(null, config.loaded, config.alternate, config.homeAssistant, config.calendarRefreshOnWake) {
        // Nothing from before (another entity, say) is kept while this starts again.
        value = null
        val alt = config.alternate
        val ha = config.homeAssistant?.takeIf { it.connected }
        val located = alt?.entity?.isNotBlank() == true
        if (!config.loaded || alt == null || (located && ha == null)) return@produceState
        val home = ha?.let { HomeAssistant(it.url, it.token) }
        val last = mutableMapOf<String, List<CalEvent>>()
        val presence = Presence()
        var fetched = 0L
        var woke = false // the screen has just woken, or the home screen come back
        fun forget() {
            value = null
            last.clear()
            fetched = 0L
        }
        fun open() = (alt.schedule?.active(LocalDateTime.now()) ?: true) && (!located || presence.home(SystemClock.elapsedRealtime()))
        while (true) {
            val inSchedule = alt.schedule?.active(LocalDateTime.now()) ?: true
            // Out of schedule, or gone stale while asleep: off the screen before Home Assistant has even been asked.
            if (!open()) forget()
            if (inSchedule) {
                if (home != null && located) {
                    val state = withContext(Dispatchers.IO) { runCatching { home.find(alt.entity)?.state }.getOrNull() }
                    presence.update(state, SystemClock.elapsedRealtime())
                }
                val now = SystemClock.elapsedRealtime()
                if (!open()) {
                    forget()
                } else if (value == null || now - fetched >= 15 * 60_000L || (woke && config.calendarRefreshOnWake && now - fetched >= WAKE_REFRESH_GAP)) {
                    val result = withContext(Dispatchers.IO) {
                        val today = ZonedDateTime.now().let { it.toLocalDate().atStartOfDay(it.zone) }
                        Calendars.fetchAll(alt.calendars, today, today.plusDays(31), last, label = "Alternate calendar")
                    }
                    // You may have left, or the schedule ended, while it was being read.
                    if (open()) {
                        value = result.events
                        fetched = if (result.failed == 0) now else now - 10 * 60_000L // soon again after a failure
                    } else forget()
                }
            }
            woke = withTimeoutOrNull(60_000L) { presenceCheck.receive() } != null
        }
    }

    val update by produceState<String?>(null, config.loaded, config.updateCheck) {
        value = null
        if (!config.loaded || !config.updateCheck) return@produceState
        while (true) {
            value = withContext(Dispatchers.IO) { Updates.check(ctx, Updates.interval(config.autoUpdate)) }
            delay(60 * 60_000L) // check() itself asks GitHub far less often
        }
    }

    // Ask once for the install permission that automatic updates need.
    var askInstall by remember { mutableStateOf(false) }
    LaunchedEffect(config, resumeTick) {
        askInstall = config.loaded && needsInstallPermission(ctx, config) && !alreadyAsked(ctx)
    }

    val apps by produceState(AppsData(), resumeTick, config) {
        if (config.loaded) value = withContext(Dispatchers.IO) { Apps.load(ctx) }
    }

    val shuffle = remember { Channel<Unit>(Channel.CONFLATED) }
    val photo = rememberWallpaper(config, shuffle)
    var askShuffle by remember { mutableStateOf(false) }
    fun newWallpaper() {
        if (skipsShuffleWarning(ctx)) shuffle.trySend(Unit) else askShuffle = true
    }
    // Where heating comes from: Home Assistant if it names a thermostat, else Nest, else tado directly.
    // Only the chosen source is ever polled, and only while on screen.
    val ha = config.homeAssistant
    val source = when {
        !ha?.climate.isNullOrBlank() -> "ha"
        config.nest != null -> "nest"
        config.tado -> "tado"
        ha != null && !ha.connected -> "ha"
        else -> null
    }
    val nestState by produceState<HeatingState>(HeatingState.Reading(null), source, config.nest, owner) {
        val cfg = config.nest ?: return@produceState
        if (source != "nest") return@produceState
        val nest = Nest(cfg)
        var last: Heating? = null
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = runCatching { withContext(Dispatchers.IO) { nest.read() } }.fold(
                    { last = it; Diag.ok("Nest"); HeatingState.Reading(it) },
                    { Diag.failed("Nest", it); HeatingState.Reading(last, it.message ?: "Nest unavailable") },
                )
                delay(5 * 60_000L)
            }
        }
    }
    var heatingNudge by remember { mutableIntStateOf(0) } // after changing the temperature
    val haState by produceState<HeatingState>(HeatingState.Reading(null), source, ha, owner, heatingNudge) {
        if (source != "ha" || ha == null) return@produceState
        if (!ha.ready) {
            value = HeatingState.NotConfigured
            return@produceState
        }
        val reader = HaHeating(ha, File(ctx.filesDir, "heating.json"))
        value = HeatingState.Reading(withContext(Dispatchers.IO) { reader.cached() })
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = withContext(Dispatchers.IO) { reader.read() }
                delay(60_000L)
            }
        }
    }
    val tado = remember(source) { if (source == "tado") Tado(ctx.applicationContext) else null }
    val tadoState = tado?.state?.collectAsState()?.value ?: HeatingState.NotLinked
    // Tado.refresh itself decides whether a request is due (its API is rationed).
    LaunchedEffect(tado, config.tadoZone, tadoState is HeatingState.Reading, owner) {
        if (tado == null) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { tado.refresh(config.tadoZone); delay(60_000) }
        }
    }
    val heating: HeatingState? = when (source) {
        "ha" -> haState
        "nest" -> nestState
        "tado" -> tadoState
        else -> null
    }
    var panelOpen by remember { mutableStateOf(false) }
    val panel = ha?.takeIf { it.hasPanel }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { RecentStore.load(ctx) } }
    val remembered by RecentStore.items.collectAsState()
    // A card for an app that has since been removed has nothing to open. It stays saved, in case the app returns.
    val recent = remember(remembered, apps) {
        remembered.filter { launchIntentFor(ctx.packageManager, it.pkg) != null }
    }
    LaunchedEffect(recent, config.webArtwork) {
        if (!config.webArtwork) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            recent.filter { Artwork.missing(it.art) }.forEach { r -> Artwork.find(r)?.let { RecentStore.setArt(ctx, r.id, it) } }
        }
    }
    val cams = config.cameras

    var fullCam by remember { mutableStateOf<Int?>(null) }
    var screen by remember { mutableStateOf<String?>(null) } // "weather" or "calendar", opened from its widget
    var lastScreen by remember { mutableStateOf<String?>(null) }
    val allAppsFocus = remember { FocusRequester() }
    val weatherFocus = remember { FocusRequester() }
    val calendarFocus = remember { FocusRequester() }
    var dim by remember { mutableStateOf(false) } // the music screen is showing
    val feeds = rememberCameraFeeds(cams, config.snapshotSeconds, paused = fullCam != null || screen != null || dim, ha = ha)
    var lastCam by remember { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val firstFav = remember { FocusRequester() }
    val favRow = rememberLazyListState()
    // Favourites can be rearranged on the TV: hold OK on any app.
    var favourites by remember(config.favourites) { mutableStateOf(Favourites.load(ctx, config.favourites)) }
    var editing by remember { mutableStateOf(false) }
    val touch = LocalTouchDevice.current
    var opening by remember { mutableStateOf<String?>(null) } // the app just tapped, until it has come up
    var phoneSetup by remember { mutableStateOf(false) }
    var askUpdate by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf<String?>(null) } // favourite being moved
    var focusApp by remember { mutableStateOf<String?>(null) } // tile to focus after the rows change
    val appFocus = remember { mutableMapOf<String, FocusRequester>() }
    val shuffles = canShuffle(config)
    val allApps = remember(apps, shuffles, update) {
        val extra = listOfNotNull(
            update?.let { AppEntry(UPDATE_TILE, "Update to $it", null, null, Intent()) },
            AppEntry(SETTINGS_TILE, "TV settings", null, null, Intent(Settings.ACTION_SETTINGS)).takeIf { onFireTv },
            AppEntry(SETUP_TILE, "Settings from phone", null, null, Intent()),
            AppEntry(WALLPAPER_TILE, "New wallpaper", null, null, Intent()).takeIf { shuffles },
        )
        (apps.all + extra).associateBy { it.pkg }
    }
    val favApps = remember(allApps, favourites) { favourites.mapNotNull { allApps[it] } }
    val otherApps = remember(allApps, favourites, config.hidden, config.theme) {
        val inTopBar = if (config.theme == GOOGLE_THEME) setOf(SETUP_TILE, WALLPAPER_TILE) else emptySet()
        val alphabetical = allApps.values.filter { it.pkg !in favourites && it.pkg !in config.hidden && it.pkg !in inTopBar }
            .sortedBy { it.label.lowercase() }
        appsRowOrder(alphabetical.map { it.pkg }).mapNotNull { allApps[it] }
    }
    fun open(a: AppEntry) = when (a.pkg) {
        WALLPAPER_TILE -> newWallpaper()
        SETUP_TILE -> phoneSetup = true
        UPDATE_TILE -> askUpdate = true
        else -> {
            launch(ctx, a.intent)
            // Some apps take several seconds: the tile says so, or it looks as if the tap did nothing.
            opening = a.pkg
            scope.launch { delay(8_000); if (opening == a.pkg) opening = null }
        }
    }
    // Back from the app (or it never came up): the tile is itself again.
    LaunchedEffect(resumeTick) { opening = null }
    fun keepFavourites(list: List<String>) {
        favourites = list
        Favourites.save(ctx, config.favourites, list)
    }
    val camFocus = remember(cams.size) { List(cams.size) { FocusRequester() } }
    val homeCount by homePresses.collectAsState()
    val google = config.theme == GOOGLE_THEME
    // The Google TV style has pages, each with its own list; the other look is one page of rows.
    var page by remember { mutableStateOf("home") }
    val tabFocus = remember { mutableMapOf<String, FocusRequester>() }
    val smartHa = ha?.takeIf { it.connected && (it.hasPanel || it.climate.isNotBlank()) }
    val pages = listOfNotNull(
        "home" to "Home", "apps" to "Apps",
        // Only if something would be on it.
        ("smart" to "Smart home").takeIf {
            smartHa != null && config.googleLayout.smart.any { it != "cameras" } ||
                config.cameras.isNotEmpty() && "cameras" in config.googleLayout.smart
        },
    )
    val gl = config.googleLayout
    val rows = remember(google, page, config.layout.rows, gl, smartHa) {
        when {
            !google -> config.layout.rows
            page == "apps" -> gl.apps.map { if (it == "all") "allapps" else it }
            // The cameras are the ordinary row, under the tiles.
            page == "smart" -> listOfNotNull("smart".takeIf { smartHa != null }, "cameras".takeIf { "cameras" in gl.smart })
            else -> gl.home
        }
    }
    val homeRows = if (google) gl.home else config.layout.rows
    var heroId by remember { mutableStateOf<String?>(null) } // the focused "Continue watching" card
    // Looked up each time, so a removed or changed card never lingers. A lambda, so that moving along
    // the row redraws only what shows it.
    val hero = { recent.firstOrNull { it.id == heroId } }
    // 1: weather and calendar can be opened from their "At a glance" cards too
    val glanceWeather = remember { FocusRequester() }
    val glanceCalendar = remember { FocusRequester() }
    val hasFavs = favApps.isNotEmpty() && "favourites" in homeRows
    val favouritesFirst = rows.firstOrNull() == "favourites"
    val playing by NowPlayingStore.current.collectAsState()

    // A new page starts at its top. Out here, so coming back from a camera leaves the scroll alone.
    LaunchedEffect(page) { listState.scrollToItem(0) }

    // Back to the top and the first favourite, however far either has been scrolled.
    suspend fun goHome() {
        if (page != "home") {
            page = "home"
            delay(80)
        }
        if (!hasFavs) {
            listState.scrollToItem(0)
            delay(80)
            runCatching { tabFocus["home"]?.requestFocus() }
            return
        }
        listState.scrollToItem(0)
        favRow.scrollToItem(0)
        delay(80)
        if (touch) return // a finger needs no highlighted tile
        if (runCatching { firstFav.requestFocus() }.isSuccess) return
        // Favourites sit further down in this layout: bring the row into view first.
        // The header, then the rows in the order shown.
        listState.scrollToItem(homeRows.indexOf("favourites"))
        delay(80)
        runCatching { firstFav.requestFocus() }
    }
    // The music screen. `touched` isn't Compose state: a key press mustn't redraw the home screen.
    val touched = remember { LongArray(1) }
    var music by remember { mutableStateOf(false) } // playing, allowing for the gap between tracks
    val isPlaying = playing?.playing == true
    LaunchedEffect(isPlaying) {
        if (!isPlaying) delay(30_000)
        music = isPlaying
    }
    var track by remember { mutableStateOf<NowPlaying?>(null) }
    playing?.let { if (track != it) track = it }
    // The widget stays a few minutes after a pause: a long-forgotten one mustn't hide the calendar.
    var onWidget by remember { mutableStateOf(false) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) delay(5 * 60_000L)
        onWidget = isPlaying
    }
    val widgetTrack = (playing ?: track?.takeIf { music })
        ?.takeIf { config.nowPlayingWidget && onWidget && (if (google) "widgets" in gl.home else "playing" in config.layout.rows) }
    val dimAllowed = ((config.musicScreen && music) || config.ambientScreen) && fullCam == null && !phoneSetup && !panelOpen &&
        !askShuffle && !askUpdate && !askInstall
    fun wake() {
        dim = false
        touched[0] = SystemClock.elapsedRealtime()
        scope.launch {
            delay(100) // the home screen has to be drawn again before it can take the focus
            goHome()
        }
    }
    // Selecting the clock starts a screensaver: this one where it is on, else Google's.
    val startScreensaver: () -> Unit = { if (config.ambientScreen && dimAllowed) dim = true else startAmbient(ctx) }
    LaunchedEffect(dimAllowed, resumeTick) {
        if (dim) wake() // the music stopped, or you came back from elsewhere
        touched[0] = SystemClock.elapsedRealtime()
        while (dimAllowed) {
            delay(1_000)
            if (!dim && owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                SystemClock.elapsedRealtime() - touched[0] >=
                (if (config.musicScreen && music) config.musicMinutes * 60_000L else config.ambientMinutes * 60_000L)
            ) dim = true
        }
    }
    // Vacuum and switches, read only while the music screen is showing them.
    val homeStatus by produceState<PanelState?>(null, dim, config.musicScreenStatus, panel) {
        // The heating has its own reading; only the vacuum and switches need the panel's.
        if (!dim || config.musicScreenStatus.none { it != "heating" } || panel == null) return@produceState
        val home = SmartHome(panel)
        while (true) {
            value = withContext(Dispatchers.IO) { home.read() }
            delay(30_000)
        }
    }
    // Hold Google's screensaver off while this one would take its place.
    val view = LocalView.current
    DisposableEffect(dimAllowed) {
        if (dimAllowed) view.keepScreenOn = true
        onDispose { if (dimAllowed) view.keepScreenOn = false }
    }

    // Home button (or first load).
    LaunchedEffect(homeCount, apps) {
        dim = false
        touched[0] = SystemClock.elapsedRealtime()
        editing = false
        held = null
        fullCam = null
        lastCam = -1
        panelOpen = false
        askShuffle = false
        askUpdate = false
        if (phoneSetup) {
            phoneSetup = false
            resumeTick++
        }
        screen = null
        lastScreen = null
        page = "home"
        goHome()
    }
    LaunchedEffect(focusApp) {
        val pkg = focusApp ?: return@LaunchedEffect
        delay(80)
        runCatching { appFocus[pkg]?.requestFocus() }
        focusApp = null
    }
    // Returning from the weather or calendar screen: refocus its widget.
    LaunchedEffect(screen) {
        if (screen == null && lastScreen != null) {
            delay(120)
            val from = when (lastScreen) {
                "weather" -> weatherFocus
                "glance-weather" -> glanceWeather
                "glance-calendar" -> glanceCalendar
                "allapps" -> allAppsFocus
                else -> calendarFocus
            }
            // A touch screen has no selection to put back.
            if (!touch) runCatching { from.requestFocus() }
            lastScreen = null
        }
    }
    // Returning from a full-screen camera: refocus its tile.
    LaunchedEffect(fullCam) {
        if (fullCam == null && lastCam in camFocus.indices) {
            delay(120)
            if (!touch) runCatching { camFocus[lastCam].requestFocus() } // a finger needs no highlight
        }
    }

    val scrollMargin = with(LocalDensity.current) { 44.dp.toPx() }
    val bringSpec = remember(scrollMargin) { MinimalScroll(scrollMargin) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec, LocalGoogle provides google, LocalOpening provides opening, LocalPack provides remember(config) { PackStyle.of(config) }) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent {
                touched[0] = SystemClock.elapsedRealtime()
                false // only noted; the key carries on to whatever has the focus
            }.pointerInput(Unit) {
                // A touch counts as well. Only noted: it carries on to what was touched.
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        touched[0] = SystemClock.elapsedRealtime()
                    }
                }
            },
        ) {
            val musicDim = dim && track != null && music && config.musicScreen
            if (!musicDim) WallpaperLayer(photo) // the ambient screen sits over it
            if (!dim && google) HeroBackdrop(hero)
            if (panelOpen && panel != null) {
                SmartHomePanel(panel, heating, onHeatingChanged = { heatingNudge++ }) { panelOpen = false }
            }
            val fc = fullCam
            val onNow = track
            // The music screen only where it is switched on: else the dimmed screen, with the music on it.
            if (musicDim && onNow != null) {
                val reading = (heating as? HeatingState.Reading)?.heating
                val status = statusLines(config.musicScreenStatus, reading, homeStatus)
                MusicScreen(onNow, weather, config.place.ifBlank { foundPlace }, status, ::wake)
            } else if (dim) {
                val reading = (heating as? HeatingState.Reading)?.heating
                // Touching the weather, the calendar or the music opens it, straight from the dimmed screen.
                fun openFromAmbient(open: () -> Unit) {
                    dim = false
                    touched[0] = SystemClock.elapsedRealtime()
                    open()
                }
                AmbientScreen(
                    weather, config.place.ifBlank { foundPlace }, events,
                    statusLines((config.musicScreenStatus + "heating").distinct(), reading, homeStatus),
                    alt = altEvents, altName = config.alternate?.name.orEmpty(),
                    playing = track.takeIf { music },
                    onWeather = { if (weather != null) openFromAmbient { lastScreen = "weather"; screen = "weather" } },
                    onCalendar = { openFromAmbient { lastScreen = "calendar"; screen = "calendar" } },
                    onPlaying = { t -> openFromAmbient { openPlayer(ctx, t) } },
                    onWake = ::wake,
                )
            } else if (phoneSetup) {
                val close: () -> Unit = {
                    phoneSetup = false
                    resumeTick++ // pick up anything that was saved
                }
                PinGate(close) { PhoneSetupScreen(close) }
            } else if (fc != null && fc in cams.indices) {
                FullCamera(cams, fc, ha, feeds.getOrNull(fc)?.still, onChange = { fullCam = it; lastCam = it }, onClose = { fullCam = null })
            } else if (screen == "weather" && weather != null) {
                WeatherScreen(weather!!, config.place.ifBlank { foundPlace }) { screen = null }
            } else if (screen == "calendar") {
                // While the alternate calendar shows, its events are here too, as on the dimmed screen.
                val alt = altEvents
                CalendarScreen(if (alt == null) events else (events + alt).sortedBy { it.start }) { screen = null }
            } else if (screen == "allapps") {
                val everything = remember(allApps, config.hidden) {
                    allApps.values.filter { it.pkg !in config.hidden }.sortedBy { it.label.lowercase() }
                }
                AllAppsScreen(
                    everything, onOpen = { screen = null; open(it) }, onClose = { screen = null },
                    // While favourites are being changed, a tap adds an app to them, or takes it off.
                    favourites = if (editing) favourites.toSet() else null,
                    onToggle = { a -> keepFavourites(if (a.pkg in favourites) favourites - a.pkg else favourites + a.pkg) },
                    onDone = { screen = null; editing = false; held = null },
                    onEdit = { editing = true },
                )
            } else {
                // Back leaves editing first; otherwise it does what Home does.
                BackHandler {
                    if (editing) {
                        editing = false
                        held = null
                    } else scope.launch { goHome() }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 64.dp),
                ) {
                    item(key = "header") {
                        Box(
                            Modifier.onFocusChanged {
                                if (it.hasFocus) scope.launch { delay(150); listState.animateScrollToItem(0) }
                            },
                        ) {
                            update?.let {
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 48.dp)
                                        .background(if (google) Tone.CardHigh else Color(0xE61C1C1E), if (google) CircleShape else RoundedCornerShape(10.dp)).padding(10.dp, 2.dp),
                                ) {
                                    val how = when {
                                        // Silent installs need Android 12.
                                        !config.autoUpdate || Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> "choose Update in your apps"
                                        needsInstallPermission(ctx, config) -> "installing isn't allowed yet"
                                        else -> "installs during the screensaver"
                                    }
                                    Txt("Update available: $it  ·  $how", 12.sp, FontWeight.SemiBold, shadow = false)
                                }
                            }
                            if (google) GoogleHeader(
                                page, pages, onPage = { page = it }, tabFocus = { key -> tabFocus.getOrPut(key) { FocusRequester() } },
                                onSetup = { phoneSetup = true },
                                onShuffle = if (shuffles) ({ newWallpaper() }) else null,
                                onAmbient = if (onFireTv) null else startScreensaver,
                            ) else Header(
                                weather, events, config.place.ifBlank { foundPlace }, heating,
                                onLink = { scope.launch { tado?.link() } },
                                onPanel = if (panel != null) ({ panelOpen = true }) else null,
                                hasCalendars = config.calendars.isNotEmpty(), onClock = startScreensaver,
                                alt = altEvents, altName = config.alternate?.name.orEmpty(),
                                altAtHome = config.alternate?.entity?.isNotBlank() == true,
                                onWeather = { if (weather != null) { lastScreen = "weather"; screen = "weather" } },
                                onCalendar = { lastScreen = "calendar"; screen = "calendar" },
                                weatherModifier = Modifier.focusRequester(weatherFocus),
                                calendarModifier = Modifier.focusRequester(calendarFocus),
                                widgets = config.layout.widgets, playingIn = config.nowPlayingIn,
                                nowPlaying = widgetTrack?.let { t ->
                                    { modifier -> NowPlayingCard(t, modifier) { openPlayer(ctx, t) } }
                                },
                            )
                        }
                    }
                    val glance: LazyListScope.() -> Unit = {
                        item(key = "glance") {
                            GlanceRow(
                                gl.widgets, weather, config.place.ifBlank { foundPlace }, heating, events,
                                config.calendars.isNotEmpty(), widgetTrack, playingIn = config.nowPlayingIn, onClock = startScreensaver,
                                alt = altEvents, altName = config.alternate?.name.orEmpty(),
                                onLink = { scope.launch { tado?.link() } },
                                // Here the controls are a page, not a panel.
                                onPanel = if (smartHa == null) null else ({
                                    page = "smart"
                                    scope.launch {
                                        delay(80)
                                        runCatching { tabFocus["smart"]?.requestFocus() }
                                    }
                                }),
                                onWeather = { if (weather != null) { lastScreen = "glance-weather"; screen = "weather" } },
                                onCalendar = { lastScreen = "glance-calendar"; screen = "calendar" },
                                onPlayer = { openPlayer(ctx, it) },
                                weatherModifier = Modifier.focusRequester(glanceWeather),
                                calendarModifier = Modifier.focusRequester(glanceCalendar),
                            )
                        }
                    }
                    rows.forEach { row ->
                        when (row) {
                            "favourites" -> {
                                if (hasFavs) item(key = "fav") {
                                    TileRow(
                                        when {
                                            held != null -> "Favourites  ·  ◀ ▶ move   ▼ remove   OK to drop"
                                            editing && touch -> "Favourites  ·  \u25C0 \u25B6 move   \u2715 remove"
                                            editing -> "Favourites  ·  OK to pick up   Back when done"
                                            else -> if (google) "Your favourites" else "Favourites"
                                        },
                                        Modifier.onFocusChanged {
                                            // Let the focus scroll settle first, then reveal the widgets above.
                                            val nearTop = favouritesFirst ||
                                                (google && page == "home" && rows.takeWhile { r -> r != "favourites" }.all { r -> r == "widgets" })
                                            if (it.hasFocus && nearTop && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
                                                scope.launch { delay(150); listState.animateScrollToItem(0) }
                                            }
                                        },
                                        favRow,
                                        edge = if (google) 41.dp else RowInset,
                                        round = google,
                                        trailing = if (editing && touch) ({ DoneChip { editing = false; held = null } }) else null,
                                    ) {
                                        itemsIndexed(favApps, key = { _, a -> a.pkg }) { i, a ->
                                            val requester = appFocus.getOrPut(a.pkg) { FocusRequester() }
                                            val moving = held == a.pkg
                                            val keys = Modifier.onPreviewKeyEvent { e ->
                                                if (!moving) return@onPreviewKeyEvent false
                                                val step = when (e.key) {
                                                    Key.DirectionLeft -> -1
                                                    Key.DirectionRight -> 1
                                                    Key.DirectionUp, Key.DirectionDown -> 0
                                                    else -> return@onPreviewKeyEvent false
                                                }
                                                if (e.type == KeyEventType.KeyDown) {
                                                    val shown = favApps.map { it.pkg }
                                                    val at = shown.indexOf(a.pkg)
                                                    if (e.key == Key.DirectionDown) {
                                                        held = null
                                                        focusApp = shown.getOrNull(at + 1) ?: shown.getOrNull(at - 1)
                                                        keepFavourites(favourites - a.pkg)
                                                    } else if (step != 0) {
                                                        keepFavourites(Favourites.move(favourites, shown, a.pkg, step))
                                                        scope.launch {
                                                            favRow.animateScrollToItem((at + step - 2).coerceAtLeast(0))
                                                            runCatching { requester.requestFocus() }
                                                        }
                                                    }
                                                }
                                                true
                                            }
                                            AppTile(
                                                a,
                                                (if (i == 0) Modifier.focusRequester(firstFav) else Modifier).focusRequester(requester).then(keys),
                                                jiggle = if (editing) i else null,
                                                badge = if (moving) "◀ ▶" else null,
                                                onLongClick = { editing = true },
                                                edit = if (editing && touch) TileEdit(
                                                    left = if (i == 0) null else ({
                                                        keepFavourites(Favourites.move(favourites, favApps.map { it.pkg }, a.pkg, -1))
                                                    }),
                                                    right = if (i == favApps.lastIndex) null else ({
                                                        keepFavourites(Favourites.move(favourites, favApps.map { it.pkg }, a.pkg, 1))
                                                    }),
                                                    remove = { keepFavourites(favourites - a.pkg) },
                                                ) else null,
                                            ) {
                                                if (editing) { if (!touch) held = if (moving) null else a.pkg } else open(a)
                                            }
                                        }
                                        // An arrow after the favourites, to everything else.
                                        if (config.allAppsButton) item(key = "all-apps") {
                                            AppTile(
                                                AppEntry(ALL_APPS_TILE, "All apps", null, null, Intent()),
                                                Modifier.focusRequester(allAppsFocus),
                                            ) {
                                                if (google) page = "apps" else { lastScreen = "allapps"; screen = "allapps" }
                                            }
                                        }
                                    }
                            }
                            }
                            "recent" -> {
                                if (recent.isNotEmpty()) item(key = "recent") {
                                    TileRow("Continue watching", Modifier.onFocusChanged { if (!it.hasFocus) heroId = null }) {
                                        items(recent, key = { it.id }) { r ->
                                            RecentTile(r, Modifier.onFocusChanged { if (it.isFocused) heroId = r.id }) {
                                                launchIntentFor(ctx.packageManager, r.pkg)?.let { launch(ctx, it) }
                                            }
                                        }
                                    }
                            }
                            }
                            "cameras" -> {
                                if (cams.isNotEmpty() && feeds.size == cams.size) item(key = "cams") {
                                    TileRow("Cameras", tight = page == "smart") {
                                        itemsIndexed(cams, key = { i, c -> "$i${c.url}${c.entity}" }) { i, c ->
                                            DisposableEffect(feeds[i]) {
                                                feeds[i].visible = true
                                                onDispose { feeds[i].visible = false }
                                            }
                                            CameraTile(c, feeds[i], Modifier.focusRequester(camFocus[i])) { lastCam = i; fullCam = i }
                                        }
                                    }
                            }
                            }
                            "inputs" -> {
                                if (apps.inputs.isNotEmpty()) item(key = "inputs") {
                                    TileRow("Inputs") {
                                        items(apps.inputs, key = { it.id }) { InputTile(it) { launchInput(ctx, it.id) } }
                                    }
                            }
                            }
                            "apps" -> {
                                if (otherApps.isNotEmpty()) item(key = "apps") {
                                    TileRow(
                                        if (editing) (if (touch) "Apps  ·  tap one to add it to your favourites" else "Apps  ·  OK to add to favourites") else "Apps",
                                        edge = if (google) 41.dp else RowInset,
                                        round = google,
                                        trailing = if (editing && touch) ({ DoneChip { editing = false; held = null } }) else null,
                                    ) {
                                        itemsIndexed(otherApps, key = { _, a -> a.pkg }) { i, a ->
                                            AppTile(
                                                a,
                                                Modifier.focusRequester(appFocus.getOrPut(a.pkg) { FocusRequester() }),
                                                jiggle = if (editing) i else null,
                                                badge = if (editing) "+" else null,
                                                onLongClick = { editing = true },
                                            ) {
                                                if (editing) {
                                                    held = null
                                                    focusApp = otherApps.getOrNull(i + 1)?.pkg ?: otherApps.getOrNull(i - 1)?.pkg ?: a.pkg
                                                    keepFavourites(favourites - a.pkg + a.pkg)
                                                } else open(a)
                                            }
                                        }
                                    }
                            }
                            }
                            "playing" -> if (!config.nowPlayingWidget && !config.nowPlayingOff && playing != null) item(key = "playing") {
                                playing?.let { NowPlayingRow(it) { openPlayer(ctx, it) } }
                            }
                        }
                        if (google && row == "widgets") glance()
                        if (google && row == "smart" && smartHa != null) item(key = "smart") {
                            SmartPage(smartHa, heating, gl.smart, onHeatingChanged = { heatingNudge++ })
                        }
                        if (google && row == "allapps") {
                            // The other apps in a grid; favourites aren't repeated, unless they are shown nowhere.
                            // Hold OK to manage favourites, as in the rows.
                            val grid = if ("favourites" in gl.home || "favourites" in gl.apps) otherApps else favApps + otherApps
                            itemsIndexed(grid.chunked(8), key = { i, _ -> "grid$i" }) { line, apps ->
                                Column(Modifier.padding(start = 41.dp, top = 12.dp)) {
                                    if (line == 0) Txt(if (editing) (if (touch) "Apps  ·  tap one to add it to your favourites" else "Apps  ·  OK to add to favourites") else "Apps", 15.sp, FontWeight.Bold, Modifier.padding(start = 7.dp))
                                    Row(Modifier.padding(top = if (line == 0) 20.dp else 12.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                                        apps.forEachIndexed { i, a ->
                                            val at = line * 8 + i
                                            AppTile(
                                                a, Modifier.focusRequester(appFocus.getOrPut(a.pkg) { FocusRequester() }),
                                                jiggle = if (editing) at else null, badge = if (editing) "+" else null,
                                                onLongClick = { editing = true },
                                            ) {
                                                if (editing) {
                                                    held = null
                                                    focusApp = grid.getOrNull(at + 1)?.pkg ?: grid.getOrNull(at - 1)?.pkg ?: a.pkg
                                                    keepFavourites(favourites - a.pkg + a.pkg)
                                                } else open(a)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (askInstall) InstallPermissionPrompt(ctx) { askInstall = false }
            val newer = update
            if (askUpdate && newer != null) UpdateNowPrompt(ctx, newer) { askUpdate = false }
            if (askShuffle) ShufflePrompt(ctx, onConfirm = { shuffle.trySend(Unit) }) { askShuffle = false }
            if (config.problem.isNotEmpty()) {
                Box(
                    Modifier.align(Alignment.BottomStart).padding(16.dp)
                        .background(if (google) Tone.CardHigh else Color(0xE61C1C1E), if (google) CircleShape else RoundedCornerShape(10.dp))
                        .padding(12.dp, 8.dp),
                ) { Txt(config.problem, 12.sp, FontWeight.SemiBold, color = if (google) Tone.Warm else Color(0xFFFF9F0A), shadow = false) }
            }
        }
    }
}
