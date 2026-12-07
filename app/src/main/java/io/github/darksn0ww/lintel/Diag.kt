package io.github.darksn0ww.lintel

import org.json.JSONObject
import java.io.File
import java.net.URI
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// What goes into a bug report. Nothing here is ever sent by itself: the report is shown on the
// phone settings page for you to read and pass on.
//
// The rule is that only things known to be harmless are written down: fixed words, counts, HTTP
// codes and the names of errors. Error messages are not, because they can quote links.

object Diag {
    private const val KEEP = 150
    private const val AGAIN_AFTER = 10 * 60_000L
    private val stamp = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")

    /** Where the log is kept; null (as in tests, until set) keeps nothing on disk. */
    @Volatile var folder: File? = null

    private val status = LinkedHashMap<String, Pair<String, Long>>()
    private val written = HashMap<String, Long>()

    /** What an error may be called in a report: never its message, unless this app wrote it. */
    fun describe(e: Throwable): String = when {
        e is HaException -> e.message.orEmpty()
        e.message.orEmpty().matches(Regex("HTTP \\d{3}")) -> e.message.orEmpty()
        else -> e.javaClass.simpleName
    }

    fun ok(area: String) = record(area, "OK")

    fun failed(area: String, e: Throwable) = record(area, "failed: ${describe(e)}")

    /** [what] must be fixed words, numbers or an error's name: nothing the user typed. */
    @Synchronized
    fun record(area: String, what: String, now: Long = System.currentTimeMillis()) {
        val before = status.put(area, what to now)?.first
        // Only changes are worth a line, and something flapping mustn't push everything else out.
        if (before == what || (before == null && what == "OK")) return
        val line = "$area: $what"
        if (written[line]?.let { now - it < AGAIN_AFTER } == true) return
        written[line] = now
        add("${LocalDateTime.now().format(stamp)}  $line")
    }

    private fun add(line: String) {
        val file = File(folder ?: return, "diagnostics.log")
        // Fails harmlessly before the TV is unlocked after a restart.
        runCatching { file.writeText((log() + line).takeLast(KEEP).joinToString("\n")) }
    }

    fun log(): List<String> =
        runCatching { File(folder!!, "diagnostics.log").readLines() }.getOrDefault(emptyList())

    /** How each thing last went, since the app started. */
    @Synchronized
    fun latest(now: Long = System.currentTimeMillis()): List<String> =
        status.map { (area, was) -> "$area: ${was.first} (${(now - was.second) / 60_000} min ago)" }

    fun lastCrash(): String =
        runCatching { File(folder!!, "last-crash.txt").readText() }.getOrDefault("")

    /** Where a crash happened, without any of the messages, which can hold anything. */
    fun trace(error: Throwable): String = generateSequence(error) { it.cause }.take(4).joinToString("\nCaused by: ") { e ->
        e.javaClass.name + e.stackTrace.take(20).joinToString("") { "\n  at $it" }
    }

    /** Called once as the app starts. */
    fun start(dir: File, version: String) {
        folder = dir
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                File(dir, "last-crash.txt").writeText("${LocalDateTime.now().format(stamp)}, version $version\n${trace(error)}")
            }
            next?.uncaughtException(thread, error)
        }
    }

    @Synchronized
    fun clear() {
        status.clear()
        written.clear()
    }
}

