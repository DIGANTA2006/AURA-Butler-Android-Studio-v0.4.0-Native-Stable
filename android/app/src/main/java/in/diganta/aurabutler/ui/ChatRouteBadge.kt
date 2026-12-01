package `in`.diganta.aurabutler.ui

import java.util.Locale

/** Formats a compact provider + latency label shown on AURA's chat bubbles. */
object ChatRouteBadge {
    fun format(provider: String, latencyMs: Long = 0L): String {
        val clean = provider.trim().lowercase(Locale.US)
        val label = when {
            clean.isEmpty() -> ""
            clean.contains("cosmos") -> "NVIDIA Â· Cosmos 3"
            clean.contains("page-elements") -> "NVIDIA Â· Page Elements"
            clean.contains("riva") || clean.contains("translate") -> "NVIDIA Â· Riva"
            clean.contains("nvidia") -> "NVIDIA Â· Nemotron"
            clean.contains("gemini-media") -> "Gemini Â· Multimodal"
            clean.contains("gemini") -> "Gemini"
            clean.contains("groq") -> "Groq"
            clean.contains("qwen-private-document") -> "Private Qwen Â· Doc"
            clean.contains("qwen") -> "Qwen"
            clean.contains("local") || clean.contains("offline") || clean.contains("device") -> "On-device"
            clean.contains("error") -> "Notice"
            else -> provider.trim().take(24)
        }
        if (label.isEmpty()) return ""
        return if (latencyMs >= 100L) {
            val sec = String.format(Locale.US, "%.1fs", latencyMs / 1000.0)
            "$label Â· $sec"
        } else {
            label
        }
    }
}