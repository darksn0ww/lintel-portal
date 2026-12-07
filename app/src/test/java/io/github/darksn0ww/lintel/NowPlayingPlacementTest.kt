package io.github.darksn0ww.lintel

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config as RoboConfig

/** Now playing takes the chosen card's place, the calendar's while that card is hidden, and appears once. */
@RunWith(RobolectricTestRunner::class)
@RoboConfig(qualifiers = "w960dp-h600dp-land-tvdpi")
class NowPlayingPlacementTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun header(playingIn: String, alt: List<CalEvent>?) {
        ui.mainClock.autoAdvance = false // the clock card ticks for ever
        ui.setContent {
            Header(
                null, emptyList(), "Town", null, {}, onPanel = {}, hasCalendars = false, onWeather = {}, onCalendar = {},
                weatherModifier = Modifier, calendarModifier = Modifier, widgets = WIDGETS,
                nowPlaying = { m -> BasicText("NOW", m) }, playingIn = playingIn, alt = alt, altName = "Work",
            )
        }
        ui.mainClock.advanceTimeBy(100)
    }

    private fun count(text: String, n: Int) = ui.onAllNodesWithText(text, useUnmergedTree = true).assertCountEquals(n)

    @Test fun inPlaceOfTheHeating() {
        header("heating", emptyList())
        count("NOW", 1); count("SMART HOME", 0); count("WORK", 1); count("DECEMBER", 1)
    }

    @Test fun inPlaceOfTheSecondCalendar() {
        header("alternate", emptyList())
        count("NOW", 1); count("SMART HOME", 1); count("WORK", 0); count("DECEMBER", 1)
    }

    @Test fun theCalendarsPlaceWhileTheChosenCardIsHidden() {
        header("alternate", null)
        count("NOW", 1); count("SMART HOME", 1); count("WORK", 0); count("DECEMBER", 0)
    }
}
