package io.github.darksn0ww.lintel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartHomeTest {
    private fun map(id: String, name: String, changed: String) =
        HaEntity(id, changed, JSONObject().put("friendly_name", name), 0)

    private val down = map("image.robot_downstairs", "Robot Downstairs", "2026-01-01T09:00:00")
    private val up = map("image.robot_upstairs", "Robot Upstairs", "2026-01-01T10:00:00")
    private val maps = listOf(down, up)
    private val floors = listOf("Downstairs", "Upstairs")

    private fun show(selected: String?, dock: String, docked: Boolean) = mapToShow(maps, selected, floors, dock, docked)

    @Test fun dockedShowsTheDocksFloor() {
        assertEquals(ShownMap(down, "Downstairs"), show("Upstairs", down.id, docked = true))
    }

    @Test fun awayFromTheDockShowsTheSelectedFloor() {
        assertEquals(ShownMap(up, "Upstairs"), show("Upstairs", down.id, docked = false))
    }

    @Test fun withoutADockMapNothingChanges() {
        assertEquals(ShownMap(up, "Upstairs"), show("Upstairs", "", docked = true))
        assertEquals(ShownMap(up, null), show(null, "", docked = true)) // the newest
    }

    @Test fun aMissingDockMapFallsBack() {
        assertEquals(ShownMap(up, "Upstairs"), show("Upstairs", "image.gone", docked = true))
    }

    private fun entity(id: String, state: String) =
        200 to """{"entity_id":"$id","state":"$state","attributes":{},"last_updated":"2026-01-01T10:00:00+00:00"}"""

    private fun home(url: String) = SmartHome(HaConfig(url, "good", "", "", "", "", "", "vacuum.robot", "", emptyList(), emptyList(), "", emptyList()))

    @Test fun aDockThatEmptiesOffersIt() {
        HeatingTest.FakeHa(
            mapOf(
                "vacuum.robot" to entity("vacuum.robot", "docked"),
                "switch.robot_dock_dust_emptying" to entity("switch.robot_dock_dust_emptying", "off"),
                "/api/services/switch/turn_on" to (200 to "[]"),
            ),
        ).use { ha ->
            val home = home(ha.url)
            assertEquals(false, home.read().emptying)
            assertNull(home.emptyBin(start = true))
            assertEquals(1, ha.posts.size)
            assertEquals("/api/services/switch/turn_on", ha.posts[0])
            assertEquals("switch.robot_dock_dust_emptying", emptySwitch("vacuum.robot"))
        }
    }

    @Test fun aDockThatCannotEmptyHasNoButtonAndNoComplaint() {
        HeatingTest.FakeHa(mapOf("vacuum.robot" to entity("vacuum.robot", "docked"))).use { ha ->
            val state = home(ha.url).read()
            assertNull(state.emptying)
            assertNull(state.problem)
        }
    }

    @Test fun floorIsUnknownWithoutTheFloorList() {
        assertNull(mapToShow(maps, "Upstairs", emptyList(), down.id, true).floor)
    }
}
