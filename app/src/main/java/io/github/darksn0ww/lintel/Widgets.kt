@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class)
@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package io.github.darksn0ww.lintel

import androidx.compose.foundation.lazy.items
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.roundToInt

// ---------- Widgets (iOS style) ----------

/**
 * Shared card. A plain translucent fill on purpose: frosted wallpaper, blurred text shadows and
 * focus glow together made these boxes' GPUs miss almost every frame.
 */
@Composable
fun WidgetCard(modifier: Modifier, background: Brush? = null, content: @Composable ColumnScope.() -> Unit) {
    val skin = widgetSkin()
    val shape = skin?.shape ?: CardShape
    Box((if (skin != null) modifier.packShadow(skin.shadow, skin.glow, shape) else modifier).clip(shape)) {
        Box(
            Modifier.matchParentSize()
                .then(
                    if (skin != null) Modifier.background(skin.fill)
                    else if (background != null) Modifier.background(background) else Modifier.background(Color(0xE61C1C1E)),
                ),
        )
        if (skin == null) Box(Modifier.matchParentSize().border(1.dp, Color.White.copy(alpha = 0.10f), CardShape))
        else if (skin.ring != null) Box(Modifier.matchParentSize().border(skin.ringWidth, skin.ring, shape))
        CompositionLocalProvider(LocalInk provides (skin?.ink ?: Color.White)) {
            Column(Modifier.matchParentSize().padding(17.dp), content = content)
        }
    }
}

@Composable
fun Header(
    weather: Weather?, events: List<CalEvent>, place: String, heating: HeatingState?,
    onLink: () -> Unit, onPanel: (() -> Unit)?, hasCalendars: Boolean,
    onWeather: () -> Unit, onCalendar: () -> Unit, weatherModifier: Modifier, calendarModifier: Modifier,
    widgets: List<String>,
    nowPlaying: (@Composable (Modifier) -> Unit)? = null, // takes [playingIn]'s place while something plays
    playingIn: String = "alternate",
    alt: List<CalEvent>? = null, altName: String = "", // null: hidden, out of schedule or you're away
    altAtHome: Boolean = false, // the second tile follows your location: while it shows, you are home
    onClock: () -> Unit = {},
) {
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            val t = LocalDateTime.now()
            value = t.withSecond(0).withNano(0) // unchanged within a minute, so no redraw
            delay(1000L - t.nano / 1_000_000)
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 28.dp, bottom = 12.dp).height(CardH),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val third = "heating" in widgets && (heating != null || onPanel != null)
        // With the alternate calendar there, the others give way a little so both calendars have room.
        val squeeze = alt != null && "alternate" in widgets && "calendar" in widgets
        val side = (if (squeeze) Modifier.weight(1f) else Modifier.width(166.dp)).fillMaxHeight()
        val lastSlot = "calendar" in widgets || nowPlaying != null
        // Now playing takes the chosen card's place; while that card is hidden, the calendar's.
        fun showing(w: String) = w in widgets && when (w) {
            "heating" -> heating != null || onPanel != null
            "alternate" -> alt != null
            else -> true
        }
        val target = if (showing(playingIn)) playingIn else "calendar"
        var placed = false
        widgets.forEach { widget ->
            if (nowPlaying != null && widget == target && showing(widget)) {
                nowPlaying(Modifier.weight(1f).fillMaxHeight())
                placed = true
                return@forEach
            }
            when (widget) {
                "clock" -> ClockCard(now, (if (squeeze) Modifier.weight(1f) else Modifier.width(160.dp)).fillMaxHeight(), onClock)
                // The calendar takes up whatever room is left; without it, the weather takes some of
                // it, up to half as much again as usual: any wider and it looks stretched.
                "weather" -> {
                    val usual = if (squeeze) (if (third) 176.dp else 250.dp) else if (third) 292.dp else 372.dp
                    val width = if (squeeze) weatherModifier.weight(1f) else if (lastSlot) weatherModifier.width(usual)
                    else weatherModifier.weight(1f, fill = false).width(usual * 1.5f)
                    // Short on room, and the second tile says you are home: "Home" instead of the town.
                    WeatherCard(weather, if (squeeze && altAtHome) "Home" else place, onWeather, width.fillMaxHeight(), days = if (squeeze) 3 else 5)
                }
                "heating" -> if (heating != null) {
                    HeatingCard(heating, onLink, onPanel, side)
                } else if (onPanel != null) {
                    ButtonCard(onPanel, side) {
                        Txt("SMART HOME", 12.sp, FontWeight.SemiBold, alpha = 0.6f, shadow = false)
                        Spacer(Modifier.height(10.dp))
                        Txt("Open controls", 20.sp, FontWeight.SemiBold, shadow = false)
                    }
                }
                "alternate" -> if (alt != null) {
                    AltCard(altName, alt, onCalendar, if (squeeze) Modifier.weight(1f).fillMaxHeight() else Modifier.width(220.dp).fillMaxHeight(), compact = squeeze)
                }
                "calendar" -> {
                    val rest = calendarModifier.weight(1f).fillMaxHeight()
                    if (hasCalendars) CalendarCard(events, now.toLocalDate(), onCalendar, rest, compact = squeeze)
                    else MonthCard(now.toLocalDate(), onCalendar, rest)
                }
            }
        }
        // With that card left out or hidden just now, now playing goes at the end.
        if (nowPlaying != null && !placed) nowPlaying(Modifier.weight(1f).fillMaxHeight())
    }
}

