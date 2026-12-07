package io.github.darksn0ww.lintel

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every setting the config file accepts can be changed from the phone, and secrets stay off the page. */
class PhoneAuditTest {
    private val saved = JSONObject(
        """{"wallpaper":"https://pics.example/p.jpg?key=secret","hidden":["a.b"],"tado":false,
        "nest":{"projectId":"p","clientId":"c","clientSecret":"s","refreshToken":"r","room":"Hall"},
        "homeAssistant":{"url":"http://ha:8123","token":"t","schedule":"sensor.sched","care":[{"name":"Filter","entity":"sensor.f"}]}}""",
    )

    @Test fun theLinkAndSecretsAreNotSent() {
        val page = forPage(saved).toString()
        assertFalse(page.contains("key=secret")); assertFalse(page.contains("\"s\"")); assertFalse(page.contains("\"r\""))
        assertEquals("link", forPage(saved).getJSONObject("wallpaper").getString("kind"))
        assertTrue(forPage(saved).getJSONObject("nest").getBoolean("secretsSaved"))
        assertEquals("sensor.sched", forPage(saved).getJSONObject("homeAssistant").getString("schedule"))
    }

    @Test fun blankKeepsAndTypedReplaces() {
        val kept = applyEdit(saved, JSONObject("""{"wallpaper":"","nest":{"projectId":"p","clientSecret":"","refreshToken":"","room":"Den"}}"""))
        assertEquals("https://pics.example/p.jpg?key=secret", kept.getString("wallpaper"))
        assertEquals("s", kept.getJSONObject("nest").getString("clientSecret")); assertEquals("Den", kept.getJSONObject("nest").getString("room"))
        val replaced = applyEdit(saved, JSONObject("""{"wallpaper":"https://new.example/n.jpg","nest":{"projectId":"p","refreshToken":"new"}}"""))
        assertEquals("https://new.example/n.jpg", replaced.getString("wallpaper")); assertEquals("new", replaced.getJSONObject("nest").getString("refreshToken"))
        assertFalse(applyEdit(saved, JSONObject("""{"wallpaperRemove":true}""")).has("wallpaper"))
        assertFalse(applyEdit(saved, JSONObject("""{"nest":{"projectId":""}}""")).has("nest"))
    }

    @Test fun theRestCanBeSetFromThePhone() {
        val out = applyEdit(saved, JSONObject("""{"hidden":["x.y"," x.y ",""],"tado":true,"tadoZone":"Lounge","snapshotSeconds":30,
          "homeAssistant":{"url":"http://ha:8123","schedule":"sensor.s2","care":[{"name":"","entity":"sensor.brush"},{"name":"No sensor","entity":""}]}}"""))
        assertEquals(listOf("x.y"), List(out.getJSONArray("hidden").length()) { out.getJSONArray("hidden").getString(it) })
        assertTrue(out.getBoolean("tado")); assertEquals("Lounge", out.getString("tadoZone")); assertEquals(30, out.getInt("snapshotSeconds"))
        val ha = out.getJSONObject("homeAssistant")
        assertEquals("sensor.s2", ha.getString("schedule")); assertEquals(1, ha.getJSONArray("care").length())
        assertEquals("sensor.brush", ha.getJSONArray("care").getJSONObject(0).getString("name"))
    }

    @Test fun aBadWallpaperLinkIsRefused() {
        assertTrue(runCatching { applyEdit(JSONObject(), JSONObject("""{"wallpaper":"javascript:alert(1)"}""")) }.exceptionOrNull() is Refused)
    }

    @Test fun favouritesAreChosenOnThePageAndBecomeTheDevices() {
        var stored = JSONObject("""{"favourites":["old.app"]}""")
        var kept: List<String>? = null
        val app = SetupApp(
            "tok", "tv:1", { ByteArray(0) }, { stored }, { stored = it }, { org.json.JSONArray() },
            apps = { org.json.JSONArray().put(JSONObject().put("pkg", "new.app").put("label", "New")) },
            favourites = { listOf("arranged.on.device") }, keepFavourites = { kept = it },
        )
        val headers = mapOf("host" to "tv:1", "x-token" to "tok", "content-type" to "application/json")
        // The page is shown the list as arranged on the device, not the older one in the file.
        val page = JSONObject(app.handle("GET", "/config", headers, ByteArray(0)).body.decodeToString())
        assertEquals("arranged.on.device", page.getJSONArray("favourites").getString(0))
        assertEquals("new.app", org.json.JSONArray(app.handle("GET", "/apps", headers, ByteArray(0)).body.decodeToString()).getJSONObject(0).getString("pkg"))
        app.handle("POST", "/config", headers, """{"favourites":["new.app"," new.app ","b.c"]}""".toByteArray())
        assertEquals(listOf("new.app", "b.c"), kept)
        assertEquals("b.c", stored.getJSONArray("favourites").getString(1))
    }

    @Test fun theDimmedScreenHasAMasterSwitchAndTwoTimers() {
        val on = Config.parse(JSONObject("""{"musicScreen":true,"ambientScreen":true,"musicMinutes":3}"""))
        assertTrue(on.musicScreen); assertTrue(on.ambientScreen); assertEquals(3, on.musicMinutes); assertEquals(5, on.ambientMinutes)
        val off = Config.parse(JSONObject("""{"dimmedScreen":false,"musicScreen":true,"ambientScreen":true}"""))
        assertFalse(off.musicScreen); assertFalse(off.ambientScreen); assertEquals(2, off.musicMinutes)
    }
}
