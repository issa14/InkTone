package com.inktone.infrastructure.database.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "free_notes",
    foreignKeys = [ForeignKey(
        entity = PublicationEntity::class,
        parentColumns = ["id"],
        childColumns = ["publicationId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("publicationId")],
)
data class FreeNoteEntity(
    @PrimaryKey val id: String,
    val title: String?,
    val content: String,
    val publicationId: String?,
    @ColumnInfo(defaultValue = "'[]'")
    val citationsJson: String = "[]",
    val color: String?,
    val isPinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)
