package `in`.diganta.aurabutler.voice

import java.util.Locale

/**
 * High-Priority Voice Control Parser - runs BEFORE general NLU.
 *
 * Handles dedicated admin voice controls that must take precedence over
 * all other command processing:
 * - stop, pause, wait, continue, resume
 * - repeat that
 * - speak faster, speak slower
 * - volume up, volume down
 * - mute yourself, unmute
 * - cancel that
 *
 * Distinguishes assistant TTS volume from OS volume.
 * Preserves resumable tasks on pause.
 */
object VoicePriorityControlParser {
    enum class PriorityControl {
        STOP_SPEECH,
        PAUSE_SPEECH,
        RESUME_SPEECH,
        REPEAT_LAST,
        SPEAK_FASTER,
        SPEAK_SLOWER,
        ASSISTANT_VOLUME_UP,
        ASSISTANT_VOLUME_DOWN,
        MUTE_ASSISTANT,
        UNMUTE_ASSISTANT,
        CANCEL_TASK,
        STOP_LISTENING,
        NONE
    }

    data class ParseResult(
        val control: PriorityControl,
        val confidence: Float,
        val matchedPhrase: String,
        val isExactMatch: Boolean
    )

    // Exact phrase matches (highest confidence)
    private val EXACT_STOP_SPEECH = setOf(
        "stop",
        "stop talking",
        "stop speaking",
        "be quiet",
        "cancel speech",
        "enough",
        "shut up"
    )

    private val EXACT_PAUSE_SPEECH = setOf(
        "pause",
        "pause speaking",
        "pause that",
        "wait",
        "hold on",
        "hold on a second"
    )

    private val EXACT_RESUME_SPEECH = setOf(
        "continue",
        "continue talking",
        "resume",
        "resume speaking",
        "carry on",
        "go ahead",
        "keep going"
    )

    private val EXACT_REPEAT = setOf(
        "repeat that",
        "repeat yourself",
        "say that again",
        "repeat the last answer",
        "repeat your last answer",
        "what did you say"
    )

    private val EXACT_SPEAK_FASTER = setOf(
        "speak faster",
        "talk faster",
        "aura speak faster",
        "assistant speak faster",
        "speed up your speech",
        "increase speech rate",
        "speak more quickly"
    )

    private val EXACT_SPEAK_SLOWER = setOf(
        "speak slower",
        "talk slower",
        "aura speak slower",
        "assistant speak slower",
        "slow down your speech",
        "decrease speech rate",
        "speak more slowly"
    )

    private val EXACT_ASSISTANT_VOLUME_UP = setOf(
        "assistant volume up",
        "voice volume up",
        "increase aura volume",
        "increase assistant volume",
        "increase your volume",
        "make your voice louder",
        "make yourself louder",
        "louder",
        "louder please",
        "turn up your voice"
    )

    private val EXACT_ASSISTANT_VOLUME_DOWN = setOf(
        "assistant volume down",
        "voice volume down",
        "decrease aura volume",
        "decrease assistant volume",
        "decrease your volume",
        "make your voice quieter",
        "make yourself quieter",
        "quieter",
        "quieter please",
        "turn down your voice"
    )

    private val EXACT_MUTE_ASSISTANT = setOf(
        "mute yourself",
        "mute aura",
        "mute assistant",
        "mute your voice",
        "silence yourself"
    )

    private val EXACT_UNMUTE_ASSISTANT = setOf(
        "unmute yourself",
        "unmute aura",
        "unmute assistant",
        "unmute your voice",
        "restore your voice"
    )

    private val EXACT_CANCEL_TASK = setOf(
        "cancel that",
        "cancel this",
        "cancel the task",
        "abort that",
        "abort this",
        "never mind",
        "forget it"
    )

    private val EXACT_STOP_LISTENING = setOf(
        "stop listening",
        "disable wake word",
        "turn off wake word",
        "turn wake word off",
        "go to sleep",
        "sleep mode"
    )

