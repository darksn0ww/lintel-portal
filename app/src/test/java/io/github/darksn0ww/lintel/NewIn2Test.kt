package io.github.darksn0ww.lintel

import org.json.JSONObject
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewIn2Test {
    @Test fun layoutDefaultsAndChoices() {
        assertEquals(Layout(), Layout.from(null))
        val l = Layout.from(JSONObject("""{"widgets":["weather","clock","nope","clock"],"rows":["cameras","favourites"]}"""))
        assertEquals(listOf("weather", "clock", "alternate"), l.widgets) // the second calendar has its own switch
        assertEquals(listOf("cameras", "favourites"), l.rows)
        // Something must always be able to open apps.
        assertEquals(listOf("cameras", "apps"), Layout.from(JSONObject("""{"rows":["cameras"]}""")).rows)
    }

    private fun e(id: String, state: String) = HaEntity(id, state, JSONObject(), 0)

    @Test fun alertsFireOnChangesOnly() {
        val s = "binary_sensor.door"
        assertTrue(alertFired(e(s, "off"), e(s, "on")))
        assertFalse(alertFired(e(s, "on"), e(s, "on")))
        assertFalse(alertFired(e(s, "on"), e(s, "off")))
        assertFalse("first look", alertFired(null, e(s, "on")))
        assertFalse("back online", alertFired(e(s, "unavailable"), e(s, "on")))
        assertTrue(alertFired(e("event.bell", "2026-01-01T10:00:00"), e("event.bell", "2026-01-01T10:05:00")))
        assertTrue("the first ring ever", alertFired(e("event.bell", "unknown"), e("event.bell", "2026-01-01T10:05:00")))
        assertFalse("restored after a restart", alertFired(e("event.bell", "unavailable"), e("event.bell", "2026-01-01T10:05:00")))
    }

    @Test fun roomsOfTheLoadedFloor() {
        val r = JSONObject(
            """{"vacuum.v":{"maps":[{"flag":0,"name":"Downstairs","rooms":{"17":"Hall","16":"Kitchen"}},
                {"flag":1,"name":"Upstairs","rooms":{"16":"Bedroom"}}]}}""",
        )
        assertEquals(listOf(VacuumRoom(16, "Kitchen"), VacuumRoom(17, "Hall")), roomsFrom(r, "vacuum.v", "downstairs"))
        assertEquals(listOf(VacuumRoom(16, "Bedroom")), roomsFrom(r, "vacuum.v", "Upstairs"))
        // Never guess between floors: the same number is a different room on each.
        assertEquals(emptyList<VacuumRoom>(), roomsFrom(r, "vacuum.v", null))
        assertEquals(emptyList<VacuumRoom>(), roomsFrom(r, "vacuum.other", "Upstairs"))
    }

    @Test fun noRoomsWhenTheLoadedMapIsAnotherFloor() {
        assertEquals(null, roomsBlocked("Downstairs", "Downstairs"))
        assertEquals(null, roomsBlocked(null, null)) // one map, nothing to confuse
        assertTrue(roomsBlocked("Downstairs", "Upstairs")!!.startsWith("Upstairs is selected, but the vacuum is docked Downstairs."))
        assertTrue(roomsBlocked(null, "Upstairs") != null)
    }

    @get:Rule val folder = TemporaryFolder()

    @Test fun settingsPin() {
        val file = folder.root.resolve("pin")
        val store = PinStore(file)
        assertTrue(store.undecided)
        assertFalse(store.matches(""))
        store.set("4821")
        assertTrue(store.isSet && !store.undecided)
        assertTrue(store.matches("4821"))
        assertFalse(store.matches("4822"))
        assertFalse("not stored as typed", file.readText().contains("4821"))
        store.neverAsk()
        assertFalse(store.isSet || store.undecided)
        store.forget()
        assertTrue(store.undecided)
    }

    @Test fun deviceSettingsAreToldApart() {
        val registry = JSONObject(
            """{"entity_categories":{"0":"config","1":"diagnostic"},"entities":[{"ei":"switch.lamp"},
                {"ei":"switch.camera_privacy","ec":0},{"ei":"switch.signal","ec":1},{"ei":"switch.tucked_away","hb":true}]}""",
        )
        assertEquals(setOf("switch.camera_privacy", "switch.signal", "switch.tucked_away"), settingsIn(registry))
    }

    @Test fun clockStyle() {
        val afternoon = java.time.LocalDateTime.of(2026, 1, 1, 15, 5)
        assertEquals("15:05", afternoon.format(HHmm))
        assertEquals("", amPm(afternoon))
        twelveHour = true
        try {
            assertEquals("3:05 PM", afternoon.format(HHmm))
            assertEquals("3:05", afternoon.format(ClockDigits))
            assertEquals("PM", amPm(afternoon))
        } finally {
            twelveHour = false
        }
    }

    @Test fun popUpTakesTheCamerasShape() {
        assertEquals(340 to 191, popupPictureSize(16f / 9f))
        assertEquals(340 to 255, popupPictureSize(4f / 3f))
        assertEquals(191 to 255, popupPictureSize(0.5625f * 4 / 3)) // upright doorbell
        assertEquals(340 to 142, popupPictureSize(5f))
    }

    @Test fun photoBatches() {
        val words = listOf("a", "b", "c", "d", "e", "f", "g")
        val one = photoRequests(words, mix = false)
        assertEquals(1, one.size)
        assertEquals(30, one.single().second)
        val mixed = photoRequests(words, mix = true)
        assertEquals("never more than five requests", 5, mixed.size)
        assertEquals(30, mixed.sumOf { it.second })
        assertEquals(5, mixed.map { it.first }.toSet().size)
        assertEquals(listOf(15, 15), photoRequests(listOf("a", "b"), mix = true).map { it.second })
        assertEquals(listOf("landscape" to 30), photoRequests(emptyList(), mix = true))
    }

    @Test fun wrongPinsAddUpAcrossVisits() {
        var time = 0L
        val attempts = PinAttempts { time }
        repeat(4) { assertFalse(attempts.failed()) }
        assertFalse(attempts.locked)
        assertTrue("the fifth, whenever it comes", attempts.failed())
        assertTrue(attempts.locked)
        time += 60_001
        assertFalse(attempts.locked)
    }

    @Test fun onlyEntityIdsReachHomeAssistant() {
        val ha = HomeAssistant("http://127.0.0.1:1", "t")
        for (bad in listOf("a/../b", "sensor.x?y=1", "../config", "Sensor.X", "")) {
            val e = runCatching { ha.state(bad) }.exceptionOrNull()
            assertEquals(bad, "entity not found", e?.message)
        }
        // A good ID gets as far as the (absent) server.
        assertEquals("offline", runCatching { ha.state("sensor.x") }.exceptionOrNull()?.message)
    }

    @Test fun halfDegreeSteps() {
        assertEquals(19.5, nextTarget(19.0, up = true, 5.0, 25.0), 0.0)
        assertEquals(18.5, nextTarget(19.0, up = false, 5.0, 25.0), 0.0)
        assertEquals(19.5, nextTarget(19.3, up = true, 5.0, 25.0), 0.0)
        assertEquals(19.0, nextTarget(19.3, up = false, 5.0, 25.0), 0.0)
        assertEquals(25.0, nextTarget(25.0, up = true, 5.0, 25.0), 0.0)
        assertEquals(5.0, nextTarget(5.0, up = false, 5.0, 25.0), 0.0)
    }
}
