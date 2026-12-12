package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesStatus
import com.inktone.domain.service.SeriesNormalizer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackfillSeriesMetadataUseCaseTest {

    private fun book(id: String, series: String?, index: Float? = null) = Publication(
        id = id, title = "Livre $id", format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
        seriesName = series, seriesIndex = index,
    )

    @Test
    fun `derive la cle le nom affiche et le statut`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book("1", "Les Immortels 02")) }

        BackfillSeriesMetadataUseCase(repository)()

        val filled = repository.getById("1")!!
        assertEquals("les immortels", filled.seriesNormalizedKey)
        assertEquals("Les Immortels", filled.seriesDisplayName)
        assertEquals(2f, filled.seriesIndex)
        assertEquals(SeriesStatus.VALID, filled.seriesStatus)
        assertEquals(SeriesNormalizer.DERIVATION_VERSION, filled.seriesDerivedVersion)
        // La donnée brute n'est pas touchée.
        assertEquals("Les Immortels 02", filled.seriesName)
    }

    @Test
    fun `la deuxieme passe ne refait rien`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book("1", "Fondation")) }
        val useCase = BackfillSeriesMetadataUseCase(repository)

        val first = useCase()
        val second = useCase()

        assertEquals(1, first.filled)
        assertEquals(0, second.filled)
        assertEquals(0, second.overridden)
    }

    @Test
    fun `une surcharge manuelle n'est jamais ecrasee`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", "Littérature"))
            overrideSeries("1", "Ma Saga", 3f)
        }
        val before = repository.getById("1")!!

        BackfillSeriesMetadataUseCase(repository)()

        val after = repository.getById("1")!!
        assertEquals("Ma Saga", after.seriesName)
        assertEquals("Ma Saga", after.seriesDisplayName)
        assertEquals(before.seriesNormalizedKey, after.seriesNormalizedKey)
        assertEquals(SeriesStatus.VALID, after.seriesStatus)
    }

    @Test
    fun `un livre sans serie est marque traite sans valeurs`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book("1", null)) }

        BackfillSeriesMetadataUseCase(repository)()

        val filled = repository.getById("1")!!
        assertNull(filled.seriesNormalizedKey)
        assertNull(filled.seriesDisplayName)
        assertEquals(SeriesNormalizer.DERIVATION_VERSION, filled.seriesDerivedVersion)
    }

    @Test
    fun `une bibliotheque fournie est traitee en une passe`() = runTest {
        val repository = FakePublicationRepository()
        repeat(480) { index ->
            repository.insert(book("$index", if (index % 3 == 0) "Série ${index % 10}" else null))
        }

        val outcome = BackfillSeriesMetadataUseCase(repository)()

        assertEquals(480, outcome.filled)
        val withKey = repository.observeAll().first().count { it.seriesNormalizedKey != null }
        assertEquals(160, withKey)
    }
}
