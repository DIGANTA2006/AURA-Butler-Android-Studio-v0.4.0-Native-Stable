package `in`.diganta.aurabutler.ui

import java.util.Locale

/** Formats a compact provider + latency label shown on AURA's chat bubbles. */
object ChatRouteBadge {
    fun format(provider: String, latencyMs: Long = 0L): String {
        val clean = provider.trim().lowercase(Locale.US)
        val label = when {
            clean.isEmpty() -> ""
            clean.contains("cosmos") -> "NVIDIA \u00B7 Cosmos 3"
            clean.contains("page-elements") -> "NVIDIA \u00B7 Page Elements"
            clean.contains("riva") || clean.contains("translate") -> "NVIDIA \u00B7 Riva"
            clean.contains("nvidia") -> "NVIDIA \u00B7 Nemotron"
            clean.contains("gemini-media") -> "Gemini \u00B7 Multimodal"
            clean.contains("gemini") -> "Gemini"
            clean.contains("groq") -> "Groq"
            clean.contains("qwen-private-document") -> "OpenAI-compat \u00B7 Doc"
            clean.contains("qwen") -> "OpenAI-compat"
            clean.contains("local") || clean.contains("offline") || clean.contains("device") -> "On-device"
            clean.contains("error") -> "Notice"
            else -> provider.trim().take(24)
        }
        if (label.isEmpty()) return ""
        return if (latencyMs >= 100L) {
            val sec = String.format(Locale.US, "%.1fs", latencyMs / 1000.0)
            "$label \u00B7 $sec"
        } else {
            label
        }
    }
}
