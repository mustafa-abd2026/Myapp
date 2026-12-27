package com.example.ui.notebook

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.CategoryEntity
import com.example.data.local.NoteEntity
import com.example.data.local.NotebookRepository
import com.example.data.local.TaskEntity
import com.example.security.ArabicTextNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

enum class NotebookTab { TASKS, NOTES }
enum class NoteSortMode { UPDATED_DESC, CREATED_DESC, TITLE_ASC }
enum class TaskFilterMode { ALL, ACTIVE, COMPLETED }

data class NotebookUiState(
    val activeTab: NotebookTab = NotebookTab.NOTES,
    val selectedCategoryId: String = NoteEntity.ALL_ID,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val isGridMode: Boolean = true,
    val sortMode: NoteSortMode = NoteSortMode.UPDATED_DESC,
    val taskFilter: TaskFilterMode = TaskFilterMode.ALL,
    val categories: List<CategoryEntity> = emptyList(),
    val allNotes: List<NoteEntity> = emptyList(),
    val visibleNotes: List<NoteEntity> = emptyList(),
    val allTasks: List<TaskEntity> = emptyList(),
    val visibleTasks: List<TaskEntity> = emptyList(),
    val toastMessage: String? = null,
)

class NotebookViewModel(
    private val repository: NotebookRepository,
) : ViewModel() {

    private val _activeTab = MutableStateFlow(NotebookTab.NOTES)
    private val _selectedCategoryId = MutableStateFlow(NoteEntity.ALL_ID)
    private val _searchQuery = MutableStateFlow("")
    private val _isSearchActive = MutableStateFlow(false)
    private val _isGridMode = MutableStateFlow(true)
    private val _sortMode = MutableStateFlow(NoteSortMode.UPDATED_DESC)
    private val _taskFilter = MutableStateFlow(TaskFilterMode.ALL)
    private val _toastMessage = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            repository.ensureDefaultCategory()
        }
    }

    val uiState: StateFlow<NotebookUiState> = combine(
        combine(
            _activeTab,
            _selectedCategoryId,
            _searchQuery,
            _isSearchActive,
            _isGridMode,
        ) { tab, catId, query, searching, grid ->
            FiveTuple(tab, catId, query, searching, grid)
        },
        combine(_sortMode, _taskFilter, _toastMessage) { sort, filter, toast ->
            Triple(sort, filter, toast)
        },
        repository.observeCategories(),
        repository.observeNotes(),
        repository.observeTasks(),
    ) { nav, opts, categories, notes, tasks ->
        val (tab, catId, query, searching, grid) = nav
        val (sort, filter, toast) = opts

        val filteredNotes = notes.filter { note ->
            val inCategory = if (searching && query.isNotBlank()) {
                true // Global search across all categories like prototype
            } else {
                catId == NoteEntity.ALL_ID || note.categoryId == catId
            }
            val matchesQuery = ArabicTextNormalizer.matches(query, note.title, note.content)
            inCategory && matchesQuery
        }.let { list ->
            when (sort) {
                NoteSortMode.UPDATED_DESC -> list.sortedWith(
                    compareByDescending<NoteEntity> { it.isPinned }.thenByDescending { it.updatedAt }
                )
                NoteSortMode.CREATED_DESC -> list.sortedWith(
                    compareByDescending<NoteEntity> { it.isPinned }.thenByDescending { it.createdAt }
                )
                NoteSortMode.TITLE_ASC -> list.sortedWith(
                    compareByDescending<NoteEntity> { it.isPinned }
                        .thenBy { (it.title.ifBlank { it.content }).lowercase() }
                )
            }
        }

        val filteredTasks = tasks.filter { task ->
            val matchesStatus = when (filter) {
                TaskFilterMode.ALL -> true
                TaskFilterMode.ACTIVE -> !task.completed
                TaskFilterMode.COMPLETED -> task.completed
            }
            val matchesQuery = ArabicTextNormalizer.matches(query, task.title, task.notes)
            matchesStatus && matchesQuery
        }

        val validCatId = if (catId == NoteEntity.ALL_ID || categories.any { it.id == catId }) {
            catId
        } else {
            NoteEntity.ALL_ID
        }

        NotebookUiState(
            activeTab = tab,
            selectedCategoryId = validCatId,
            searchQuery = query,
            isSearchActive = searching,
            isGridMode = grid,
            sortMode = sort,
            taskFilter = filter,
            categories = categories,
            allNotes = notes,
            visibleNotes = filteredNotes,
            allTasks = tasks,
            visibleTasks = filteredTasks,
            toastMessage = toast,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = NotebookUiState(),
    )

    private data class FiveTuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
    )

    fun selectTab(tab: NotebookTab) {
        _activeTab.value = tab
    }

    fun selectCategory(categoryId: String) {
        _selectedCategoryId.value = categoryId
    }

    fun toggleSearch(active: Boolean) {
        _isSearchActive.value = active
        if (!active) _searchQuery.value = ""
    }

    fun updateSearchQuery(q: String) {
        _searchQuery.value = q
    }

    fun toggleViewMode() {
        _isGridMode.value = !_isGridMode.value
    }

    fun setSortMode(mode: NoteSortMode) {
        _sortMode.value = mode
    }

    fun setTaskFilter(mode: TaskFilterMode) {
        _taskFilter.value = mode
    }

    fun createNewNoteDraft(): NoteEntity {
        val now = System.currentTimeMillis()
        val targetCat = _selectedCategoryId.value.takeIf { it != NoteEntity.ALL_ID }
            ?: NoteEntity.UNCATEGORIZED_ID
        return NoteEntity(
            id = "note_${UUID.randomUUID()}",
            title = "",
            content = "",
            categoryId = targetCat,
            isPinned = false,
            createdAt = now,
            updatedAt = now,
        )
    }

    fun saveNote(note: NoteEntity) {
        viewModelScope.launch {
            if (note.title.isBlank() && note.content.isBlank()) {
                repository.deleteNote(note.id)
            } else {
                repository.saveNote(note)
            }
        }
    }

    fun deleteNote(noteId: String, showToast: Boolean = true) {
        viewModelScope.launch {
            repository.deleteNote(noteId)
            if (showToast) postToast("تم حذف الملاحظة")
        }
    }

    fun togglePin(note: NoteEntity) {
        viewModelScope.launch {
            repository.togglePin(note)
            postToast(if (!note.isPinned) "تم تثبيت الملاحظة" else "تم إلغاء تثبيت الملاحظة")
        }
    }

    fun moveNoteCategory(note: NoteEntity, categoryId: String) {
        viewModelScope.launch {
            repository.moveNoteToCategory(note, categoryId)
            postToast("تم نقل الملاحظة")
        }
    }

    fun saveCategory(name: String, existingId: String? = null) {
        viewModelScope.launch {
            val clean = name.trim()
            if (clean.isEmpty()) return@launch
            repository.saveCategory(clean, existingId)
            postToast(if (existingId == null) "تم إنشاء التصنيف" else "تم تعديل التصنيف")
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCategory(categoryId)
            if (_selectedCategoryId.value == categoryId) {
                _selectedCategoryId.value = NoteEntity.ALL_ID
            }
            postToast("تم حذف التصنيف ونقل ملاحظاته إلى بدون تصنيف")
        }
    }

    fun saveTask(title: String, notes: String, existing: TaskEntity? = null) {
        viewModelScope.launch {
            if (title.isBlank()) return@launch
            repository.saveTask(title, notes, existing)
            postToast(if (existing == null) "تمت إضافة المهمة" else "تم تحديث المهمة")
        }
    }

    fun toggleTask(task: TaskEntity) {
        viewModelScope.launch {
            repository.toggleTask(task)
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
            postToast("تم حذف المهمة")
        }
    }

    fun clearCompletedTasks() {
        viewModelScope.launch {
            repository.clearCompletedTasks()
            postToast("تم مسح المهام المكتملة")
        }
    }

    suspend fun exportBackupJson(): String = repository.exportBackupJson()

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            val result = repository.importBackupJson(json)
            result.onSuccess { (cats, notes, tasks) ->
                postToast("تمت الاستعادة: $notes ملاحظة، $tasks مهمة، $cats تصنيف")
            }.onFailure { err ->
                postToast(err.message ?: "تعذّرت قراءة ملف النسخة الاحتياطية")
            }
        }
    }

    fun postToast(message: String) {
        _toastMessage.value = message
    }

    fun consumeToast() {
        _toastMessage.value = null
    }
}
