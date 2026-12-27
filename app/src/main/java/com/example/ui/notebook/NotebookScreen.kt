package com.example.ui.notebook

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.NoteEntity
import com.example.data.local.TaskEntity
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentHoverBlue
import com.example.ui.theme.AccentSoftBlue
import com.example.ui.theme.AppBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmptyIconGray
import com.example.ui.theme.InkDark
import com.example.ui.theme.LineGray
import com.example.ui.theme.MutedGray
import com.example.ui.theme.SurfaceGray
import com.example.ui.theme.TaskBorderGray
import com.example.util.ExportUtils

/**
 * Main normal Notebook & Tasks UI faithful to the original index.html prototype.
 * Intentionally contains ZERO references or visual hints to any private messaging system.
 */
@Composable
fun NotebookScreen(
    state: NotebookUiState,
    viewModel: NotebookViewModel,
    onOpenNote: (NoteEntity) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showCategoryPicker by remember { mutableStateOf(false) }
    var showManageCategories by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showClearCompletedConfirm by remember { mutableStateOf(false) }
    var showTaskDialog by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    val currentCategoryLabel = remember(state.selectedCategoryId, state.categories) {
        if (state.selectedCategoryId == NoteEntity.ALL_ID) {
            "جميع الملاحظات"
        } else {
            state.categories.firstOrNull { it.id == state.selectedCategoryId }?.name ?: "بدون تصنيف"
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AppBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (state.activeTab == NotebookTab.NOTES) {
                        onOpenNote(viewModel.createNewNoteDraft())
                    } else {
                        editingTask = null
                        showTaskDialog = true
                    }
                },
                shape = CircleShape,
                containerColor = AccentBlue,
                contentColor = Color.White,
                elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                modifier = Modifier
                    .size(56.dp)
                    .testTag("fab_add"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = if (state.activeTab == NotebookTab.NOTES) "إضافة ملاحظة" else "إضافة مهمة",
                    modifier = Modifier.size(28.dp),
                )
            }
        },
        bottomBar = {
            NotebookBottomBar(
                activeTab = state.activeTab,
                onSelectTab = viewModel::selectTab,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(AppBg),
        ) {
            // Top bar matching original prototype
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                if (state.isSearchActive) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = viewModel::updateSearchQuery,
                            placeholder = {
                                Text(
                                    if (state.activeTab == NotebookTab.NOTES) "ابحث في الملاحظات..." else "ابحث في المهام...",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Outlined.Search, contentDescription = null, tint = MutedGray)
                            },
                            trailingIcon = {
                                IconButton(onClick = { viewModel.toggleSearch(false) }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "إغلاق البحث", tint = InkDark)
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentBlue,
                                unfocusedBorderColor = LineGray,
                                focusedContainerColor = AppBg,
                                unfocusedContainerColor = SurfaceGray,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("search_input"),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (state.activeTab == NotebookTab.NOTES) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showCategoryPicker = true }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                    .testTag("category_picker_button"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = currentCategoryLabel,
                                    style = MaterialTheme.typography.headlineMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Outlined.KeyboardArrowDown,
                                    contentDescription = "اختر التصنيف",
                                    tint = InkDark,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        } else {
                            Text(
                                text = "المهام",
                                style = MaterialTheme.typography.headlineMedium,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.toggleSearch(true) },
                                modifier = Modifier.testTag("search_toggle_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Search,
                                    contentDescription = "بحث",
                                    tint = InkDark,
                                )
                            }

                            if (state.activeTab == NotebookTab.NOTES) {
                                IconButton(
                                    onClick = viewModel::toggleViewMode,
                                    modifier = Modifier.testTag("view_mode_toggle_button"),
                                ) {
                                    Icon(
                                        imageVector = if (state.isGridMode) Icons.Outlined.ViewAgenda else Icons.Outlined.GridView,
                                        contentDescription = if (state.isGridMode) "عرض قائمة" else "عرض شبكة",
                                        tint = InkDark,
                                    )
                                }
                            }

                            Box {
                                IconButton(
                                    onClick = { showOverflowMenu = true },
                                    modifier = Modifier.testTag("overflow_menu_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MoreVert,
                                        contentDescription = "خيارات",
                                        tint = InkDark,
                                    )
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false },
                                    containerColor = AppBg,
                                ) {
                                    if (state.activeTab == NotebookTab.NOTES) {
                                        DropdownMenuItem(
                                            text = { Text("ترتيب الملاحظات") },
                                            leadingIcon = { Icon(Icons.Outlined.Sort, contentDescription = null) },
                                            onClick = {
                                                showOverflowMenu = false
                                                showSortDialog = true
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("إدارة التصنيفات") },
                                            leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null) },
                                            onClick = {
                                                showOverflowMenu = false
                                                showManageCategories = true
                                            },
                                        )
                                    } else {
                                        val completedCount = state.allTasks.count { it.completed }
                                        DropdownMenuItem(
                                            text = { Text("مسح المهام المكتملة ($completedCount)") },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Outlined.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = if (completedCount > 0) DangerRed else MutedGray,
                                                )
                                            },
                                            enabled = completedCount > 0,
                                            onClick = {
                                                showOverflowMenu = false
                                                showClearCompletedConfirm = true
                                            },
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("نسخ احتياطي / استعادة") },
                                        leadingIcon = { Icon(Icons.Outlined.UploadFile, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showBackupDialog = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Task filter chips (matching original prototype)
                if (state.activeTab == NotebookTab.TASKS) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val chips = listOf(
                            TaskFilterMode.ALL to "الكل",
                            TaskFilterMode.ACTIVE to "قيد التنفيذ",
                            TaskFilterMode.COMPLETED to "مكتملة",
                        )
                        items(chips) { (mode, label) ->
                            val selected = state.taskFilter == mode
                            Surface(
                                shape = CircleShape,
                                color = if (selected) AccentSoftBlue else SurfaceGray,
                                border = BorderStroke(1.dp, if (selected) AccentBlue else LineGray),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { viewModel.setTaskFilter(mode) }
                                    .testTag("task_filter_${mode.name.lowercase()}"),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) AccentHoverBlue else MutedGray,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Main content area
            if (state.activeTab == NotebookTab.NOTES) {
                NotesContent(
                    state = state,
                    onOpenNote = onOpenNote,
                    onTogglePin = viewModel::togglePin,
                )
            } else {
                TasksContent(
                    state = state,
                    onToggleTask = viewModel::toggleTask,
                    onEditTask = { task ->
                        editingTask = task
                        showTaskDialog = true
                    },
                )
            }
        }
    }

    if (showCategoryPicker) {
        CategoryPickerDialog(
            categories = state.categories,
            notes = state.allNotes,
            selectedCategoryId = state.selectedCategoryId,
            includeAllOption = true,
            title = "التصنيفات",
            onSelect = viewModel::selectCategory,
            onManageCategories = { showManageCategories = true },
            onDismiss = { showCategoryPicker = false },
        )
    }

    if (showManageCategories) {
        ManageCategoriesDialog(
            categories = state.categories,
            notes = state.allNotes,
            onAddCategory = { name -> viewModel.saveCategory(name) },
            onRenameCategory = { cat, name -> viewModel.saveCategory(name, cat.id) },
            onDeleteCategory = { cat -> viewModel.deleteCategory(cat.id) },
            onDismiss = { showManageCategories = false },
        )
    }

    if (showSortDialog) {
        SortNotesDialog(
            currentMode = state.sortMode,
            onSelect = viewModel::setSortMode,
            onDismiss = { showSortDialog = false },
        )
    }

    if (showTaskDialog) {
        TaskEditorDialog(
            existing = editingTask,
            onSave = { title, notes -> viewModel.saveTask(title, notes, editingTask) },
            onDelete = editingTask?.let { t -> { viewModel.deleteTask(t.id) } },
            onDismiss = { showTaskDialog = false },
        )
    }

    if (showClearCompletedConfirm) {
        ConfirmDangerDialog(
            title = "مسح المهام المكتملة؟",
            message = "سيتم حذف جميع المهام المكتملة نهائياً.",
            confirmLabel = "مسح",
            onConfirm = viewModel::clearCompletedTasks,
            onDismiss = { showClearCompletedConfirm = false },
        )
    }

    if (showBackupDialog) {
        BackupRestoreDialog(
            onExportJson = onExportBackup,
            onImportJson = onImportBackup,
            onDismiss = { showBackupDialog = false },
        )
    }
}

