package io.github.darksn0ww.lintel

import org.junit.Assert.assertEquals
import org.junit.Test

class FavouritesTest {
    @Test fun editsLastUntilTheConfigListChanges() {
        val saved = Favourites.encode(listOf("a", "b"), listOf("b", "c"))
        assertEquals(listOf("b", "c"), Favourites.decode(saved, listOf("a", "b")))
        assertEquals(listOf("d"), Favourites.decode(saved, listOf("d")))
        assertEquals(listOf("a"), Favourites.decode(null, listOf("a")))
        assertEquals(listOf("a"), Favourites.decode("rubbish", listOf("a")))
    }

    @Test fun newWallpaperSitsAfterSettings() {
        val w = WALLPAPER_TILE
        assertEquals(listOf("a", "com.android.tv.settings", w, "b"), appsRowOrder(listOf("a", "com.android.tv.settings", w, "b")))
        assertEquals(listOf("a", "b", w), appsRowOrder(listOf("a", w, "b")))
        assertEquals(listOf("a"), appsRowOrder(listOf("a")))
        assertEquals(listOf(UPDATE_TILE, "a", SETUP_TILE, w), appsRowOrder(listOf("a", w, UPDATE_TILE, SETUP_TILE)))
    }

    @Test fun movesPastAppsThatAreNotInstalled() {
        val list = listOf("a", "missing", "b")
        assertEquals(listOf("b", "missing", "a"), Favourites.move(list, listOf("a", "b"), "a", 1))
        assertEquals(list, Favourites.move(list, listOf("a", "b"), "a", -1))
        assertEquals(list, Favourites.move(list, listOf("a", "b"), "b", 1))
        assertEquals(list, Favourites.move(list, listOf("a", "b"), "nope", 1))
    }
}