    // Prefix matches for fuzzy recognition (lower confidence)
    private val PREFIX_STOP_SPEECH = listOf("stop ", "quit ", "end ")
    private val PREFIX_PAUSE_SPEECH = listOf("pause ", "wait ")
    private val PREFIX_RESUME_SPEECH = listOf("continue ", "resume ", "carry on ")
    private val PREFIX_REPEAT = listOf("repeat ", "say again ")
    private val PREFIX_SPEAK_FASTER = listOf("speak faster", "talk faster", "speed up")
    private val PREFIX_SPEAK_SLOWER = listOf("speak slower", "talk slower", "slow down")
    // Require assistant/voice wording. Generic "volume up" and "turn up the volume"
    // belong to Android system-volume intent, not AURA's TTS volume.
    private val PREFIX_VOLUME_UP = listOf(
        "assistant volume up ", "voice volume up ", "increase aura volume ",
        "increase assistant volume ", "increase your volume ",
        "make your voice louder ", "make yourself louder ", "turn up your voice "
    )
    private val PREFIX_VOLUME_DOWN = listOf(
        "assistant volume down ", "voice volume down ", "decrease aura volume ",
        "decrease assistant volume ", "decrease your volume ",
        "make your voice quieter ", "make yourself quieter ", "turn down your voice "
    )
    private val PREFIX_MUTE = listOf("mute ")
    private val PREFIX_UNMUTE = listOf("unmute ")
    private val PREFIX_CANCEL = listOf("cancel ", "abort ", "never mind", "forget ")
    private val PREFIX_STOP_LISTENING = listOf("stop listening", "disable wake", "turn off wake", "go to sleep")

    /**
     * Parse transcript for high-priority voice controls.
     * Returns NONE if no control detected.
     */
    fun parse(rawTranscript: String): ParseResult {
        val phrase = normalize(rawTranscript)
        if (phrase.isBlank()) {
            return ParseResult(PriorityControl.NONE, 0f, "", false)
        }

        // Exact matches first (confidence 1.0)
        return when {
            phrase in EXACT_STOP_SPEECH -> ParseResult(PriorityControl.STOP_SPEECH, 1.0f, phrase, true)
            phrase in EXACT_PAUSE_SPEECH -> ParseResult(PriorityControl.PAUSE_SPEECH, 1.0f, phrase, true)
            phrase in EXACT_RESUME_SPEECH -> ParseResult(PriorityControl.RESUME_SPEECH, 1.0f, phrase, true)
            phrase in EXACT_REPEAT -> ParseResult(PriorityControl.REPEAT_LAST, 1.0f, phrase, true)
            phrase in EXACT_SPEAK_FASTER -> ParseResult(PriorityControl.SPEAK_FASTER, 1.0f, phrase, true)
            phrase in EXACT_SPEAK_SLOWER -> ParseResult(PriorityControl.SPEAK_SLOWER, 1.0f, phrase, true)
            phrase in EXACT_ASSISTANT_VOLUME_UP -> ParseResult(PriorityControl.ASSISTANT_VOLUME_UP, 1.0f, phrase, true)
            phrase in EXACT_ASSISTANT_VOLUME_DOWN -> ParseResult(PriorityControl.ASSISTANT_VOLUME_DOWN, 1.0f, phrase, true)
            phrase in EXACT_MUTE_ASSISTANT -> ParseResult(PriorityControl.MUTE_ASSISTANT, 1.0f, phrase, true)
            phrase in EXACT_UNMUTE_ASSISTANT -> ParseResult(PriorityControl.UNMUTE_ASSISTANT, 1.0f, phrase, true)
            phrase in EXACT_CANCEL_TASK -> ParseResult(PriorityControl.CANCEL_TASK, 1.0f, phrase, true)
            phrase in EXACT_STOP_LISTENING -> ParseResult(PriorityControl.STOP_LISTENING, 1.0f, phrase, true)

            // Prefix matches (confidence 0.85)
            else -> {
                val prefixMatch = findPrefixMatch(phrase)
                if (prefixMatch != null) {
                    ParseResult(prefixMatch, 0.85f, phrase, false)
                } else {
                    ParseResult(PriorityControl.NONE, 0f, phrase, false)
                }
            }
        }
    }

