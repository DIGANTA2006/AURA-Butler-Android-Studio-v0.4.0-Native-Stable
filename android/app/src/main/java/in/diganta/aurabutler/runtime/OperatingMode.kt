package `in`.diganta.aurabutler.runtime

import `in`.diganta.aurabutler.model.ButlerSettings

/**
 * AURA Operating Mode — determines which trust boundaries are active.
 *
 * - DEVICE_ONLY: Zero network calls. All work runs on-device (wake-word, Whisper, Piper,
 *   local commands, encrypted memory, reminders, weather, keyless news). Never blocked by
 *   StudentBudgetGuard or cloud quotas.
 * - PRIVATE_CLOUD: Authenticated calls to owner's configured direct API endpoints (NVIDIA Nemotron,
 *   NVIDIA vision/research, OpenAI-compatible). Subject to provider budgets and rate limits.
 * - PUBLIC_CLOUD: Explicitly authorized external model APIs (Gemini, Groq, OpenAI).
 *   Requires per-provider API keys and user consent.
 * - AUTOMATIC: Policy-driven selection. Prefers DEVICE_ONLY for local capabilities, escalates
 *   to PRIVATE_CLOUD for reasoning/vision/research, then PUBLIC_CLOUD only with explicit consent.
 */
enum class OperatingMode(val wireName: String) {
    DEVICE_ONLY("device_only"),
    PRIVATE_CLOUD("private_cloud"),
    PUBLIC_CLOUD("public_cloud"),
    AUTOMATIC("automatic");

    companion object {
        fun fromWireName(value: String): OperatingMode =
            entries.firstOrNull { it.wireName == value } ?: AUTOMATIC

        /** Safe migration from legacy "local" string used in v0.17.x settings. */
        fun fromLegacy(value: String?): OperatingMode = when (value?.lowercase()) {
            "local", "device_only" -> DEVICE_ONLY
            "private", "private_cloud" -> PRIVATE_CLOUD
            "public", "public_cloud" -> PUBLIC_CLOUD
            "automatic", "auto" -> AUTOMATIC
            else -> AUTOMATIC
        }
    }
}

/**
 * Execution Mode — finer-grained control for a single request/turn.
 * Used by the orchestrator to decide routing without changing the global OperatingMode.
 */
enum class ExecutionMode(val wireName: String) {
    LOCAL_ONLY("local_only"),
    PRIVATE_CLOUD("private_cloud"),
    PUBLIC_CLOUD("public_cloud"),
    AUTO("auto");

    companion object {
        fun fromWireName(value: String): ExecutionMode =
            entries.firstOrNull { it.wireName == value } ?: AUTO
    }
}

/**
 * Policy resolver that maps (OperatingMode, request traits) -> ExecutionMode.
 * Pure function, no side effects, fully testable.
 */
object ExecutionPolicy {
    data class RequestTraits(
        val requiresReasoning: Boolean = false,
        val requiresVision: Boolean = false,
        val requiresResearch: Boolean = false,
        val requiresExternalKnowledge: Boolean = false,
        val userExplicitlyRequestedCloud: Boolean = false
    )

    fun resolve(mode: OperatingMode, traits: RequestTraits, settings: ButlerSettings): ExecutionMode = when (mode) {
        OperatingMode.DEVICE_ONLY -> ExecutionMode.LOCAL_ONLY
        OperatingMode.PRIVATE_CLOUD -> when {
            traits.requiresVision || traits.requiresResearch -> ExecutionMode.PRIVATE_CLOUD
            traits.requiresReasoning -> ExecutionMode.PRIVATE_CLOUD
            else -> ExecutionMode.LOCAL_ONLY
        }
        OperatingMode.PUBLIC_CLOUD -> when {
            traits.userExplicitlyRequestedCloud -> ExecutionMode.PUBLIC_CLOUD
            traits.requiresReasoning -> ExecutionMode.PUBLIC_CLOUD
            else -> ExecutionMode.LOCAL_ONLY
        }
        OperatingMode.AUTOMATIC -> when {
            traits.userExplicitlyRequestedCloud && settings.allowPublicAiFallback -> ExecutionMode.PUBLIC_CLOUD
            traits.requiresVision || traits.requiresResearch -> ExecutionMode.PRIVATE_CLOUD
            traits.requiresReasoning -> ExecutionMode.PRIVATE_CLOUD
            traits.requiresExternalKnowledge -> ExecutionMode.PRIVATE_CLOUD
            else -> ExecutionMode.LOCAL_ONLY
        }
    }
}
