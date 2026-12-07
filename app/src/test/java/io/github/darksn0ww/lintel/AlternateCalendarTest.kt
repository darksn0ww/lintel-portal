package io.github.darksn0ww.lintel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test
import java.time.LocalDateTime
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

    private fun schedule(json: String) = Schedule.from(JSONObject(json))!!
    // 2026-03-02 is a Monday.
    private fun at(day: Int, time: String) = LocalDateTime.parse("2026-03-0${day}T$time")

    @Test fun aScheduleIsDaysAndHours() {
        val s = schedule("""{"days":["mon","wed"],"from":"09:00","to":"17:30"}""")
        assertTrue(s.active(at(2, "09:00")))
        assertTrue(s.active(at(2, "17:29")))
        assertFalse("until, not including", s.active(at(2, "17:30")))
        assertFalse("before", s.active(at(2, "08:59")))
        assertFalse("another day", s.active(at(3, "12:00")))
        assertTrue(s.active(at(4, "12:00")))
    }

    @Test fun hoursPastMidnightBelongToTheDayTheyStarted() {
        val s = schedule("""{"days":["fri"],"from":"22:00","to":"02:00"}""")
        assertTrue(s.active(at(6, "23:00"))) // Friday
        assertTrue("Saturday small hours", s.active(at(7, "01:59")))
        assertFalse(s.active(at(7, "02:00")))
        assertFalse("Friday small hours are Thursday's", s.active(at(6, "01:00")))
    }

    @Test fun aScheduleNeedsDaysAndDifferentTimes() {
        assertEquals(null, Schedule.from(JSONObject("""{"days":[],"from":"09:00","to":"17:00"}""")))
        assertEquals(null, Schedule.from(JSONObject("""{"days":["mon"],"from":"09:00","to":"09:00"}""")))
        assertEquals(null, Schedule.from(JSONObject("""{"days":["mon"],"from":"9am","to":"17:00"}""")))
        assertEquals(null, Schedule.from(null))
    }

    @Test fun theTileIsOffAlwaysOnOrOnASchedule() {
        val sched = """"schedule":{"days":["mon"],"from":"09:00","to":"17:00"}"""
        fun alt(body: String) = alternateFrom(JSONObject("""{"calendars":["a"],$body}"""))
        assertEquals(null, alt(""""mode":"off","entity":"person.me""""))
        assertEquals(AlternateCalendar("Other", listOf("a")), alt(""""mode":"always""""))
        assertEquals("person.me", alt(""""mode":"always","entity":"person.me"""")?.entity)
        assertEquals(null, alt(""""mode":"schedule""""))
        assertEquals(null, alt(""""mode":"schedule","schedule":{"days":[],"from":"09:00","to":"17:00"}"""))
        val both = alt(""""mode":"schedule","entity":"person.me",$sched""")
        assertEquals("person.me", both?.entity)
        assertEquals(setOf(java.time.DayOfWeek.MONDAY), both?.schedule?.days)
        assertEquals("schedule alone", "", alt(""""mode":"schedule",$sched""")?.entity)
        assertEquals("a schedule alone implies the mode", true, alt(sched) != null)
        assertEquals("before modes, a location was needed", null, alt(""""name":"x""""))
    }

    @Test fun thePhoneSavesTheSecondTileAndMovesCalendars() {
        val current = JSONObject("""{"calendars":["https://a.example/1","https://a.example/2"],"workCalendar":{"name":"Work","calendars":["webcal://w.example/x"],"entity":"person.me"}}""")
        val edit = JSONObject("""{
          "calendars":[{"from":0,"source":"main","tile":"main"},{"from":1,"source":"main","tile":"second"},{"from":0,"source":"second","tile":"second"},{"url":"https://new.example/n","tile":"second"}],
          "secondCalendar":{"name":"Rota","mode":"schedule","days":["tue","thu"],"from":"08:00","to":"16:00","entity":"person.me"}}""")
        val out = applyEdit(current, edit)
        assertFalse(out.has("workCalendar"))
        assertEquals(listOf("https://a.example/1"), List(out.getJSONArray("calendars").length()) { out.getJSONArray("calendars").getString(it) })
        val alt = Config.parse(out).alternate!!
        assertEquals(listOf("https://a.example/2", "webcal://w.example/x", "https://new.example/n"), alt.calendars)
        assertEquals("Rota", alt.name)
        assertEquals("person.me", alt.entity)
        assertEquals(setOf(java.time.DayOfWeek.TUESDAY, java.time.DayOfWeek.THURSDAY), alt.schedule?.days)
        assertEquals("alt links are not sent to the page", "w.example", forPage(current).getJSONObject("secondCalendar").getJSONArray("calendars").getJSONObject(0).getString("host"))
    }

    @Test fun aScheduleIsRequiredWhenChosen() {
        val edit = JSONObject("""{"calendars":[{"url":"https://x.example/c","tile":"second"}],"secondCalendar":{"name":"x","mode":"schedule","days":[],"from":"09:00","to":"17:00"}}""")
        val e = runCatching { applyEdit(JSONObject(), edit) }.exceptionOrNull()
        assertTrue(e is Refused)
        // Always on and off need none.
        for (mode in listOf("always", "off")) {
            val ok = applyEdit(JSONObject(), JSONObject(edit.toString().replace("schedule", mode)))
            assertEquals(mode, ok.getJSONObject("alternateCalendar").getString("mode"))
            assertFalse(ok.getJSONObject("alternateCalendar").has("schedule"))
        }
    }

    @Test fun anUnknownModeIsNotAlwaysOn() {
        assertEquals(null, alternateFrom(JSONObject("""{"calendars":["a"],"mode":"bogus"}""")))
    }

    @Test fun anEmptySecondTileDoesNotBlockOtherSaves() {
        val edit = JSONObject("""{"calendars":[],"secondCalendar":{"mode":"schedule","days":[],"from":"","to":""}}""")
        assertFalse(applyEdit(JSONObject(), edit).has("alternateCalendar"))
    }

    @Test fun thePhoneCanSwitchTheDimmedScreenAndArrowOn() {
        val out = applyEdit(JSONObject(), JSONObject("""{"ambientScreen":true,"ambientMinutes":3,"allAppsButton":true}"""))
        assertTrue(out.getBoolean("ambientScreen")); assertEquals(3, out.getInt("ambientMinutes")); assertTrue(out.getBoolean("allAppsButton"))
    }

    @Test fun calendarsAreReadAgainOnWakeUnlessSwitchedOff() {
        assertEquals(true, Config.parse(JSONObject("{}")).calendarRefreshOnWake)
        assertEquals(false, Config.parse(JSONObject("""{"calendarRefreshOnWake":false}""")).calendarRefreshOnWake)
    }

    @Test fun theSecondTileIsInEveryLayoutWhateverWasSaved() {
        val old = JSONObject("""{"widgets":["clock","weather","calendar","heating"]}""")
        assertEquals(listOf("clock", "weather", "alternate", "calendar", "heating"), Layout.from(old).widgets)
        assertEquals(listOf("clock", "alternate"), Layout.from(JSONObject("""{"widgets":["clock"]}""")).widgets)
        assertEquals(listOf("alternate", "clock"), Layout.from(JSONObject("""{"widgets":["alternate","clock"]}""")).widgets)
        assertEquals(listOf("alternate", "calendar"),
            GoogleLayout.from(JSONObject("""{"widgets":["calendar"]}""")).widgets)
        assertEquals(WIDGETS, Layout.from(null).widgets)
    }

    @Test fun nowPlayingTakesTheChosenCardsPlaceOrIsOff() {
        val usual = Config.parse(JSONObject("{}"))
        assertEquals("alternate", usual.nowPlayingIn)
        assertTrue(usual.nowPlayingWidget && !usual.nowPlayingOff)
        assertEquals("calendar", Config.parse(JSONObject("""{"nowPlaying":"widget","nowPlayingIn":"calendar"}""")).nowPlayingIn)
        assertEquals("alternate", Config.parse(JSONObject("""{"nowPlayingIn":"nonsense"}""")).nowPlayingIn)
        val off = Config.parse(JSONObject("""{"nowPlaying":"off"}"""))
        assertTrue(off.nowPlayingOff && !off.nowPlayingWidget)
        val row = Config.parse(JSONObject("""{"nowPlaying":"row"}"""))
        assertTrue(!row.nowPlayingOff && !row.nowPlayingWidget)
    }
}