    private fun findPrefixMatch(phrase: String): PriorityControl? {
        return when {
            PREFIX_STOP_SPEECH.any { phrase.startsWith(it) } -> PriorityControl.STOP_SPEECH
            PREFIX_PAUSE_SPEECH.any { phrase.startsWith(it) } -> PriorityControl.PAUSE_SPEECH
            PREFIX_RESUME_SPEECH.any { phrase.startsWith(it) } -> PriorityControl.RESUME_SPEECH
            PREFIX_REPEAT.any { phrase.startsWith(it) } -> PriorityControl.REPEAT_LAST
            PREFIX_SPEAK_FASTER.any { phrase.startsWith(it) } -> PriorityControl.SPEAK_FASTER
            PREFIX_SPEAK_SLOWER.any { phrase.startsWith(it) } -> PriorityControl.SPEAK_SLOWER
            PREFIX_VOLUME_UP.any { phrase.startsWith(it) } -> PriorityControl.ASSISTANT_VOLUME_UP
            PREFIX_VOLUME_DOWN.any { phrase.startsWith(it) } -> PriorityControl.ASSISTANT_VOLUME_DOWN
            PREFIX_MUTE.any { phrase.startsWith(it) } -> PriorityControl.MUTE_ASSISTANT
            PREFIX_UNMUTE.any { phrase.startsWith(it) } -> PriorityControl.UNMUTE_ASSISTANT
            PREFIX_CANCEL.any { phrase.startsWith(it) } -> PriorityControl.CANCEL_TASK
            PREFIX_STOP_LISTENING.any { phrase.startsWith(it) } -> PriorityControl.STOP_LISTENING
            else -> null
        }
    }

    /**
     * Check if a transcript contains ONLY a priority control (no additional content).
     * Used to distinguish "stop" (control) from "stop the music" (command).
     */
    fun isPureControl(rawTranscript: String): Boolean {
        val result = parse(rawTranscript)
        return result.control != PriorityControl.NONE && result.isExactMatch
    }

    /**
     * Normalize transcript for matching: lowercase, trim, remove wake words and politeness.
     */
    private fun normalize(raw: String): String {
        val tokens = raw.lowercase(Locale.ROOT)
            .split(Regex("\\s+"))
            .map { token -> token.trim { character -> !character.isLetterOrDigit() } }
            .filter(String::isNotBlank)
            .toMutableList()

        // Remove wake word prefixes
        if (tokens.size >= 2 && tokens[0] == "hey" &&
            tokens[1] in setOf("aura", "ora", "aurah")
        ) {
            repeat(2) { tokens.removeAt(0) }
        } else if (tokens.firstOrNull()?.let { it in setOf("aura", "ora", "aurah") } == true) {
            tokens.removeAt(0)
        }

        // Remove politeness markers
        while (tokens.firstOrNull()?.let { it in setOf("please", "kindly") } == true) {
            tokens.removeAt(0)
        }
        while (tokens.lastOrNull()?.let { it == "please" || it == "kindly" } == true) {
            tokens.removeAt(tokens.lastIndex)
        }

        return tokens.joinToString(" ")
    }

    /** Get all supported control phrases for UI/help display */
    fun getSupportedControls(): Map<PriorityControl, List<String>> = mapOf(
        PriorityControl.STOP_SPEECH to EXACT_STOP_SPEECH.toList(),
        PriorityControl.PAUSE_SPEECH to EXACT_PAUSE_SPEECH.toList(),
        PriorityControl.RESUME_SPEECH to EXACT_RESUME_SPEECH.toList(),
        PriorityControl.REPEAT_LAST to EXACT_REPEAT.toList(),
        PriorityControl.SPEAK_FASTER to EXACT_SPEAK_FASTER.toList(),
        PriorityControl.SPEAK_SLOWER to EXACT_SPEAK_SLOWER.toList(),
        PriorityControl.ASSISTANT_VOLUME_UP to EXACT_ASSISTANT_VOLUME_UP.toList(),
        PriorityControl.ASSISTANT_VOLUME_DOWN to EXACT_ASSISTANT_VOLUME_DOWN.toList(),
        PriorityControl.MUTE_ASSISTANT to EXACT_MUTE_ASSISTANT.toList(),
        PriorityControl.UNMUTE_ASSISTANT to EXACT_UNMUTE_ASSISTANT.toList(),
        PriorityControl.CANCEL_TASK to EXACT_CANCEL_TASK.toList(),
        PriorityControl.STOP_LISTENING to EXACT_STOP_LISTENING.toList()
    )
}
