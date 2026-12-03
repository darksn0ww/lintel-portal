package io.github.darksn0ww.lintel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicStatusTest {
    private val lamp = HaDevice("Lamp", "light.lamp")
    private val desk = HaDevice("Desk", "switch.desk")

    private fun home(vararg on: Pair<HaDevice, Boolean?>) =
        PanelState(vacuum = VacuumState("returning_to_dock", 80), devices = on.map { DeviceState(it.first, it.second) })

    @Test fun spotifyCoversAreAskedForAtFullSize() {
        assertEquals(
            "https://image-cdn.spotifycdn.com/image/ab67616d0000b273abc",
            fullSizeArt("https://image-cdn.spotifycdn.com/image/ab67616d00001e02abc"),
        )
        val other = "https://example.com/image/ab67616d00001e02abc"
        assertEquals(other, fullSizeArt(other))
        assertEquals("content://app/art/1", fullSizeArt("content://app/art/1"))
        assertEquals("", fullSizeArt(""))
    }

    @Test fun onlyWhatIsTicked() {
        val state = home(lamp to true, desk to false)
        assertEquals(listOf("Vacuum" to "Returning to dock · 80%"), statusLines(listOf("vacuum"), null, state))
        assertEquals(listOf("Desk" to "Off"), statusLines(listOf("switch.desk", "heating"), null, state))
        assertEquals(
            listOf("Vacuum" to "Returning to dock · 80%", "Lamp" to "On", "Desk" to "Off"),
            statusLines(listOf(ALL_STATUS), null, state),
        )
        assertEquals(emptyList<Pair<String, String>>(), statusLines(emptyList(), null, state))
    }

    @Test fun choicesAreReadFromEitherForm() {
        assertEquals(listOf(ALL_STATUS), statusChoices(JSONObject("""{"musicScreenStatus":true}""")))
        assertEquals(emptyList<String>(), statusChoices(JSONObject("""{"musicScreenStatus":false}""")))
        assertEquals(listOf("vacuum"), statusChoices(JSONObject("""{"musicScreenStatus":["vacuum",""]}""")))
        assertEquals(emptyList<String>(), statusChoices(JSONObject("{}")))
    }

    @Test fun nothingSetUpMeansNothingShown() {
        assertEquals(emptyList<Pair<String, String>>(), statusLines(listOf(ALL_STATUS), null, null))
        val silent = PanelState(devices = listOf(DeviceState(lamp, null)))
        assertEquals(emptyList<Pair<String, String>>(), statusLines(listOf(ALL_STATUS), null, silent))
    }
}
