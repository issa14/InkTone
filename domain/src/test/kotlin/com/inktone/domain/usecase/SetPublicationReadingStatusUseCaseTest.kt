package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class SetPublicationReadingStatusUseCaseTest {
    private val clock = Clock.fixed(Instant.ofEpochMilli(1234L), ZoneOffset.UTC)

    @Test
    fun `mark read without moving existing reading position`() = runTest {
        val publications = FakePublicationRepository()
        val states = FakeReadingStateRepository()
        val publication = publication()
        publications.insert(publication)
        val original = ReadingState(
            publicationId = publication.id,
            locator = Locator(resourceHref = "chapter-2", chapterIndex = 2, charOffset = 10),
            lastReadAt = 1L,
        )
        states.save(original)

        SetPublicationReadingStatusUseCase(publications, states, clock)(
            publication.id,
            isRead = true,
        )

        assertEquals(original, states.get(publication.id))
        assertEquals(1234L, publications.getById(publication.id)?.finishedAt)
    }

    @Test
    fun `mark unread clears position and finished date`() = runTest {
        val publications = FakePublicationRepository()
        val states = FakeReadingStateRepository()
        val publication = publication().copy(finishedAt = 100L)
        publications.insert(publication)
        states.save(
            ReadingState(
                publicationId = publication.id,
                locator = Locator(resourceHref = "chapter-2", chapterIndex = 2, charOffset = 10),
                lastReadAt = 1L,
            ),
        )

        SetPublicationReadingStatusUseCase(publications, states, clock)(
            publication.id,
            isRead = false,
        )

        assertNull(states.get(publication.id))
        assertNull(publications.getById(publication.id)?.finishedAt)
    }

    private fun publication() = Publication(
        id = "pub-1",
        title = "Livre",
        format = PublicationFormat.EPUB,
        fileUri = "content://fake/1",
        fileHash = "hash1",
        fileSize = 1000L,
        chapterCount = 3,
        importDate = 0L,
    )
}
