package io.github.darksn0ww.lintel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IconPackTest {
    @Test fun packsHaveUniqueIds() {
        assertEquals(ICON_PACKS.size, ICON_PACKS.map { it.id }.toSet().size)
        assertEquals(8, ICON_PACKS.size)
        ICON_PACKS.forEach { assertNotNull(iconPackById(it.id)) }
    }

    @Test fun stockIsTheDefaultAndUnknownIdsFallBackToIt() {
        val none = Config.parse(JSONObject("{}"))
        assertEquals("", none.iconPack)
        assertTrue(none.themeWidgets)
        assertNull(PackStyle.of(none).pack)
        assertEquals("", Config.parse(JSONObject("""{"iconPack":"nonsense"}""")).iconPack)
        assertEquals("neon", Config.parse(JSONObject("""{"iconPack":"neon"}""")).iconPack)
    }

    @Test fun coloursMustBeHex() {
        val c = Config.parse(JSONObject("""{"neonAccent":"red","duotone":["#00D4AA","javascript:1"]}"""))
        assertEquals("", c.neonAccent)
        assertEquals(SUNSET, c.duotone)
        val ok = Config.parse(JSONObject("""{"neonAccent":"#FF8800","duotone":["#00D4AA","#0066FF"]}"""))
        assertEquals("#FF8800", ok.neonAccent)
        assertEquals(listOf("#00D4AA", "#0066FF"), ok.duotone)
    }

    @Test fun thePhonePageSavesPacksAndRefusesJunk() {
        val saved = JSONObject("""{"theme":"googletv"}""")
        val out = applyEdit(
            saved, JSONObject().put("iconPack", "duo").put("themeWidgets", false).put("neonAccent", "#4DD6FF")
                .put("duotone", JSONArray(listOf("#E9ECF2", "#4A5266"))),
        )
        assertEquals("duo", out.getString("iconPack"))
        assertEquals(false, out.getBoolean("themeWidgets"))
        assertEquals("#E9ECF2", out.getJSONArray("duotone").getString(0))
        val bad = applyEdit(out, JSONObject().put("iconPack", "<script>").put("neonAccent", "url(x)").put("duotone", JSONArray(listOf("x"))))
        assertEquals("", bad.getString("iconPack"))
        assertEquals("", bad.getString("neonAccent"))
        assertEquals("#E9ECF2", bad.getJSONArray("duotone").getString(0)) // the old pair is kept
        assertEquals("duo", forPage(out).getString("iconPack"))
    }

    @Test fun everyPresetIsValid() {
        DUOTONE_PRESETS.forEach { (_, pair) -> assertTrue(pair.size == 2 && pair.all { hexColour(it) != null }) }
    }
}
