package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val isSystem: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String,
    val title: String,
    val content: String,
    val categoryId: String = UNCATEGORIZED_ID,
    val isPinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val ALL_ID = "all"
        const val UNCATEGORIZED_ID = "uncategorized"
    }
}

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String = "",
    val completed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Offline outbox for reliable, idempotent message delivery across network drops.
 * Plaintext is NEVER stored here — only already-encrypted AES-256-GCM ciphertext and IV.
 */
@Entity(tableName = "pending_messages")
data class PendingMessageEntity(
    @PrimaryKey val messageId: String,
    val conversationId: String,
    val senderUid: String,
    val recipientUid: String,
    val messageType: String,
    val ciphertextBase64: String,
    val ivBase64: String,
    val senderKeyFingerprint: String,
    val attachmentId: String? = null,
    val attachmentChunkCount: Int? = null,
    val attachmentTotalBytes: Int? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val retryCount: Int = 0,
    val lastError: String? = null,
)
