package `in`.diganta.aurabutler.data

import java.util.Locale

/** Pure task-detection helpers for AURA's unified chat media router (no Android APIs). */
object ChatMediaAutoRouter {
    private val LAYOUT_KEYWORDS = listOf(
        "table", "tables", "chart", "charts", "graph", "layout", "invoice",
        "receipt", "bill", "form", "spreadsheet", "column", "columns",
        "document", "page elements", "extract data", "parse", "marksheet", "timetable"
    )

    /** Returns true when an attached image prompt asks for structured document/table/chart extraction. */
    fun shouldScanPageElements(prompt: String): Boolean {
        val lower = prompt.trim().lowercase(Locale.US)
        if (lower.isEmpty()) return false
        return LAYOUT_KEYWORDS.any { keyword -> lower.contains(keyword) }
    }
}