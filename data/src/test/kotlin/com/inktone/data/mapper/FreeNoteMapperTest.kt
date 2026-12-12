package com.inktone.data.mapper

import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorText
import com.inktone.infrastructure.database.entity.FreeNoteEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class FreeNoteMapperTest {

    @Test
    fun `les citations conservent le Locator complet en base`() {
        val locator = Locator(
            resourceHref = "page-7",
            chapterIndex = 7,
            paragraphIndex = 2,
            charOffset = 42,
            pageOffsetY = 0.4f,
            text = LocatorText(before = "avant", after = "après"),
        )
        val note = FreeNote(
            id = "note-1",
            content = "> « Passage »",
            citations = listOf(
                FreeNoteCitation(
                    id = "citation-1",
                    annotationId = "annotation-1",
                    publicationId = "book-1",
                    publicationTitle = "Livre",
                    excerpt = "Passage",
                    locator = locator,
                ),
            ),
            createdAt = 1L,
            updatedAt = 2L,
        )

        val restored = note.toEntity().toDomain()

        assertEquals(note, restored)
        assertEquals(locator.text, restored.citations.single().locator.text)
    }

    @Test
    fun `une note existante sans citations reste lisible`() {
        val entity = FreeNoteEntity(
            id = "note-1",
            title = null,
            content = "Texte",
            publicationId = null,
            color = null,
            isPinned = false,
            createdAt = 1L,
            updatedAt = 1L,
        )

        assertEquals(emptyList<FreeNoteCitation>(), entity.toDomain().citations)
    }
}
