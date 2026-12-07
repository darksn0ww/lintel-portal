package io.github.darksn0ww.lintel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeZoneTest {
    private fun zone(attributes: String) = HaEntity("zone.home", "0", JSONObject(attributes), 0)

    @Test fun readsTheZonesCoordinates() {
        val p = HomeZone.from(zone("""{"latitude":52.5,"longitude":-1.25,"radius":100}"""))!!
        assertEquals(52.5, p.latitude, 0.0001)
        assertEquals(-1.25, p.longitude, 0.0001)
    }

    // Each of these leaves the typed coordinates (or the automatic lookup) in charge.
    @Test fun nothingUsableMeansNoPlace() {
        assertNull("no such zone, or Home Assistant out of reach", HomeZone.from(null))
        assertNull(HomeZone.from(zone("""{"latitude":52.5}""")))
        assertNull(HomeZone.from(zone("""{"latitude":"x","longitude":1}""")))
        assertNull(HomeZone.from(zone("""{"latitude":95,"longitude":1}""")))
        assertNull(HomeZone.from(zone("""{"latitude":50,"longitude":181}""")))
    }

    @Test fun configChoosesTheLocationSource() {
        fun load(location: String) = Config.parse(JSONObject("""{"location":"$location"}"""))
        assertTrue(load("home").homeLocation)
        assertFalse(load("home").autoLocation)
        assertTrue(load("auto").autoLocation)
        assertFalse(load("auto").homeLocation)
        assertFalse(load("").homeLocation)
    }
}
