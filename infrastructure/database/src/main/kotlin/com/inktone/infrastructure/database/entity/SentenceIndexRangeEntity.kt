package com.inktone.infrastructure.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Plage de `docid` de `sentence_index` occupée par un seul livre : sans elle, effacer les phrases
 * d'un livre parcourait tout l'index, `publicationId` n'y étant pas indexé ([SentenceFtsEntity]).
 * Les plages ne se chevauchent pas ; une plage peut avoir des trous, jamais de ligne d'un autre livre.
 */
@Entity(tableName = "sentence_index_range", indices = [Index("publicationId")])
data class SentenceIndexRangeEntity(
    @PrimaryKey val firstDocid: Long,
    val lastDocid: Long,
    val publicationId: String,
)
