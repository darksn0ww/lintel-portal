package io.github.darksn0ww.lintel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Favourites edited on the TV. They replace the list in config.json until that list itself
 * changes, so installing the same settings again doesn't undo your edits. A copy is left where
 * adb can read it, and the setup scripts write it back into your config.json.
 */
/**
 * "New wallpaper" is arranged like an app. This stands in for its package name, so it can be a
 * favourite in the saved list and in config.json.
 */
const val WALLPAPER_TILE = "io.github.darksn0ww.lintel.wallpaper"
const val SETUP_TILE = "io.github.darksn0ww.lintel.setup" // "Settings from phone", likewise
const val UPDATE_TILE = "io.github.darksn0ww.lintel.update" // only while there is a newer release
const val ALL_APPS_TILE = "io.github.darksn0ww.lintel.allapps" // the arrow at the end of the favourites, when switched on
const val SETTINGS_TILE = "io.github.darksn0ww.lintel.tvsettings" // Fire TV only
private const val SETTINGS_APP = "com.android.tv.settings"

/** The Apps row is alphabetical, except that the dashboard's own tiles sit after Settings, or else last. */
fun appsRowOrder(alphabetical: List<String>): List<String> {
    val own = listOf(SETTINGS_TILE, SETUP_TILE, WALLPAPER_TILE).filter { it in alphabetical }
    val rest = alphabetical - own.toSet() - UPDATE_TILE
    val at = rest.indexOf(SETTINGS_APP).let { if (it < 0) rest.size else it + 1 }
    // An update goes first, where it will be noticed.
    return listOfNotNull(UPDATE_TILE.takeIf { it in alphabetical }) + rest.take(at) + own + rest.drop(at)
}

object Favourites {
    private fun file(ctx: Context) = File(ctx.filesDir, "favourites.json")

    fun load(ctx: Context, fromConfig: List<String>): List<String> {
        val saved = runCatching { file(ctx).readText() }.getOrNull()
        if (saved != null) publish(ctx, saved) // covers edits made before copies were left
        return decode(saved, fromConfig)
    }

    fun save(ctx: Context, fromConfig: List<String>, list: List<String>) {
        val saved = encode(fromConfig, list)
        runCatching { file(ctx).writeText(saved) }
        publish(ctx, saved)
    }

    /** Package names only, nothing private. */
    private fun publish(ctx: Context, saved: String) {
        runCatching { File(ctx.getExternalFilesDir(null), "favourites.json").writeText(saved) }
    }

    fun encode(fromConfig: List<String>, list: List<String>): String =
        JSONObject().put("config", JSONArray(fromConfig)).put("list", JSONArray(list)).toString()

    fun decode(saved: String?, fromConfig: List<String>): List<String> = runCatching {
        val j = JSONObject(saved!!)
        fun strings(key: String) = j.getJSONArray(key).let { a -> (0 until a.length()).map { a.getString(it) } }
        if (strings("config") == fromConfig) strings("list") else fromConfig
    }.getOrDefault(fromConfig)

    /**
     * Moves [pkg] by [step] places among the apps that are [shown]. Entries for apps that aren't
     * installed stay in the list.
     */
    fun move(list: List<String>, shown: List<String>, pkg: String, step: Int): List<String> {
        val other = shown.getOrNull(shown.indexOf(pkg) + step) ?: return list
        if (pkg !in shown) return list
        return list.map { if (it == pkg) other else if (it == other) pkg else it }
    }
}
