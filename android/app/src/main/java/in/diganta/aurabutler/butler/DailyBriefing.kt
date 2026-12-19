package `in`.diganta.aurabutler.butler

import android.content.Context
import `in`.diganta.aurabutler.data.KeylessLiveInfoProvider
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.ButlerSettings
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
 * Daily briefing generator - creates morning/evening summaries with weather,
 * calendar events, reminders, news, and personal memories.
 */
object DailyBriefing {
    private const val MORNING_HOUR_START = 5
    private const val MORNING_HOUR_END = 11
    private const val EVENING_HOUR_START = 17
    private const val EVENING_HOUR_END = 22

    enum class BriefingType(val label: String) {
        MORNING("Good morning"),
        EVENING("Good evening"),
        CUSTOM("Briefing")
    }

    data class BriefingContent(
        val greeting: String,
        val timeSummary: String,
        val weather: String?,
        val calendarEvents: List<String>,
        val reminders: List<String>,
        val newsHeadlines: List<String>,
        val memoryNudge: String?,
        val suggestion: String?
    )

    /**
     * Determines if it's morning or evening briefing time based on current hour.
     */
    fun getCurrentBriefingType(): BriefingType {
        val hour = LocalDateTime.now().hour
        return when {
            hour in MORNING_HOUR_START..MORNING_HOUR_END -> BriefingType.MORNING
            hour in EVENING_HOUR_START..EVENING_HOUR_END -> BriefingType.EVENING
            else -> BriefingType.CUSTOM
        }
    }

    /**
     * Generates a complete daily briefing using local data and optional AI enhancement.
     */
    suspend fun generateBriefing(
        context: Context,
        settings: ButlerSettings,
        briefingType: BriefingType = getCurrentBriefingType()
    ): BriefingContent = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val liveInfo = KeylessLiveInfoProvider(context)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val localTime = LocalDateTime.ofInstant(now, zone)
        val timeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d, h:mm a", Locale.getDefault())

        // Greeting based on time and settings
        val greeting = buildGreeting(settings, briefingType, localTime)

        // Weather
        val weather = try {
            liveInfo.weather(settings)
        } catch (_: Exception) {
            null
        }

        // Calendar events (from reminders with dates)
        val reminders = store.loadRemindersBlocking()
        val todayReminders = reminders.filter { reminder ->
            val reminderTime = Instant.ofEpochMilli(reminder.triggerAtEpochMs)
            val reminderLocal = LocalDateTime.ofInstant(reminderTime, zone)
            reminderLocal.toLocalDate() == localTime.toLocalDate()
        }
        val calendarEvents = todayReminders.map { "• ${formatReminderTime(it, zone)}: ${it.title}" }

        // Upcoming reminders (next 3)
        val upcomingReminders = reminders
            .filter { it.triggerAtEpochMs > System.currentTimeMillis() }
            .sortedBy { it.triggerAtEpochMs }
            .take(3)
            .map { "• ${formatReminderTime(it, zone)}: ${it.title}" }

        // News headlines (keyless)
        val newsHeadlines = try {
            liveInfo.headlines(limit = 3).map { "• $it" }
        } catch (_: Exception) {
            emptyList()
        }

        // Memory nudge - resurface a relevant memory
        val memoryNudge = pickMemoryNudge(store.loadMemoriesBlocking(), localTime)

        // Contextual suggestion
        val suggestion = generateContextualSuggestion(settings, localTime, todayReminders.size)

        BriefingContent(
            greeting = greeting,
            timeSummary = localTime.format(timeFormatter),
            weather = weather,
            calendarEvents = calendarEvents,
            reminders = upcomingReminders,
            newsHeadlines = newsHeadlines,
            memoryNudge = memoryNudge,
            suggestion = suggestion
        )
    }

    private fun buildGreeting(settings: ButlerSettings, type: BriefingType, time: LocalDateTime): String {
        val name = settings.formOfAddress
        val hour = time.hour
        val timeGreeting = when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
        return "${type.label}, $name. $timeGreeting — it's ${time.format(DateTimeFormatter.ofPattern("h:mm a"))}."
    }

    private fun formatReminderTime(reminder: ReminderItem, zone: ZoneId): String {
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(reminder.triggerAtEpochMs), zone)
        return time.format(DateTimeFormatter.ofPattern("h:mm a"))
    }

    private fun pickMemoryNudge(memories: List<MemoryItem>, time: LocalDateTime): String? {
        if (memories.isEmpty()) return null
        val hour = time.hour
        // Pick memories relevant to time of day
        val relevant = memories.filter { memory ->
            val label = memory.label.lowercase()
            when {
                hour < 12 -> label.contains("morning") || label.contains("breakfast") || label.contains("coffee") || label.contains("routine")
                hour < 17 -> label.contains("lunch") || label.contains("meeting") || label.contains("work") || label.contains("project")
                else -> label.contains("evening") || label.contains("dinner") || label.contains("relax") || label.contains("family")
            }
        }
        val pick = (relevant.ifEmpty { memories }).shuffled().firstOrNull()
        return pick?.let { "💭 Remember: ${it.value}" }
    }

    private fun generateContextualSuggestion(
        settings: ButlerSettings,
        time: LocalDateTime,
        todayReminderCount: Int
    ): String? {
        val hour = time.hour
        return when {
            hour < 9 && todayReminderCount > 0 -> "You have $todayReminderCount reminder(s) today. Want me to read them?"
            hour < 12 -> "Good time for focused work. Shall I set a focus timer?"
            hour < 14 -> "Lunch time approaching. Any restaurant preferences?"
            hour < 17 && todayReminderCount > 0 -> "Afternoon reminders pending. Need help preparing?"
            hour < 20 -> "Evening winding down. Want a summary of what you accomplished?"
            else -> null
        }
    }

    /**
     * Formats the briefing for display or speech.
     */
    fun formatForDisplay(content: BriefingContent): String {
        val sb = StringBuilder()
        sb.appendLine(content.greeting)
        sb.appendLine(content.timeSummary)
        sb.appendLine("")
        content.weather?.let {
            sb.appendLine("🌤️ $it")
            sb.appendLine("")
        }
        if (content.calendarEvents.isNotEmpty()) {
            sb.appendLine("📅 Today:")
            content.calendarEvents.forEach { sb.appendLine(it) }
            sb.appendLine("")
        }
        if (content.reminders.isNotEmpty()) {
            sb.appendLine("⏰ Upcoming:")
            content.reminders.forEach { sb.appendLine(it) }
            sb.appendLine("")
        }
        if (content.newsHeadlines.isNotEmpty()) {
            sb.appendLine("📰 Headlines:")
            content.newsHeadlines.forEach { sb.appendLine(it) }
            sb.appendLine("")
        }
        content.memoryNudge?.let {
            sb.appendLine(it)
            sb.appendLine("")
        }
        content.suggestion?.let {
            sb.appendLine("💡 $it")
        }
        return sb.toString().trim()
    }

    /**
     * Formats the briefing for speech (shorter, more conversational).
     */
    fun formatForSpeech(content: BriefingContent): String {
        val sb = StringBuilder()
        sb.append(content.greeting).append(". ")
        content.weather?.let { sb.append("Weather: $it. ") }
        if (content.calendarEvents.isNotEmpty()) {
            sb.append("You have ${content.calendarEvents.size} item(s) today. ")
        }
        if (content.reminders.isNotEmpty()) {
            sb.append("Next up: ${content.reminders.first().removePrefix("• ")}. ")
        }
        content.suggestion?.let { sb.append("$it. ") }
        return sb.toString().trim()
    }
}