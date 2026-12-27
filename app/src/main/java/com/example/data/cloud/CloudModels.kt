package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val avatarBase64: String = "",
    val publicKeyBase64: String = "",
    val keyFingerprint: String = "",
    val onlineStatus: String = "offline",
    val partnerUid: String? = null,
    val conversationId: String? = null,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UserDeviceDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val platform: String = "android",
    val appVersion: String = "1.0",
    val publicKeyFingerprint: String = "",
    @ServerTimestamp val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class InvitationDoc(
    @DocumentId val id: String = "",
    val creatorUid: String = "",
    val creatorDisplayName: String = "",
    val creatorPublicKeyBase64: String = "",
    val creatorKeyFingerprint: String = "",
    val status: String = "active",
    val usedByUid: String? = null,
    val conversationId: String? = null,
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PrivatePairDoc(
    @DocumentId val id: String = "",
    val userAUid: String = "",
    val userBUid: String = "",
    val memberUids: List<String> = emptyList(),
    val inviteCode: String = "",
    val status: String = "active",
    val blockedByUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class EncryptedMessageDoc(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val recipientUid: String = "",
    val memberUids: List<String> = emptyList(),
    val messageType: String = "text",
    val ciphertextBase64: String = "",
    val ivBase64: String = "",
    val senderKeyFingerprint: String = "",
    val status: String = "sent",
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val attachmentId: String? = null,
    val attachmentChunkCount: Long? = null,
    val attachmentTotalBytes: Long? = null,
    val replyToMessageId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AttachmentChunkDoc(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val memberUids: List<String> = emptyList(),
    val chunkIndex: Long = 0L,
    val totalChunks: Long = 1L,
    val ciphertextBase64: String = "",
    val ivBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

/**
 * Decrypted in-memory representation of a chat message payload (never logged or sent unencrypted).
 */
data class DecryptedPayload(
    val text: String = "",
    val fileName: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val durationMs: Long? = null,
    val sha256: String? = null,
)

data class ChatMessageUi(
    val id: String,
    val senderUid: String,
    val recipientUid: String,
    val messageType: String,
    val payload: DecryptedPayload,
    val status: String, // pending, sent, delivered, read, failed
    val edited: Boolean,
    val deleted: Boolean,
    val createdAtMs: Long,
    val attachmentId: String? = null,
    val attachmentChunkCount: Int = 0,
    val attachmentTotalBytes: Int = 0,
    val decryptionFailed: Boolean = false,
    val isPendingOffline: Boolean = false,
)
