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
}
