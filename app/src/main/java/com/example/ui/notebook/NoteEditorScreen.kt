package com.example.ui.notebook

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.CategoryEntity
import com.example.data.local.NoteEntity
import com.example.security.PasscodeManager
import com.example.security.SecretGateway
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AppBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.InkDark
import com.example.ui.theme.LineGray
import com.example.ui.theme.MutedGray
import com.example.ui.theme.SurfaceGray
import com.example.util.ExportUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

private val RECOVERY_TRIGGER_REGEX = Regex(
    "recovery:([A-Za-z0-9]{4}-?[A-Za-z0-9]{4}-?[A-Za-z0-9]{4}-?[A-Za-z0-9]{4})$",
    RegexOption.IGNORE_CASE,
)

/**
 * Full-screen note editor with autosave, undo/redo, pin, category move, note info,
 * copy/share/PDF/image export, and silent cursor-aware secret passcode interception.
 */
@Composable
fun NoteEditorScreen(
    initialNote: NoteEntity,
    categories: List<CategoryEntity>,
    allNotes: List<NoteEntity>,
    passcodeManager: PasscodeManager,
    onSave: (NoteEntity) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
    onSecretUnlocked: () -> Unit,
    onRecoveryResetTriggered: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var noteState by remember(initialNote.id) { mutableStateOf(initialNote) }
    var titleField by remember(initialNote.id) {
        mutableStateOf(TextFieldValue(initialNote.title, TextRange(initialNote.title.length)))
    }
    var bodyField by remember(initialNote.id) {
        mutableStateOf(TextFieldValue(initialNote.content, TextRange(initialNote.content.length)))
    }
    var saveStatus by remember { mutableStateOf("تم الحفظ") }
    var autoSaveJob by remember { mutableStateOf<Job?>(null) }
    var showOverflow by remember { mutableStateOf(false) }
    var showMoveCategory by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var unlockTriggered by remember { mutableStateOf(false) }

    val undoStack = remember(initialNote.id) { mutableStateListOf<Pair<String, String>>() }
    val redoStack = remember(initialNote.id) { mutableStateListOf<Pair<String, String>>() }

    fun pushUndo(prevTitle: String, prevBody: String) {
        if (undoStack.lastOrNull() == (prevTitle to prevBody)) return
        undoStack.add(prevTitle to prevBody)
        if (undoStack.size > 40) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun persistNow(t: String, c: String, meta: NoteEntity = noteState) {
        val updated = meta.copy(title = t, content = c, updatedAt = System.currentTimeMillis())
        noteState = updated
        onSave(updated)
        saveStatus = "تم الحفظ"
    }

    fun scheduleAutosave(t: String, c: String) {
        autoSaveJob?.cancel()
        saveStatus = "جارٍ الحفظ..."
        autoSaveJob = scope.launch {
            delay(450L)
            if (!unlockTriggered) {
                persistNow(t, c)
            }
        }
    }

    fun handleBackPress() {
        autoSaveJob?.cancel()
        if (!unlockTriggered) {
            persistNow(titleField.text, bodyField.text)
        }
        onBack()
    }

    BackHandler(onBack = ::handleBackPress)

    fun checkSecretInterception(newField: TextFieldValue, isTitle: Boolean) {
        if (unlockTriggered) return
        val text = newField.text
        val cursor = newField.selection.end.coerceIn(0, text.length)
        if (text.length < SecretGateway.MIN_LENGTH) return

        val beforeCursor = text.substring(0, cursor)
        val recoveryMatch = RECOVERY_TRIGGER_REGEX.find(beforeCursor)

        scope.launch {
            if (recoveryMatch != null) {
                val rawCode = recoveryMatch.groupValues[1]
                val recoveryValid = withContext(Dispatchers.Default) {
                    passcodeManager.verifyRecoveryCode(rawCode)
                }
                if (recoveryValid && !unlockTriggered) {
                    unlockTriggered = true
                    autoSaveJob?.cancel()
                    undoStack.clear()
                    redoStack.clear()

                    val cleanedFieldText = text.removeRange(recoveryMatch.range)
                    val newCursorPos = recoveryMatch.range.first.coerceIn(0, cleanedFieldText.length)
                    val cleanedTitle = if (isTitle) cleanedFieldText else titleField.text
                    val cleanedBody = if (isTitle) bodyField.text else cleanedFieldText
                    if (isTitle) {
                        titleField = TextFieldValue(cleanedTitle, TextRange(newCursorPos))
                    } else {
                        bodyField = TextFieldValue(cleanedBody, TextRange(newCursorPos))
                    }

                    if (cleanedTitle.isBlank() && cleanedBody.isBlank()) {
                        onDelete(noteState.id)
                    } else {
                        onSave(noteState.copy(title = cleanedTitle, content = cleanedBody, updatedAt = System.currentTimeMillis()))
                    }
                    onRecoveryResetTriggered(rawCode)
                    return@launch
                }
            }

            if (unlockTriggered) return@launch

            val matchedCandidate = withContext(Dispatchers.Default) {
                SecretGateway.scanAtCursor(text, cursor) { candidate ->
                    runBlocking { passcodeManager.matchesTriggerQuick(candidate) }
                }
            }
            if (!matchedCandidate.matched) return@launch

            val verified = withContext(Dispatchers.Default) {
                passcodeManager.verifyPasscodeFull(matchedCandidate.matchedCode)
            }
            if (!verified || unlockTriggered) return@launch

            // Verified! Immediately intercept, remove ONLY passcode text, cancel autosave, wipe undo stack
            unlockTriggered = true
            autoSaveJob?.cancel()
            undoStack.clear()
            redoStack.clear()

            val cleanedTitle = if (isTitle) matchedCandidate.cleanedText else titleField.text
            val cleanedBody = if (isTitle) bodyField.text else matchedCandidate.cleanedText
            if (isTitle) {
                titleField = TextFieldValue(cleanedTitle, TextRange(matchedCandidate.newCursor))
            } else {
                bodyField = TextFieldValue(cleanedBody, TextRange(matchedCandidate.newCursor))
            }

            if (cleanedTitle.isBlank() && cleanedBody.isBlank()) {
                onDelete(noteState.id)
            } else {
                onSave(noteState.copy(title = cleanedTitle, content = cleanedBody, updatedAt = System.currentTimeMillis()))
            }
            onSecretUnlocked()
        }
    }

    val categoryName = remember(noteState.categoryId, categories) {
        categories.firstOrNull { it.id == noteState.categoryId }?.name ?: "بدون تصنيف"
    }
    val wordCount = remember(titleField.text, bodyField.text) {
        "${titleField.text} ${bodyField.text}".trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AppBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .background(AppBg),
        ) {
            // Top bar matching original editor
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = ::handleBackPress,
                        modifier = Modifier.testTag("editor_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "رجوع",
                            tint = InkDark,
                        )
                    }
                    Text(
                        text = saveStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedGray,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (undoStack.isNotEmpty()) {
                                val (prevT, prevB) = undoStack.removeAt(undoStack.lastIndex)
                                redoStack.add(titleField.text to bodyField.text)
                                titleField = TextFieldValue(prevT, TextRange(prevT.length))
                                bodyField = TextFieldValue(prevB, TextRange(prevB.length))
                                scheduleAutosave(prevT, prevB)
                            }
                        },
                        enabled = undoStack.isNotEmpty(),
                        modifier = Modifier.testTag("editor_undo_button"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Undo,
                            contentDescription = "تراجع",
                            tint = if (undoStack.isNotEmpty()) InkDark else MutedGray.copy(alpha = 0.4f),
                        )
                    }
                    IconButton(
                        onClick = {
                            if (redoStack.isNotEmpty()) {
                                val (nextT, nextB) = redoStack.removeAt(redoStack.lastIndex)
                                undoStack.add(titleField.text to bodyField.text)
                                titleField = TextFieldValue(nextT, TextRange(nextT.length))
                                bodyField = TextFieldValue(nextB, TextRange(nextB.length))
                                scheduleAutosave(nextT, nextB)
                            }
                        },
                        enabled = redoStack.isNotEmpty(),
                        modifier = Modifier.testTag("editor_redo_button"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.Redo,
                            contentDescription = "إعادة",
                            tint = if (redoStack.isNotEmpty()) InkDark else MutedGray.copy(alpha = 0.4f),
                        )
                    }
                    IconButton(
                        onClick = {
                            val fullText = buildString {
                                if (titleField.text.isNotBlank()) append(titleField.text).append("\n\n")
                                append(bodyField.text)
                            }
                            ExportUtils.copyToClipboard(context, "note", fullText)
                            scope.launch { snackbarHostState.showSnackbar("تم نسخ الملاحظة") }
                        },
                        modifier = Modifier.testTag("editor_copy_button"),
                    ) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "نسخ", tint = InkDark, modifier = Modifier.size(20.dp))
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflow = true },
                            modifier = Modifier.testTag("editor_overflow_button"),
                        ) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "المزيد", tint = InkDark)
                        }
                        DropdownMenu(
                            expanded = showOverflow,
                            onDismissRequest = { showOverflow = false },
                            containerColor = AppBg,
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (noteState.isPinned) "إلغاء التثبيت" else "تثبيت الملاحظة") },
                                leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    val updated = noteState.copy(isPinned = !noteState.isPinned)
                                    persistNow(titleField.text, bodyField.text, updated)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(if (updated.isPinned) "تم التثبيت" else "تم إلغاء التثبيت")
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("نقل إلى تصنيف") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.DriveFileMove, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    showMoveCategory = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("مشاركة كنص") },
                                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    ExportUtils.sharePlainText(context, titleField.text, bodyField.text)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("تصدير كملف PDF") },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    ExportUtils.exportNoteToPdfAndShare(context, titleField.text, bodyField.text)
                                        .onFailure {
                                            scope.launch { snackbarHostState.showSnackbar("تعذّر تصدير PDF") }
                                        }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("تصدير كصورة") },
                                leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    ExportUtils.exportNoteToImageAndShare(context, titleField.text, bodyField.text)
                                        .onFailure {
                                            scope.launch { snackbarHostState.showSnackbar("تعذّر تصدير الصورة") }
                                        }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("تفاصيل الملاحظة") },
                                leadingIcon = { Icon(Icons.Outlined.Info, contentDescription = null) },
                                onClick = {
                                    showOverflow = false
                                    showInfoDialog = true
                                },
                            )
                            HorizontalDivider(color = LineGray)
                            DropdownMenuItem(
                                text = { Text("حذف الملاحظة", color = DangerRed) },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = DangerRed) },
                                onClick = {
                                    showOverflow = false
                                    showDeleteConfirm = true
                                },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = LineGray)

            // Meta strip (category chip + counts)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceGray)
                        .clickable { showMoveCategory = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = categoryName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MutedGray,
                    )
                }
                Text(
                    text = "$wordCount كلمة • ${bodyField.text.length} حرف",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedGray,
                )
            }

            // Title & body editors
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                BasicTextField(
                    value = titleField,
                    onValueChange = { next ->
                        if (next.text != titleField.text) {
                            pushUndo(titleField.text, bodyField.text)
                            titleField = next
                            scheduleAutosave(next.text, bodyField.text)
                            checkSecretInterception(next, isTitle = true)
                        } else {
                            titleField = next
                        }
                    },
                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = InkDark,
                    ),
                    cursorBrush = SolidColor(AccentBlue),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (titleField.text.isEmpty()) {
                                Text(
                                    "العنوان",
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 22.sp,
                                        color = MutedGray.copy(alpha = 0.6f),
                                    ),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_title_input"),
                )

                Spacer(modifier = Modifier.height(14.dp))

                BasicTextField(
                    value = bodyField,
                    onValueChange = { next ->
                        if (next.text != bodyField.text) {
                            pushUndo(titleField.text, bodyField.text)
                            bodyField = next
                            scheduleAutosave(titleField.text, next.text)
                            checkSecretInterception(next, isTitle = false)
                        } else {
                            bodyField = next
                        }
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        lineHeight = 27.sp,
                        color = InkDark,
                    ),
                    cursorBrush = SolidColor(AccentBlue),
                    decorationBox = { inner ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 120.dp),
                        ) {
                            if (bodyField.text.isEmpty()) {
                                Text(
                                    "ابدأ الكتابة هنا...",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 16.sp,
                                        color = MutedGray.copy(alpha = 0.6f),
                                    ),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_body_input"),
                )
            }
        }
    }

    if (showMoveCategory) {
        CategoryPickerDialog(
            categories = categories,
            notes = allNotes,
            selectedCategoryId = noteState.categoryId,
            includeAllOption = false,
            title = "نقل إلى تصنيف",
            onSelect = { newCatId ->
                val updated = noteState.copy(categoryId = newCatId)
                persistNow(titleField.text, bodyField.text, updated)
                scope.launch { snackbarHostState.showSnackbar("تم نقل الملاحظة") }
            },
            onDismiss = { showMoveCategory = false },
        )
    }

    if (showInfoDialog) {
        NoteInfoDialog(
            note = noteState.copy(title = titleField.text, content = bodyField.text),
            categoryName = categoryName,
            onDismiss = { showInfoDialog = false },
        )
    }

    if (showDeleteConfirm) {
        ConfirmDangerDialog(
            title = "حذف الملاحظة؟",
            message = "هل تريد حذف هذه الملاحظة نهائياً؟",
            confirmLabel = "حذف",
            onConfirm = {
                autoSaveJob?.cancel()
                onDelete(noteState.id)
                onBack()
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}
