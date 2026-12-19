package `in`.diganta.aurabutler.voice

import org.junit.Assert.*
import org.junit.Test

class VoicePriorityControlParserTest {
    @Test
    fun exactStopSpeechCommands() {
        val phrases = listOf(
            "stop", "stop talking", "stop speaking", "be quiet",
            "cancel speech", "enough", "shut up"
        )
        phrases.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals("Failed for: $phrase", VoicePriorityControlParser.PriorityControl.STOP_SPEECH, result.control)
            assertTrue("Not exact match for: $phrase", result.isExactMatch)
            assertEquals(1.0f, result.confidence, 0.001f)
        }
    }

    @Test
    fun exactPauseSpeechCommands() {
        val phrases = listOf("pause", "pause speaking", "pause that", "wait", "hold on", "hold on a second")
        phrases.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.PAUSE_SPEECH, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun exactResumeSpeechCommands() {
        val phrases = listOf("continue", "continue talking", "resume", "resume speaking", "carry on", "go ahead", "keep going")
        phrases.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.RESUME_SPEECH, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun exactRepeatCommands() {
        val phrases = listOf("repeat that", "repeat yourself", "say that again", "repeat the last answer", "repeat your last answer", "what did you say")
        phrases.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.REPEAT_LAST, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun exactSpeakRateCommands() {
        val faster = listOf("speak faster", "talk faster", "aura speak faster", "assistant speak faster", "speed up your speech", "increase speech rate", "speak more quickly")
        faster.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.SPEAK_FASTER, result.control)
            assertTrue(result.isExactMatch)
        }

        val slower = listOf("speak slower", "talk slower", "aura speak slower", "assistant speak slower", "slow down your speech", "decrease speech rate", "speak more slowly")
        slower.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.SPEAK_SLOWER, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun exactVolumeCommands() {
        val up = listOf("assistant volume up", "voice volume up", "increase aura volume", "increase assistant volume", "increase your volume", "make your voice louder", "make yourself louder", "louder please", "turn up your voice")
        up.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.ASSISTANT_VOLUME_UP, result.control)
            assertTrue(result.isExactMatch)
        }

        val down = listOf("assistant volume down", "voice volume down", "decrease aura volume", "decrease assistant volume", "decrease your volume", "make your voice quieter", "make yourself quieter", "quieter please", "turn down your voice")
        down.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.ASSISTANT_VOLUME_DOWN, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun exactMuteUnmuteCommands() {
        val mute = listOf("mute yourself", "mute aura", "mute assistant", "mute your voice", "silence yourself")
        mute.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.MUTE_ASSISTANT, result.control)
            assertTrue(result.isExactMatch)
        }

        val unmute = listOf("unmute yourself", "unmute aura", "unmute assistant", "unmute your voice", "restore your voice")
        unmute.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.UNMUTE_ASSISTANT, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun exactCancelTaskCommands() {
        val phrases = listOf("cancel that", "cancel this", "cancel the task", "abort that", "abort this", "never mind", "forget it")
        phrases.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.CANCEL_TASK, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun exactStopListeningCommands() {
        val phrases = listOf("stop listening", "disable wake word", "turn off wake word", "turn wake word off", "go to sleep", "sleep mode")
        phrases.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.STOP_LISTENING, result.control)
            assertTrue(result.isExactMatch)
        }
    }

    @Test
    fun distinguishesAssistantVolumeFromSystemVolume() {
        // These should NOT match assistant volume controls
        val systemVolumePhrases = listOf("volume up", "volume down", "turn up the volume", "turn down the volume")
        systemVolumePhrases.forEach { phrase ->
            val result = VoicePriorityControlParser.parse(phrase)
            assertEquals(VoicePriorityControlParser.PriorityControl.NONE, result.control)
        }
    }

    @Test
    fun distinguishesTaskCancellationFromSpeechStop() {
        val result = VoicePriorityControlParser.parse("cancel that")
        assertEquals(VoicePriorityControlParser.PriorityControl.CANCEL_TASK, result.control)
        assertTrue(result.isExactMatch)

        // "stop" alone is speech stop, not task cancel
        val stopResult = VoicePriorityControlParser.parse("stop")
        assertEquals(VoicePriorityControlParser.PriorityControl.STOP_SPEECH, stopResult.control)
    }

    @Test
    fun prefixMatchingWithLowerConfidence() {
        val result = VoicePriorityControlParser.parse("please stop talking now")
        assertEquals(VoicePriorityControlParser.PriorityControl.STOP_SPEECH, result.control)
        assertFalse(result.isExactMatch)
        assertEquals(0.85f, result.confidence, 0.001f)
    }

    @Test
    fun wakeWordPrefixStripping() {
        val result = VoicePriorityControlParser.parse("Hey Aura, stop speaking")
        assertEquals(VoicePriorityControlParser.PriorityControl.STOP_SPEECH, result.control)
        assertTrue(result.isExactMatch)

        val result2 = VoicePriorityControlParser.parse("Aura, pause")
        assertEquals(VoicePriorityControlParser.PriorityControl.PAUSE_SPEECH, result2.control)
    }

    @Test
    fun politenessStripping() {
        val result = VoicePriorityControlParser.parse("please stop")
        assertEquals(VoicePriorityControlParser.PriorityControl.STOP_SPEECH, result.control)

        val result2 = VoicePriorityControlParser.parse("pause please")
        assertEquals(VoicePriorityControlParser.PriorityControl.PAUSE_SPEECH, result2.control)
    }

    @Test
    fun isPureControlDetection() {
        assertTrue(VoicePriorityControlParser.isPureControl("stop"))
        assertTrue(VoicePriorityControlParser.isPureControl("pause"))
        assertTrue(VoicePriorityControlParser.isPureControl("continue"))

        // These have additional content - not pure controls
        assertFalse(VoicePriorityControlParser.isPureControl("stop the music"))
        assertFalse(VoicePriorityControlParser.isPureControl("pause the video"))
        assertFalse(VoicePriorityControlParser.isPureControl("continue reading"))
    }

    @Test
    fun getSupportedControlsReturnsAllCategories() {
        val controls = VoicePriorityControlParser.getSupportedControls()
        assertEquals(12, controls.size) // 12 control types (excluding NONE)
        assertTrue(controls.containsKey(VoicePriorityControlParser.PriorityControl.STOP_SPEECH))
        assertTrue(controls.containsKey(VoicePriorityControlParser.PriorityControl.CANCEL_TASK))
    }
}