@Composable
private fun NotesContent(
    state: NotebookUiState,
    onOpenNote: (NoteEntity) -> Unit,
    onTogglePin: (NoteEntity) -> Unit,
) {
    if (state.isSearchActive && state.searchQuery.isNotBlank()) {
        Text(
            text = "نتائج البحث في جميع التصنيفات (${state.visibleNotes.size})",
            style = MaterialTheme.typography.bodySmall,
            color = MutedGray,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        )
    }

    if (state.visibleNotes.isEmpty()) {
        EmptyStateView(
            icon = Icons.Outlined.Description,
            message = if (state.searchQuery.isNotBlank()) "لا توجد ملاحظات مطابقة للبحث" else "لا توجد ملاحظات",
        )
        return
    }

    val categoryNames = remember(state.categories) {
        state.categories.associateBy({ it.id }, { it.name })
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columns = when {
            !state.isGridMode -> 1
            maxWidth >= 600.dp -> 3
            else -> 2
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(state.visibleNotes, key = { it.id }) { note ->
                NoteCard(
                    note = note,
                    categoryName = categoryNames[note.categoryId] ?: "بدون تصنيف",
                    isCompactGrid = state.isGridMode,
                    onClick = { onOpenNote(note) },
                    onTogglePin = { onTogglePin(note) },
                )
            }
        }
    }
}

