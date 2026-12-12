package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.CoverImageInspector
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackfillCoverAspectRatiosUseCaseTest {

    private val repository = FakePublicationRepository()
    private val inspected = mutableListOf<String>()
    private val ratios = mutableMapOf<String, Float>()
    private val inspector = object : CoverImageInspector {
        override suspend fun aspectRatio(coverUri: String): Float? {
            inspected += coverUri
            return ratios[coverUri]
        }
    }
    private val backfill = BackfillCoverAspectRatiosUseCase(repository, inspector)

    private fun publication(id: String, coverUri: String?, ratio: Float? = null) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.EPUB,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 1, importDate = 0L, coverUri = coverUri, coverAspectRatio = ratio,
    )

    @Test
    fun `mesure seulement les couvertures dont le format manque`() = runTest {
        repository.insert(publication("a", "a.jpg"))
        repository.insert(publication("b", "b.jpg", ratio = 0.66f))
        repository.insert(publication("c", coverUri = null))
        ratios["a.jpg"] = 0.62f

        val outcome = backfill()

        assertEquals(BackfillCoverAspectRatiosUseCase.Outcome(measured = 1, failed = 0), outcome)
        assertEquals(listOf("a.jpg"), inspected)
        assertEquals(0.62f, repository.getById("a")?.coverAspectRatio)
        assertEquals(0.66f, repository.getById("b")?.coverAspectRatio)
    }

    @Test
    fun `une image illisible reste inconnue et compte comme un echec`() = runTest {
        repository.insert(publication("a", "illisible.jpg"))

        val outcome = backfill()

        assertEquals(BackfillCoverAspectRatiosUseCase.Outcome(measured = 0, failed = 1), outcome)
        assertNull(repository.getById("a")?.coverAspectRatio)
    }

    @Test
    fun `un second passage ne relit rien`() = runTest {
        repository.insert(publication("a", "a.jpg"))
        ratios["a.jpg"] = 0.7f
        backfill()
        inspected.clear()

        backfill()

        assertEquals(emptyList<String>(), inspected)
    }
}
