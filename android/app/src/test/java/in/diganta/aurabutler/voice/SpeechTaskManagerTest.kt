package `in`.diganta.aurabutler.voice

import org.junit.Assert.*
import org.junit.Test

class SpeechTaskManagerTest {

    @Test
    fun segmentTextSplitsSentences() {
        // Exercise the same pure segmentation function used by SpeechTaskManager.
        
        val testText = "First sentence. Second sentence! Third sentence?"
        val segments = SpeechTaskManager.segmentText(testText)
        
        assertEquals(3, segments.size)
        assertEquals("First sentence.", segments[0].text)
        assertEquals("Second sentence!", segments[1].text)
        assertEquals("Third sentence?", segments[2].text)
    }

    @Test
    fun segmentTextHandlesNoPunctuation() {
        val testText = "Single segment without punctuation"
        val segments = SpeechTaskManager.segmentText(testText)
        
        assertEquals(1, segments.size)
        assertEquals(testText, segments[0].text)
    }

    @Test
    fun segmentTextHandlesTrailingText() {
        val testText = "First sentence. Second sentence. Trailing without punctuation"
        val segments = SpeechTaskManager.segmentText(testText)
        
        assertEquals(3, segments.size)
        assertEquals("First sentence.", segments[0].text)
        assertEquals("Second sentence.", segments[1].text)
        assertEquals("Trailing without punctuation", segments[2].text)
    }

    @Test
    fun segmentTextHandlesEmpty() {
        val testText = ""
        val segments = SpeechTaskManager.segmentText(testText)
        
        // Should return at least one segment (the fallback)
        assertTrue(segments.size >= 1)
    }

    @Test
    fun segmentTextHandlesMultipleSpaces() {
        val testText = "First.  Second.   Third."
        val segments = SpeechTaskManager.segmentText(testText)
        
        assertEquals(3, segments.size)
    }

}
