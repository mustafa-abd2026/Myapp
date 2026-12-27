package com.example.data.local

import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Repository managing local offline-first notebook data (completely isolated from messaging).
 */
class NotebookRepository(private val dao: NotebookDao) {

    fun observeCategories(): Flow<List<CategoryEntity>> = dao.observeCategories()
    fun observeNotes(): Flow<List<NoteEntity>> = dao.observeNotes()
    fun observeTasks(): Flow<List<TaskEntity>> = dao.observeTasks()
    fun observePendingMessages(conversationId: String): Flow<List<PendingMessageEntity>> =
        dao.observePendingMessages(conversationId)

    suspend fun ensureDefaultCategory() {
        val all = dao.getAllCategories()
        if (all.none { it.id == NoteEntity.UNCATEGORIZED_ID }) {
            dao.upsertCategory(
                CategoryEntity(
                    id = NoteEntity.UNCATEGORIZED_ID,
                    name = "بدون تصنيف",
                    isSystem = true,
                    createdAt = 0L,
                )
            )
        }
    }

    suspend fun saveCategory(name: String, existingId: String? = null): CategoryEntity {
        val clean = name.trim().take(40)
        require(clean.isNotEmpty()) { "اسم التصنيف لا يمكن أن يكون فارغاً" }
        val category = CategoryEntity(
            id = existingId ?: "cat_${UUID.randomUUID()}",
            name = clean,
            isSystem = false,
            createdAt = System.currentTimeMillis(),
        )
        dao.upsertCategory(category)
        return category
    }

    suspend fun deleteCategory(categoryId: String) {
        if (categoryId == NoteEntity.UNCATEGORIZED_ID || categoryId == NoteEntity.ALL_ID) return
        dao.reassignNotesCategory(categoryId, NoteEntity.UNCATEGORIZED_ID)
        dao.deleteCategory(categoryId)
    }

    suspend fun saveNote(note: NoteEntity) {
        dao.upsertNote(note.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun getNoteById(noteId: String): NoteEntity? = dao.getNoteById(noteId)

    suspend fun deleteNote(noteId: String) {
        dao.deleteNote(noteId)
    }

    suspend fun togglePin(note: NoteEntity) {
        dao.upsertNote(note.copy(isPinned = !note.isPinned, updatedAt = System.currentTimeMillis()))
    }

    suspend fun moveNoteToCategory(note: NoteEntity, categoryId: String) {
        dao.upsertNote(note.copy(categoryId = categoryId, updatedAt = System.currentTimeMillis()))
    }

    suspend fun saveTask(title: String, notes: String = "", existing: TaskEntity? = null): TaskEntity {
        val now = System.currentTimeMillis()
        val task = if (existing != null) {
            existing.copy(title = title.trim(), notes = notes.trim(), updatedAt = now)
        } else {
            TaskEntity(
                id = "task_${UUID.randomUUID()}",
                title = title.trim(),
                notes = notes.trim(),
                completed = false,
                createdAt = now,
                updatedAt = now,
            )
        }
        dao.upsertTask(task)
        return task
    }

    suspend fun toggleTask(task: TaskEntity) {
        dao.updateTask(task.copy(completed = !task.completed, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteTask(taskId: String) {
        dao.deleteTask(taskId)
    }

    suspend fun clearCompletedTasks() {
        dao.clearCompletedTasks()
    }

    // Encrypted outbox operations
    suspend fun enqueuePendingMessage(message: PendingMessageEntity) = dao.upsertPendingMessage(message)
    suspend fun getAllPendingMessages(senderUid: String): List<PendingMessageEntity> =
        dao.getAllPendingMessages(senderUid)
    suspend fun removePendingMessage(messageId: String) = dao.deletePendingMessage(messageId)
    suspend fun clearPendingMessages(senderUid: String) = dao.clearPendingMessagesForUser(senderUid)
    suspend fun markPendingRetry(messageId: String, error: String?) = dao.markPendingRetry(messageId, error)

    /** Exports all notebook categories, notes, and tasks as a portable JSON backup (NO secret codes or chats). */
    suspend fun exportBackupJson(): String {
        val categories = dao.getAllCategories()
        val notes = dao.getAllNotes()
        val tasks = dao.getAllTasks()
        return JSONObject().apply {
            put("app", "almufakira")
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("categories", JSONArray().apply {
                categories.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("name", c.name)
                        put("isSystem", c.isSystem)
                        put("createdAt", c.createdAt)
                    })
                }
            })
            put("notes", JSONArray().apply {
                notes.forEach { n ->
                    put(JSONObject().apply {
                        put("id", n.id)
                        put("title", n.title)
                        put("content", n.content)
                        put("categoryId", n.categoryId)
                        put("isPinned", n.isPinned)
                        put("createdAt", n.createdAt)
                        put("updatedAt", n.updatedAt)
                    })
                }
            })
            put("tasks", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("notes", t.notes)
                        put("completed", t.completed)
                        put("createdAt", t.createdAt)
                        put("updatedAt", t.updatedAt)
                    })
                }
            })
        }.toString(2)
    }

    /** Restores a JSON backup exported by [exportBackupJson], merging safely without deleting unrelated notes. */
    suspend fun importBackupJson(rawJson: String): Result<Triple<Int, Int, Int>> {
        return try {
            val root = JSONObject(rawJson)
            require(root.optString("app") == "almufakira") { "ملف النسخة الاحتياطية غير صالح" }

            val catList = mutableListOf<CategoryEntity>()
            val catArr = root.optJSONArray("categories") ?: JSONArray()
            for (i in 0 until catArr.length()) {
                val obj = catArr.getJSONObject(i)
                val id = obj.optString("id").ifBlank { continue }
                val name = obj.optString("name").trim().ifBlank { continue }
                catList += CategoryEntity(
                    id = id,
                    name = name,
                    isSystem = obj.optBoolean("isSystem", id == NoteEntity.UNCATEGORIZED_ID),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                )
            }
            if (catList.isNotEmpty()) dao.upsertCategories(catList)
            ensureDefaultCategory()

            val noteList = mutableListOf<NoteEntity>()
            val noteArr = root.optJSONArray("notes") ?: JSONArray()
            for (i in 0 until noteArr.length()) {
                val obj = noteArr.getJSONObject(i)
                val id = obj.optString("id").ifBlank { "note_${UUID.randomUUID()}" }
                noteList += NoteEntity(
                    id = id,
                    title = obj.optString("title", ""),
                    content = obj.optString("content", ""),
                    categoryId = obj.optString("categoryId", NoteEntity.UNCATEGORIZED_ID)
                        .ifBlank { NoteEntity.UNCATEGORIZED_ID },
                    isPinned = obj.optBoolean("isPinned", false),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                )
            }
            if (noteList.isNotEmpty()) dao.upsertNotes(noteList)

            val taskList = mutableListOf<TaskEntity>()
            val taskArr = root.optJSONArray("tasks") ?: JSONArray()
            for (i in 0 until taskArr.length()) {
                val obj = taskArr.getJSONObject(i)
                val id = obj.optString("id").ifBlank { "task_${UUID.randomUUID()}" }
                val title = obj.optString("title", "").trim().ifBlank { continue }
                taskList += TaskEntity(
                    id = id,
                    title = title,
                    notes = obj.optString("notes", ""),
                    completed = obj.optBoolean("completed", false),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                )
            }
            if (taskList.isNotEmpty()) dao.upsertTasks(taskList)

            Result.success(Triple(catList.size, noteList.size, taskList.size))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
