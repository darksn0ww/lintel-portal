package io.github.darksn0ww.lintel

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkTest {
    @Test fun namesAndMatching() {
        assertEquals("Example Show", showName("Example Show · S2"))
        assertEquals("", showName(""))
        assertTrue(sameName("Example Programme UK", "EP: Example Programme UK"))
        assertTrue(sameName("The Office", "Office"))
        assertFalse("short names must match exactly", sameName("Lost", "Lost in Space"))
        assertFalse(sameName("Example Show", "Another Programme"))
    }

    @Test fun picksTheShowAndItsWidePicture() {
        val results = JSONArray("""[{"show":{"id":1,"name":"Something Else"}},{"show":{"id":2,"name":"Example Show"}}]""")
        assertEquals(2, showId(results, "Example Show"))
        assertNull(showId(results, "Missing Programme"))
        val images = JSONArray(
            """[{"type":"poster","main":true,"resolutions":{"original":{"url":"https://x/p.jpg"}}},
                {"type":"background","resolutions":{"original":{"url":"https://x/b.jpg"}}}]""",
        )
        assertEquals("https://x/b.jpg", wideImage(images))
        assertNull(wideImage(JSONArray()))
    }

    @Test fun onlyAFilmOfThatName() {
        val answer = JSONObject(
            """{"query":{"pages":{"1":{"index":1,"title":"Example (series)","description":"British film franchise","thumbnail":{"source":"https://x/s.jpg"}},
                "2":{"index":2,"title":"Example 2 (film)","description":"2017 film","thumbnail":{"source":"https://x/f.jpg"}}}}}""",
        )
        assertEquals("https://x/f.jpg", filmImage(answer, "Example 2"))
        assertNull(filmImage(answer, "Example 3"))
    }
}
