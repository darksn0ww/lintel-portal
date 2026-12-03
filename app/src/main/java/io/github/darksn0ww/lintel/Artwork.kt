package io.github.darksn0ww.lintel

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Optional (`"webArtwork": true`): a picture for "Continue watching" cards that came without one,
 * as Plex's do. Only the name of the show or film is sent: shows to TVmaze, films to Wikipedia.
 */
object Artwork {
    private val tried = mutableSetOf<String>() // asked already while the app has been running

    /** Plex and others may give nothing, or a private link only they can open. */
    fun missing(art: String) = art.isBlank() || art.startsWith("content:")

    /** Blocking. Null if nothing matches or the lookup fails. Each card is asked for once. */
    fun find(r: Recent): String? {
        synchronized(tried) { if (!tried.add(r.id)) return null }
        return try {
            val show = showName(r.subtitle)
            val found = if (show.isNotEmpty()) tvShow(show) else null
            // Without a show name the title is the film's, or the show's.
            found ?: if (show.isEmpty()) film(r.title) ?: tvShow(r.title) else null
        } catch (e: java.io.IOException) {
            synchronized(tried) { tried.remove(r.id) } // try again once the network is back
            null
        } catch (e: org.json.JSONException) {
            null
        }
    }

    private fun get(url: String) = Net.get(url, mapOf("User-Agent" to "Lintel (artwork lookup)"))
    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun tvShow(name: String): String? {
        val id = showId(JSONArray(get("https://api.tvmaze.com/search/shows?q=${encode(name)}")), name) ?: return null
        return wideImage(JSONArray(get("https://api.tvmaze.com/shows/$id/images")))
    }

    private fun film(title: String): String? = filmImage(
        JSONObject(
            get(
                "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=5" +
                    "&gsrsearch=${encode("$title film")}&prop=pageimages%7Cdescription&piprop=thumbnail" +
                    "&pithumbsize=500&pilicense=any",
            ),
        ),
        title,
    )
}

/** "Show name · S2" without the season. */
fun showName(subtitle: String) = subtitle.replace(Regex(" · S\\d+$"), "").trim()

private fun plain(name: String) = name.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().removePrefix("the ")

/** A wrong picture is worse than none: the same name, or a long one wholly inside the other. */
fun sameName(wanted: String, found: String): Boolean {
    val a = plain(wanted)
    val b = plain(found)
    if (a.isEmpty() || b.isEmpty()) return false
    return a == b || (minOf(a.length, b.length) >= 8 && (" $b ".contains(" $a ") || " $a ".contains(" $b ")))
}

fun showId(results: JSONArray, wanted: String): Int? {
    val shows = (0 until results.length()).map { results.getJSONObject(it).getJSONObject("show") }
    val match = shows.firstOrNull { plain(it.getString("name")) == plain(wanted) }
        ?: shows.firstOrNull { sameName(wanted, it.getString("name")) }
    return match?.getInt("id")
}

/** The wide "background" picture the tile is shaped for, else the poster. */
fun wideImage(images: JSONArray): String? {
    val all = (0 until images.length()).map { images.getJSONObject(it) }
    val chosen = all.firstOrNull { it.optString("type") == "background" }
        ?: all.firstOrNull { it.optString("type") == "poster" && it.optBoolean("main") }
        ?: all.firstOrNull { it.optString("type") == "poster" }
    return chosen?.optJSONObject("resolutions")?.optJSONObject("original")?.optString("url")?.takeIf { it.startsWith("https://") }
}

/** The best Wikipedia page that says it is a film of this name. */
fun filmImage(answer: JSONObject, wanted: String): String? {
    val pages = answer.optJSONObject("query")?.optJSONObject("pages") ?: return null
    return pages.keys().asSequence().map { pages.getJSONObject(it) }.sortedBy { it.optInt("index") }
        .firstOrNull {
            it.optString("description").contains("film", ignoreCase = true) &&
                plain(it.optString("title").substringBefore(" (")) == plain(wanted)
        }
        ?.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.startsWith("https://") }
}