/** Which parts are set up, as counts and yes or no. No names, addresses, links or keys. */
fun setupSummary(config: JSONObject): List<String> {
    fun count(from: JSONObject, key: String) = from.optJSONArray(key)?.length() ?: 0
    fun yes(value: Boolean) = if (value) "yes" else "no"
    fun set(from: JSONObject, key: String) = yes(from.optString(key).isNotBlank())
    val cameras = config.optJSONArray("cameras")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    val ha = config.optJSONObject("homeAssistant")
    val layout = Layout.from(config.optJSONObject("layout"))
    return listOf(
        "Cameras: ${cameras.size} (${cameras.count { it.optString("hd").isNotBlank() }} with a full screen link, " +
            "${cameras.count { it.optString("url").isBlank() && it.optString("entity").isNotBlank() }} from Home Assistant, " +
            "${cameras.count { it.optString("url").isNotBlank() && it.optString("entity").isNotBlank() }} with a Home Assistant thumbnail)",
        "Calendars: ${count(config, "calendars")}",
        if (ha == null) "Home Assistant: not set up" else
            "Home Assistant: ${if (ha.optString("url").trim().startsWith("https", ignoreCase = true)) "https" else "http"}, " +
                "token ${set(ha, "token")}, thermostat ${set(ha, "climate")}, temperature changes ${yes(ha.optBoolean("heatingControl"))}, " +
                "vacuum ${set(ha, "vacuum")}, vacuum maps ${count(ha, "maps")}, lights and plugs ${count(ha, "devices")}",
        "tado: ${yes(config.optBoolean("tado"))}, Nest: ${yes(config.has("nest"))}",
        "Location: ${when (config.optString("location")) { "auto" -> "automatic"; "home" -> "Home Assistant"; else -> "typed" }}",
        "Wallpaper: Unsplash key ${set(config, "unsplashKey")}, own picture or link ${set(config, "wallpaper")}",
        "Pop-ups: ${count(config, "alerts")}",
        "Favourites: ${count(config, "favourites")}, hidden apps: ${count(config, "hidden")}",
        "Widgets: ${layout.widgets.joinToString()}",
        "Rows: ${layout.rows.joinToString()}",
        "Switched on: " + listOf("twelveHourClock", "webArtwork", "musicScreen", "unsplashMix", "autoUpdate")
            .filter { config.optBoolean(it) }.joinToString().ifEmpty { "none" },
        "Update checks: ${yes(config.optBoolean("updateCheck", true))}",
        "Look: ${if (config.optString("theme") == GOOGLE_THEME) "Google TV style" else "Apple TV style"}",
    )
}

/** The private values in [config], so they can be struck out even if something slipped through. */
private fun privateValues(config: JSONObject): List<String> {
    val found = mutableListOf<String>()
    fun walk(value: Any?, key: String) {
        when (value) {
            is JSONObject -> value.keys().forEach { walk(value.opt(it), it) }
            is org.json.JSONArray -> (0 until value.length()).forEach { walk(value.opt(it), key) }
            is String -> {
                val secret = key in setOf("token", "unsplashKey", "clientSecret", "clientId", "refreshToken", "projectId")
                val entity = value.matches(Regex("[a-z_]+\\.[a-z0-9_]+"))
                if (secret || entity) found += value
                if ("://" in value) {
                    found += value
                    runCatching { URI(encodedLogin(value.trim())) }.getOrNull()?.let { u ->
                        u.host?.let { found += it }
                        u.userInfo?.split(':')?.let { found += it }
                    }
                }
            }
        }
    }
    walk(config, "")
    return found.filter { it.length >= 4 }.distinct().sortedByDescending { it.length }
}

/** A second line of defence: strikes out anything that looks private. */
fun redact(text: String, config: JSONObject = JSONObject()): String {
    var out = text
    privateValues(config).forEach { out = out.replace(it, "[removed]", ignoreCase = true) }
    return out
        .replace(Regex("\\b[a-zA-Z][a-zA-Z0-9+.-]*://\\S+"), "[link]")
        .replace(Regex("\\b[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+"), "[email]")
        .replace(Regex("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b"), "[address]")
        .replace(Regex("\\b(?=[A-Za-z_-]*\\d)[A-Za-z0-9_-]{32,}"), "[key]")
}

/** The whole report, ready to read. [tv] describes the app, the TV and its permissions. */
fun diagnosticReport(config: JSONObject, tv: List<String>, exits: List<String>): String {
    fun part(title: String, lines: List<String>) =
        "## $title\n" + lines.ifEmpty { listOf("none") }.joinToString("\n")
    return redact(
        listOf(
            part("TV", tv),
            part("Set up", setupSummary(config)),
            part("Since Lintel started", Diag.latest()),
            part("Times Lintel was closed", exits),
            part("Last crash", listOf(Diag.lastCrash()).filter { it.isNotBlank() }),
            part("Recent events", Diag.log()),
        ).joinToString("\n\n"),
        config,
    )
}
