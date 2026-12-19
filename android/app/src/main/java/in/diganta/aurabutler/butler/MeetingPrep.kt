package `in`.diganta.aurabutler.butler

import android.content.Context
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.MemoryItem
import `in`.diganta.aurabutler.model.ReminderItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Meeting and event preparation - creates pre-event briefings with attendee info,
 * relevant notes, action items from previous meetings, and context.
 */
object MeetingPrep {
    data class MeetingContext(
        val title: String,
        val time: String,
        val location: String?,
        val attendees: List<String>,
        val relatedNotes: List<String>,
        val previousActionItems: List<String>,
        val suggestedPrep: List<String>
    )

    /**
     * Generates a meeting preparation briefing for an upcoming event.
     * Searches memories and reminders for relevant context.
     */
    suspend fun generateMeetingPrep(
        context: Context,
        meetingTitle: String,
        meetingTimeEpochMs: Long,
        location: String? = null,
        attendees: List<String> = emptyList()
    ): MeetingContext = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()
        val reminders = store.loadRemindersBlocking()
        val now = System.currentTimeMillis()

        // Find related memories (by title keywords, attendees, location)
        val titleKeywords = meetingTitle.lowercase(Locale.ROOT).split(" ").filter { it.length > 3 }
        val relatedNotes = memories.filter { memory ->
            val lowerValue = memory.value.lowercase(Locale.ROOT)
            val lowerLabel = memory.label.lowercase(Locale.ROOT)
            titleKeywords.any { lowerValue.contains(it) || lowerLabel.contains(it) } ||
            attendees.any { attendee -> lowerValue.contains(attendee.lowercase(Locale.ROOT)) } ||
            (location != null && (lowerValue.contains(location.lowercase(Locale.ROOT)) || lowerLabel.contains(location.lowercase(Locale.ROOT))))
        }
            .sortedByDescending { it.createdAtEpochMs }
            .take(5)
            .map { "• ${formatTime(it.createdAtEpochMs)}: ${it.value.take(200)}" }

        // Find action items from previous meetings with similar title
        val previousActionItems = memories.filter { memory ->
            val lowerLabel = memory.label.lowercase(Locale.ROOT)
            lowerLabel.contains("action") || lowerLabel.contains("todo") || lowerLabel.contains("follow up")
        }
            .filter { memory ->
                titleKeywords.any { memory.value.lowercase(Locale.ROOT).contains(it) }
            }
            .sortedByDescending { it.createdAtEpochMs }
            .take(3)
            .map { "• ${it.value.take(200)}" }

        // Generate suggested prep
        val suggestedPrep = buildSuggestedPrep(meetingTitle, attendees, relatedNotes, previousActionItems)

        val meetingTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(meetingTimeEpochMs), ZoneId.systemDefault())
        val timeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d at h:mm a", Locale.getDefault())

        MeetingContext(
            title = meetingTitle,
            time = meetingTime.format(timeFormatter),
            location = location,
            attendees = attendees,
            relatedNotes = relatedNotes,
            previousActionItems = previousActionItems,
            suggestedPrep = suggestedPrep
        )
    }

    /**
     * Gets the next upcoming meeting from reminders.
     */
    suspend fun getNextMeeting(context: Context): MeetingContext? = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val reminders = store.loadRemindersBlocking()
        val now = System.currentTimeMillis()
        val meetingReminders = reminders
            .filter { it.triggerAtEpochMs > now }
            .filter { reminder ->
                val lower = reminder.title.lowercase(Locale.ROOT)
                lower.contains("meeting") || lower.contains("call") || lower.contains("appointment") ||
                lower.contains("interview") || lower.contains("standup") || lower.contains("sync")
            }
            .sortedBy { it.triggerAtEpochMs }
            .firstOrNull()

        meetingReminders?.let { reminder ->
            generateMeetingPrep(context, reminder.title, reminder.triggerAtEpochMs)
        }
    }

    private fun buildSuggestedPrep(
        title: String,
        attendees: List<String>,
        relatedNotes: List<String>,
        previousActionItems: List<String>
    ): List<String> {
        val suggestions = mutableListOf<String>()

        if (attendees.isNotEmpty()) {
            suggestions += "Review attendee list: ${attendees.joinToString(", ")}"
        }
        if (relatedNotes.isNotEmpty()) {
            suggestions += "Review ${relatedNotes.size} related note(s) from past conversations"
        }
        if (previousActionItems.isNotEmpty()) {
            suggestions += "Follow up on ${previousActionItems.size} previous action item(s)"
        }
        suggestions += "Prepare agenda or talking points"
        suggestions += "Check for any pre-read materials or documents"
        if (title.lowercase(Locale.ROOT).contains("interview")) {
            suggestions += "Review candidate resume and prepare questions"
        }
        if (title.lowercase(Locale.ROOT).contains("1:1") || title.lowercase(Locale.ROOT).contains("one on one")) {
            suggestions += "Prepare feedback and career discussion points"
        }

        return suggestions.take(5)
    }

    private fun formatTime(epochMs: Long): String {
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.systemDefault())
        return time.format(DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault()))
    }

    /**
     * Formats meeting prep for display.
     */
    fun formatForDisplay(context: MeetingContext): String {
        val sb = StringBuilder()
        sb.appendLine("📋 Meeting Prep: ${context.title}")
        sb.appendLine("⏰ ${context.time}")
        context.location?.let { sb.appendLine("📍 $it") }
        sb.appendLine("")

        if (context.attendees.isNotEmpty()) {
            sb.appendLine("👥 Attendees:")
            context.attendees.forEach { sb.appendLine("  • $it") }
            sb.appendLine("")
        }

        if (context.relatedNotes.isNotEmpty()) {
            sb.appendLine("📝 Related Notes:")
            context.relatedNotes.forEach { sb.appendLine(it) }
            sb.appendLine("")
        }

        if (context.previousActionItems.isNotEmpty()) {
            sb.appendLine("✅ Previous Action Items:")
            context.previousActionItems.forEach { sb.appendLine(it) }
            sb.appendLine("")
        }

        if (context.suggestedPrep.isNotEmpty()) {
            sb.appendLine("💡 Suggested Prep:")
            context.suggestedPrep.forEach { sb.appendLine("  • $it") }
        }

        return sb.toString().trim()
    }
}