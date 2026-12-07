package io.github.darksn0ww.lintel

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import org.robolectric.annotation.Config as RoboConfig

/** The big temperature stays on one line, however narrow the card and long the forecast's words. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RoboConfig(qualifiers = "w960dp-h600dp-land-tvdpi")
class WeatherCardTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun weather(temp: Int, code: Int) = Weather(
        temp = temp, feels = temp, code = code, isDay = true, hi = temp + 10, lo = temp - 10,
        days = (0L..4L).map { Day(LocalDate.of(2026, 12, 7).plusDays(it), code, 1, 2) },
        hours = emptyList(),
    )

    @Test fun theTemperatureNeverWraps() {
        // 176dp is the narrowest the home row makes it: both calendars and the heating card showing.
        val cases = listOf(-12 to 96, 104 to 2, 23 to 82, -5 to 56)
        ui.mainClock.autoAdvance = false
        ui.setContent {
            Row(Modifier.background(androidx.compose.ui.graphics.Color(0xFF2B3A55))) {
                cases.forEach { (t, c) -> WeatherCard(weather(t, c), "Home", {}, Modifier.width(176.dp).height(CardH), days = 3) }
            }
        }
        ui.mainClock.advanceTimeBy(1_000)
        Thread.sleep(300)
        ui.mainClock.advanceTimeBy(1_000)
        val view = ui.activity.window.decorView
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { view.draw(Canvas(picture)) }
        File("build/weather-card.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cases.forEach { (t, _) ->
            val h = ui.onNodeWithText("$t°", useUnmergedTree = true).getUnclippedBoundsInRoot().let { it.bottom - it.top }
            assertTrue("$t° is ${h} tall, so it wrapped", h < 70.dp)
        }
    }
}
