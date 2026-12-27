package com.example.ui.portal

import android.content.Context
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.cloud.ChatMessageUi
import com.example.data.cloud.DecryptedPayload
import com.example.data.cloud.EncryptedMessageDoc
import com.example.data.cloud.InvitationDoc
import com.example.data.cloud.MessagingRepository
import com.example.data.cloud.PrivatePairDoc
import com.example.data.cloud.UserDeviceDoc
import com.example.data.cloud.UserProfileDoc
import com.example.data.cloud.friendlyArabicFirestoreError
import com.example.data.local.NotebookRepository
import com.example.data.local.PendingMessageEntity
import com.example.security.E2eeManager
import com.example.security.PasscodeManager
import com.example.security.SecretGateway
import com.example.util.ExportUtils
import com.example.util.NetworkMonitor
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID
import javax.crypto.SecretKey

data class MessengerUiState(
    val isLoadingProfile: Boolean = true,
    val myProfile: UserProfileDoc? = null,
    val activePair: PrivatePairDoc? = null,
    val partnerProfile: UserProfileDoc? = null,
    val myInvitations: List<InvitationDoc> = emptyList(),
    val myDevices: List<UserDeviceDoc> = emptyList(),
    val messages: List<ChatMessageUi> = emptyList(),
    val pendingCount: Int = 0,
    val unreadCount: Int = 0,
    val hasMoreMessages: Boolean = false,
    val isOnline: Boolean = true,
    val safetyNumber: String = "",
    val myKeyFingerprint: String = "",
    val isPeerFingerprintVerified: Boolean = false,
    val uploadProgress: Float? = null,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val statusToast: String? = null,
    val securitySettings: PasscodeManager.SecuritySettings = PasscodeManager.SecuritySettings(),
    val decryptedCacheBytes: Map<String, ByteArray> = emptyMap(),
    val localStorageBytes: Long = 0L,
) {
    val isBlockedByMe: Boolean
        get() = myProfile != null && activePair?.blockedByUids?.contains(myProfile.userId) == true

    val isBlockedByPartner: Boolean
        get() = myProfile != null && activePair?.blockedByUids?.any { it != myProfile.userId } == true

    val isAnyBlocked: Boolean
        get() = activePair?.blockedByUids?.isNotEmpty() == true
}

