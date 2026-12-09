package com.inktone.data.mapper

import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.toHex
import com.inktone.infrastructure.database.entity.FreeNoteEntity

fun FreeNoteEntity.toDomain(): FreeNote = FreeNote(
    id = id,
    title = title,
    content = content,
    publicationId = publicationId,
    color = color?.let { AnnotationColor.parse(it) },
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

fun FreeNote.toEntity(): FreeNoteEntity = FreeNoteEntity(
    id = id,
    title = title,
    content = content,
    publicationId = publicationId,
    color = color?.toHex(),
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt,
)
