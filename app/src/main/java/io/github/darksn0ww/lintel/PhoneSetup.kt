package io.github.darksn0ww.lintel

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

// "Settings from phone": a web page served by the TV, only while its screen is open.

// ---------- What the page sees and may change ----------

private fun JSONObject.objects(key: String): List<JSONObject> =
    optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

private fun JSONObject.texts(key: String): List<String> =
    optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()

/** Just the server's name, so a saved link can be recognised without giving away what's secret in it. */
fun hostOf(link: String): String = runCatching { URI(encodedLogin(link.trim())).host }.getOrNull().orEmpty().ifEmpty { "saved link" }

private val PLAIN = listOf("theme", "setupDone", "unsplashMix", "webArtwork", "nowPlaying", "nowPlayingIn", "twelveHourClock", "place", "location", "latitude", "longitude", "wallpaperMinutes", "updateCheck", "calendarRefreshOnWake", "autoUpdate", "musicScreen", "musicScreenStatus", "dimmedScreen", "musicMinutes", "ambientScreen", "ambientMinutes", "allAppsButton", "snapshotSeconds", "tado", "tadoZone", "themeWidgets")
private val HA_PLAIN = listOf("climate", "temperature", "humidity", "name", "vacuum", "battery", "mapSelect", "dockMap", "schedule")

/**
 * The settings as the page gets them. Keys, tokens, calendar links and camera links are never sent:
 * the page only learns that they are there.
 */
fun forPage(config: JSONObject): JSONObject {
    val out = JSONObject()
    PLAIN.forEach { if (config.has(it)) out.put(it, config.get(it)) }
    out.put("iconPack", config.optString("iconPack"))
    out.put("neonAccent", config.optString("neonAccent"))
    out.put("duotone", JSONArray(config.texts("duotone")))
    out.put("unsplashSaved", config.optString("unsplashKey").isNotBlank())
    out.put("unsplashQueries", JSONArray(config.texts("unsplashQueries")))
    out.put("hidden", JSONArray(config.texts("hidden")))
    out.put("favourites", JSONArray(config.texts("favourites"))) // as in the file; the device may know a newer list
    // Your own wallpaper: a link is never sent, only that there is one ("file" is a picture put on the device).
    config.optString("wallpaper").let { out.put("wallpaper", JSONObject().put("kind", if (it.isEmpty()) "" else if (it == "file") "file" else "link").put("host", if (it.isEmpty() || it == "file") "" else hostOf(it))) }
    val nest = config.optJSONObject("nest") ?: JSONObject()
    out.put(
        "nest",
        JSONObject().put("projectId", nest.optString("projectId")).put("clientId", nest.optString("clientId")).put("room", nest.optString("room"))
            .put("secretsSaved", nest.optString("clientSecret").isNotBlank() && nest.optString("refreshToken").isNotBlank()),
    )
    out.put("calendars", JSONArray(config.texts("calendars").mapIndexed { i, link -> JSONObject().put("from", i).put("host", hostOf(link)) }))
    val second = secondOf(config)
    out.put(
        "secondCalendar",
        JSONObject().put("name", second.optString("name", "Other")).put("mode", modeOf(second)).put("entity", second.optString("entity"))
            .put("days", Schedule.from(second.optJSONObject("schedule"))?.toJson()?.getJSONArray("days") ?: JSONArray(listOf("mon", "tue", "wed", "thu", "fri")))
            .put("from", second.optJSONObject("schedule")?.optString("from")?.ifBlank { null } ?: "09:00")
            .put("to", second.optJSONObject("schedule")?.optString("to")?.ifBlank { null } ?: "17:00")
            .put("calendars", JSONArray(second.texts("calendars").mapIndexed { i, link -> JSONObject().put("from", i).put("host", hostOf(link)) })),
    )
    out.put(
        "cameras",
        JSONArray(config.objects("cameras").mapIndexed { i, c ->
            JSONObject().put("from", i).put("name", c.optString("name")).put("host", hostOf(c.optString("url")))
                .put("hasUrl", c.optString("url").isNotBlank())
                .put("hasHd", c.optString("hd").isNotBlank()).put("entity", c.optString("entity"))
        }),
    )
    val ha = config.optJSONObject("homeAssistant") ?: JSONObject()
    val home = JSONObject().put("url", ha.optString("url")).put("tokenSaved", ha.optString("token").isNotBlank())
    HA_PLAIN.forEach { home.put(it, ha.optString(it)) }
    home.put("heatingControl", ha.optBoolean("heatingControl"))
    home.put("maps", JSONArray(ha.texts("maps")))
    home.put("care", JSONArray(ha.objects("care").map { JSONObject().put("name", it.optString("name")).put("entity", it.optString("entity")) }))
    home.put("devices", JSONArray(ha.objects("devices").map { JSONObject().put("name", it.optString("name")).put("entity", it.optString("entity")) }))
    out.put("homeAssistant", home)
    out.put("alerts", JSONArray(config.objects("alerts")))
    val layout = Layout.from(config.optJSONObject("layout"))
    out.put("layout", JSONObject().put("widgets", JSONArray(layout.widgets)).put("rows", JSONArray(layout.rows)))
    val google = GoogleLayout.from(config.optJSONObject("googleLayout"))
    out.put(
        "googleLayout",
        JSONObject().put("home", JSONArray(google.home)).put("widgets", JSONArray(google.widgets))
            .put("apps", JSONArray(google.apps)).put("smart", JSONArray(google.smart)),
    )
    return out
}