@Composable
private fun NoteCard(
    note: NoteEntity,
    categoryName: String,
    isCompactGrid: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceGray,
        border = BorderStroke(1.dp, if (note.isPinned) AccentBlue.copy(alpha = 0.4f) else LineGray),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("note_card_${note.id}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = note.title.ifBlank { "بدون عنوان" },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = InkDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (note.isPinned) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = "مثبتة",
                        tint = AccentBlue,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onTogglePin),
                    )
                }
            }
            if (note.content.isNotBlank()) {
                Text(
                    text = note.content,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 20.sp),
                    color = MutedGray,
                    maxLines = if (isCompactGrid) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ExportUtils.formatArabicDate(note.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedGray.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!isCompactGrid && categoryName != "بدون تصنيف") {
                    Text(
                        text = categoryName,
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentBlue,
                    )
                }
            }
        }
    }
}

@Composable
private fun TasksContent(
    state: NotebookUiState,
    onToggleTask: (TaskEntity) -> Unit,
    onEditTask: (TaskEntity) -> Unit,
) {
    if (state.visibleTasks.isEmpty()) {
        EmptyStateView(
            icon = Icons.Outlined.CheckBox,
            message = if (state.searchQuery.isNotBlank()) "لا توجد مهام مطابقة للبحث" else "لا توجد مهام",
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(state.visibleTasks, key = { it.id }) { task ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SurfaceGray,
                border = BorderStroke(1.dp, LineGray),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onEditTask(task) }
                    .testTag("task_item_${task.id}"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 48dp accessible touch target around circular checkbox
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { onToggleTask(task) }
                            .testTag("task_toggle_${task.id}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (task.completed) AccentBlue else Color.Transparent)
                                .border(
                                    width = 1.8.dp,
                                    color = if (task.completed) AccentBlue else TaskBorderGray,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (task.completed) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "مكتملة",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp),
                    ) {
                        Text(
                            text = task.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = if (task.completed) MutedGray else InkDark,
                            textDecoration = if (task.completed) TextDecoration.LineThrough else TextDecoration.None,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (task.notes.isNotBlank()) {
                            Text(
                                text = task.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedGray,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyStateView(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    message: String,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = EmptyIconGray,
            modifier = Modifier.size(80.dp),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = MutedGray,
        )
    }
}

@Composable
private fun NotebookBottomBar(
    activeTab: NotebookTab,
    onSelectTab: (NotebookTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppBg)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = LineGray)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BottomNavTab(
                label = "المهام",
                icon = Icons.Outlined.CheckBox,
                selected = activeTab == NotebookTab.TASKS,
                onClick = { onSelectTab(NotebookTab.TASKS) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_tasks"),
            )
            BottomNavTab(
                label = "الملاحظات",
                icon = Icons.Outlined.Description,
                selected = activeTab == NotebookTab.NOTES,
                onClick = { onSelectTab(NotebookTab.NOTES) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_notes"),
            )
        }
    }
}

@Composable
private fun BottomNavTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) AccentBlue else MutedGray
    Column(
        modifier = modifier
            .height(64.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = color,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}
