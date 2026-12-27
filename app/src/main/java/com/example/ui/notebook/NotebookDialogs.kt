package com.example.ui.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CategoryEntity
import com.example.data.local.NoteEntity
import com.example.data.local.TaskEntity
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentSoftBlue
import com.example.ui.theme.AppBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.InkDark
import com.example.ui.theme.LineGray
import com.example.ui.theme.MutedGray
import com.example.ui.theme.SurfaceGray
import com.example.util.ExportUtils

@Composable
fun CategoryPickerDialog(
    categories: List<CategoryEntity>,
    notes: List<NoteEntity>,
    selectedCategoryId: String,
    includeAllOption: Boolean,
    title: String,
    onSelect: (String) -> Unit,
    onManageCategories: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (includeAllOption) {
                        item {
                            CategoryRowItem(
                                label = "جميع الملاحظات",
                                count = notes.size,
                                selected = selectedCategoryId == NoteEntity.ALL_ID,
                                onClick = {
                                    onSelect(NoteEntity.ALL_ID)
                                    onDismiss()
                                },
                            )
                        }
                    }
                    items(categories, key = { it.id }) { cat ->
                        val count = notes.count { it.categoryId == cat.id }
                        CategoryRowItem(
                            label = cat.name,
                            count = count,
                            selected = selectedCategoryId == cat.id,
                            onClick = {
                                onSelect(cat.id)
                                onDismiss()
                            },
                        )
                    }
                }
                if (onManageCategories != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = LineGray)
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(
                        onClick = {
                            onDismiss()
                            onManageCategories()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manage_categories_button"),
                    ) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("إدارة التصنيفات")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        },
    )
}

