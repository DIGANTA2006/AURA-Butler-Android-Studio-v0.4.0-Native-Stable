package `in`.diganta.aurabutler.data.repository

import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * Domain-owned repository for encrypted document/image attachments.
 * Backed by encrypted app-private files (AES-256-GCM via Android Keystore).
 * Files are stored in app-private directory with encryption envelope.
 * 
 * Each attachment has:
 * - Encrypted content file
 * - Metadata (original name, MIME type, size, SHA-256, creation time)
 * - Encryption key derived from Android Keystore master key
 */
interface AttachmentsRepository {
    /** Metadata for a stored attachment */
    @Serializable
    data class AttachmentMetadata(
        val id: String,
        val originalName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val sha256: String,
        val createdAtEpochMs: Long,
        val encryptedPath: String
    )

    /** All attachment metadata as a flow */
    val attachmentsFlow: Flow<List<AttachmentMetadata>>

    /** One-shot load of all metadata */
    suspend fun loadAllMetadata(): List<AttachmentMetadata>

    /** Store an attachment from a content URI, returns metadata */
    suspend fun storeAttachment(uri: Uri, originalName: String, mimeType: String): AttachmentMetadata

    /** Get decrypted content as byte array (for sending to AI) */
    suspend fun getDecryptedContent(id: String): ByteArray?

    /** Get decrypted content as input stream (for large files) */
    suspend fun openDecryptedStream(id: String): java.io.InputStream?

    /** Delete an attachment by ID */
    suspend fun deleteAttachment(id: String): Boolean

    /** Delete all attachments (cascading user deletion) */
    suspend fun deleteAllAttachments()

    /** Get total storage size of all attachments */
    suspend fun getTotalSizeBytes(): Long
}