/** Google's screensaver. */
fun startAmbient(ctx: Context) {
    if (onFireTv) return
    // The accessibility service presses "Start now"; without it you just press OK once more.
    HomeOverrideService.startAmbientUntil = SystemClock.elapsedRealtime() + 4_000
    launch(ctx, Intent("com.google.android.tv.settings.ambient").setPackage("com.android.tv.settings"))
}

/** The widgets as an ordinary row, "At a glance", for the Google TV style. */
@Composable
fun GlanceRow(
    widgets: List<String>, weather: Weather?, place: String, heating: HeatingState?, events: List<CalEvent>,
    hasCalendars: Boolean, track: NowPlaying?, playingIn: String = "alternate", onLink: () -> Unit, onPanel: (() -> Unit)?,
    onWeather: () -> Unit, onCalendar: () -> Unit, onPlayer: (NowPlaying) -> Unit,
    weatherModifier: Modifier = Modifier, calendarModifier: Modifier = Modifier,
    alt: List<CalEvent>? = null, altName: String = "",
    onClock: () -> Unit = {},
) {
    val shown = widgets.filter { (it != "heating" || heating != null || onPanel != null) && (it != "alternate" || alt != null) }
    val ctx = LocalContext.current
    if (shown.isEmpty() && track == null) return
    // No heading: this is the top of the page.
    TileRow("", spacing = 14.dp) {
        // As in the other style, "Now playing" takes the chosen card's place, or goes last without it.
        // Keyed, so the focus stays put when it comes or goes.
        val target = if (playingIn in shown) playingIn else "calendar" // while the chosen card is hidden
        items(shown, key = { if (track != null && it == target) "playing" else it }) { widget ->
            if (track != null && widget == target) {
                NowPlayingCard(track, Modifier.width(304.dp).height(PixelH)) { onPlayer(track) }
                return@items
            }
            when (widget) {
                "clock" -> PixelClock(Modifier.size(PixelH)) { onClock() }
                "weather" -> PixelWeather(weather, place, onWeather, weatherModifier.width(262.dp).height(PixelH))
                "heating" -> PixelHeating(
                    heating, if (heating is HeatingState.NotLinked) onLink else onPanel, Modifier.width(PixelH).height(PixelH),
                )
                "alternate" -> PixelAlt(altName, alt.orEmpty(), onCalendar, Modifier.width(262.dp).height(PixelH))
                "calendar" -> PixelCalendar(events, hasCalendars, onCalendar, calendarModifier.width(304.dp).height(PixelH))
            }
        }
        if (track != null && target !in shown) {
            item(key = "playing") { NowPlayingCard(track, Modifier.width(304.dp).height(PixelH)) { onPlayer(track) } }
        }
    }
}

