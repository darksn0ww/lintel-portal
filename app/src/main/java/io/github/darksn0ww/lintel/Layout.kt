package io.github.darksn0ww.lintel

import org.json.JSONObject

val WIDGETS = listOf("clock", "weather", "heating", "alternate", "calendar")
val ROWS = listOf("favourites", "playing", "recent", "cameras", "inputs", "apps")

/**
 * The second calendar's tile is shown or hidden by its own setting (off, always or on a schedule), not by
 * this list, so it is always in it: before the calendar, or last. Lists saved before it existed lack it.
 */
fun withAlternate(widgets: List<String>): List<String> = when {
    "alternate" in widgets -> widgets
    "calendar" in widgets -> widgets.flatMap { if (it == "calendar") listOf("alternate", it) else listOf(it) }
    else -> widgets + "alternate"
}

/** What the home screen shows and in what order. A part left out of a list is hidden. */
data class Layout(val widgets: List<String> = WIDGETS, val rows: List<String> = ROWS) {
    companion object {
        fun from(j: JSONObject?): Layout {
            fun pick(key: String, all: List<String>): List<String> {
                val chosen = j?.optJSONArray(key) ?: return all
                // "work" is what the alternate calendar's widget was called before.
                return (0 until chosen.length()).map { chosen.optString(it).let { w -> if (w == "work") "alternate" else w } }.filter { it in all }.distinct()
            }
            val rows = pick("rows", ROWS)
            // Without favourites or apps there would be no way to open anything.
            val usable = if ("favourites" in rows || "apps" in rows) rows else rows + "apps"
            return Layout(withAlternate(pick("widgets", WIDGETS)), usable)
        }
    }
}

val GOOGLE_HOME = listOf("widgets", "favourites", "playing", "recent", "cameras", "inputs")
val GOOGLE_APPS = listOf("favourites", "all", "inputs")
val GOOGLE_SMART = listOf("heating", "vacuum", "lights", "cameras")

/** The Google TV style's pages: what each shows and in what order. Its widgets have their own list. */
data class GoogleLayout(
    val home: List<String> = listOf("widgets", "favourites", "playing", "recent"),
    val widgets: List<String> = WIDGETS,
    val apps: List<String> = listOf("all", "inputs"), // favourites are on Home already
    val smart: List<String> = GOOGLE_SMART,
) {
    companion object {
        fun from(j: JSONObject?): GoogleLayout {
            val usual = GoogleLayout()
            fun pick(key: String, all: List<String>, otherwise: List<String>): List<String> {
                val chosen = j?.optJSONArray(key) ?: return otherwise
                return (0 until chosen.length()).map { chosen.optString(it).let { w -> if (w == "work") "alternate" else w } }.filter { it in all }.distinct()
            }
            val apps = pick("apps", GOOGLE_APPS, usual.apps)
            return GoogleLayout(
                pick("home", GOOGLE_HOME, usual.home), withAlternate(pick("widgets", WIDGETS, usual.widgets)),
                // Without the full list there would be no way to reach most apps.
                if ("all" in apps) apps else apps + "all",
                pick("smart", GOOGLE_SMART, usual.smart),
            )
        }
    }
}
