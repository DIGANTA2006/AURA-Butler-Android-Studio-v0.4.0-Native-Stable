package `in`.diganta.aurabutler.voice

import `in`.diganta.aurabutler.runtime.AuraRuntimeState
import `in`.diganta.aurabutler.runtime.AuraRuntimeStateMachine
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * Intelligent Command Completeness & Validation (Cases A–F per voice+instruction.md).
 *
 * Evaluates ASR confidence, speaker confidence, intent confidence, completeness, and context.
 * - Case A: Wait/ask completion on unfinished commands ("AURA open...")
 * - Case B: Ask clarification on ambiguous commands ("Turn it up" when idle)
 * - Case C: Resolve contextual follow-ups ("Make it louder" while speaking)
 * - Case D: Reject unclear transcripts rather than guessing
 * - Case E: Silently ignore unauthorized speakers/TV/fan/keyboard noise
 * - Case F: Accept complete, confident commands for execution
 */
class CommandCompletenessValidator(
    private val stateMachine: AuraRuntimeStateMachine,
    private val ownerVoiceGuard: OwnerVoiceGuard,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO)
) {
    private val lock = Any()
    private val lastContext = AtomicReference<ValidationContext?>(null)

    data class ValidationContext(
        val lastAssistantAction: String? = null,
        val lastAssistantTarget: String? = null,
        val lastIntent: String? = null,
        val isSpeaking: Boolean = false,
        val timestampMs: Long = System.currentTimeMillis()
    )

    data class ValidationResult(
        val decision: Decision,
        val reason: String,
        val suggestedClarification: String? = null,
        val completedCommand: String? = null,
        val confidence: Float = 0f
    ) {
        enum class Decision {
            ACCEPT,           // Case F: Complete, confident command
            WAIT_COMPLETION,  // Case A: Unfinished command, wait for more
            ASK_CLARIFICATION, // Case B: Ambiguous, need clarification
            RESOLVE_CONTEXTUAL, // Case C: Contextual follow-up, resolve from context
            REJECT_UNCLEAR,   // Case D: Unclear transcript, reject
            IGNORE_NOISE      // Case E: Unauthorized/background noise
        }
    }

    /** Validate a transcript against current context and confidence scores */
    fun validate(
        transcript: String,
        asrConfidence: Float = 1.0f,
        speakerConfidence: Float = 1.0f,
        intentConfidence: Float = 1.0f,
        isOwnerVerified: Boolean = true
    ): ValidationResult {
        return synchronized(lock) {
            val context = lastContext.get() ?: ValidationContext()
            val normalized = transcript.trim().lowercase()

            // Case E: Silently ignore unauthorized speakers/TV/fan/keyboard noise
            if (!isOwnerVerified && speakerConfidence < 0.7f) {
                Log.d(TAG, "Ignoring unauthorized speaker: confidence=$speakerConfidence")
                return ValidationResult(
                    decision = ValidationResult.Decision.IGNORE_NOISE,
                    reason = "Unauthorized speaker or low speaker confidence",
                    confidence = speakerConfidence
                )
            }

            // Case D: Reject unclear transcripts (low ASR confidence)
            if (asrConfidence < 0.4f) {
                Log.d(TAG, "Rejecting unclear transcript: asrConfidence=$asrConfidence")
                return ValidationResult(
                    decision = ValidationResult.Decision.REJECT_UNCLEAR,
                    reason = "Transcript unclear (low ASR confidence)",
                    confidence = asrConfidence
                )
            }

            // Case A: Wait/ask completion on obviously unfinished commands
            val incompleteResult = checkIncompleteCommand(normalized)
            if (incompleteResult != null) {
                return incompleteResult
            }

            // Case C: Resolve contextual follow-ups (e.g., "Make it louder" while speaking)
            if (context.isSpeaking && isContextualFollowUp(normalized)) {
                val resolved = resolveContextualCommand(normalized, context)
                if (resolved != null) {
                    Log.i(TAG, "Resolved contextual follow-up: '$normalized' -> '$resolved'")
                    return ValidationResult(
                        decision = ValidationResult.Decision.RESOLVE_CONTEXTUAL,
                        reason = "Contextual follow-up resolved from speaking context",
                        completedCommand = resolved,
                        confidence = (intentConfidence + speakerConfidence) / 2
                    )
                }
            }

            // Case B: Ask clarification on ambiguous commands when idle
            if (!context.isSpeaking && isAmbiguousCommand(normalized)) {
                val clarification = generateClarification(normalized, context)
                Log.d(TAG, "Ambiguous command needs clarification: '$normalized'")
                return ValidationResult(
                    decision = ValidationResult.Decision.ASK_CLARIFICATION,
                    reason = "Ambiguous command requires clarification",
                    suggestedClarification = clarification,
                    confidence = intentConfidence
                )
            }

            // Case F: Accept complete, confident commands
            val overallConfidence = (asrConfidence + speakerConfidence + intentConfidence) / 3
            if (overallConfidence >= 0.6f) {
                Log.i(TAG, "Accepting complete command: '$normalized' (confidence=$overallConfidence)")
                return ValidationResult(
                    decision = ValidationResult.Decision.ACCEPT,
                    reason = "Complete command with sufficient confidence",
                    completedCommand = transcript,
                    confidence = overallConfidence
                )
            }

            // Borderline: ask for clarification
            return ValidationResult(
                decision = ValidationResult.Decision.ASK_CLARIFICATION,
                reason = "Command confidence below threshold",
                suggestedClarification = "Could you please repeat that more clearly?",
                confidence = overallConfidence
            )
        }
    }

    /** Update context after assistant speaks/acts */
    fun updateContext(action: String?, target: String?, intent: String?, isSpeaking: Boolean) {
        val context = ValidationContext(
            lastAssistantAction = action,
            lastAssistantTarget = target,
            lastIntent = intent,
            isSpeaking = isSpeaking,
            timestampMs = System.currentTimeMillis()
        )
        lastContext.set(context)
    }

    /** Clear context (e.g., on session timeout) */
    fun clearContext() {
        lastContext.set(null)
    }

    private fun checkIncompleteCommand(normalized: String): ValidationResult? {
        // Patterns indicating obviously unfinished commands
        val incompletePatterns = listOf(
            // Trailing prepositions/conjunctions
            Regex("""^(open|launch|start|play|call|message|text|email|search|find|show|set|turn|adjust|change|increase|decrease|volume|brightness)\s*$"""),
            Regex("""^(open|launch|start|play|call|message|text|email|search|find|show|set|turn|adjust|change|increase|decrease)\s+(the|a|an|my|your)\s*$"""),
            Regex("""^(set|change|adjust)\s+(volume|brightness|timer|alarm|reminder)\s+(to|for|at)\s*$"""),
            Regex("""^(play|open)\s+(music|song|video|app|application)\s*$"""),
            Regex("""^(call|message|text|email)\s+(my|the)\s*$"""),
            Regex("""^(search|find|look\s+up)\s+(for\s+)?$"""),
            Regex("""^(remind\s+me\s+to|set\s+a\s+(timer|alarm|reminder)\s+for)\s*$"""),
            // Trailing "to" without infinitive
            Regex("""\bto\s*$"""),
            // Trailing "for" without object
            Regex("""\bfor\s*$"""),
            // Bare action verbs with no object
            Regex("""^(open|close|start|stop|play|pause|resume|mute|unmute)\s*$""")
        )

        for (pattern in incompletePatterns) {
            if (pattern.matches(normalized)) {
                return ValidationResult(
                    decision = ValidationResult.Decision.WAIT_COMPLETION,
                    reason = "Command appears incomplete - waiting for completion",
                    suggestedClarification = "What would you like me to $normalized?",
                    confidence = 0.3f
                )
            }
        }
        return null
    }

    private fun isContextualFollowUp(normalized: String): Boolean {
        val contextualPatterns = listOf(
            Regex("""^(make|turn|set|change|adjust|increase|decrease)\s+(it|that|the\s+(volume|brightness|speed|rate))\s*(louder|quieter|faster|slower|higher|lower|up|down)"""),
            Regex("""^(volume|brightness|speed|rate)\s+(up|down|higher|lower|louder|quieter|faster|slower)"""),
            Regex("""^(repeat|say\s+that\s+again|say\s+it\s+again)"""),
            Regex("""^(skip|next|previous|back|forward)"""),
            Regex("""^(stop|pause|wait|hold\s+on)"""),
            Regex("""^(continue|resume|go\s+on)"""),
            Regex("""^(what|who|when|where|why|how)\s+(was|is|did)\s+(that|it)"""),
            Regex("""^(explain|tell\s+me\s+more|more\s+detail)""")
        )
        return contextualPatterns.any { it.matches(normalized) }
    }

    private fun resolveContextualCommand(normalized: String, context: ValidationContext): String? {
        val action = context.lastAssistantAction ?: return null
        val target = context.lastAssistantTarget ?: return null

        return when {
            normalized.matches(Regex("""^(make|turn|set|change|adjust|increase|decrease)\s+(it|that|the\s+volume)\s*(louder|up|higher)""")) ->
                "$action $target volume up"
            normalized.matches(Regex("""^(make|turn|set|change|adjust|increase|decrease)\s+(it|that|the\s+volume)\s*(quieter|down|lower)""")) ->
                "$action $target volume down"
            normalized.matches(Regex("""^(make|turn|set|change|adjust|increase|decrease)\s+(it|that|the\s+brightness)\s*(brighter|up|higher)""")) ->
                "$action $target brightness up"
            normalized.matches(Regex("""^(make|turn|set|change|adjust|increase|decrease)\s+(it|that|the\s+brightness)\s*(dimmer|down|lower)""")) ->
                "$action $target brightness down"
            normalized.matches(Regex("""^(make|turn|set|change|adjust|increase|decrease)\s+(it|that|the\s+speed|rate)\s*(faster|up)""")) ->
                "$action $target speed faster"
            normalized.matches(Regex("""^(make|turn|set|change|adjust|increase|decrease)\s+(it|that|the\s+speed|rate)\s*(slower|down)""")) ->
                "$action $target speed slower"
            normalized.matches(Regex("""^(repeat|say\s+that\s+again|say\s+it\s+again)""")) ->
                "repeat last response"
            normalized.matches(Regex("""^(skip|next)""")) ->
                "skip $target"
            normalized.matches(Regex("""^(previous|back)""")) ->
                "previous $target"
            normalized.matches(Regex("""^(stop|pause|wait|hold\s+on)""")) ->
                "pause $action $target"
            normalized.matches(Regex("""^(continue|resume|go\s+on)""")) ->
                "resume $action $target"
            normalized.matches(Regex("""^(what|who|when|where|why|how)\s+(was|is|did)\s+(that|it)""")) ->
                "explain $target"
            normalized.matches(Regex("""^(explain|tell\s+me\s+more|more\s+detail)""")) ->
                "explain $target in detail"
            else -> null
        }
    }

    private fun isAmbiguousCommand(normalized: String): Boolean {
        val ambiguousPatterns = listOf(
            Regex("""^(turn|set|change|adjust)\s+(it|that|up|down|on|off)\s*$"""),
            Regex("""^(volume|brightness)\s+(up|down)\s*$"""),
            Regex("""^(open|close|start|stop)\s+(it|that)\s*$"""),
            Regex("""^(play|pause)\s+(it|that)\s*$"""),
            Regex("""^(call|message|text)\s+(them|him|her)\s*$""")
        )
        return ambiguousPatterns.any { it.matches(normalized) }
    }

    private fun generateClarification(normalized: String, context: ValidationContext): String {
        return when {
            normalized.matches(Regex("""^(turn|set|change|adjust)\s+(it|that|up|down|on|off)\s*$""")) ->
                "What would you like me to adjust?"
            normalized.matches(Regex("""^(volume|brightness)\s+(up|down)\s*$""")) ->
                "Which device or app should I adjust the ${normalized.split(" ")[0]} for?"
            normalized.matches(Regex("""^(open|close|start|stop)\s+(it|that)\s*$""")) ->
                "What should I ${normalized.split(" ")[0]}?"
            normalized.matches(Regex("""^(play|pause)\s+(it|that)\s*$""")) ->
                "What should I ${normalized.split(" ")[0]}?"
            normalized.matches(Regex("""^(call|message|text)\s+(them|him|her)\s*$""")) ->
                "Who should I ${normalized.split(" ")[0]}?"
            else -> "Could you please clarify what you'd like me to do?"
        }
    }

    companion object {
        private const val TAG = "AuraCommandValidator"
    }
}