@Composable
fun ClockCard(now: LocalDateTime, modifier: Modifier, onClick: () -> Unit) {
    // Select the clock to start a screensaver.
    val skin = widgetSkin()
    Surface(
        onClick = onClick,
        modifier = if (skin != null) modifier.packShadow(skin.shadow, skin.glow, skin.shape) else modifier,
        shape = ClickableSurfaceDefaults.shape(skin?.shape ?: CardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (skin != null) Color.Transparent else Color(0xE61C1C1E),
            focusedContainerColor = if (skin != null) Color.Transparent else Color(0xFF3A3A3C),
            contentColor = Color.White, focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (skin == null) Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)), shape = CardShape)
            else if (skin.ring != null) Border(BorderStroke(skin.ringWidth, skin.ring), shape = skin.shape) else Border.None,
            focusedBorder = Border(BorderStroke(2.dp, Color.White.copy(alpha = 0.7f)), shape = skin?.shape ?: CardShape),
        ),
    ) {
    Box(Modifier.fillMaxSize().then(if (skin != null) Modifier.clip(skin.shape).background(skin.fill) else Modifier)) {
    CompositionLocalProvider(LocalInk provides (skin?.ink ?: Color.White)) {
    if (!onFireTv) Image(
        Icons.Filled.Landscape, "Ambient screensaver",
        Modifier.align(Alignment.TopEnd).padding(16.dp).size(16.dp), colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.6f)),
    )
    Column(Modifier.fillMaxSize().padding(17.dp)) {
    Txt(now.format(WeekdayFmt).uppercase(), 12.sp, FontWeight.SemiBold, alpha = 0.6f, letterSpacing = 0.6.sp, shadow = false)
    Txt(now.format(DayMonthFmt), 16.sp, FontWeight.SemiBold, shadow = false)
    Spacer(Modifier.weight(1f))
    Row(verticalAlignment = Alignment.Bottom) {
        Txt(now.format(ClockDigits), 44.sp, FontWeight.SemiBold, letterSpacing = (-1.5).sp, lineHeight = 50.sp, maxLines = 1, shadow = false)
        if (twelveHour) Txt(amPm(now), 13.sp, FontWeight.SemiBold, Modifier.padding(start = 3.dp, bottom = 9.dp), alpha = 0.6f, shadow = false)
    }
    }
    }
    }
    }
}

