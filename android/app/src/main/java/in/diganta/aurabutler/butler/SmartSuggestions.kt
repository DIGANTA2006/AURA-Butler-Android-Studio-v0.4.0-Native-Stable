package `in`.diganta.aurabutler.butler

import android.content.Context
import `in`.diganta.aurabutler.data.KeylessLiveInfoProvider
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.ButlerSettings
import `in`.diganta.aurabutler.model.MemoryItem
import `in`.diganta.aurabutler.model.ReminderItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * Smart contextual suggestions - time/location/activity-based proactive recommendations.
 * Integrates with the existing ProactiveEngine for seamless suggestions.
 */
object SmartSuggestions {
    data class Suggestion(
        val id: String,
        val title: String,
        val description: String,
        val action: String, // Action to take when accepted
        val priority: Int, // 1=high, 2=medium, 3=low
        val category: Category
    )

    enum class Category(val icon: String) {
        WEATHER("🌤️"),
        TIME_BASED("⏰"),
        LOCATION("📍"),
        HEALTH("🏥"),
        PRODUCTIVITY("💼"),
        SOCIAL("👥"),
        FINANCE("💰"),
        TRAVEL("✈️")
    }

    /**
     * Generates contextual suggestions based on time, location, weather, and user patterns.
     */
    suspend fun generateSuggestions(
        context: Context,
        settings: ButlerSettings,
        currentLocation: String? = null
    ): List<Suggestion> = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val liveInfo = KeylessLiveInfoProvider(context)
        val now = LocalDateTime.now(ZoneId.systemDefault())
        val hour = now.hour
        val suggestions = mutableListOf<Suggestion>()
        var idCounter = 0

        fun addSuggestion(title: String, description: String, action: String, priority: Int, category: Category) {
            suggestions += Suggestion(
                id = "suggestion_${idCounter++}",
                title = title,
                description = description,
                action = action,
                priority = priority,
                category = category
            )
        }

        // Weather-based suggestions
        try {
            val weather = liveInfo.weather(settings)
            val lower = weather.lowercase(Locale.ROOT)
            if (lower.contains("rain") || lower.contains("storm") || lower.contains("shower") || lower.contains("drizzle")) {
                addSuggestion(
                    "Rain expected",
                    "Weather shows rain: $weather",
                    "Remind me to take an umbrella when I leave",
                    1,
                    Category.WEATHER
                )
            }
            if (lower.contains("hot") || lower.contains("heat") || lower.contains("°c") || lower.contains("°f")) {
                // Try to extract temperature
                val tempMatch = Regex("(\\d+)\\s*°[cf]").find(weather)
                tempMatch?.let { match ->
                    val temp = match.groupValues[1].toIntOrNull() ?: 0
                    if ((lower.contains("°c") && temp > 30) || (lower.contains("°f") && temp > 86)) {
                        addSuggestion(
                            "Heat advisory",
                            "Temperature is high: $weather",
                            "Set a reminder to stay hydrated",
                            2,
                            Category.HEALTH
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Weather unavailable, skip
        }

        // Time-based suggestions
        when {
            hour in 6..8 -> {
                addSuggestion(
                    "Morning routine",
                    "Good time for a quick planning session",
                    "Show my daily briefing",
                    2,
                    Category.TIME_BASED
                )
            }
            hour in 9..11 -> {
                addSuggestion(
                    "Focus time",
                    "Prime hours for deep work",
                    "Set a 90-minute focus timer",
                    2,
                    Category.PRODUCTIVITY
                )
            }
            hour in 12..13 -> {
                addSuggestion(
                    "Lunch break",
                    "Time to step away from work",
                    "Find nearby restaurants",
                    3,
                    Category.TIME_BASED
                )
            }
            hour in 14..16 -> {
                addSuggestion(
                    "Afternoon check-in",
                    "Review progress and adjust priorities",
                    "Show my pending reminders",
                    2,
                    Category.PRODUCTIVITY
                )
            }
            hour in 17..19 -> {
                addSuggestion(
                    "End of day wrap-up",
                    "Time to summarize accomplishments",
                    "Create evening summary note",
                    2,
                    Category.TIME_BASED
                )
            }
            hour in 20..22 -> {
                addSuggestion(
                    "Evening wind-down",
                    "Prepare for tomorrow",
                    "Set tomorrow's top 3 priorities",
                    3,
                    Category.TIME_BASED
                )
            }
        }

        // Location-based suggestions (if location provided)
        currentLocation?.let { location ->
            val lower = location.lowercase(Locale.ROOT)
            if (lower.contains("gym") || lower.contains("fitness")) {
                addSuggestion(
                    "Workout logged",
                    "Great job at the gym!",
                    "Save workout notes",
                    3,
                    Category.HEALTH
                )
            }
            if (lower.contains("grocery") || lower.contains("supermarket") || lower.contains("market")) {
                addSuggestion(
                    "Grocery shopping",
                    "At the store - need your list?",
                    "Show my shopping list",
                    2,
                    Category.TIME_BASED
                )
            }
            if (lower.contains("office") || lower.contains("workplace")) {
                addSuggestion(
                    "Arrived at work",
                    "Welcome to the office",
                    "Show today's meetings",
                    2,
                    Category.PRODUCTIVITY
                )
            }
        }

        // Reminder-based suggestions
        val reminders = store.loadRemindersBlocking()
        val upcomingReminders = reminders
            .filter { it.triggerAtEpochMs > System.currentTimeMillis() }
            .sortedBy { it.triggerAtEpochMs }
            .take(3)

        if (upcomingReminders.isNotEmpty()) {
            val nextReminder = upcomingReminders.first()
            val minutesUntil = (nextReminder.triggerAtEpochMs - System.currentTimeMillis()) / (1000 * 60)
            if (minutesUntil <= 30) {
                addSuggestion(
                    "Upcoming reminder",
                    "\"${nextReminder.title}\" in $minutesUntil minutes",
                    "Snooze for 10 minutes",
                    1,
                    Category.TIME_BASED
                )
            }
        }

        // Memory-based suggestions (resurface relevant memories)
        val memories = store.loadMemoriesBlocking()
        if (memories.isNotEmpty()) {
            // Suggest reviewing old notes on weekends
            val dayOfWeek = now.dayOfWeek.value
            if (dayOfWeek in 6..7) { // Saturday/Sunday
                val oldMemories = memories
                    .filter { System.currentTimeMillis() - it.createdAtEpochMs > 7 * 24 * 60 * 60 * 1000L } // Older than a week
                    .shuffled()
                    .take(2)
                if (oldMemories.isNotEmpty()) {
                    addSuggestion(
                        "Weekend reflection",
                        "Rediscover: ${oldMemories.first().value.take(100)}...",
                        "Show me more memories from this time last year",
                        3,
                        Category.TIME_BASED
                    )
                }
            }
        }

        // Health reminders
        if (hour in 9..10 || hour in 14..15) {
            addSuggestion(
                "Hydration break",
                "Time for a glass of water",
                "Log water intake",
                3,
                Category.HEALTH
            )
        }

        // Sort by priority, then by category
        return@withContext suggestions.sortedBy { it.priority }.take(8)
    }

    /**
     * Formats suggestions for display in UI.
     */
    fun formatForDisplay(suggestions: List<Suggestion>): String {
        if (suggestions.isEmpty()) return "No suggestions right now. All caught up! 🎉"
        return suggestions.map { "${it.category.icon} ${it.title}: ${it.description}" }.joinToString("\n\n")
    }
}