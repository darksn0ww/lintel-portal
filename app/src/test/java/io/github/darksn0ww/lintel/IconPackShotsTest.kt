package io.github.darksn0ww.lintel

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import org.robolectric.annotation.Config as RoboConfig

/**
 * Every icon pack in both looks, drawn on the JVM at TV size into app/build/screenshots/icon-packs.
 * The apps are made-up plain squares with a letter: a pack only restyles what an app gives it, and no
 * real app artwork is kept in the repository. Nothing is compared; the pictures are for looking at.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w960dp-h540dp-land-television-xhdpi")
class IconPackShotsTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun art(letter: String, colour: Int, wide: Boolean): androidx.compose.ui.graphics.ImageBitmap {
        val bmp = Bitmap.createBitmap(if (wide) 320 else 192, if (wide) 180 else 192, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bmp)
        canvas.drawColor(colour)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 90f; isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER }
        canvas.drawText(letter, bmp.width / 2f, bmp.height / 2f + 32f, paint)
        return bmp.asImageBitmap()
    }

    private val apps = listOf("N" to 0xFFB3141C, "Y" to 0xFFE02A2A, "P" to 0xFFE5A00D, "S" to 0xFF1DB954, "A" to 0xFF2B2B30).map { (l, c) ->
        AppEntry("com.example.$l", "App $l", art(l, c.toInt(), true), art(l, c.toInt(), false), Intent())
    }

    private fun shot(name: String, style: PackStyle, google: Boolean) {
        ui.mainClock.autoAdvance = false
        val weather = Weather(
            temp = 11, feels = 9, code = 3, isDay = true, hi = 13, lo = 6,
            days = (0..4).map { Day(LocalDate.now().plusDays(it.toLong()), 3, 12 + it, 6, rain = 10) },
            hours = (0..23).map { Hour(LocalDateTime.now().withMinute(0).plusHours(it.toLong()), 11, 3, true, 10) },
        )
        ui.setContent {
            CompositionLocalProvider(LocalGoogle provides google, LocalPack provides style) {
                Column(Modifier.background(Color(0xFF1B2230)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(if (google) 14.dp else 26.dp)) {
                        apps.forEach { a -> AppTile(a) {} }
                    }
                    if (google) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        PixelClock(Modifier.size(PixelH)) {}
                        PixelWeather(weather, "Home", {}, Modifier.width(262.dp).height(PixelH))
                        PixelCalendar(emptyList(), false, {}, Modifier.width(304.dp).height(PixelH))
                    } else Row(Modifier.height(CardH), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        ClockCard(LocalDateTime.now(), Modifier.width(160.dp).fillMaxHeight(), {})
                        WeatherCard(weather, "Home", {}, Modifier.width(420.dp).fillMaxHeight())
                    }
                }
            }
        }
        ui.mainClock.advanceTimeBy(1_000)
        Thread.sleep(200)
        ui.mainClock.advanceTimeBy(1_000)
        val dir = File("build/screenshots/icon-packs").apply { mkdirs() }
        val view = ui.activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { view.draw(android.graphics.Canvas(picture)) }
        File(dir, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // One test for each picture: a test can only set its content once.
    @Test fun stockAppleLook() = shot("stock-apple-look", PackStyle(), false)
    @Test fun googleAppleLook() = shot("google-apple-look", PackStyle(iconPackById("google")!!), false)
    @Test fun appleAppleLook() = shot("apple-apple-look", PackStyle(iconPackById("apple")!!), false)
    @Test fun glassAppleLook() = shot("glass-apple-look", PackStyle(iconPackById("glass")!!), false)
    @Test fun monoAppleLook() = shot("mono-apple-look", PackStyle(iconPackById("mono")!!), false)
    @Test fun neonAppleLook() = shot("neon-apple-look", PackStyle(iconPackById("neon")!!), false)
    @Test fun stickerAppleLook() = shot("sticker-apple-look", PackStyle(iconPackById("sticker")!!), false)
    @Test fun clayAppleLook() = shot("clay-apple-look", PackStyle(iconPackById("clay")!!), false)
    @Test fun duoAppleLook() = shot("duo-apple-look", PackStyle(iconPackById("duo")!!), false)
    @Test fun stockGoogleLook() = shot("stock-google-look", PackStyle(), true)
    @Test fun googleGoogleLook() = shot("google-google-look", PackStyle(iconPackById("google")!!), true)
    @Test fun appleGoogleLook() = shot("apple-google-look", PackStyle(iconPackById("apple")!!), true)
    @Test fun glassGoogleLook() = shot("glass-google-look", PackStyle(iconPackById("glass")!!), true)
    @Test fun monoGoogleLook() = shot("mono-google-look", PackStyle(iconPackById("mono")!!), true)
    @Test fun neonGoogleLook() = shot("neon-google-look", PackStyle(iconPackById("neon")!!), true)
    @Test fun stickerGoogleLook() = shot("sticker-google-look", PackStyle(iconPackById("sticker")!!), true)
    @Test fun clayGoogleLook() = shot("clay-google-look", PackStyle(iconPackById("clay")!!), true)
    @Test fun duoGoogleLook() = shot("duo-google-look", PackStyle(iconPackById("duo")!!), true)
}
