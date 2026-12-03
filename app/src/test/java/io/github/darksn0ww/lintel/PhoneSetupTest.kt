package io.github.darksn0ww.lintel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

class PhoneSetupTest {
    private fun saved() = JSONObject(
        """{"unsplashKey":"SECRET-KEY","wallpaper":"https://example.com/SECRET-PIC","keepMe":1,
            "calendars":["webcal://cal.example/SECRET-A","https://other.example/SECRET-B"],
            "cameras":[{"name":"Front","url":"rtsp://u:SECRET-PW@10.0.0.9/s2","hd":"rtsp://u:SECRET-PW@10.0.0.9/s1"}],
            "nest":{"clientSecret":"SECRET-NEST"},
            "homeAssistant":{"url":"http://ha.local:8123","token":"SECRET-TOKEN","climate":"climate.a","care":[{"name":"x","entity":"sensor.x"}]}}""",
    )

    @Test fun thePageNeverReceivesSecrets() {
        val sent = forPage(saved()).toString()
        assertFalse(sent, sent.contains("SECRET"))
        assertTrue(sent.contains("cal.example") && sent.contains("10.0.0.9"))
    }

    @Test fun blanksKeepWhatIsSaved() {
        val page = forPage(saved())
        val edit = JSONObject()
            .put("unsplashKey", "")
            .put("calendars", page.getJSONArray("calendars"))
            .put("cameras", page.getJSONArray("cameras"))
            .put("homeAssistant", page.getJSONObject("homeAssistant"))
        val out = applyEdit(saved(), edit)
        assertEquals("SECRET-KEY", out.getString("unsplashKey"))
        assertEquals(saved().getJSONArray("calendars").toString(), out.getJSONArray("calendars").toString())
        assertEquals(saved().getJSONArray("cameras").toString(), out.getJSONArray("cameras").toString())
        assertEquals("SECRET-TOKEN", out.getJSONObject("homeAssistant").getString("token"))
        assertEquals(1, out.getJSONObject("homeAssistant").getJSONArray("care").length())
        assertEquals(1, out.getInt("keepMe"))
    }

    @Test fun listsCanBeRemovedFromAndAddedTo() {
        val edit = JSONObject()
            .put("calendars", JSONArray().put(JSONObject().put("from", 1)).put(JSONObject().put("url", "https://new.example/c.ics")))
            .put("cameras", JSONArray().put(JSONObject().put("name", "Tapo").put("url", "rtsp://a:b@10.0.0.5:554/stream2")))
        val out = applyEdit(saved(), edit)
        val calendars = out.getJSONArray("calendars").let { c -> (0 until c.length()).map { c.getString(it) } }
        assertEquals(listOf("https://other.example/SECRET-B", "https://new.example/c.ics"), calendars)
        assertEquals(1, out.getJSONArray("cameras").length())
        assertEquals("Tapo", out.getJSONArray("cameras").getJSONObject(0).getString("name"))
    }

    @Test fun aSavedTokenIsNotSentSomewhereNew() {
        val moved = JSONObject().put("homeAssistant", JSONObject().put("url", "http://elsewhere:8123").put("token", ""))
        assertThrows(Refused::class.java) { applyEdit(saved(), moved) }
        moved.getJSONObject("homeAssistant").put("token", "new")
        assertEquals("new", applyEdit(saved(), moved).getJSONObject("homeAssistant").getString("token"))
    }

    @Test fun photoCategories() {
        val edit = JSONObject().put("unsplashQueries", JSONArray().put("ocean").put(" ").put("old maps ").put("ocean"))
        val out = applyEdit(saved(), edit)
        assertEquals("""["ocean","old maps"]""", out.getJSONArray("unsplashQueries").toString())
        assertEquals(2, forPage(out).getJSONArray("unsplashQueries").length())
        assertEquals("SECRET-KEY", out.getString("unsplashKey"))
    }

    @Test fun badLinksAreRefused() {
        for (bad in listOf("file:///data/x", "javascript:alert(1)", "http://x/ y", "ftp://x")) {
            assertThrows(Refused::class.java) {
                applyEdit(saved(), JSONObject().put("calendars", JSONArray().put(JSONObject().put("url", bad))))
            }
            assertThrows(Refused::class.java) {
                applyEdit(saved(), JSONObject().put("cameras", JSONArray().put(JSONObject().put("name", "c").put("url", bad))))
            }
        }
    }

    private var stored = saved()
    private fun app(host: String) = SetupApp("tok", host, { "<page>".toByteArray() }, { stored }, { stored = it }, { JSONArray() })

    private fun get(app: SetupApp, path: String, token: String?, host: String = "tv:1") =
        app.handle("GET", path, listOfNotNull("host" to host, token?.let { "x-token" to it }).toMap(), ByteArray(0))

    @Test fun onlyTheCodeOnTheTvOpensTheSettings() {
        val app = app("tv:1")
        assertEquals(200, get(app, "/", null).status)
        assertEquals(403, get(app, "/config", null).status)
        assertEquals(403, get(app, "/config", "guess").status)
        assertEquals(403, get(app, "/config", "tok", host = "evil.example").status)
        assertEquals(200, get(app, "/config", "tok").status)
        repeat(25) { get(app, "/config", "guess") }
        assertEquals("guessing locks it", 403, get(app, "/config", "tok").status)
    }

    @Test fun worksOverARealConnection() {
        val server = SetupServer(InetAddress.getByName("127.0.0.1")) { app(it) }
        try {
            fun call(method: String, path: String, body: String? = null): Pair<Int, String> {
                val c = URL("http://${server.host}$path").openConnection() as HttpURLConnection
                c.requestMethod = method
                c.setRequestProperty("X-Token", "tok")
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                }
                return c.responseCode to (if (c.responseCode == 200) c.inputStream else c.errorStream).readBytes().decodeToString()
            }
            assertEquals(200 to "<page>", call("GET", "/"))
            assertFalse(call("GET", "/config").second.contains("SECRET"))
            assertEquals(200, call("POST", "/config", """{"place":"Home"}""").first)
            assertEquals("Home", stored.getString("place"))
            assertEquals(1, server.saves)
            assertEquals(413, call("POST", "/config", "x".repeat(70_000)).first)
        } finally {
            server.close()
        }
    }
}
