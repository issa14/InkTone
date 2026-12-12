package com.inktone.data.mapper

import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.model.toHex
import com.inktone.infrastructure.database.entity.FreeNoteEntity
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorText
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun FreeNoteEntity.toDomain(): FreeNote = FreeNote(
    id = id,
    title = title,
    content = content,
    publicationId = publicationId,
    citations = citationsJson.decodeCitations(),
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
    citationsJson = citations.encodeCitations(),
    color = color?.toHex(),
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private val citationsJson = Json { ignoreUnknownKeys = true }

private fun String.decodeCitations(): List<FreeNoteCitation> =
    citationsJson.decodeFromString<List<FreeNoteCitationColumn>>(this).map { it.toDomain() }

private fun List<FreeNoteCitation>.encodeCitations(): String =
    citationsJson.encodeToString(map { it.toColumn() })

@Serializable
private data class FreeNoteCitationColumn(
    val id: String,
    val annotationId: String,
    val publicationId: String,
    val publicationTitle: String?,
    val excerpt: String,
    val resourceHref: String,
    val chapterIndex: Int,
    val paragraphIndex: Int?,
    val charOffset: Int,
    val pageOffsetY: Float?,
    val textBefore: String?,
    val textAfter: String?,
) {
    fun toDomain() = FreeNoteCitation(
        id = id,
        annotationId = annotationId,
        publicationId = publicationId,
        publicationTitle = publicationTitle,
        excerpt = excerpt,
        locator = Locator(
            resourceHref = resourceHref,
            chapterIndex = chapterIndex,
            paragraphIndex = paragraphIndex,
            charOffset = charOffset,
            pageOffsetY = pageOffsetY,
            text = if (textBefore != null && textAfter != null) LocatorText(textBefore, textAfter) else null,
        ),
    )
}

private fun FreeNoteCitation.toColumn() = FreeNoteCitationColumn(
    id = id,
    annotationId = annotationId,
    publicationId = publicationId,
    publicationTitle = publicationTitle,
    excerpt = excerpt,
    resourceHref = locator.resourceHref,
    chapterIndex = locator.chapterIndex,
    paragraphIndex = locator.paragraphIndex,
    charOffset = locator.charOffset,
    pageOffsetY = locator.pageOffsetY,
    textBefore = locator.text?.before,
    textAfter = locator.text?.after,
)