@Composable
private fun CategoryRowItem(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) AccentSoftBlue else SurfaceGray.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.Folder,
            contentDescription = null,
            tint = if (selected) AccentBlue else MutedGray,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) AccentBlue else InkDark,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count",
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) AccentBlue else MutedGray,
        )
        if (selected) {
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = "محدد",
                tint = AccentBlue,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun ManageCategoriesDialog(
    categories: List<CategoryEntity>,
    notes: List<NoteEntity>,
    onAddCategory: (String) -> Unit,
    onRenameCategory: (CategoryEntity, String) -> Unit,
    onDeleteCategory: (CategoryEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var editingCat by remember { mutableStateOf<CategoryEntity?>(null) }
    var editName by remember { mutableStateOf("") }
    var deletingCat by remember { mutableStateOf<CategoryEntity?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = { Text("إدارة التصنيفات", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { if (it.length <= 40) newName = it },
                        placeholder = { Text("تصنيف جديد...") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_category_input"),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentBlue,
                            unfocusedBorderColor = LineGray,
                            focusedContainerColor = AppBg,
                            unfocusedContainerColor = SurfaceGray,
                        ),
                    )
                    Button(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onAddCategory(newName)
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("add_category_button"),
                    ) {
                        Text("إضافة")
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(categories, key = { it.id }) { cat ->
                        val count = notes.count { it.categoryId == cat.id }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceGray,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "$count ملاحظة",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (!cat.isSystem) {
                                    IconButton(onClick = {
                                        editingCat = cat
                                        editName = cat.name
                                    }) {
                                        Icon(
                                            Icons.Outlined.Edit,
                                            contentDescription = "تعديل التصنيف",
                                            tint = MutedGray,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(onClick = { deletingCat = cat }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = "حذف التصنيف",
                                            tint = DangerRed,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("تم") }
        },
    )

    editingCat?.let { cat ->
        AlertDialog(
            onDismissRequest = { editingCat = null },
            containerColor = AppBg,
            title = { Text("تعديل اسم التصنيف") },
            text = {
                OutlinedTextField(
                    value = editName,
                    onValueChange = { if (it.length <= 40) editName = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editName.isNotBlank()) {
                            onRenameCategory(cat, editName)
                            editingCat = null
                        }
                    },
                ) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { editingCat = null }) { Text("إلغاء") }
            },
        )
    }

    deletingCat?.let { cat ->
        AlertDialog(
            onDismissRequest = { deletingCat = null },
            containerColor = AppBg,
            title = { Text("حذف التصنيف؟") },
            text = {
                Text("سيتم حذف «${cat.name}» ونقل ملاحظاته إلى «بدون تصنيف» دون حذف أي ملاحظة.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCategory(cat)
                        deletingCat = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                ) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { deletingCat = null }) { Text("إلغاء") }
            },
        )
    }
}

@Composable
fun SortNotesDialog(
    currentMode: NoteSortMode,
    onSelect: (NoteSortMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        NoteSortMode.UPDATED_DESC to "الأحدث تعديلاً",
        NoteSortMode.CREATED_DESC to "الأحدث إنشاءً",
        NoteSortMode.TITLE_ASC to "أبجدياً (أ - ي)",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = { Text("ترتيب الملاحظات") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { (mode, label) ->
                    val selected = mode == currentMode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) AccentSoftBlue else SurfaceGray.copy(alpha = 0.6f))
                            .clickable {
                                onSelect(mode)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) AccentBlue else InkDark,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Icon(Icons.Outlined.Check, contentDescription = null, tint = AccentBlue)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        },
    )
}

@Composable
fun TaskEditorDialog(
    existing: TaskEntity?,
    onSave: (title: String, notes: String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(existing?.title.orEmpty()) }
    var notes by remember { mutableStateOf(existing?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = {
            Text(
                if (existing == null) "مهمة جديدة" else "تعديل المهمة",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 200) title = it },
                    label = { Text("عنوان المهمة") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_title_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = LineGray,
                    ),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 1000) notes = it },
                    label = { Text("تفاصيل إضافية (اختياري)") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("task_notes_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = LineGray,
                    ),
                )
                if (existing != null && onDelete != null) {
                    TextButton(
                        onClick = {
                            onDelete()
                            onDismiss()
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = DangerRed),
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("حذف المهمة")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        onSave(title, notes)
                        onDismiss()
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_task_button"),
            ) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}

@Composable
fun NoteInfoDialog(
    note: NoteEntity,
    categoryName: String,
    onDismiss: () -> Unit,
) {
    val words = remember(note.title, note.content) {
        "${note.title} ${note.content}".trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }
    val chars = note.content.length

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = { Text("تفاصيل الملاحظة", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoRow("التصنيف", categoryName)
                InfoRow("تاريخ الإنشاء", ExportUtils.formatArabicDate(note.createdAt))
                InfoRow("آخر تعديل", ExportUtils.formatArabicDate(note.updatedAt))
                InfoRow("عدد الكلمات", "$words")
                InfoRow("عدد الأحرف", "$chars")
                InfoRow("التثبيت", if (note.isPinned) "مثبتة" else "غير مثبتة")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("حسناً") }
        },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MutedGray)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun ConfirmDangerDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium, color = MutedGray) },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = DangerRed),
                modifier = Modifier.testTag("confirm_danger_button"),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        },
    )
}

@Composable
fun BackupRestoreDialog(
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = { Text("النسخ الاحتياطي والاستعادة", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "يتم حفظ الملاحظات والمهام والتصنيفات فقط في ملف JSON محلي بدون أي بيانات حساسة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedGray,
                )
                Button(
                    onClick = {
                        onDismiss()
                        onExportJson()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_backup_button"),
                ) {
                    Text("تصدير نسخة احتياطية (JSON)")
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceGray)
                        .clickable {
                            onDismiss()
                            onImportJson()
                        }
                        .padding(vertical = 14.dp)
                        .testTag("import_backup_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "استعادة نسخة احتياطية",
                        style = MaterialTheme.typography.labelLarge,
                        color = InkDark,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        },
    )
}
