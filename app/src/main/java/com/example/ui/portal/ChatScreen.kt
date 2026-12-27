package com.example.ui.portal

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.example.data.cloud.ChatMessageUi
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentSoftBlue
import com.example.ui.theme.AppBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DangerSoftRed
import com.example.ui.theme.InkDark
import com.example.ui.theme.LineGray
import com.example.ui.theme.MutedGray
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessSoftGreen
import com.example.ui.theme.SurfaceGray
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningSoftAmber
import com.example.util.ExportUtils
import com.example.util.VoiceRecorderHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ChatScreen(
    state: MessengerUiState,
    currentUserId: String,
    viewModel: MessengerViewModel,
    onOpenPairTab: () -> Unit,
    onOpenSafetyDialog: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val voiceHelper = remember(context) { VoiceRecorderHelper(context) }

    var messageInput by remember { mutableStateOf("") }
    var editingMessage by remember { mutableStateOf<ChatMessageUi?>(null) }
    var previewImageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }
    var playingMsgId by remember { mutableStateOf<String?>(null) }
    var loadingAttId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose { voiceHelper.release() }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0L
            while (isRecording) {
                delay(1000L)
                recordingSeconds += 1L
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.sendUriAttachment(uri, "image")
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.sendUriAttachment(uri, "file")
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceHelper.startRecording()
                .onSuccess { isRecording = true }
                .onFailure { viewModel.reportError("تعذّر بدء التسجيل الصوتي.") }
        } else {
            viewModel.reportError("يلزم منح إذن الميكروفون لتسجيل الرسائل الصوتية.")
        }
    }

    if (state.activePair == null || state.partnerProfile == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.VerifiedUser,
                contentDescription = null,
                tint = AccentBlue,
                modifier = Modifier.size(56.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "لا توجد محادثة مرتبطة بعد",
                style = MaterialTheme.typography.titleLarge,
                color = InkDark,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "النظام مخصص لشخصين فقط. أنشئ رمز دعوة لمرة واحدة أو أدخل رمز الدعوة الذي وصلك من الطرف الآخر.",
                style = MaterialTheme.typography.bodyMedium,
                color = MutedGray,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onOpenPairTab,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("go_to_pair_button"),
            ) {
                Text("الانتقال إلى الربط والدعوات")
            }
        }
        return
    }

    val lastMessageId = state.messages.lastOrNull()?.id
    LaunchedEffect(lastMessageId) {
        if (lastMessageId != null && state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Partner status & E2EE bar
        Surface(
            color = SurfaceGray,
            border = BorderStroke(1.dp, LineGray),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    val isPartnerOnline = state.partnerProfile.onlineStatus == "online"
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (isPartnerOnline) SuccessGreen else MutedGray.copy(alpha = 0.5f)),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = state.partnerProfile.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "@${state.partnerProfile.username} • ${if (isPartnerOnline) "متصل الآن" else "غير متصل"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedGray,
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = if (state.isPeerFingerprintVerified) SuccessSoftGreen else AccentSoftBlue,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSafetyDialog)
                        .testTag("safety_number_badge"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = "تشفير E2EE",
                            tint = if (state.isPeerFingerprintVerified) SuccessGreen else AccentBlue,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (state.isPeerFingerprintVerified) "موثق" else "E2EE",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.isPeerFingerprintVerified) SuccessGreen else AccentBlue,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // Connection / Offline outbox banner
        if (!state.isOnline || state.pendingCount > 0) {
            Surface(
                color = WarningSoftAmber,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WifiOff, contentDescription = null, tint = WarningAmber, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (!state.isOnline) "غير متصل بالإنترنت" else "رسائل بانتظار الإرسال (${state.pendingCount})",
                            style = MaterialTheme.typography.labelMedium,
                            color = WarningAmber,
                        )
                    }
                    if (state.isOnline && state.pendingCount > 0) {
                        TextButton(onClick = viewModel::retryPendingMessages) {
                            Text("إعادة المحاولة", color = WarningAmber)
                        }
                    }
                }
            }
        }

        // Block banner
        if (state.isAnyBlocked) {
            Surface(
                color = DangerSoftRed,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Block, contentDescription = null, tint = DangerRed, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (state.isBlockedByMe) "لقد قمت بحظر هذا الحساب. تم إيقاف الإرسال من الخادم."
                        else "تم إيقاف إرسال الرسائل حالياً بسبب حظر من الطرف الآخر.",
                        style = MaterialTheme.typography.labelMedium,
                        color = DangerRed,
                    )
                }
            }
        }

        // Upload progress indicator
        state.uploadProgress?.let { progress ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AccentSoftBlue)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "جارٍ تشفير ورفع المرفق (${(progress * 100).toInt()}%)...",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentBlue,
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = AccentBlue,
                )
            }
        }

        // Messages list
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(AppBg),
        ) {
            if (state.hasMoreMessages) {
                item {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = viewModel::loadMoreMessages) {
                            Text("تحميل رسائل أقدم")
                        }
                    }
                }
            }

            if (state.messages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "المحادثة مشفّرة بالكامل من طرف إلى طرف",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedGray,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "لا توجد رسائل بعد. ابدأ بإرسال أول رسالة آمنة.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedGray.copy(alpha = 0.8f),
                        )
                    }
                }
            }

            items(state.messages, key = { it.id }) { msg ->
                val mine = msg.senderUid == currentUserId
                val cachedBytes = msg.attachmentId?.let { state.decryptedCacheBytes[it] }
                MessageBubble(
                    msg = msg,
                    isMine = mine,
                    isLoadingAttachment = loadingAttId == msg.id,
                    isPlaying = playingMsgId == msg.id,
                    cachedImageBytes = if (msg.messageType == "image") cachedBytes else null,
                    onDownloadOrOpen = {
                        if (msg.attachmentId == null) return@MessageBubble
                        scope.launch {
                            loadingAttId = msg.id
                            val res = viewModel.downloadAndDecryptAttachment(msg)
                            loadingAttId = null
                            res.onSuccess { bytes ->
                                when (msg.messageType) {
                                    "image" -> previewImageBytes = bytes
                                    "voice" -> {
                                        if (playingMsgId == msg.id) {
                                            voiceHelper.stopPlayback()
                                            playingMsgId = null
                                        } else {
                                            playingMsgId = msg.id
                                            voiceHelper.playBytes(msg.id, bytes) {
                                                playingMsgId = null
                                            }
                                        }
                                    }
                                    else -> {
                                        val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
                                        val safeName = (msg.payload.fileName ?: "attachment").replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_")
                                        val outFile = File(dir, safeName)
                                        outFile.writeBytes(bytes)
                                        viewModel.refreshLocalStorageBytes()
                                        ExportUtils.shareCachedFile(
                                            context,
                                            outFile,
                                            msg.payload.mimeType ?: "application/octet-stream",
                                            "فتح / حفظ المرفق",
                                        )
                                    }
                                }
                            }
                        }
                    },
                    onCopy = {
                        ExportUtils.copyToClipboard(context, "msg", msg.payload.text)
                        viewModel.postToast("تم نسخ الرسالة")
                    },
                    onEdit = {
                        editingMessage = msg
                        messageInput = msg.payload.text
                    },
                    onDelete = {
                        if (msg.isPendingOffline) {
                            viewModel.deletePendingMessage(msg.id)
                        } else {
                            viewModel.deleteMessage(msg.id)
                        }
                    },
                )
            }
        }

        // Editing banner
        editingMessage?.let {
            Surface(
                color = AccentSoftBlue,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("تعديل الرسالة...", style = MaterialTheme.typography.labelMedium, color = AccentBlue)
                    IconButton(onClick = { editingMessage = null; messageInput = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = "إلغاء التعديل", tint = AccentBlue)
                    }
                }
            }
        }

        // Composer bar
        Surface(
            color = AppBg,
            border = BorderStroke(1.dp, LineGray),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (isRecording) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = {
                            voiceHelper.stopRecording(discard = true)
                            isRecording = false
                        },
                        modifier = Modifier.testTag("voice_cancel_button"),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "إلغاء التسجيل", tint = DangerRed)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(DangerRed),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "جارٍ التسجيل... ${ExportUtils.formatDurationMs(recordingSeconds * 1000L)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DangerRed,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    IconButton(
                        onClick = {
                            val recorded = voiceHelper.stopRecording(discard = false)
                            isRecording = false
                            if (recorded != null) {
                                viewModel.sendVoiceNote(recorded.first, recorded.second)
                            }
                        },
                        modifier = Modifier.testTag("voice_send_button"),
                    ) {
                        Icon(Icons.Outlined.Stop, contentDescription = "إرسال التسجيل", tint = AccentBlue)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    IconButton(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !state.isAnyBlocked && state.uploadProgress == null,
                        modifier = Modifier.testTag("attach_image_button"),
                    ) {
                        Icon(Icons.Outlined.Image, contentDescription = "إرسال صورة", tint = MutedGray)
                    }
                    IconButton(
                        onClick = { filePicker.launch(arrayOf("*/*")) },
                        enabled = !state.isAnyBlocked && state.uploadProgress == null,
                        modifier = Modifier.testTag("attach_file_button"),
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = "إرسال ملف", tint = MutedGray)
                    }

                    OutlinedTextField(
                        value = messageInput,
                        onValueChange = { if (it.length <= 4000) messageInput = it },
                        placeholder = { Text(if (state.isAnyBlocked) "المحادثة محظورة" else "اكتب رسالة مشفرة...") },
                        enabled = !state.isAnyBlocked,
                        maxLines = 4,
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentBlue,
                            unfocusedBorderColor = LineGray,
                            focusedContainerColor = AppBg,
                            unfocusedContainerColor = SurfaceGray,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_message_input"),
                    )

                    Spacer(modifier = Modifier.width(4.dp))

                    if (messageInput.isNotBlank()) {
                        IconButton(
                            onClick = {
                                val text = messageInput
                                val editTarget = editingMessage
                                messageInput = ""
                                editingMessage = null
                                if (editTarget != null) {
                                    viewModel.editMessage(editTarget.id, text)
                                } else {
                                    viewModel.sendTextMessage(text)
                                }
                            },
                            enabled = !state.isAnyBlocked,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AccentBlue)
                                .testTag("chat_send_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "إرسال",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context, Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    voiceHelper.startRecording()
                                        .onSuccess { isRecording = true }
                                        .onFailure { viewModel.reportError("تعذّر بدء التسجيل الصوتي.") }
                                } else {
                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = !state.isAnyBlocked && state.uploadProgress == null,
                            modifier = Modifier.testTag("chat_record_voice_button"),
                        ) {
                            Icon(Icons.Outlined.Mic, contentDescription = "تسجيل صوتي", tint = AccentBlue)
                        }
                    }
                }
            }
        }
    }

    // Full-screen image preview dialog with Share / Save option
    previewImageBytes?.let { bytes ->
        val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
        Dialog(onDismissRequest = { previewImageBytes = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = Color.Black) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "معاينة الصورة",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TextButton(onClick = {
                            try {
                                val dir = File(context.cacheDir, "attachments").apply { mkdirs() }
                                val outFile = File(dir, "photo_${System.currentTimeMillis()}.jpg")
                                outFile.writeBytes(bytes)
                                viewModel.refreshLocalStorageBytes()
                                ExportUtils.shareCachedFile(context, outFile, "image/jpeg", "حفظ أو مشاركة الصورة")
                            } catch (_: Exception) {
                                viewModel.reportError("تعذّرت مشاركة الصورة.")
                            }
                        }) {
                            Icon(Icons.Outlined.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("حفظ / مشاركة", color = Color.White)
                        }
                        TextButton(onClick = { previewImageBytes = null }) {
                            Text("إغلاق", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    msg: ChatMessageUi,
    isMine: Boolean,
    isLoadingAttachment: Boolean,
    isPlaying: Boolean,
    cachedImageBytes: ByteArray?,
    onDownloadOrOpen: () -> Unit,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val bgColor = when {
        msg.deleted -> SurfaceGray
        isMine -> AccentBlue
        else -> SurfaceGray
    }
    val textColor = when {
        msg.deleted -> MutedGray
        isMine -> Color.White
        else -> InkDark
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isMine) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isMine) 4.dp else 16.dp,
                bottomEnd = if (isMine) 16.dp else 4.dp,
            ),
            color = bgColor,
            border = if (!isMine || msg.deleted) BorderStroke(1.dp, LineGray) else null,
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = {
                        if (!msg.deleted && msg.attachmentId != null) onDownloadOrOpen()
                    },
                    onLongClick = { if (!msg.deleted) menuExpanded = true },
                ),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                when {
                    msg.deleted -> {
                        Text(
                            text = "تم حذف هذه الرسالة",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedGray,
                        )
                    }
                    msg.messageType == "image" -> {
                        val bmp = remember(cachedImageBytes) {
                            cachedImageBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                        }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "صورة مشفرة",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(170.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isLoadingAttachment) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = textColor, strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Outlined.Image, contentDescription = null, tint = textColor, modifier = Modifier.size(20.dp))
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text("صورة مشفرة — اضغط للعرض", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    msg.payload.sizeBytes?.let {
                                        Text(ExportUtils.formatFileSize(it), color = textColor.copy(alpha = 0.8f), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                    msg.messageType == "voice" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isLoadingAttachment) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = textColor, strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                    contentDescription = "تشغيل صوتي",
                                    tint = textColor,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("رسالة صوتية", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    ExportUtils.formatDurationMs(msg.payload.durationMs ?: 0L),
                                    color = textColor.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                    msg.messageType == "file" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isLoadingAttachment) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = textColor, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, contentDescription = null, tint = textColor, modifier = Modifier.size(22.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = msg.payload.fileName ?: "ملف مشفر",
                                    color = textColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                msg.payload.sizeBytes?.let {
                                    Text(ExportUtils.formatFileSize(it), color = textColor.copy(alpha = 0.8f), fontSize = 11.sp)
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.Outlined.Download, contentDescription = "تنزيل", tint = textColor, modifier = Modifier.size(18.dp))
                        }
                    }
                    else -> {
                        Text(
                            text = msg.payload.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = textColor,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = ExportUtils.formatShortTime(msg.createdAtMs),
                        fontSize = 10.sp,
                        color = textColor.copy(alpha = 0.78f),
                    )
                    if (msg.edited && !msg.deleted) {
                        Text("• مُعدَّلة", fontSize = 10.sp, color = textColor.copy(alpha = 0.78f))
                    }
                    if (isMine && !msg.deleted) {
                        val icon = when (msg.status) {
                            "pending", "failed" -> Icons.Outlined.Schedule
                            "read", "delivered" -> Icons.Outlined.DoneAll
                            else -> Icons.Outlined.Check
                        }
                        val tint = if (msg.status == "read") Color(0xFFB3E5FC) else textColor.copy(alpha = 0.85f)
                        Icon(icon, contentDescription = msg.status, tint = tint, modifier = Modifier.size(13.dp))
                    }
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                containerColor = AppBg,
            ) {
                if (msg.messageType == "text") {
                    DropdownMenuItem(
                        text = { Text("نسخ") },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, contentDescription = null) },
                        onClick = { menuExpanded = false; onCopy() },
                    )
                    if (isMine && !msg.isPendingOffline) {
                        DropdownMenuItem(
                            text = { Text("تعديل") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = { menuExpanded = false; onEdit() },
                        )
                    }
                }
                if (isMine) {
                    DropdownMenuItem(
                        text = { Text(if (msg.isPendingOffline) "حذف من الانتظار" else "حذف", color = DangerRed) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = DangerRed) },
                        onClick = { menuExpanded = false; onDelete() },
                    )
                }
            }
        }
    }
}
