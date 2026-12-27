package com.example.data.cloud

import android.content.Context
import android.os.Build
import android.util.Base64
import com.example.BuildConfig
import com.example.R
import com.example.data.local.PendingMessageEntity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Date
import java.util.UUID

/**
 * Cloud repository for the hidden 2-user E2EE messaging system.
 * Uses the provisioned named Firestore database exclusively (never parameterless getInstance()).
 * Every query matches firestore.rules predicates 1:1.
 */
class MessagingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول أولاً.")
    }

    // ==================== Profiles & Usernames ====================

    fun observeProfile(userId: String): Flow<UserProfileDoc?> = flow {
        val uid = requireUserId()
        val path = "profiles/$userId"
        emitAll(
            db.collection("profiles").document(userId)
                .snapshots()
                .map { snap ->
                    if (!snap.exists()) null
                    else snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    suspend fun getProfile(userId: String): Result<UserProfileDoc?> = safeCall(OperationType.GET, "profiles/$userId") {
        requireUserId()
        val snap = db.collection("profiles").document(userId).get().await()
        if (!snap.exists()) null
        else snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    }

    suspend fun isUsernameAvailable(rawUsername: String, currentUid: String): Result<Boolean> {
        val clean = sanitizeUsername(rawUsername)
        return safeCall(OperationType.GET, "usernames/$clean") {
            requireUserId()
            require(USERNAME_REGEX.matches(clean)) { "اسم المستخدم يجب أن يكون 3-24 حرفاً (a-z, 0-9, _)" }
            val doc = db.collection("usernames").document(clean).get().await()
            !doc.exists() || doc.getString("userId") == currentUid
        }
    }

    suspend fun createProfile(
        displayName: String,
        rawUsername: String,
        bio: String,
        publicKeyBase64: String,
        keyFingerprint: String,
        avatarBase64: String = "",
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        val cleanName = displayName.trim().take(60)
        val cleanUsername = sanitizeUsername(rawUsername)
        return safeCall(OperationType.CREATE, "profiles/$uid") {
            val activeUid = requireUserId()
            require(cleanName.isNotEmpty()) { "الاسم الظاهر مطلوب" }
            require(USERNAME_REGEX.matches(cleanUsername)) { "اسم المستخدم: أحرف إنجليزية صغيرة وأرقام و _ فقط (3-24)" }

            val usernameRef = db.collection("usernames").document(cleanUsername)
            val existingUser = usernameRef.get().await()
            if (existingUser.exists() && existingUser.getString("userId") != activeUid) {
                throw IllegalStateException("اسم المستخدم محجوز بالفعل")
            }

            val profileMap = buildMap<String, Any> {
                put("userId", activeUid)
                put("displayName", cleanName)
                put("username", cleanUsername)
                if (bio.trim().isNotEmpty()) put("bio", bio.trim().take(200))
                if (avatarBase64.isNotEmpty()) put("avatarBase64", avatarBase64.take(120_000))
                put("publicKeyBase64", publicKeyBase64)
                put("keyFingerprint", keyFingerprint)
                put("onlineStatus", "online")
                put("lastSeenAt", FieldValue.serverTimestamp())
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            if (!existingUser.exists()) {
                batch.set(
                    usernameRef,
                    mapOf("userId" to activeUid, "createdAt" to FieldValue.serverTimestamp())
                )
            }
            batch.set(db.collection("profiles").document(activeUid), profileMap)
            batch.commit().await()
        }
    }

    suspend fun updateProfile(
        currentProfile: UserProfileDoc,
        displayName: String,
        rawUsername: String,
        bio: String,
        avatarBase64: String? = null,
        publicKeyBase64: String? = null,
        keyFingerprint: String? = null,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        val cleanName = displayName.trim().take(60)
        val cleanUsername = sanitizeUsername(rawUsername)
        return safeCall(OperationType.UPDATE, "profiles/$uid") {
            val activeUid = requireUserId()
            require(cleanName.isNotEmpty()) { "الاسم الظاهر مطلوب" }
            require(USERNAME_REGEX.matches(cleanUsername)) { "اسم المستخدم: أحرف إنجليزية صغيرة وأرقام و _ فقط (3-24)" }

            val changingUsername = cleanUsername != currentProfile.username
            if (changingUsername) {
                val newRef = db.collection("usernames").document(cleanUsername)
                val existing = newRef.get().await()
                if (existing.exists() && existing.getString("userId") != activeUid) {
                    throw IllegalStateException("اسم المستخدم محجوز بالفعل")
                }
            }

            val updates = buildMap<String, Any> {
                put("displayName", cleanName)
                put("username", cleanUsername)
                put("bio", bio.trim().take(200))
                if (avatarBase64 != null) put("avatarBase64", avatarBase64.take(120_000))
                if (!publicKeyBase64.isNullOrBlank()) put("publicKeyBase64", publicKeyBase64)
                if (!keyFingerprint.isNullOrBlank()) put("keyFingerprint", keyFingerprint)
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            if (changingUsername) {
                batch.set(
                    db.collection("usernames").document(cleanUsername),
                    mapOf("userId" to activeUid, "createdAt" to FieldValue.serverTimestamp())
                )
                if (currentProfile.username.isNotBlank()) {
                    batch.delete(db.collection("usernames").document(currentProfile.username))
                }
            }
            batch.update(db.collection("profiles").document(activeUid), updates)
            batch.commit().await()
        }
    }

    suspend fun setPresence(online: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return safeCall(OperationType.UPDATE, "profiles/$uid") {
            db.collection("profiles").document(uid).update(
                mapOf(
                    "onlineStatus" to if (online) "online" else "offline",
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    // ==================== Devices / Sessions ====================

    suspend fun registerCurrentDevice(deviceId: String, keyFingerprint: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uid/devices/$deviceId"
        return safeCall(OperationType.WRITE, path) {
            val activeUid = requireUserId()
            val ref = db.collection("users").document(activeUid).collection("devices").document(deviceId)
            val snap = ref.get().await()
            val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(80).ifEmpty { "Android Device" }
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "deviceName" to deviceName,
                        "appVersion" to BuildConfig.VERSION_NAME,
                        "publicKeyFingerprint" to keyFingerprint,
                        "lastActiveAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to activeUid,
                        "deviceName" to deviceName,
                        "platform" to "android",
                        "appVersion" to BuildConfig.VERSION_NAME,
                        "publicKeyFingerprint" to keyFingerprint,
                        "lastActiveAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        }
    }

    fun observeDevices(userId: String): Flow<List<UserDeviceDoc>> = flow {
        val uid = requireUserId()
        val path = "users/$userId/devices"
        emitAll(
            db.collection("users").document(userId).collection("devices")
                .snapshots()
                .map { snap -> snap.toObjects(UserDeviceDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun removeDevice(deviceId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        return safeCall(OperationType.DELETE, "users/$uid/devices/$deviceId") {
            val activeUid = requireUserId()
            db.collection("users").document(activeUid).collection("devices").document(deviceId).delete().await()
        }
    }

    // ==================== Invitations & 2-User Pairing ====================

    fun observeMyInvitations(userId: String): Flow<List<InvitationDoc>> = flow {
        val uid = requireUserId()
        val path = "invitations"
        emitAll(
            db.collection("invitations")
                .whereEqualTo("creatorUid", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(InvitationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun createInvitation(
        creatorDisplayName: String,
        creatorPublicKeyBase64: String,
        creatorKeyFingerprint: String,
        ttlHours: Int = 24,
    ): Result<String> = safeCall(OperationType.CREATE, "invitations") {
        val uid = requireUserId()
        val code = generateInviteCode()
        val expiresAt = Timestamp(Date(System.currentTimeMillis() + ttlHours * 3_600_000L))
        db.collection("invitations").document(code).set(
            mapOf(
                "creatorUid" to uid,
                "creatorDisplayName" to creatorDisplayName.trim().take(60),
                "creatorPublicKeyBase64" to creatorPublicKeyBase64,
                "creatorKeyFingerprint" to creatorKeyFingerprint,
                "status" to "active",
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        code
    }

    suspend fun revokeInvitation(inviteCode: String): Result<Unit> =
        safeCall(OperationType.UPDATE, "invitations/$inviteCode") {
            requireUserId()
            db.collection("invitations").document(inviteCode).update(
                mapOf("status" to "revoked", "updatedAt" to FieldValue.serverTimestamp())
            ).await()
        }

    suspend fun redeemInvitation(rawCode: String): Result<String> {
        val code = rawCode.uppercase().replace(Regex("[^A-Z0-9]"), "")
        return safeCall(OperationType.WRITE, "invitations/$code") {
            val uid = requireUserId()
            require(INVITE_REGEX.matches(code)) { "رمز الدعوة يجب أن يتكون من 12 إلى 24 حرفاً/رقماً" }

            val inviteRef = db.collection("invitations").document(code)
            val inviteSnap = inviteRef.get().await()
            if (!inviteSnap.exists()) throw IllegalStateException("رمز الدعوة غير صحيح أو منتهي الصلاحية")

            val invite = inviteSnap.toObject(InvitationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: throw IllegalStateException("تعذّر قراءة بيانات الدعوة")

            if (invite.creatorUid == uid) throw IllegalStateException("لا يمكنك قبول رمز الدعوة الخاص بك")
            if (invite.status != "active") throw IllegalStateException("رمز الدعوة مُستخدم مسبقاً أو مُلغى")
            val exp = invite.expiresAt?.toDate()?.time ?: 0L
            if (exp <= System.currentTimeMillis()) throw IllegalStateException("انتهت صلاحية رمز الدعوة")

            val conversationId = "pair_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            val batch = db.batch()
            batch.update(
                inviteRef,
                mapOf(
                    "status" to "used",
                    "usedByUid" to uid,
                    "conversationId" to conversationId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("private_pairs").document(conversationId),
                mapOf(
                    "userAUid" to invite.creatorUid,
                    "userBUid" to uid,
                    "memberUids" to listOf(invite.creatorUid, uid),
                    "inviteCode" to code,
                    "status" to "active",
                    "blockedByUids" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("profiles").document(uid),
                mapOf(
                    "partnerUid" to invite.creatorUid,
                    "conversationId" to conversationId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("profiles").document(invite.creatorUid),
                mapOf(
                    "partnerUid" to uid,
                    "conversationId" to conversationId,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            conversationId
        }
    }

    fun observeActivePair(userId: String): Flow<PrivatePairDoc?> = flow {
        val uid = requireUserId()
        emitAll(
            db.collection("private_pairs")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(PrivatePairDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .firstOrNull { it.status == "active" }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, "private_pairs", uid)
                    throw error
                }
        )
    }

    suspend fun setBlockState(pair: PrivatePairDoc, block: Boolean): Result<Unit> =
        safeCall(OperationType.UPDATE, "private_pairs/${pair.id}") {
            val uid = requireUserId()
            val next = pair.blockedByUids.toMutableSet().apply {
                if (block) add(uid) else remove(uid)
            }.toList()
            db.collection("private_pairs").document(pair.id).update(
                mapOf(
                    "blockedByUids" to next,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }

    suspend fun unlinkPair(pair: PrivatePairDoc): Result<Unit> =
        safeCall(OperationType.UPDATE, "private_pairs/${pair.id}") {
            requireUserId()
            val batch = db.batch()
            batch.update(
                db.collection("private_pairs").document(pair.id),
                mapOf(
                    "status" to "unlinked",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("profiles").document(pair.userAUid),
                mapOf(
                    "partnerUid" to FieldValue.delete(),
                    "conversationId" to FieldValue.delete(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("profiles").document(pair.userBUid),
                mapOf(
                    "partnerUid" to FieldValue.delete(),
                    "conversationId" to FieldValue.delete(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
        }

    // ==================== E2EE Messages ====================

    fun observeMessages(
        conversationId: String,
        userId: String,
        limitCount: Long = 60L,
    ): Flow<List<EncryptedMessageDoc>> = flow {
        val uid = requireUserId()
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations").document(conversationId).collection("messages")
                .whereArrayContains("memberUids", userId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(limitCount)
                .snapshots()
                .map { snap ->
                    snap.toObjects(EncryptedMessageDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.toDate()?.time ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    suspend fun sendEncryptedMessage(
        messageId: String,
        conversationId: String,
        recipientUid: String,
        messageType: String,
        ciphertextBase64: String,
        ivBase64: String,
        senderKeyFingerprint: String,
        attachmentId: String? = null,
        attachmentChunkCount: Int? = null,
        attachmentTotalBytes: Int? = null,
        replyToMessageId: String? = null,
    ): Result<Unit> = safeCall(OperationType.CREATE, "conversations/$conversationId/messages/$messageId") {
        val uid = requireUserId()
        val payload = buildMap<String, Any> {
            put("senderUid", uid)
            put("recipientUid", recipientUid)
            put("memberUids", listOf(uid, recipientUid))
            put("messageType", messageType)
            put("ciphertextBase64", ciphertextBase64)
            put("ivBase64", ivBase64)
            put("senderKeyFingerprint", senderKeyFingerprint)
            put("status", "sent")
            put("edited", false)
            put("deleted", false)
            if (!attachmentId.isNullOrBlank()) put("attachmentId", attachmentId)
            if (attachmentChunkCount != null) put("attachmentChunkCount", attachmentChunkCount)
            if (attachmentTotalBytes != null) put("attachmentTotalBytes", attachmentTotalBytes)
            if (!replyToMessageId.isNullOrBlank()) put("replyToMessageId", replyToMessageId)
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }
        db.collection("conversations").document(conversationId)
            .collection("messages").document(messageId)
            .set(payload)
            .await()
    }

    suspend fun sendPendingEntity(pending: PendingMessageEntity): Result<Unit> = sendEncryptedMessage(
        messageId = pending.messageId,
        conversationId = pending.conversationId,
        recipientUid = pending.recipientUid,
        messageType = pending.messageType,
        ciphertextBase64 = pending.ciphertextBase64,
        ivBase64 = pending.ivBase64,
        senderKeyFingerprint = pending.senderKeyFingerprint,
        attachmentId = pending.attachmentId,
        attachmentChunkCount = pending.attachmentChunkCount,
        attachmentTotalBytes = pending.attachmentTotalBytes,
    )

    suspend fun editEncryptedMessage(
        conversationId: String,
        messageId: String,
        newCiphertextBase64: String,
        newIvBase64: String,
    ): Result<Unit> = safeCall(OperationType.UPDATE, "conversations/$conversationId/messages/$messageId") {
        requireUserId()
        db.collection("conversations").document(conversationId)
            .collection("messages").document(messageId)
            .update(
                mapOf(
                    "ciphertextBase64" to newCiphertextBase64,
                    "ivBase64" to newIvBase64,
                    "edited" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            .await()
    }

    suspend fun softDeleteMessage(
        conversationId: String,
        messageId: String,
        placeholderCiphertext: String,
        placeholderIv: String,
    ): Result<Unit> = safeCall(OperationType.UPDATE, "conversations/$conversationId/messages/$messageId") {
        requireUserId()
        db.collection("conversations").document(conversationId)
            .collection("messages").document(messageId)
            .update(
                mapOf(
                    "ciphertextBase64" to placeholderCiphertext,
                    "ivBase64" to placeholderIv,
                    "deleted" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            .await()
    }

    suspend fun markMessageStatus(
        conversationId: String,
        messageId: String,
        status: String,
    ): Result<Unit> = safeCall(OperationType.UPDATE, "conversations/$conversationId/messages/$messageId") {
        requireUserId()
        require(status == "delivered" || status == "read")
        db.collection("conversations").document(conversationId)
            .collection("messages").document(messageId)
            .update(
                mapOf(
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            .await()
    }

    // ==================== Chunked E2EE Attachments ====================

    suspend fun uploadEncryptedChunk(
        conversationId: String,
        attachmentId: String,
        recipientUid: String,
        chunkIndex: Int,
        totalChunks: Int,
        ciphertextBase64: String,
        ivBase64: String,
    ): Result<Unit> = safeCall(
        OperationType.CREATE,
        "conversations/$conversationId/attachments/$attachmentId/chunks/c_$chunkIndex"
    ) {
        val uid = requireUserId()
        db.collection("conversations").document(conversationId)
            .collection("attachments").document(attachmentId)
            .collection("chunks").document("c_$chunkIndex")
            .set(
                mapOf(
                    "senderUid" to uid,
                    "memberUids" to listOf(uid, recipientUid),
                    "chunkIndex" to chunkIndex,
                    "totalChunks" to totalChunks,
                    "ciphertextBase64" to ciphertextBase64,
                    "ivBase64" to ivBase64,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            .await()
    }

    suspend fun downloadEncryptedChunks(
        conversationId: String,
        attachmentId: String,
    ): Result<List<AttachmentChunkDoc>> = safeCall(
        OperationType.LIST,
        "conversations/$conversationId/attachments/$attachmentId/chunks"
    ) {
        val uid = requireUserId()
        db.collection("conversations").document(conversationId)
            .collection("attachments").document(attachmentId)
            .collection("chunks")
            .whereArrayContains("memberUids", uid)
            .get()
            .await()
            .toObjects(AttachmentChunkDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.chunkIndex }
    }

    // ==================== Account Cleanup ====================

    suspend fun deleteAccountData(profile: UserProfileDoc?, activePair: PrivatePairDoc?): Result<Unit> =
        safeCall(OperationType.DELETE, "profiles/${auth.currentUser?.uid ?: "unauthenticated"}") {
            val uid = requireUserId()
            if (activePair != null) {
                unlinkPair(activePair)
            }
            if (profile != null && profile.username.isNotBlank()) {
                try {
                    db.collection("usernames").document(profile.username).delete().await()
                } catch (_: Exception) {
                }
            }
            val devices = db.collection("users").document(uid).collection("devices").get().await()
            for (d in devices.documents) {
                d.reference.delete().await()
            }
            db.collection("profiles").document(uid).delete().await()
        }

    private suspend fun <T> safeCall(
        op: OperationType,
        path: String,
        block: suspend () -> T,
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private fun logStreamError(error: Throwable, op: OperationType, path: String, uid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val ex = firestoreError ?: (error as? Exception) ?: return
        if (auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, op, path)
        }
    }

    companion object {
        val USERNAME_REGEX = Regex("^[a-z0-9_]{3,24}$")
        val INVITE_REGEX = Regex("^[A-Z0-9]{12,24}$")
        private const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        const val MAX_ATTACHMENT_BYTES = 3_500_000 // ~3.5 MB encrypted chunked over Firestore
        const val CHUNK_RAW_BYTES = 240_000 // ~320 KB base64 ciphertext per doc (< 1MB limit)

        fun sanitizeUsername(raw: String): String =
            raw.trim().lowercase().replace(Regex("[^a-z0-9_]"), "")

        fun generateInviteCode(): String {
            val random = SecureRandom()
            return buildString(16) {
                repeat(16) {
                    append(INVITE_ALPHABET[random.nextInt(INVITE_ALPHABET.length)])
                }
            }
        }

        fun encodeBase64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
        fun decodeBase64(b64: String): ByteArray = Base64.decode(b64, Base64.NO_WRAP)
    }
}
