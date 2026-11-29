package `in`.diganta.aurabutler.files

import java.util.Locale

/** Pure size and input rules for the file tools. No Android APIs, so they are easy to unit test. */
object FileMath {
    const val KB = 1024L
    const val MB = 1024L * 1024L
    const val MIN_TARGET_BYTES = 10L * KB
    const val MAX_TARGET_BYTES = 50L * MB

    /** Parses "200" as KB, or "2" as MB, into bytes. Returns null for anything that is not a positive number. */
    fun parseTargetBytes(amount: String, inMegabytes: Boolean): Long? {
        val value = amount.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (value.isNaN() || value <= 0.0) return null
        val unit = if (inMegabytes) MB else KB
        return (value * unit).toLong()
    }

    fun isValidTarget(bytes: Long): Boolean = bytes in MIN_TARGET_BYTES..MAX_TARGET_BYTES

    /** Percent of the original size, 10 to 100. */
    fun parsePercent(text: String): Int? {
        val value = text.trim().toIntOrNull() ?: return null
        return if (value in 10..100) value else null
    }

    fun sizeLabel(bytes: Long): String = when {
        bytes >= MB -> String.format(Locale.US, "%.2f MB", bytes.toDouble() / MB)
        bytes >= KB -> String.format(Locale.US, "%.1f KB", bytes.toDouble() / KB)
        else -> "$bytes bytes"
    }

    /** Short form for file names: 200KB or 2MB. */
    fun fileSuffix(bytes: Long): String = if (bytes >= MB) "${bytes / MB}MB" else "${bytes / KB}KB"
}