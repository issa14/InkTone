package com.inktone.infrastructure.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.inktone.infrastructure.database.entity.FreeNoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FreeNoteDao {
    @Query("SELECT * FROM free_notes ORDER BY isPinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<FreeNoteEntity>>

    @Query("SELECT * FROM free_notes WHERE id = :id")
    suspend fun getById(id: String): FreeNoteEntity?

    @Upsert
    suspend fun upsert(entity: FreeNoteEntity)

    @Query("DELETE FROM free_notes WHERE id = :id")
    suspend fun delete(id: String)

    // L'épinglage date la note : la synchronisation retient la version la plus récente.
    @Query("UPDATE free_notes SET isPinned = :isPinned, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPinned(id: String, isPinned: Boolean, updatedAt: Long)

    @Query("SELECT * FROM free_notes")
    suspend fun getAll(): List<FreeNoteEntity>
}
