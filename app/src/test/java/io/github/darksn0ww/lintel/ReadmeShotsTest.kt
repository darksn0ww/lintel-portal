package io.github.darksn0ww.lintel

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import org.robolectric.annotation.Config as RoboConfig

/**
 * The README's pictures: the real screens and widgets, drawn on the JVM at the Portal's 1280x800,
 * with invented people, places, apps and pictures. Run with
 * `./gradlew testDebugUnitTest --tests '*ReadmeShotsTest*'`; they land in app/build/readme-shots.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w960dp-h600dp-land-tvdpi")
class ReadmeShotsTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val dir = File("build/readme-shots").apply { mkdirs() }
    private val art = File("build/readme-art").apply { mkdirs() }

    // ---------- Pictures, all drawn here ----------

    private fun bitmap(w: Int, h: Int, draw: Canvas.() -> Unit) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw() }

    private fun File.save(b: Bitmap) = also { outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }

    private fun grad(x0: Float, y0: Float, x1: Float, y1: Float, vararg c: Long) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(x0, y0, x1, y1, c.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP) }

    private fun fill(c: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c.toInt() }

    private fun ridge(c: Canvas, w: Int, base: Float, amp: Float, wave: Float, phase: Float, paint: Paint) {
        val p = Path().apply { moveTo(0f, 10_000f); lineTo(0f, base) }
        var x = 0f
        while (x <= w) {
            p.lineTo(x, base - amp * (Math.sin((x / w * wave + phase).toDouble()) * 0.6 + Math.sin((x / w * wave * 2.3 + phase * 1.7).toDouble()) * 0.4).toFloat())
            x += 8f
        }
        p.lineTo(w.toFloat(), 10_000f); p.close()
        c.drawPath(p, paint)
    }

    /** A dusk landscape for the wallpaper. */
    private val wallpaper: String by lazy {
        File(art, "wallpaper.png").save(bitmap(1280, 720) {
            drawRect(0f, 0f, 1280f, 720f, grad(0f, 0f, 0f, 720f, 0xFF1D2B53, 0xFF7E4A7D, 0xFFE9906B, 0xFFF6C177))
            drawCircle(900f, 470f, 90f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(900f, 470f, 90f, 0xFFFFF1C9.toInt(), 0x00FFF1C9, Shader.TileMode.CLAMP) })
            ridge(this, 1280, 520f, 70f, 9f, 0.4f, grad(0f, 400f, 0f, 720f, 0xFF4A3563, 0xFF2B2145))
            ridge(this, 1280, 590f, 60f, 7f, 2.1f, grad(0f, 500f, 0f, 720f, 0xFF2D2347, 0xFF181330))
            ridge(this, 1280, 660f, 40f, 11f, 4.0f, grad(0f, 600f, 0f, 720f, 0xFF171229, 0xFF0C0A18))
        }).absolutePath
    }

    private fun albumArt(name: String, top: Long, bottom: Long, sun: Long) =
        bitmap(600, 600) {
            drawRect(0f, 0f, 600f, 600f, grad(0f, 0f, 0f, 600f, top, bottom))
            drawCircle(300f, 260f, 150f, fill(sun))
            for (i in 0 until 5) drawRect(0f, 250f + i * 34f, 600f, 250f + i * 34f + 6f + i * 3f, fill(bottom))
            drawRect(0f, 440f, 600f, 600f, grad(0f, 440f, 0f, 600f, bottom, 0xFF05060A))
        }.also { File(art, "$name.png").save(it) }

    private fun poster(name: String, a: Long, b: Long, shape: Int) = File(art, "$name.png").save(
        bitmap(640, 360) {
            drawRect(0f, 0f, 640f, 360f, grad(0f, 0f, 640f, 360f, a, b))
            val p = fill(0x33FFFFFF)
            when (shape) {
                0 -> for (i in 0 until 7) drawCircle(120f + i * 70f, 200f + (i % 3) * 30f, 60f + i * 8f, p)
                1 -> for (i in 0 until 9) drawRect(i * 80f, 360f - 60f - (i * 37 % 150), i * 80f + 60f, 360f, p)
                else -> for (i in 0 until 6) drawCircle(320f, 400f, 80f + i * 60f, Paint(p).apply { style = Paint.Style.STROKE; strokeWidth = 14f })
            }
        },
    ).absolutePath

    /** A camera still: a flat-lit scene, so the tiles look like live pictures at a glance. */
    private fun cameraStill(name: String, sky: Long, ground: Long, night: Boolean): androidx.compose.ui.graphics.ImageBitmap {
        val b = bitmap(640, 360) {
            drawRect(0f, 0f, 640f, 360f, grad(0f, 0f, 0f, 200f, sky, if (night) 0xFF1C2A3A else 0xFFDCE8F2))
            drawRect(0f, 200f, 640f, 360f, grad(0f, 200f, 0f, 360f, ground, if (night) 0xFF0C1218 else 0xFF59635A))
            // a house, a fence and a car
            drawRect(380f, 90f, 640f, 215f, fill(if (night) 0xFF2B3440 else 0xFFB9A58F))
            val roof = Path().apply { moveTo(360f, 95f); lineTo(510f, 30f); lineTo(640f, 95f); close() }
            drawPath(roof, fill(if (night) 0xFF1B222B else 0xFF6B4F43))
            drawRect(430f, 140f, 480f, 215f, fill(if (night) 0xFFFFD27A else 0xFF7A8CA0))
            drawRect(520f, 130f, 590f, 180f, fill(if (night) 0xFFFFD27A else 0xFF9DB3C9))
            for (i in 0 until 14) drawRect(i * 48f, 205f, i * 48f + 8f, 250f, fill(if (night) 0xFF1A2128 else 0xFF8F8A80))
            drawRoundRect(90f, 250f, 330f, 320f, 22f, 22f, fill(if (night) 0xFF3A4654 else 0xFF9A2B2B))
            drawRoundRect(140f, 228f, 290f, 268f, 18f, 18f, fill(if (night) 0xFF2A3440 else 0xFF7C2222))
            drawCircle(140f, 322f, 22f, fill(0xFF11151A)); drawCircle(280f, 322f, 22f, fill(0xFF11151A))
        }
        return b.asImageBitmap()
    }

    private fun banner(label: String, a: Long, b: Long) = bitmap(320, 180) {
        drawRect(0f, 0f, 320f, 180f, grad(0f, 0f, 320f, 180f, a, b))
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; textSize = 46f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
        }
        drawText(label, 160f, 106f, t)
    }.asImageBitmap()

    private fun icon(label: String, a: Long, b: Long) = bitmap(128, 128) {
        drawRect(0f, 0f, 128f, 128f, grad(0f, 0f, 128f, 128f, a, b))
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE; textSize = 64f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER
        }
        drawText(label.take(1), 64f, 90f, t)
    }.asImageBitmap()

    private data class Fake(val pkg: String, val label: String, val a: Long, val b: Long)

    private val fakes = listOf(
        Fake("fake.reel", "Reel", 0xFFB3261E, 0xFF5B1A4D),
        Fake("fake.tunebox", "Tunebox", 0xFF0F9D58, 0xFF0B3D2E),
        Fake("fake.gallery", "Gallery", 0xFF2D6CDF, 0xFF16337A),
        Fake("fake.podcasts", "Podcasts", 0xFF8E44AD, 0xFF3A1F5C),
        Fake("fake.cookbook", "Cookbook", 0xFFE67E22, 0xFF8A3B12),
        Fake("fake.radio", "Radio", 0xFF00838F, 0xFF063F46),
        Fake("fake.news", "Daily News", 0xFF455A64, 0xFF1B2830),
        Fake("fake.games", "Arcade", 0xFFD81B60, 0xFF560F2E),
        Fake("fake.fitness", "Move", 0xFF43A047, 0xFF1B4B21),
        Fake("fake.maps", "Journeys", 0xFF1E88E5, 0xFF0D3A66),
    )

    private fun entry(f: Fake) = AppEntry(f.pkg, f.label, banner(f.label, f.a, f.b), icon(f.label, f.a, f.b), Intent())

    private val allApps = AppEntry(ALL_APPS_TILE, "All apps", null, null, Intent())
    private val favourites by lazy { fakes.take(4).map(::entry) + allApps }
    private val others by lazy { fakes.drop(4).map(::entry) }

    private val recent by lazy {
        listOf(
            Recent("fake.reel", "Harbour Lights", "Series 2, Episode 5", poster("harbour", 0xFF0B3C5D, 0xFFD9B310, 0), 1_900_000, 3_000_000),
            Recent("fake.reel", "The Long Way Home", "Film", poster("longway", 0xFF4A1942, 0xFFF08A4B, 1), 4_300_000, 6_300_000),
            Recent("fake.podcasts", "Kitchen Table Science", "Episode 48", poster("science", 0xFF1D3557, 0xFF2A9D8F, 2), 600_000, 2_400_000),
            Recent("fake.reel", "Nightshift", "Series 1, Episode 9", poster("night", 0xFF14213D, 0xFF8338EC, 0), 1_100_000, 2_700_000),
        )
    }

    // ---------- Invented data ----------

    private val now = ZonedDateTime.now()
    private fun at(days: Long, hour: Int, minute: Int): ZonedDateTime =
        now.plusDays(days).withHour(hour).withMinute(minute).withSecond(0).withNano(0)

    private fun event(title: String, days: Long, hour: Int, minute: Int, lengthMinutes: Long, colour: Long, calendar: String, where: String = "") =
        at(days, hour, minute).let { s -> CalEvent(title, s, s.plusMinutes(lengthMinutes), false, colour.toInt(), calendar, where) }

    // Later today whatever the time of day the pictures are drawn, then the days after.
    private val events = listOf(
        event("Piano lesson", 0, maxOf(now.hour + 1, 17), 30, 60, 0xFF0A84FF, "Family"),
        event("Supper with the Hartleys", 0, maxOf(now.hour + 3, 19), 0, 120, 0xFFFF9F0A, "Family", "12 Mill Lane"),
        event("Bins out", 1, 7, 30, 15, 0xFF30D158, "Home"),
        event("Parents' evening", 1, 18, 15, 45, 0xFFBF5AF2, "School"),
        event("Dentist", 2, 9, 0, 45, 0xFFFF375F, "Family"),
        event("Book club", 3, 20, 0, 90, 0xFF0A84FF, "Friends"),
        event("Dad's birthday", 4, 0, 0, 60, 0xFFFF9F0A, "Family"),
    ).sortedBy { it.start }.filter { it.start.isAfter(now.minusHours(1)) }

    private fun weather(): Weather {
        val codes = listOf(3, 2, 1, 3, 61, 2, 0, 1, 3, 2)
        val today = LocalDate.now()
        return Weather(
            temp = 11, feels = 9, code = 3, isDay = true, hi = 13, lo = 7,
            humidity = 72, wind = 9, windDirection = 230,
            days = codes.mapIndexed { i, c ->
                Day(
                    today.plusDays(i.toLong()), c, 13 - i % 4, 7 - i % 3, rain = if (c == 61) 70 else 10, rainMm = if (c == 61) 4.2 else 0.0, uv = 1,
                    sunrise = today.plusDays(i.toLong()).atTime(7, 52), sunset = today.plusDays(i.toLong()).atTime(15, 53),
                    feelsHi = 11, feelsLo = 5, humidity = 70, wind = 9, windDirection = 230,
                )
            },
            hours = (0 until 24).map { h -> Hour(LocalDateTime.now().withMinute(0).plusHours(h.toLong()), 11 - h / 6, 3, h in 0..2, 10) },
        )
    }

    private fun heating() = HeatingState.Reading(
        Heating("Living room", 20.5, 21.0, false, System.currentTimeMillis(), humidity = 46.0, active = true),
    )

    private val status = listOf(
        "Living room" to "20.5° · Heating to 21°",
        "Vacuum" to "Docked · 94%",
        "Front door" to "Locked",
        "Kitchen lights" to "On",
    )

    private val controller: android.media.session.MediaController by lazy {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        android.media.session.MediaController(ctx, android.media.session.MediaSession(ctx, "shots").sessionToken)
    }

    private fun track(playing: Boolean = true) = NowPlaying(
        "fake.tunebox", "Slow Tide", "Harbour Lights · Salt & Ember", albumArt("slow-tide", 0xFF1F4068, 0xFF162447, 0xFFFF9E6D), playing, controller,
        duration = 214_000, position = 96_000, updated = android.os.SystemClock.elapsedRealtime(), seekable = true,
    )

    // ---------- Drawing ----------

    private fun shot(name: String, google: Boolean = false, content: @Composable () -> Unit) {
        // The clocks tick for ever, so the test's clock is moved by hand.
        ui.mainClock.autoAdvance = false
        ui.setContent {
            twelveHour = false
            CompositionLocalProvider(LocalGoogle provides google) { Box(Modifier.fillMaxSize()) { content() } }
        }
        ui.mainClock.advanceTimeBy(1_000)
        Thread.sleep(800) // pictures load off the main thread
        ui.mainClock.advanceTimeBy(1_000)
        Thread.sleep(300)
        ui.mainClock.advanceTimeBy(1_000)
        val view = ui.activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { view.draw(Canvas(picture)) }
        File(dir, "$name.png").save(picture)
    }

    @Composable
    private fun Backdrop() = WallpaperLayer(Photo(wallpaper, "", ""))

    @Composable
    private fun Cameras() = TileRow("Cameras") {
        val cams = listOf(
            Triple("Driveway", 0xFF8FB4D8, 0xFF7C8A7A), Triple("Back garden", 0xFFA8C8E0, 0xFF6F8A5E), Triple("Front door", 0xFF22344A, 0xFF1A222B),
        )
        items(cams.size) { i ->
            val (n, sky, ground) = cams[i]
            // CameraTile itself needs a video surface, which the JVM can't draw: same tile, a still picture.
            Tile(n, {}) {
                androidx.compose.foundation.Image(
                    cameraStill(n, sky, ground, night = i == 2), null, Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
                androidx.compose.foundation.layout.Row(
                    Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(8.dp)
                        .clip(if (LocalGoogle.current) androidx.compose.foundation.shape.CircleShape else androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f)).padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color(0xFFFF3B30)))
                    androidx.compose.foundation.layout.Spacer(Modifier.width(5.dp))
                    Txt(n, 12.sp, androidx.compose.ui.text.font.FontWeight.SemiBold, shadow = false)
                }
            }
        }
    }

    @Composable
    private fun AppleHome(scrolled: Boolean) {
        val list = rememberLazyListState()
        LaunchedEffect(scrolled) { if (scrolled) list.scrollToItem(1) }
        Box(Modifier.fillMaxSize()) {
            Backdrop()
            LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 64.dp)) {
                item {
                    Header(
                        weather(), events, "Millbrook", heating(), onLink = {}, onPanel = null, hasCalendars = true,
                        onWeather = {}, onCalendar = {}, weatherModifier = Modifier, calendarModifier = Modifier, widgets = WIDGETS,
                    )
                }
                item { TileRow("Favourites") { items(favourites.size) { AppTile(favourites[it]) {} } } }
                item { TileRow("Continue watching") { items(recent.size) { RecentTile(recent[it]) {} } } }
                item { Cameras() }
                item { TileRow("Apps") { items(others.size) { AppTile(others[it]) {} } } }
            }
        }
    }

    @Composable
    private fun GoogleHome() {
        Box(Modifier.fillMaxSize()) {
            Backdrop()
            HeroBackdrop { null }
            Column(Modifier.fillMaxSize()) {
                GoogleHeader(
                    "home", listOf("home" to "Home", "apps" to "Apps", "smart" to "Smart home"), onPage = {}, tabFocus = { FocusRequester() },
                    onSetup = {}, onShuffle = {}, onAmbient = {},
                )
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 64.dp)) {
                    item {
                        GlanceRow(
                            WIDGETS, weather(), "Millbrook", heating(), events, true, null, onLink = {}, onPanel = {},
                            onWeather = {}, onCalendar = {}, onPlayer = {},
                        )
                    }
                    item {
                        TileRow("Your favourites", edge = 41.dp, round = true) {
                            items(favourites.size) { AppTile(favourites[it]) {} }
                        }
                    }
                    item { TileRow("Continue watching") { items(recent.size) { RecentTile(recent[it]) {} } } }
                    item { Cameras() }
                }
            }
        }
    }

    @Test fun homeApple() = shot("home-apple") { AppleHome(false) }
    @Test fun homeAppleScrolled() = shot("home-apple-more") { AppleHome(true) }
    @Test fun homeGoogle() = shot("home-google", google = true) { GoogleHome() }

    @Test fun screensaverApple() = shot("screensaver-apple") {
        Box(Modifier.fillMaxSize()) {
            Backdrop()
            AmbientScreen(weather(), "Millbrook", events, status, null, "", null, {}, {}, {}, {})
        }
    }

    @Test fun screensaverGoogle() = shot("screensaver-google", google = true) {
        Box(Modifier.fillMaxSize()) {
            Backdrop()
            AmbientScreen(weather(), "Millbrook", events, status, null, "", null, {}, {}, {}, {})
        }
    }

    @Test fun musicApple() = shot("music-apple") { MusicScreen(track(), weather(), "Millbrook", status, {}) }
    @Test fun musicGoogle() = shot("music-google", google = true) { MusicScreen(track(), weather(), "Millbrook", status, {}) }
}