class MessengerViewModel(
    private val appContext: Context,
    private val currentUserId: String,
    private val cloudRepo: MessagingRepository,
    private val localRepo: NotebookRepository,
    private val passcodeManager: PasscodeManager,
    private val networkMonitor: NetworkMonitor,
) : ViewModel() {

    private val _uiState = MutableStateFlow(MessengerUiState())
    val uiState: StateFlow<MessengerUiState> = _uiState.asStateFlow()

    private val identityKeys: E2eeManager.IdentityKeys =
        E2eeManager.getOrCreateIdentityKeys(appContext, currentUserId)

    private var sharedKey: SecretKey? = null
    private var partnerObserverJob: Job? = null
    private var messagesObserverJob: Job? = null
    private var messageLimit: Long = PAGE_SIZE
    private var latestCloudMessages: List<EncryptedMessageDoc> = emptyList()
    private var latestPendingMessages: List<PendingMessageEntity> = emptyList()
    private val deviceId: String = run {
        val raw = Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            ?: UUID.randomUUID().toString()
        "dev_${raw.replace(Regex("[^a-zA-Z0-9_-]"), "").take(24)}"
    }

    init {
        _uiState.update {
            it.copy(
                myKeyFingerprint = identityKeys.fingerprint,
                localStorageBytes = calculateLocalStorageBytes(),
            )
        }
        observeNetwork()
        observeSecuritySettings()
        observeMyProfile()
        observeMyInvitations()
        observeMyDevices()
        observeActivePair()
    }

    private fun observeNetwork() {
        viewModelScope.launch {
            networkMonitor.isOnline.collectLatest { online ->
                _uiState.update { it.copy(isOnline = online) }
                if (online) flushOfflineOutbox()
            }
        }
    }

    private fun observeSecuritySettings() {
        viewModelScope.launch {
            passcodeManager.settingsFlow.collectLatest { settings ->
                val verified = settings.verifiedSafetyFingerprint.isNotBlank() &&
                    settings.verifiedSafetyFingerprint == _uiState.value.safetyNumber
                _uiState.update {
                    it.copy(
                        securitySettings = settings,
                        isPeerFingerprintVerified = verified,
                    )
                }
            }
        }
    }

    private fun observeMyProfile() {
        viewModelScope.launch {
            cloudRepo.observeProfile(currentUserId)
                .catch { e -> handleStreamFailure(e) }
                .collectLatest { profile ->
                    _uiState.update { it.copy(isLoadingProfile = false, myProfile = profile) }
                    if (profile != null) {
                        cloudRepo.setPresence(true)
                        cloudRepo.registerCurrentDevice(deviceId, identityKeys.fingerprint)
                    }
                }
        }
    }

    private fun observeMyInvitations() {
        viewModelScope.launch {
            cloudRepo.observeMyInvitations(currentUserId)
                .catch { e -> handleStreamFailure(e) }
                .collectLatest { list ->
                    _uiState.update { it.copy(myInvitations = list) }
                }
        }
    }

    private fun observeMyDevices() {
        viewModelScope.launch {
            cloudRepo.observeDevices(currentUserId)
                .catch { e -> handleStreamFailure(e) }
                .collectLatest { list ->
                    _uiState.update { it.copy(myDevices = list) }
                }
        }
    }

    private fun observeActivePair() {
        viewModelScope.launch {
            cloudRepo.observeActivePair(currentUserId)
                .catch { e -> handleStreamFailure(e) }
                .collectLatest { pair ->
                    _uiState.update { it.copy(activePair = pair) }
                    if (pair == null) {
                        partnerObserverJob?.cancel()
                        messagesObserverJob?.cancel()
                        sharedKey = null
                        latestCloudMessages = emptyList()
                        latestPendingMessages = emptyList()
                        _uiState.update {
                            it.copy(
                                partnerProfile = null,
                                messages = emptyList(),
                                safetyNumber = "",
                                pendingCount = 0,
                                unreadCount = 0,
                            )
                        }
                        return@collectLatest
                    }
                    val partnerUid = pair.memberUids.firstOrNull { it != currentUserId } ?: return@collectLatest
                    startPartnerObserver(partnerUid, pair.id)
                }
        }
    }

    private fun startPartnerObserver(partnerUid: String, conversationId: String) {
        partnerObserverJob?.cancel()
        partnerObserverJob = viewModelScope.launch {
            cloudRepo.observeProfile(partnerUid)
                .catch { e -> handleStreamFailure(e) }
                .collectLatest { partner ->
                    if (partner != null && partner.publicKeyBase64.isNotBlank()) {
                        val safety = E2eeManager.computeSafetyNumber(
                            identityKeys.publicKeyBase64,
                            partner.publicKeyBase64,
                        )
                        try {
                            val peerPub = E2eeManager.decodePublicKey(partner.publicKeyBase64)
                            sharedKey = E2eeManager.deriveSharedAesKey(identityKeys.keyPair.private, peerPub)
                        } catch (_: Exception) {
                            sharedKey = null
                        }
                        val isVerified = _uiState.value.securitySettings.verifiedSafetyFingerprint == safety
                        _uiState.update {
                            it.copy(
                                partnerProfile = partner,
                                safetyNumber = safety,
                                isPeerFingerprintVerified = isVerified,
                            )
                        }
                        recomputeDecryptedMessages()
                    } else {
                        _uiState.update { it.copy(partnerProfile = partner) }
                    }
                }
        }
        startMessagesObserver(conversationId)
    }

    private fun startMessagesObserver(conversationId: String) {
        messagesObserverJob?.cancel()
        messagesObserverJob = viewModelScope.launch {
            launch {
                localRepo.observePendingMessages(conversationId).collectLatest { pending ->
                    latestPendingMessages = pending
                    _uiState.update { it.copy(pendingCount = pending.size) }
                    recomputeDecryptedMessages()
                }
            }
            cloudRepo.observeMessages(conversationId, currentUserId, messageLimit)
                .catch { e -> handleStreamFailure(e) }
                .collectLatest { docs ->
                    latestCloudMessages = docs
                    recomputeDecryptedMessages()
                    markIncomingAsRead(conversationId, docs)
                }
        }
    }

    private suspend fun markIncomingAsRead(conversationId: String, docs: List<EncryptedMessageDoc>) {
        docs.filter { it.recipientUid == currentUserId && it.status != "read" }.forEach { msg ->
            cloudRepo.markMessageStatus(conversationId, msg.id, "read")
        }
    }

    private fun recomputeDecryptedMessages() {
        val key = sharedKey
        val cloudUi = latestCloudMessages.map { doc ->
            val createdMs = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis()
            if (doc.deleted) {
                ChatMessageUi(
                    id = doc.id,
                    senderUid = doc.senderUid,
                    recipientUid = doc.recipientUid,
                    messageType = doc.messageType,
                    payload = DecryptedPayload(text = "تم حذف هذه الرسالة"),
                    status = doc.status,
                    edited = doc.edited,
                    deleted = true,
                    createdAtMs = createdMs,
                )
            } else if (key == null) {
                ChatMessageUi(
                    id = doc.id,
                    senderUid = doc.senderUid,
                    recipientUid = doc.recipientUid,
                    messageType = doc.messageType,
                    payload = DecryptedPayload(text = "جارٍ تجهيز مفتاح التشفير..."),
                    status = doc.status,
                    edited = doc.edited,
                    deleted = false,
                    createdAtMs = createdMs,
                    attachmentId = doc.attachmentId,
                    attachmentChunkCount = (doc.attachmentChunkCount ?: 0L).toInt(),
                    attachmentTotalBytes = (doc.attachmentTotalBytes ?: 0L).toInt(),
                )
            } else {
                try {
                    val plainJson = E2eeManager.decryptText(
                        E2eeManager.EncryptedPayload(doc.ciphertextBase64, doc.ivBase64),
                        key,
                    )
                    ChatMessageUi(
                        id = doc.id,
                        senderUid = doc.senderUid,
                        recipientUid = doc.recipientUid,
                        messageType = doc.messageType,
                        payload = decodePayload(plainJson),
                        status = doc.status,
                        edited = doc.edited,
                        deleted = false,
                        createdAtMs = createdMs,
                        attachmentId = doc.attachmentId,
                        attachmentChunkCount = (doc.attachmentChunkCount ?: 0L).toInt(),
                        attachmentTotalBytes = (doc.attachmentTotalBytes ?: 0L).toInt(),
                    )
                } catch (_: Exception) {
                    ChatMessageUi(
                        id = doc.id,
                        senderUid = doc.senderUid,
                        recipientUid = doc.recipientUid,
                        messageType = doc.messageType,
                        payload = DecryptedPayload(text = "تعذّر فك التشفير (ربما تغيّر مفتاح أحد الجهازين)"),
                        status = doc.status,
                        edited = doc.edited,
                        deleted = false,
                        createdAtMs = createdMs,
                        decryptionFailed = true,
                    )
                }
            }
        }

        val cloudIds = cloudUi.map { it.id }.toSet()
        val pendingUi = latestPendingMessages
            .filter { it.messageId !in cloudIds }
            .map { p ->
                val payload = if (key != null) {
                    try {
                        decodePayload(
                            E2eeManager.decryptText(
                                E2eeManager.EncryptedPayload(p.ciphertextBase64, p.ivBase64),
                                key,
                            )
                        )
                    } catch (_: Exception) {
                        DecryptedPayload(text = "رسالة مشفرة بانتظار الإرسال")
                    }
                } else {
                    DecryptedPayload(text = "رسالة مشفرة بانتظار الإرسال")
                }
                ChatMessageUi(
                    id = p.messageId,
                    senderUid = p.senderUid,
                    recipientUid = p.recipientUid,
                    messageType = p.messageType,
                    payload = payload,
                    status = if (p.lastError != null && p.retryCount >= 3) "failed" else "pending",
                    edited = false,
                    deleted = false,
                    createdAtMs = p.createdAtMs,
                    isPendingOffline = true,
                )
            }

        val merged = (cloudUi + pendingUi).sortedBy { it.createdAtMs }
        val unread = cloudUi.count { it.recipientUid == currentUserId && it.status != "read" }
        _uiState.update {
            it.copy(
                messages = merged,
                unreadCount = unread,
                hasMoreMessages = latestCloudMessages.size >= messageLimit.toInt(),
            )
        }
    }

    fun loadMoreMessages() {
        val convId = _uiState.value.activePair?.id ?: return
        messageLimit += PAGE_SIZE
        startMessagesObserver(convId)
    }

    // ==================== Profile ====================

    fun saveInitialProfile(displayName: String, username: String, bio: String, avatarBase64: String = "") {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = cloudRepo.createProfile(
                displayName = displayName,
                rawUsername = username,
                bio = bio,
                publicKeyBase64 = identityKeys.publicKeyBase64,
                keyFingerprint = identityKeys.fingerprint,
                avatarBase64 = avatarBase64,
            )
            _uiState.update { it.copy(isBusy = false) }
            result.onSuccess {
                _uiState.update { it.copy(statusToast = "تم إنشاء الملف الشخصي") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
            }
        }
    }

    fun updateProfile(displayName: String, username: String, bio: String, avatarUri: Uri? = null) {
        val current = _uiState.value.myProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val avatarB64 = avatarUri?.let { uri ->
                withContext(Dispatchers.IO) {
                    val raw = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext null
                    val compressed = ExportUtils.compressImageBytes(raw, maxDimension = 256, quality = 70)
                    MessagingRepository.encodeBase64(compressed)
                }
            }
            val result = cloudRepo.updateProfile(
                currentProfile = current,
                displayName = displayName,
                rawUsername = username,
                bio = bio,
                avatarBase64 = avatarB64,
                publicKeyBase64 = identityKeys.publicKeyBase64,
                keyFingerprint = identityKeys.fingerprint,
            )
            _uiState.update { it.copy(isBusy = false) }
            result.onSuccess {
                _uiState.update { it.copy(statusToast = "تم تحديث الملف الشخصي") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
            }
        }
    }

    // ==================== Invitations & Pairing ====================

    fun createInvitation(ttlHours: Int = 24) {
        val profile = _uiState.value.myProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = cloudRepo.createInvitation(
                creatorDisplayName = profile.displayName,
                creatorPublicKeyBase64 = identityKeys.publicKeyBase64,
                creatorKeyFingerprint = identityKeys.fingerprint,
                ttlHours = ttlHours,
            )
            _uiState.update { it.copy(isBusy = false) }
            result.onSuccess { code ->
                ExportUtils.copyToClipboard(appContext, "invite_code", code)
                _uiState.update { it.copy(statusToast = "تم إنشاء رمز الدعوة ونسخه: $code") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
            }
        }
    }

    fun revokeInvitation(code: String) {
        viewModelScope.launch {
            cloudRepo.revokeInvitation(code).onFailure { err ->
                _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
            }
        }
    }

    fun redeemInvitation(code: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val result = cloudRepo.redeemInvitation(code)
            _uiState.update { it.copy(isBusy = false) }
            result.onSuccess {
                _uiState.update { it.copy(statusToast = "تم الربط الخاص بنجاح!") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
            }
        }
    }

    fun toggleBlockPartner(block: Boolean) {
        val pair = _uiState.value.activePair ?: return
        viewModelScope.launch {
            cloudRepo.setBlockState(pair, block).onSuccess {
                _uiState.update { it.copy(statusToast = if (block) "تم الحظر بنجاح" else "تم إلغاء الحظر") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
            }
        }
    }

    fun unlinkPartner() {
        val pair = _uiState.value.activePair ?: return
        viewModelScope.launch {
            cloudRepo.unlinkPair(pair).onSuccess {
                _uiState.update { it.copy(statusToast = "تم فك الارتباط") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
            }
        }
    }

    fun markSafetyNumberVerified() {
        val safety = _uiState.value.safetyNumber
        if (safety.isBlank()) return
        viewModelScope.launch {
            passcodeManager.setVerifiedPeerFingerprint(safety)
            _uiState.update { it.copy(statusToast = "تم تأكيد رقم الأمان لهذا الشريك") }
        }
    }

    // ==================== Send / Edit / Delete Messages ====================

    fun sendTextMessage(rawText: String) {
        val clean = rawText.trim()
        if (clean.isEmpty()) return
        val pair = _uiState.value.activePair ?: return
        val partnerUid = pair.memberUids.firstOrNull { it != currentUserId } ?: return
        val key = sharedKey ?: run {
            _uiState.update { it.copy(errorMessage = "مفتاح التشفير غير جاهز بعد، انتظر اكتمال بيانات الشريك.") }
            return
        }
        if (_uiState.value.isAnyBlocked) {
            _uiState.update { it.copy(errorMessage = "لا يمكن الإرسال أثناء وجود حظر في المحادثة.") }
            return
        }

        val messageId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        viewModelScope.launch {
            val payloadJson = encodePayload(DecryptedPayload(text = clean))
            val encrypted = withContext(Dispatchers.Default) { E2eeManager.encryptText(payloadJson, key) }

            val pending = PendingMessageEntity(
                messageId = messageId,
                conversationId = pair.id,
                senderUid = currentUserId,
                recipientUid = partnerUid,
                messageType = "text",
                ciphertextBase64 = encrypted.ciphertextBase64,
                ivBase64 = encrypted.ivBase64,
                senderKeyFingerprint = identityKeys.fingerprint,
                createdAtMs = System.currentTimeMillis(),
            )
            localRepo.enqueuePendingMessage(pending)

            val res = cloudRepo.sendPendingEntity(pending)
            res.onSuccess {
                localRepo.removePendingMessage(messageId)
            }.onFailure { err ->
                localRepo.markPendingRetry(messageId, err.message)
                _uiState.update { it.copy(statusToast = "حُفظت الرسالة مؤقتاً وستُرسل عند توفر الاتصال") }
            }
        }
    }

    fun retryPendingMessages() {
        viewModelScope.launch { flushOfflineOutbox() }
    }

    private suspend fun flushOfflineOutbox() {
        val pendings = localRepo.getAllPendingMessages(currentUserId)
        for (p in pendings) {
            val res = cloudRepo.sendPendingEntity(p)
            if (res.isSuccess) {
                localRepo.removePendingMessage(p.messageId)
            } else {
                localRepo.markPendingRetry(p.messageId, res.exceptionOrNull()?.message)
            }
        }
    }

    fun editMessage(messageId: String, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        val pair = _uiState.value.activePair ?: return
        val key = sharedKey ?: return
        viewModelScope.launch {
            val encrypted = withContext(Dispatchers.Default) {
                E2eeManager.encryptText(encodePayload(DecryptedPayload(text = clean)), key)
            }
            cloudRepo.editEncryptedMessage(pair.id, messageId, encrypted.ciphertextBase64, encrypted.ivBase64)
                .onFailure { err -> _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) } }
        }
    }

    fun deleteMessage(messageId: String) {
        val pair = _uiState.value.activePair ?: return
        val key = sharedKey ?: return
        viewModelScope.launch {
            val placeholder = withContext(Dispatchers.Default) {
                E2eeManager.encryptText(encodePayload(DecryptedPayload(text = "")), key)
            }
            cloudRepo.softDeleteMessage(pair.id, messageId, placeholder.ciphertextBase64, placeholder.ivBase64)
                .onFailure { err -> _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) } }
        }
    }

    // ==================== Encrypted Media, File & Voice Attachments ====================

    fun sendUriAttachment(uri: Uri, messageType: String) {
        val pair = _uiState.value.activePair ?: return
        val partnerUid = pair.memberUids.firstOrNull { it != currentUserId } ?: return
        val key = sharedKey ?: return
        if (_uiState.value.isAnyBlocked) {
            _uiState.update { it.copy(errorMessage = "لا يمكن إرسال المرفقات أثناء وجود حظر.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(uploadProgress = 0.05f, errorMessage = null) }
            try {
                val (fileName, mimeType, bytes) = withContext(Dispatchers.IO) {
                    val name = ExportUtils.queryDisplayName(appContext, uri)
                    val mime = appContext.contentResolver.getType(uri) ?: "application/octet-stream"
                    val raw = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("تعذّرت قراءة الملف")
                    val processed = if (messageType == "image") {
                        ExportUtils.compressImageBytes(raw, maxDimension = 1280, quality = 76)
                    } else raw
                    Triple(name, mime, processed)
                }

                val err = ExportUtils.validateSafeAttachment(fileName, bytes.size, MessagingRepository.MAX_ATTACHMENT_BYTES)
                if (err != null) {
                    _uiState.update { it.copy(uploadProgress = null, errorMessage = err) }
                    return@launch
                }

                uploadEncryptedAttachmentBytes(
                    pair = pair,
                    partnerUid = partnerUid,
                    key = key,
                    messageType = messageType,
                    plainBytes = bytes,
                    fileName = fileName,
                    mimeType = mimeType,
                    durationMs = null,
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(uploadProgress = null, errorMessage = e.message ?: "فشل إرسال المرفق") }
            }
        }
    }

    fun sendVoiceNote(file: File, durationMs: Long) {
        val pair = _uiState.value.activePair ?: return
        val partnerUid = pair.memberUids.firstOrNull { it != currentUserId } ?: return
        val key = sharedKey ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(uploadProgress = 0.05f, errorMessage = null) }
            try {
                val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                val err = ExportUtils.validateSafeAttachment(file.name, bytes.size, MessagingRepository.MAX_ATTACHMENT_BYTES)
                if (err != null) {
                    _uiState.update { it.copy(uploadProgress = null, errorMessage = err) }
                    return@launch
                }
                uploadEncryptedAttachmentBytes(
                    pair = pair,
                    partnerUid = partnerUid,
                    key = key,
                    messageType = "voice",
                    plainBytes = bytes,
                    fileName = "voice_${System.currentTimeMillis()}.m4a",
                    mimeType = "audio/mp4",
                    durationMs = durationMs,
                )
            } finally {
                file.delete()
            }
        }
    }

    private suspend fun uploadEncryptedAttachmentBytes(
        pair: PrivatePairDoc,
        partnerUid: String,
        key: SecretKey,
        messageType: String,
        plainBytes: ByteArray,
        fileName: String,
        mimeType: String,
        durationMs: Long?,
    ) {
        val attachmentId = "att_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val chunkSize = MessagingRepository.CHUNK_RAW_BYTES
        val chunks = plainBytes.toList().chunked(chunkSize).map { it.toByteArray() }
        val totalChunks = chunks.size

        for ((index, chunkBytes) in chunks.withIndex()) {
            val encChunk = withContext(Dispatchers.Default) { E2eeManager.encryptBytes(chunkBytes, key) }
            val res = cloudRepo.uploadEncryptedChunk(
                conversationId = pair.id,
                attachmentId = attachmentId,
                recipientUid = partnerUid,
                chunkIndex = index,
                totalChunks = totalChunks,
                ciphertextBase64 = encChunk.ciphertextBase64,
                ivBase64 = encChunk.ivBase64,
            )
            if (res.isFailure) {
                _uiState.update {
                    it.copy(
                        uploadProgress = null,
                        errorMessage = friendlyArabicFirestoreError(res.exceptionOrNull()!!),
                    )
                }
                return
            }
            _uiState.update { it.copy(uploadProgress = (index + 1f) / (totalChunks + 0.5f)) }
        }

        val payload = DecryptedPayload(
            text = when (messageType) {
                "image" -> "صورة مشفرة"
                "voice" -> "رسالة صوتية مشفرة"
                else -> fileName
            },
            fileName = fileName,
            mimeType = mimeType,
            sizeBytes = plainBytes.size.toLong(),
            durationMs = durationMs,
            sha256 = E2eeManager.sha256Hex(plainBytes),
        )
        val encMsg = withContext(Dispatchers.Default) { E2eeManager.encryptText(encodePayload(payload), key) }
        val messageId = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val msgRes = cloudRepo.sendEncryptedMessage(
            messageId = messageId,
            conversationId = pair.id,
            recipientUid = partnerUid,
            messageType = messageType,
            ciphertextBase64 = encMsg.ciphertextBase64,
            ivBase64 = encMsg.ivBase64,
            senderKeyFingerprint = identityKeys.fingerprint,
            attachmentId = attachmentId,
            attachmentChunkCount = totalChunks,
            attachmentTotalBytes = plainBytes.size,
        )
        _uiState.update { it.copy(uploadProgress = null) }
        msgRes.onFailure { err ->
            _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(err)) }
        }
    }

    suspend fun downloadAndDecryptAttachment(message: ChatMessageUi): Result<ByteArray> {
        val attId = message.attachmentId ?: return Result.failure(IllegalStateException("لا يوجد مرفق"))
        _uiState.value.decryptedCacheBytes[attId]?.let { return Result.success(it) }
        val pair = _uiState.value.activePair ?: return Result.failure(IllegalStateException("لا توجد محادثة نشطة"))
        val key = sharedKey ?: return Result.failure(IllegalStateException("مفتاح التشفير غير متاح"))

        val chunksRes = cloudRepo.downloadEncryptedChunks(pair.id, attId)
        val chunks = chunksRes.getOrElse {
            _uiState.update { s -> s.copy(errorMessage = friendlyArabicFirestoreError(it)) }
            return Result.failure(it)
        }
        return try {
            val combined = withContext(Dispatchers.Default) {
                val out = java.io.ByteArrayOutputStream()
                for (c in chunks.sortedBy { it.chunkIndex }) {
                    val plain = E2eeManager.decryptBytes(
                        E2eeManager.EncryptedPayload(c.ciphertextBase64, c.ivBase64),
                        key,
                    )
                    out.write(plain)
                }
                out.toByteArray()
            }
            val expectedSha = message.payload.sha256
            if (!expectedSha.isNullOrBlank()) {
                val actualSha = withContext(Dispatchers.Default) { E2eeManager.sha256Hex(combined) }
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    val err = IllegalStateException("تعذّر التحقق من سلامة المرفق (قد يكون الملف تالفاً).")
                    _uiState.update { it.copy(errorMessage = err.message) }
                    return Result.failure(err)
                }
            }
            _uiState.update { it.copy(decryptedCacheBytes = it.decryptedCacheBytes + (attId to combined)) }
            Result.success(combined)
        } catch (e: Exception) {
            _uiState.update { it.copy(errorMessage = "تعذّر فك تشفير المرفق.") }
            Result.failure(e)
        }
    }

    fun deletePendingMessage(messageId: String) {
        viewModelScope.launch {
            localRepo.removePendingMessage(messageId)
            _uiState.update { it.copy(statusToast = "تم حذف الرسالة من قائمة الانتظار") }
        }
    }

    // ==================== Settings, Devices & Account Deletion ====================

    fun removeDevice(deviceIdToRemove: String) {
        viewModelScope.launch {
            cloudRepo.removeDevice(deviceIdToRemove).onSuccess {
                _uiState.update { it.copy(statusToast = "تمت إزالة الجهاز") }
            }
        }
    }

    fun updateAutoLock(enabled: Boolean, timeoutSec: Int) {
        viewModelScope.launch {
            passcodeManager.setAutoLock(enabled, timeoutSec)
        }
    }

    suspend fun changePasscodeWithVerification(currentCode: String, newCode: String, confirmCode: String): Result<String> {
        val validationError = SecretGateway.validateNewPasscode(newCode, confirmCode)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException(validationError))
        }
        val remainingLock = passcodeManager.getRemainingLockoutSeconds()
        if (remainingLock > 0L) {
            return Result.failure(IllegalStateException("تم إيقاف المحاولات مؤقتاً، انتظر $remainingLock ثانية."))
        }
        val verified = withContext(Dispatchers.Default) { passcodeManager.verifyPasscodeFull(currentCode) }
        if (!verified) {
            return Result.failure(IllegalArgumentException("الرمز السري الحالي غير صحيح."))
        }
        val newRecovery = withContext(Dispatchers.Default) { passcodeManager.configurePasscode(newCode) }
        return Result.success(newRecovery)
    }

    fun refreshLocalStorageBytes() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(localStorageBytes = calculateLocalStorageBytes()) }
        }
    }

    fun clearLocalAttachmentCache() {
        viewModelScope.launch(Dispatchers.IO) {
            File(appContext.cacheDir, "attachments").deleteRecursively()
            File(appContext.cacheDir, "exports").deleteRecursively()
            _uiState.update {
                it.copy(
                    decryptedCacheBytes = emptyMap(),
                    localStorageBytes = calculateLocalStorageBytes(),
                    statusToast = "تم تنظيف الملفات المؤقتة",
                )
            }
        }
    }

    fun deleteAccount(onDeleted: () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null) }
            val res = cloudRepo.deleteAccountData(_uiState.value.myProfile, _uiState.value.activePair)
            res.onSuccess {
                // Only destroy local E2EE keys & outbox AFTER cloud deletion succeeds
                localRepo.clearPendingMessages(currentUserId)
                E2eeManager.clearIdentityKeys(appContext, currentUserId)
                _uiState.update { it.copy(isBusy = false) }
                onDeleted()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = friendlyArabicFirestoreError(err),
                    )
                }
            }
        }
    }

    fun setOfflineBeforeLock() {
        viewModelScope.launch { cloudRepo.setPresence(false) }
    }

    fun postToast(message: String) {
        _uiState.update { it.copy(statusToast = message) }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun consumeError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun handleStreamFailure(error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val root = firestoreError ?: error
        _uiState.update { it.copy(errorMessage = friendlyArabicFirestoreError(root)) }
    }

    private fun calculateLocalStorageBytes(): Long {
        fun dirSize(f: File): Long = if (!f.exists()) 0L else if (f.isFile) f.length() else f.listFiles()?.sumOf(::dirSize) ?: 0L
        return dirSize(File(appContext.cacheDir, "attachments")) + dirSize(File(appContext.cacheDir, "exports"))
    }

    private fun encodePayload(p: DecryptedPayload): String = JSONObject().apply {
        put("text", p.text)
        p.fileName?.let { put("fileName", it) }
        p.mimeType?.let { put("mimeType", it) }
        p.sizeBytes?.let { put("sizeBytes", it) }
        p.durationMs?.let { put("durationMs", it) }
        p.sha256?.let { put("sha256", it) }
    }.toString()

    private fun decodePayload(raw: String): DecryptedPayload = try {
        val j = JSONObject(raw)
        DecryptedPayload(
            text = j.optString("text", ""),
            fileName = j.optString("fileName").takeIf { it.isNotBlank() },
            mimeType = j.optString("mimeType").takeIf { it.isNotBlank() },
            sizeBytes = if (j.has("sizeBytes")) j.optLong("sizeBytes") else null,
            durationMs = if (j.has("durationMs")) j.optLong("durationMs") else null,
            sha256 = j.optString("sha256").takeIf { it.isNotBlank() },
        )
    } catch (_: Exception) {
        DecryptedPayload(text = raw)
    }

    override fun onCleared() {
        super.onCleared()
        partnerObserverJob?.cancel()
        messagesObserverJob?.cancel()
    }

    companion object {
        private const val PAGE_SIZE = 60L
    }
}
