package `in`.diganta.aurabutler.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRankingTest {
    private fun source(title: String, url: String, snippet: String) =
        WebSource(index = 0, title = title, url = url, snippet = snippet)

    @Test
    fun dedupeKeepsOneSourcePerPageIgnoringWwwAndTrailingSlash() {
        val sources = listOf(
            source("A", "https://www.example.com/page/", "x"),
            source("A again", "https://example.com/page", "y"),
            source("B", "https://example.com/other", "z")
        )
        assertEquals(2, WebRanking.dedupe(sources).size)
    }

    @Test
    fun rankPutsMatchingSourcesFirst() {
        val sources = listOf(
            source("Unrelated page", "https://a.example/one", "Something about gardening tools and soil"),
            source("Photosynthesis basics", "https://b.example/two", "Photosynthesis turns light into chemical energy in plants")
        )
        val ranked = WebRanking.rank(sources, "how does photosynthesis work", limit = 2)
        assertEquals("Photosynthesis basics", ranked.first().title)
    }

    @Test
    fun rankRespectsTheLimit() {
        val sources = (1..10).map { source("Page $it", "https://site$it.example/p", "snippet about topic $it") }
        assertEquals(4, WebRanking.rank(sources, "topic", limit = 4).size)
    }

    @Test
    fun newsWordsMarkNewsQueries() {
        assertTrue(WebRanking.looksLikeNews("latest india headlines"))
        assertFalse(WebRanking.looksLikeNews("how do magnets work"))
    }
}