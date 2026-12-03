package io.github.darksn0ww.lintel

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class DiagTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun start() { Diag.clear(); Diag.folder = tmp.root }
    @After fun stop() { Diag.clear(); Diag.folder = null }

    private val config = JSONObject(
        """{"unsplashKey":"PRIVATE-KEY-abc123","place":"Privatetown","latitude":52.1234,"unsplashQueries":["privatewords"],
            "wallpaper":"https://private.example/pic","calendars":["webcal://cal.private.example/PRIVATE-A"],
            "cameras":[{"name":"Privateroom","url":"rtsp://privateuser:privatepw@10.9.8.7:554/s2","entity":"camera.privateroom"}],
            "favourites":["com.private.app"],"alerts":[{"entity":"binary_sensor.private_door","camera":"Privateroom","name":"Privatealert"}],
            "nest":{"clientSecret":"PRIVATE-NEST"},
            "homeAssistant":{"url":"http://ha.private.lan:8123","token":"PRIVATE-TOKEN","climate":"climate.private_lounge",
              "name":"Privatelounge","devices":[{"name":"Privatelamp","entity":"light.private_lamp"}]}}""",
    )

    @Test fun theReportHoldsNothingPrivate() {
        Diag.failed("Weather", IOException("could not reach https://private.example/PRIVATE at 10.9.8.7"))
        val report = diagnosticReport(config, listOf("Lintel 1.0.0"), emptyList())
        assertFalse(report, report.contains("private", ignoreCase = true))
        listOf("10.9.8.7", "52.1234", "://").forEach { assertFalse(report, report.contains(it)) }
        assertTrue(report, report.contains("Cameras: 1 (0 with a full screen link, 0 from Home Assistant, 1 with a Home Assistant thumbnail)"))
        assertTrue(report, report.contains("Weather: failed: IOException"))
    }

    @Test fun whatSlipsThroughIsStruckOut() {
        val out = redact(
            "a PRIVATE-TOKEN b privatepw c climate.private_lounge d ha.private.lan e someone@mail.example " +
                "f 192.168.4.5 g rtsp://x:y@cam/s h 0123456789abcdef0123456789abcdef", config,
        )
        assertEquals("a [removed] b [removed] c [removed] d [removed] e [email] f [address] g [link] h [key]", out)
    }

    @Test fun onlyKnownErrorTextIsKept() {
        assertEquals("HTTP 503", Diag.describe(IOException("HTTP 503")))
        assertEquals("token rejected", Diag.describe(HaException("token rejected")))
        assertEquals("IOException", Diag.describe(IOException("HTTP 503 from https://private.example")))
    }

    @Test fun aCrashKeepsWhereButNotWhy() {
        val trace = Diag.trace(IllegalStateException("PRIVATE one", IOException("PRIVATE two")))
        assertFalse(trace, trace.contains("PRIVATE"))
        assertTrue(trace, trace.contains("java.lang.IllegalStateException") && trace.contains("Caused by: java.io.IOException"))
        assertTrue(trace, trace.contains("DiagTest"))
    }

    @Test fun onlyChangesAreLoggedAndFlappingIsHeldBack() {
        Diag.record("Camera 1", "OK", 0)
        repeat(50) { Diag.record("Camera 1", "failed: timeout", it * 1000L) }
        Diag.record("Camera 1", "OK", 60_000)
        Diag.record("Camera 1", "failed: timeout", 61_000)
        assertEquals(2, Diag.log().size)
        Diag.record("Camera 1", "OK", 700_000)
        Diag.record("Camera 1", "failed: timeout", 701_000)
        assertEquals(4, Diag.log().size)
    }

    @Test fun theLogStaysShort() {
        repeat(400) { Diag.record("Area $it", "failed: x", 0) }
        assertEquals(150, Diag.log().size)
        assertTrue(Diag.log().last().contains("Area 399"))
    }

    @Test fun thePageNeedsTheCodeForIt() {
        val app = SetupApp("t".repeat(32), "tv", { ByteArray(0) }, { JSONObject() }, {}, { org.json.JSONArray() }, { "REPORT" })
        assertEquals(403, app.handle("GET", "/diagnostics", mapOf("host" to "tv"), ByteArray(0)).status)
        val reply = app.handle("GET", "/diagnostics", mapOf("host" to "tv", "x-token" to "t".repeat(32)), ByteArray(0))
        assertEquals("REPORT", reply.body.decodeToString())
    }
}