@Composable
fun WeatherCard(w: Weather?, place: String, onClick: () -> Unit, modifier: Modifier, days: Int = 5) =
    ButtonCard(onClick, modifier, background = w?.let { weatherBrush(it.code, it.isDay) }) {
        val title = place.ifBlank { "Weather" }
        if (w == null) {
            Txt(title, 15.sp, FontWeight.SemiBold, shadow = false)
            Txt("--°", 46.sp, FontWeight.Medium, shadow = false)
            return@ButtonCard
        }
        Row(Modifier.fillMaxWidth()) {
            // The temperature is measured first and never wraps; on a narrow card the words beside it give way.
            Column {
                Txt(title, 15.sp, FontWeight.SemiBold, Modifier.widthIn(max = 160.dp), maxLines = 1, shadow = false)
                Txt("${w.temp}°", 46.sp, FontWeight.Medium, letterSpacing = (-1).sp, lineHeight = 50.sp, maxLines = 1, shadow = false)
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                WIcon(w.code, w.isDay, 22.dp)
                Spacer(Modifier.height(4.dp))
                Txt(weatherLabel(w.code), 13.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
                Txt("H:${w.hi}° L:${w.lo}°", 13.sp, FontWeight.Medium, maxLines = 1, shadow = false)
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            w.days.take(days).forEachIndexed { i, d ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt(if (i == 0) "Today" else d.date.format(DowFmt), 12.sp, FontWeight.SemiBold, alpha = 0.8f, shadow = false)
                    Spacer(Modifier.height(3.dp))
                    WIcon(d.code, true, 16.dp)
                    Spacer(Modifier.height(3.dp))
                    Row {
                        Txt("${d.hi}°", 12.sp, FontWeight.SemiBold, shadow = false)
                        Spacer(Modifier.width(4.dp))
                        Txt("${d.lo}°", 12.sp, FontWeight.Medium, alpha = 0.82f, shadow = false)
                    }
                }
            }
        }
    }

/** A widget you can select. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ButtonCard(
    onClick: () -> Unit, modifier: Modifier, background: Brush? = null, content: @Composable ColumnScope.() -> Unit,
) {
    val skin = widgetSkin()
    Surface(
        onClick = onClick,
        modifier = if (skin != null) modifier.packShadow(skin.shadow, skin.glow, skin.shape) else modifier,
        shape = ClickableSurfaceDefaults.shape(skin?.shape ?: CardShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (skin != null) Color.Transparent else Color(0xE61C1C1E),
            focusedContainerColor = if (skin != null) Color.Transparent else Color(0xFF3A3A3C),
            contentColor = Color.White, focusedContentColor = Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (skin == null) Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)), shape = CardShape)
            else if (skin.ring != null) Border(BorderStroke(skin.ringWidth, skin.ring), shape = skin.shape) else Border.None,
            focusedBorder = Border(BorderStroke(2.dp, Color.White.copy(alpha = 0.7f)), shape = skin?.shape ?: CardShape),
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (skin != null) Box(Modifier.matchParentSize().clip(skin.shape).background(skin.fill))
            else if (background != null) Box(Modifier.matchParentSize().background(background))
            CompositionLocalProvider(LocalInk provides (skin?.ink ?: Color.White)) {
                Column(Modifier.fillMaxSize().padding(17.dp), content = content)
            }
        }
    }
}

@Composable
fun HeatingCard(state: HeatingState, onLink: () -> Unit, onPanel: (() -> Unit)?, modifier: Modifier) {
    when {
        state is HeatingState.NotLinked -> ButtonCard(onLink, modifier) {
            Txt("HEATING", 12.sp, FontWeight.SemiBold, alpha = 0.6f, shadow = false)
            Spacer(Modifier.height(10.dp))
            Txt("Link Tado", 20.sp, FontWeight.SemiBold, shadow = false)
            Spacer(Modifier.height(6.dp))
            Txt("Select to get a sign-in code", 12.sp, alpha = 0.7f, shadow = false)
        }
        state is HeatingState.Linking -> WidgetCard(modifier) {
            Txt("ON YOUR PHONE", 12.sp, FontWeight.SemiBold, alpha = 0.6f, shadow = false)
            Spacer(Modifier.height(6.dp))
            Txt("login.tado.com/oauth2/device", 12.sp, FontWeight.Medium, shadow = false)
            Spacer(Modifier.height(14.dp))
            Txt("Code", 12.sp, alpha = 0.7f, shadow = false)
            Txt(state.code, 22.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
        }
        onPanel != null -> ButtonCard(onPanel, modifier) { HeatingContent(state) }
        else -> WidgetCard(modifier) { HeatingContent(state) }
    }
}

@Composable
private fun ColumnScope.HeatingContent(state: HeatingState) {
        if (state !is HeatingState.Reading) {
            Txt("HEATING", 12.sp, FontWeight.SemiBold, alpha = 0.6f, shadow = false)
            Spacer(Modifier.height(10.dp))
            Txt("Home Assistant not configured", 17.sp, FontWeight.SemiBold, lineHeight = 21.sp, shadow = false)
            Spacer(Modifier.height(6.dp))
            Txt("Set homeAssistant in config.json", 12.sp, alpha = 0.7f, shadow = false)
            return
        }
        val h = state.heating
        Txt((h?.zone ?: "Heating").uppercase(), 12.sp, FontWeight.SemiBold, alpha = 0.6f, maxLines = 1, shadow = false)
        if (h == null) {
            Txt(state.problem?.replaceFirstChar { it.uppercase() } ?: "Loading…", 13.sp, alpha = 0.7f, shadow = false)
            return
        }
        Txt(deg(h.current).takeIf { h.current != null } ?: "--°", 38.sp, FontWeight.Medium, lineHeight = 42.sp, shadow = false)
        val range = h.upperTarget?.let { "–${deg(it)}" }.orEmpty()
        val note = if (h.boost) " · boost" else if (h.away) " · away" else if (h.eco) " · eco" else if (h.manual) " · manual" else ""
        val target = if (h.auto) "Auto" else "Set to ${deg(h.target)}$range"
        Txt("$target$note", 13.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
        Spacer(Modifier.weight(1f))
        h.nextAt?.let {
            // Within a day the time alone is clear, and a weekday wouldn't fit beside the temperature.
            val soon = it - System.currentTimeMillis() < 24 * 60 * 60_000L
            val at = if (soon) clockTime(it) else readingTime(it)
            Txt("Next: $at → ${deg(h.nextTarget)}", 13.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
        }
        val humidity = h.humidity?.let { "${it.roundToInt()}%" }
        if (h.active || h.cooling) {
            val doing = if (h.cooling) "Cooling" else "Heating"
            val tint = if (h.cooling) Color(0xFF64D2FF) else Color(0xFFFF9F0A)
            Txt(listOfNotNull(doing, humidity?.let { "$it RH" }).joinToString(" · "), 12.sp, FontWeight.SemiBold, color = tint, maxLines = 1, shadow = false)
        } else if (humidity != null) {
            Txt("Humidity $humidity", 12.sp, FontWeight.Medium, alpha = 0.7f, maxLines = 1, shadow = false)
        }
        Spacer(Modifier.height(4.dp))
        val problem = state.problem
        Txt(
            if (problem != null) "Stale ${readingTime(h.updated)} · $problem"
            else if (h.onChangeOnly) "Same since ${readingTime(h.updated)}"
            else "Updated ${readingTime(h.updated)}",
            12.sp, alpha = if (problem == null) 0.65f else 0.9f, maxLines = 1, shadow = false,
        )
    }

@Composable
fun MonthCard(today: LocalDate, onClick: () -> Unit, modifier: Modifier) =
    ButtonCard(onClick, modifier) {
        Txt(today.format(MonthFmt).uppercase(), 12.sp, FontWeight.SemiBold, color = IosRed, maxLines = 1, shadow = false)
        val start = WeekFields.of(Locale.getDefault()).firstDayOfWeek
        val first = today.withDayOfMonth(1)
        val blanks = (first.dayOfWeek.value - start.value + 7) % 7
        val cells = List(blanks) { 0 } + (1..today.lengthOfMonth()).toList()
        @Composable
        fun week(days: List<Any>) = Row(Modifier.fillMaxWidth().height(17.dp)) {
            repeat(7) { i ->
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    val day = days.getOrNull(i)
                    if (day == today.dayOfMonth) Box(Modifier.size(17.dp).background(IosRed, CircleShape))
                    if (day is String) Txt(day, 12.sp, FontWeight.SemiBold, alpha = 0.6f, shadow = false)
                    else if (day is Int && day > 0) Txt(day.toString(), 12.sp, FontWeight.SemiBold, shadow = false)
                }
            }
        }
        week((0L..6L).map { start.plus(it).getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()) })
        cells.chunked(7).forEach { week(it) }
    }

@Composable
fun CalendarCard(events: List<CalEvent>, today: LocalDate, onClick: () -> Unit, modifier: Modifier, compact: Boolean = false) =
    ButtonCard(onClick, modifier) {
        Txt(today.format(WeekdayFmt).uppercase(), 12.sp, FontWeight.SemiBold, color = IosRed, maxLines = 1, shadow = false)
        Txt(today.dayOfMonth.toString(), 32.sp, FontWeight.Medium, lineHeight = 36.sp, shadow = false)
        Spacer(Modifier.height(6.dp))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val now = ZonedDateTime.now()
            val upcoming = events.filter { it.end.isAfter(now) }.take(2)
            if (upcoming.isEmpty()) Txt("No upcoming events", 13.sp, FontWeight.Medium, alpha = 0.6f, shadow = false)
            upcoming.forEach { EventRow(it, now, compact) }
        }
    }

/** The alternate calendar's card: shown only while its schedule and location allow. It opens the calendar, which shows these too. */
@Composable
fun AltCard(name: String, events: List<CalEvent>, onClick: () -> Unit, modifier: Modifier, compact: Boolean = false) =
    ButtonCard(onClick, modifier) {
        Txt(name.uppercase(), 12.sp, FontWeight.SemiBold, alpha = 0.6f, maxLines = 1, shadow = false)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val now = ZonedDateTime.now()
            val upcoming = events.filter { it.end.isAfter(now) }.take(3)
            if (upcoming.isEmpty()) Txt("Nothing coming up", 13.sp, FontWeight.Medium, alpha = 0.6f, shadow = false)
            upcoming.forEach { EventRow(it, now, compact) }
        }
    }

@Composable
fun EventRow(e: CalEvent, now: ZonedDateTime, compact: Boolean = false) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Color(e.color)))
        Spacer(Modifier.width(8.dp))
        Column {
            Txt(e.title, 13.sp, FontWeight.SemiBold, maxLines = 1, shadow = false)
            Txt(eventTime(e, now).let { if (compact) it.substringBefore('–') else it }, 12.sp, FontWeight.Medium, alpha = 0.6f, maxLines = 1, shadow = false)
        }
    }
}

internal fun eventTime(e: CalEvent, now: ZonedDateTime): String {
    val today = now.toLocalDate()
    val d = e.start.toLocalDate()
    val day = when {
        !d.isAfter(today) -> ""
        d == today.plusDays(1) -> "Tomorrow"
        else -> d.format(ShortDayFmt)
    }
    val time = when {
        e.allDay -> "All day"
        !e.start.isAfter(now) -> "Now"
        else -> e.start.format(HHmm) + "–" + e.end.format(HHmm)
    }
    return listOf(day, time).filter { it.isNotEmpty() }.joinToString(", ")
}