/** The second calendar's saved settings; "workCalendar" is what it was called before. */
private fun secondOf(config: JSONObject): JSONObject = config.optJSONObject("alternateCalendar") ?: config.optJSONObject("workCalendar") ?: JSONObject()

/** "off", "always" or "schedule". Settings from before there were modes, with no schedule, are "always". */
private fun modeOf(second: JSONObject): String = second.optString("mode").ifEmpty { if (second.has("schedule")) "schedule" else "always" }

class Refused(message: String) : Exception(message)

private fun link(value: String, vararg schemes: String): String {
    val v = value.trim()
    if (schemes.none { v.startsWith("$it://", ignoreCase = true) } || v.any { it.isWhitespace() }) {
        throw Refused("A link must start with ${schemes.joinToString(" or ") { "$it://" }}")
    }
    return v
}

/**
 * [current] with the page's [edit] applied. Anything the page doesn't know about is kept. A secret
 * left blank keeps what is saved. Throws [Refused] with a message for the page.
 */
fun applyEdit(current: JSONObject, edit: JSONObject): JSONObject {
    val out = JSONObject(current.toString())
    PLAIN.forEach { if (edit.has(it)) out.put(it, edit.get(it)) }
    if (edit.has("iconPack")) out.put("iconPack", edit.optString("iconPack").takeIf { iconPackById(it) != null } ?: "")
    if (edit.has("neonAccent")) out.put("neonAccent", edit.optString("neonAccent").takeIf { hexColour(it) != null } ?: "")
    if (edit.has("duotone")) {
        edit.texts("duotone").takeIf { it.size == 2 && it.all { c -> hexColour(c) != null } }?.let { out.put("duotone", JSONArray(it)) }
    }
    edit.optString("unsplashKey").trim().takeIf { it.isNotEmpty() }?.let { out.put("unsplashKey", it) }
    if (edit.has("unsplashQueries")) {
        // Search words for the photos; with none, the app falls back to landscapes.
        out.put("unsplashQueries", JSONArray(edit.texts("unsplashQueries").map { it.trim().take(40) }.filter { it.isNotEmpty() }.distinct()))
    }

    // What is chosen here replaces the favourites arranged on the device (see keepFavourites).
    if (edit.has("favourites")) {
        out.put("favourites", JSONArray(edit.texts("favourites").map { it.trim() }.filter { it.isNotEmpty() }.distinct()))
    }

    if (edit.has("hidden")) {
        out.put("hidden", JSONArray(edit.texts("hidden").map { it.trim() }.filter { it.isNotEmpty() }.distinct()))
    }

    // A link is only replaced by a new one; the box being blank keeps what is saved.
    edit.optString("wallpaper").trim().takeIf { it.isNotEmpty() }?.let { out.put("wallpaper", link(it, "https", "http")) }
    if (edit.optBoolean("wallpaperRemove")) out.remove("wallpaper")

    edit.optJSONObject("nest")?.let { n ->
        val nest = JSONObject((current.optJSONObject("nest") ?: JSONObject()).toString())
        listOf("projectId", "clientId", "room").forEach { if (n.has(it)) nest.put(it, n.optString(it).trim()) }
        // Secrets are only replaced, never shown: blank keeps them.
        listOf("clientSecret", "refreshToken").forEach { key -> n.optString(key).trim().takeIf { it.isNotEmpty() }?.let { nest.put(key, it) } }
        if (nest.optString("projectId").isEmpty()) out.remove("nest") else out.put("nest", nest)
    }

    if (edit.has("calendars")) {
        // Each row is on the main tile or the second one, whichever list its saved link came from.
        val mainOld = current.texts("calendars")
        val secondOld = secondOf(current).texts("calendars")
        val rows = edit.objects("calendars").mapNotNull { c ->
            val typed = c.optString("url").trim()
            val kept = (if (c.optString("source") == "second") secondOld else mainOld).getOrNull(c.optInt("from", -1))
            val link = if (typed.isNotEmpty()) link(typed, "https", "http", "webcal") else kept
            link?.let { it to (c.optString("tile") == "second") }
        }
        out.put("calendars", JSONArray(rows.filter { !it.second }.map { it.first }))
        val second = JSONObject(secondOf(current).toString())
        // A half-filled second tile mustn't stop other things being saved while it has nothing on it.
        edit.optJSONObject("secondCalendar")?.takeIf { rows.any { it.second } }?.let { s ->
            second.put("name", s.optString("name").trim().take(30).ifEmpty { "Other" })
            val mode = s.optString("mode")
            if (mode !in listOf("off", "always", "schedule")) throw Refused("Choose whether the second calendar is off, always on or on a schedule")
            second.put("mode", mode)
            val schedule = JSONObject().put("days", s.optJSONArray("days") ?: JSONArray()).put("from", s.optString("from")).put("to", s.optString("to"))
            if (mode == "schedule") {
                Schedule.from(schedule)?.let { second.put("schedule", it.toJson()) }
                    ?: throw Refused("The second calendar needs at least one day and different start and end times")
            } else {
                second.remove("schedule")
            }
            val entity = s.optString("entity").trim()
            if (entity.isEmpty()) second.remove("entity") else {
                // Only a changed one: an old saved value mustn't stop everything else being saved.
                if (entity != second.optString("entity") && !entity.matches(Regex("[a-z_]+\\.[a-z0-9_]+"))) {
                    throw Refused("A Home Assistant person or switch looks like person.you")
                }
                second.put("entity", entity)
            }
        }
        second.put("calendars", JSONArray(rows.filter { it.second }.map { it.first }))
        out.remove("workCalendar")
        if (second.optJSONArray("calendars")!!.length() == 0) out.remove("alternateCalendar") else out.put("alternateCalendar", second)
    }

    if (edit.has("cameras")) {
        val old = current.objects("cameras")
        out.put("cameras", JSONArray(edit.objects("cameras").mapNotNull { c ->
            val kept = old.getOrNull(c.optInt("from", -1))
            val camera = kept?.let { JSONObject(it.toString()) } ?: JSONObject()
            c.optString("name").trim().takeIf { it.isNotEmpty() }?.let { camera.put("name", it) }
            c.optString("url").trim().takeIf { it.isNotEmpty() }?.let { camera.put("url", link(it, "rtsp", "rtsps")) }
            c.optString("hd").trim().takeIf { it.isNotEmpty() }?.let { camera.put("hd", link(it, "rtsp", "rtsps")) }
            // Not a secret, so it is shown on the page and clearing the box removes it.
            if (c.has("entity")) c.optString("entity").trim().let { if (it.isEmpty()) camera.remove("entity") else camera.put("entity", it) }
            val name = camera.optString("name")
            val source = camera.optString("url").ifEmpty { camera.optString("entity") }
            if (name.isEmpty() && source.isEmpty()) return@mapNotNull null
            if (name.isEmpty() || source.isEmpty()) {
                throw Refused("Each camera needs a name, and a link or a Home Assistant camera")
            }
            val entity = camera.optString("entity")
            // Only a changed one: an old saved value mustn't stop everything else being saved.
            if (entity.isNotEmpty() && entity != kept?.optString("entity") && !entity.matches(Regex("camera\\.[a-z0-9_]+"))) {
                throw Refused("A Home Assistant camera's ID starts with camera.")
            }
            camera
        }))
    }

    edit.optJSONObject("homeAssistant")?.let { h ->
        val old = current.optJSONObject("homeAssistant") ?: JSONObject()
        val ha = JSONObject(old.toString())
        val url = h.optString("url", old.optString("url")).trim().trimEnd('/')
        val token = h.optString("token").trim()
        if (url.isEmpty()) {
            out.remove("homeAssistant")
        } else {
            link(url, "http", "https")
            // Never send a saved token to an address it wasn't entered for.
            if (url != old.optString("url").trim().trimEnd('/') && token.isEmpty()) {
                throw Refused("Type the Home Assistant token again when you change its address")
            }
            ha.put("url", url)
            if (token.isNotEmpty()) ha.put("token", token)
            HA_PLAIN.forEach { if (h.has(it)) ha.put(it, h.optString(it).trim()) }
            if (h.has("heatingControl")) ha.put("heatingControl", h.optBoolean("heatingControl"))
            if (h.has("maps")) ha.put("maps", JSONArray(h.texts("maps").map { it.trim() }.filter { it.isNotEmpty() }))
            if (h.has("care")) {
                ha.put("care", JSONArray(h.objects("care").filter { it.optString("entity").isNotBlank() }.map {
                    JSONObject().put("name", it.optString("name").ifBlank { it.optString("entity") }).put("entity", it.optString("entity").trim())
                }))
            }
            if (h.has("devices")) {
                ha.put("devices", JSONArray(h.objects("devices").filter { it.optString("entity").isNotBlank() }.map {
                    JSONObject().put("name", it.optString("name").ifBlank { it.optString("entity") }).put("entity", it.optString("entity").trim())
                }))
            }
            out.put("homeAssistant", ha)
        }
    }

    if (edit.has("alerts")) {
        if (edit.objects("alerts").any { it.optString("motion").isNotBlank() && it.optString("entity").isBlank() }) {
            throw Refused("A pop-up with motion needs the doorbell filled in too")
        }
        out.put("alerts", JSONArray(edit.objects("alerts").filter { it.optString("entity").isNotBlank() && it.optString("camera").isNotBlank() }))
    }
    edit.optJSONObject("layout")?.let { out.put("layout", it) }
    edit.optJSONObject("googleLayout")?.let { out.put("googleLayout", it) }
    return out
}

/** The towns in a reply from Open-Meteo's search, with only what the page needs. */
fun placesFrom(reply: String): JSONArray {
    val results = JSONObject(reply).optJSONArray("results") ?: return JSONArray()
    return JSONArray((0 until results.length()).map { results.getJSONObject(it) }.map { r ->
        JSONObject().put("name", r.getString("name"))
            .put("region", listOf(r.optString("admin1"), r.optString("country")).filter { it.isNotEmpty() }.joinToString(", "))
            .put("latitude", r.getDouble("latitude")).put("longitude", r.getDouble("longitude"))
    })
}

// ---------- The server ----------

class Reply(val status: Int, val type: String, val body: ByteArray)

private fun text(status: Int, message: String) = Reply(status, "text/plain; charset=utf-8", message.toByteArray())
private fun json(value: Any) = Reply(200, "application/json", value.toString().toByteArray())

/**
 * Answers the page. Everything but the page itself needs [token], which is only ever shown on the
 * TV (in the QR code), and every request must be addressed to [host], which stops other web pages
 * reaching it through a renamed address.
 */
class SetupApp(
    private val token: String,
    private val host: String,
    private val page: () -> ByteArray,
    private val read: () -> JSONObject,
    private val write: (JSONObject) -> Unit,
    private val entities: () -> JSONArray,
    private val diagnostics: () -> String = { "" },
    private val places: (String) -> JSONArray = { JSONArray() },
    private val apps: () -> JSONArray = { JSONArray() }, // what can be a favourite: package and name
    private val favourites: () -> List<String>? = { null }, // the list as arranged on the device, if it knows one
    private val keepFavourites: (List<String>) -> Unit = {}, // makes a list chosen here the device's own
) {
    @Volatile var saves = 0
        private set
    @Volatile var wrongTokens = 0
        private set

    fun handle(method: String, path: String, headers: Map<String, String>, body: ByteArray): Reply {
        if (headers["host"] != host) return text(403, "Wrong address")
        if (method == "GET" && path == "/") return Reply(200, "text/html; charset=utf-8", page())
        val given = headers["x-token"].orEmpty()
        if (wrongTokens >= MAX_WRONG || !MessageDigest.isEqual(given.toByteArray(), token.toByteArray())) {
            wrongTokens++
            return text(403, "Scan the code on the TV again")
        }
        return try {
            when {
                method == "GET" && path == "/config" -> json(forPage(read()).also { page -> favourites()?.let { page.put("favourites", JSONArray(it)) } })
                method == "GET" && path == "/apps" -> json(apps())
                method == "GET" && path == "/entities" -> json(entities())
                method == "GET" && path == "/diagnostics" -> text(200, diagnostics())
                method == "POST" && path == "/places" -> {
                    // The page can't look a town up itself, so the TV does it.
                    val town = JSONObject(body.decodeToString()).optString("q").trim().take(60)
                    json(if (town.isEmpty()) JSONArray() else places(town))
                }
                method == "POST" && path == "/config" -> {
                    if (headers["content-type"]?.startsWith("application/json") != true) return text(415, "Not accepted")
                    val edit = JSONObject(body.decodeToString())
                    val updated = applyEdit(read(), edit)
                    write(updated)
                    if (edit.has("favourites")) keepFavourites(updated.texts("favourites"))
                    saves++
                    json(JSONObject().put("saved", true))
                }
                else -> text(404, "Not found")
            }
        } catch (e: Refused) {
            text(400, e.message.orEmpty())
        } catch (e: Exception) {
            text(400, "That couldn't be saved")
        }
    }

    private companion object { const val MAX_WRONG = 20 }
}

fun newToken(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

private const val MAX_HEAD = 8 * 1024
private const val MAX_BODY = 64 * 1024
private const val MAX_AT_ONCE = 8
private const val TOO_SLOW = 15_000_000_000L // nanoseconds for a whole request

/** One request per connection, small and strict: just enough for the page above. */
class SetupServer(address: InetAddress, private val app: (String) -> SetupApp) {
    private val socket = ServerSocket(0, 8, address)
    val host = "${address.hostAddress}:${socket.localPort}"
    private val handler = app(host)
    private val slots = Semaphore(MAX_AT_ONCE)

    init {
        thread(name = "phone-setup", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (e: IOException) { break }
                // A page and two requests at a time is all a phone needs; more are turned away.
                if (!slots.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                thread(isDaemon = true) {
                    try {
                        runCatching { client.use(::serve) }
                    } finally {
                        slots.release()
                    }
                }
            }
        }
    }

    val saves get() = handler.saves

    fun close() = runCatching { socket.close() }.let {}

    private fun serve(client: Socket) {
        val from = client.inetAddress
        if (!from.isSiteLocalAddress && !from.isLoopbackAddress) return // home networks only
        client.soTimeout = 5_000
        val deadline = System.nanoTime() + TOO_SLOW // trickling bytes can't hold a slot open
        val input = client.getInputStream()
        val head = readHead(input, deadline) ?: return
        val lines = head.split("\r\n")
        val first = lines.first().split(' ')
        if (first.size != 3) return
        val headers = lines.drop(1).filter { ':' in it }
            .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        val length = headers["content-length"]?.toIntOrNull() ?: 0
        val reply = if (length < 0 || length > MAX_BODY) {
            text(413, "Too large")
        } else {
            val body = ByteArray(length)
            var done = 0
            while (done < length) {
                if (System.nanoTime() > deadline) return
                val n = input.read(body, done, length - done)
                if (n < 0) return
                done += n
            }
            handler.handle(first[0], first[1].substringBefore('?'), headers, body)
        }
        client.getOutputStream().apply {
            write(
                (
                    "HTTP/1.1 ${reply.status} ${if (reply.status == 200) "OK" else "Error"}\r\n" +
                        "Content-Type: ${reply.type}\r\nContent-Length: ${reply.body.size}\r\nConnection: close\r\n" +
                        "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n" +
                        "Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; " +
                        "connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n\r\n"
                    ).toByteArray(),
            )
            write(reply.body)
            flush()
        }
    }

    private fun readHead(input: InputStream, deadline: Long): String? {
        val head = StringBuilder()
        while (head.length < MAX_HEAD) {
            if (System.nanoTime() > deadline) return null
            val c = input.read()
            if (c < 0) return null
            head.append(c.toChar())
            if (head.endsWith("\r\n\r\n")) return head.dropLast(4).toString()
        }
        return null
    }
}
