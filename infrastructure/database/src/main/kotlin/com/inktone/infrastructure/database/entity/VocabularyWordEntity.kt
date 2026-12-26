package com.inktone.infrastructure.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Sans clé étrangère vers le livre : supprimer un livre n'efface pas les mots qu'on y a appris. */
@Entity(tableName = "vocabulary_words")
data class VocabularyWordEntity(
    @PrimaryKey val headword: String,
    val definition: String,
    val sentence: String?,
    val bookTitle: String?,
    val publicationId: String?,
    val resourceHref: String?,
    val chapterIndex: Int?,
    val charOffset: Int?,
    val lookedUpAt: Long,
    @ColumnInfo(defaultValue = "0") val reviewStreak: Int = 0,
    @ColumnInfo(defaultValue = "0") val nextReviewAt: Long = 0L,
)
