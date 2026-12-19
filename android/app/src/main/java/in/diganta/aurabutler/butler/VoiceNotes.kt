package `in`.diganta.aurabutler.butler

import android.content.Context
import `in`.diganta.aurabutler.data.SecureStore
import `in`.diganta.aurabutler.model.MemoryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Voice notes - quick voice memos with auto-transcription, tagging, and organization.
 * Stores as encrypted memories with special voice-note tags.
 */
object VoiceNotes {
    private const val VOICE_NOTE_TAG = "[VOICE NOTE]"
    private const val VOICE_NOTE_PREFIX = "voice_note_"

    data class VoiceNote(
        val id: String = UUID.randomUUID().toString(),
        val transcript: String,
        val createdAtEpochMs: Long = System.currentTimeMillis(),
        val durationSeconds: Int = 0,
        val tags: Set<String> = emptySet(),
        val audioPath: String? = null
    )

    /**
     * Saves a voice note from transcribed text.
     */
    suspend fun saveVoiceNote(
        context: Context,
        transcript: String,
        durationSeconds: Int = 0,
        audioPath: String? = null,
        autoTag: Boolean = true
    ): VoiceNote = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()

        // Extract tags from transcript (hashtags, @mentions, keywords)
        val tags = if (autoTag) extractTags(transcript) else emptySet<String>()

        val voiceNote = VoiceNote(
            transcript = transcript.trim(),
            durationSeconds = durationSeconds,
            tags = tags,
            audioPath = audioPath
        )

        // Store as a special memory item
        val memoryItem = MemoryItem(
            id = voiceNote.id,
            label = "$VOICE_NOTE_TAG ${formatTimestamp(voiceNote.createdAtEpochMs)} ${tags.joinToString(" ")}",
            value = voiceNote.transcript,
            createdAtEpochMs = voiceNote.createdAtEpochMs
        )

        val updatedMemories = memories + memoryItem
        store.saveMemoriesBlocking(updatedMemories)

        voiceNote
    }

    /**
     * Gets all voice notes, newest first.
     */
    suspend fun getVoiceNotes(context: Context, limit: Int = 50): List<VoiceNote> = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()
        memories
            .filter { it.label.startsWith(VOICE_NOTE_TAG) }
            .sortedByDescending { it.createdAtEpochMs }
            .take(limit)
            .map { memory ->
                val tags = memory.label
                    .removePrefix(VOICE_NOTE_TAG)
                    .split(" ")
                    .filter { it.startsWith("#") || it.startsWith("@") }
                    .toSet()
                VoiceNote(
                    id = memory.id,
                    transcript = memory.value,
                    createdAtEpochMs = memory.createdAtEpochMs,
                    tags = tags
                )
            }
    }

    /**
     * Searches voice notes by text or tag.
     */
    suspend fun searchVoiceNotes(context: Context, query: String, limit: Int = 20): List<VoiceNote> = withContext(Dispatchers.IO) {
        val notes = getVoiceNotes(context, limit = 200)
        val lowerQuery = query.lowercase(Locale.ROOT)
        notes.filter { note ->
            note.transcript.lowercase(Locale.ROOT).contains(lowerQuery) ||
            note.tags.any { it.lowercase(Locale.ROOT).contains(lowerQuery) }
        }.take(limit)
    }

    /**
     * Deletes a voice note.
     */
    suspend fun deleteVoiceNote(context: Context, noteId: String) = withContext(Dispatchers.IO) {
        val store = SecureStore(context)
        val memories = store.loadMemoriesBlocking()
        val updated = memories.filterNot { it.id == noteId }
        store.saveMemoriesBlocking(updated)
    }

    /**
     * Gets voice notes by tag.
     */
    suspend fun getVoiceNotesByTag(context: Context, tag: String): List<VoiceNote> = withContext(Dispatchers.IO) {
        val notes = getVoiceNotes(context, limit = 200)
        val cleanTag = if (tag.startsWith("#") || tag.startsWith("@")) tag else "#$tag"
        notes.filter { cleanTag in it.tags }
    }

    private fun extractTags(text: String): Set<String> {
        val tags = mutableSetOf<String>()
        // Hashtags
        Regex("#\\w+").findAll(text).forEach { tags += it.value.lowercase(Locale.ROOT) }
        // @mentions
        Regex("@\\w+").findAll(text).forEach { tags += it.value.lowercase(Locale.ROOT) }
        // Auto-categorize by keywords
        val lower = text.lowercase(Locale.ROOT)
        if (lower.contains("meeting") || lower.contains("call")) tags += "#meeting"
        if (lower.contains("idea") || lower.contains("thought")) tags += "#idea"
        if (lower.contains("todo") || lower.contains("task") || lower.contains("remind")) tags += "#task"
        if (lower.contains("shopping") || lower.contains("buy") || lower.contains("grocery")) tags += "#shopping"
        if (lower.contains("medical") || lower.contains("doctor") || lower.contains("health")) tags += "#health"
        if (lower.contains("travel") || lower.contains("trip") || lower.contains("flight")) tags += "#travel"
        if (lower.contains("finance") || lower.contains("money") || lower.contains("budget") || lower.contains("expense")) tags += "#finance"
        return tags
    }

    private fun formatTimestamp(epochMs: Long): String {
        val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZoneId.systemDefault())
        return time.format(DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault()))
    }
}