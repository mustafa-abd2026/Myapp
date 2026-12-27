package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NotebookDao {
    // Categories
    @Query("SELECT * FROM categories ORDER BY isSystem DESC, createdAt ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY isSystem DESC, createdAt ASC")
    suspend fun getAllCategories(): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategory(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(categories: List<CategoryEntity>)

    @Query("DELETE FROM categories WHERE id = :categoryId AND isSystem = 0")
    suspend fun deleteCategory(categoryId: String)

    // Notes
    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes ORDER BY isPinned DESC, updatedAt DESC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE id = :noteId LIMIT 1")
    suspend fun getNoteById(noteId: String): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(notes: List<NoteEntity>)

    @Query("DELETE FROM notes WHERE id = :noteId")
    suspend fun deleteNote(noteId: String)

    @Query("UPDATE notes SET categoryId = :newCategoryId WHERE categoryId = :oldCategoryId")
    suspend fun reassignNotesCategory(oldCategoryId: String, newCategoryId: String)

    // Tasks
    @Query("SELECT * FROM tasks ORDER BY completed ASC, updatedAt DESC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY completed ASC, updatedAt DESC")
    suspend fun getAllTasks(): List<TaskEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTasks(tasks: List<TaskEntity>)

    @Update
    suspend fun updateTask(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE id = :taskId")
    suspend fun deleteTask(taskId: String)

    @Query("DELETE FROM tasks WHERE completed = 1")
    suspend fun clearCompletedTasks()

    // Encrypted offline message outbox
    @Query("SELECT * FROM pending_messages WHERE conversationId = :conversationId ORDER BY createdAtMs ASC")
    fun observePendingMessages(conversationId: String): Flow<List<PendingMessageEntity>>

    @Query("SELECT * FROM pending_messages WHERE senderUid = :senderUid ORDER BY createdAtMs ASC")
    suspend fun getAllPendingMessages(senderUid: String): List<PendingMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingMessage(message: PendingMessageEntity)

    @Query("DELETE FROM pending_messages WHERE messageId = :messageId")
    suspend fun deletePendingMessage(messageId: String)

    @Query("DELETE FROM pending_messages WHERE senderUid = :senderUid")
    suspend fun clearPendingMessagesForUser(senderUid: String)

    @Query("UPDATE pending_messages SET retryCount = retryCount + 1, lastError = :error WHERE messageId = :messageId")
    suspend fun markPendingRetry(messageId: String, error: String?)
}
