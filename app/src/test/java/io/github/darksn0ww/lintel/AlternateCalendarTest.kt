package io.github.darksn0ww.lintel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test
import java.time.ZonedDateTime

class AlternateCalendarTest {
    private val min = 60_000L

    @Test fun onlyHomeOrOnCountsAsHome() {
        for (state in listOf("home", "on")) assertTrue(state, Presence().update(state, 0))
        for (state in listOf("not_home", "off", "Work", "unavailable", "unknown", "", null)) {
            assertFalse("$state", Presence().update(state, 0))
        }
    }

    @Test fun awayIsBelievedAfterTheGrace() {
        val p = Presence()
        assertTrue(p.update("home", 0))
        assertTrue("a stray reading", p.update("not_home", 1 * min))
        assertTrue(p.update("not_home", 2 * min))
        assertFalse(p.update("not_home", 3 * min))
        assertFalse("stays away", p.update("not_home", 10 * min))
        assertTrue("back home", p.update("home", 11 * min))
    }

    @Test fun noAnswerDoesNotKeepItUpForever() {
        val p = Presence()
        assertTrue(p.update("home", 0))
        assertTrue("Home Assistant hiccups", p.update(null, 1 * min))
        assertFalse("and is still down", p.update(null, 3 * min))
    }

    @Test fun anOldReadingIsStaleAfterSleep() {
        val p = Presence()
        assertTrue(p.update("home", 0))
        // The screen slept for hours: before anything is asked, the old "home" no longer counts.
        assertFalse(p.home(8 * 60 * min))
        assertFalse("and doesn't come back by itself", p.home(8 * 60 * min + 1))
    }

    private fun event(title: String, start: ZonedDateTime, hours: Long = 1, allDay: Boolean = false) =
        CalEvent(title, start, start.plusHours(hours), allDay, 0, "")

    @Test fun theAgendaIsTheNextThreeDaysOfBoth() {
        val now = ZonedDateTime.parse("2026-03-02T12:00:00Z")
        val mine = listOf(
            event("Over", now.minusHours(3)),
            event("Lunch", now.plusHours(1)),
            event("Day after tomorrow", now.plusDays(2)),
            event("Too far", now.plusDays(3)),
        )
        val other = listOf(event("Stand-up", now.plusMinutes(30)), event("Going on", now.minusMinutes(30)))
        val both = agenda(mine, other, now)
        assertEquals(listOf("Going on", "Stand-up", "Lunch", "Day after tomorrow"), both.map { it.first.title })
        assertEquals(listOf(true, true, false, false), both.map { it.second })
        // Away: none of other's.
        assertEquals(listOf("Lunch", "Day after tomorrow"), agenda(mine, null, now).map { it.first.title })
    }

    @Test fun anAllDayEventComesFirstOnItsDay() {
        val now = ZonedDateTime.parse("2026-03-02T08:00:00Z")
        val tomorrow = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        val list = agenda(listOf(event("Timed", tomorrow)), listOf(event("Holiday", tomorrow, 24, allDay = true)), now)
        assertEquals(listOf("Holiday", "Timed"), list.map { it.first.title })
    }

    @Test fun oldWorkCalendarSettingsStillWork() {
        val old = Config.parse(JSONObject("""{"workCalendar":{"name":"Work","calendars":["a"],"entity":"person.me"},"layout":{"widgets":["work","calendar"]},"googleLayout":{"widgets":["work"]}}"""))
        assertEquals(AlternateCalendar("Work", listOf("a"), "person.me"), old.alternate)
        assertEquals(listOf("alternate", "calendar"), old.layout.widgets)
        assertEquals(listOf("alternate"), GoogleLayout.from(JSONObject("""{"widgets":["work"]}""")).widgets)
    }

    @Test fun newKeyWinsOverTheOldOne() {
        val c = Config.parse(JSONObject("""{"alternateCalendar":{"calendars":["new"],"entity":"person.me"},"workCalendar":{"calendars":["old"],"entity":"person.me"}}"""))
        assertEquals(listOf("new"), c.alternate?.calendars)
    }
}
