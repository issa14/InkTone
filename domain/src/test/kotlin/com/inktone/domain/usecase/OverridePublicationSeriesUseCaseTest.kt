package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesStatus
import com.inktone.domain.service.SeriesNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OverridePublicationSeriesUseCaseTest {

    private fun book() = Publication(
        id = "book-1", title = "May Moore", format = PublicationFormat.EPUB,
        fileUri = "content://1", fileHash = "hash-1", fileSize = 1, chapterCount = 1,
        importDate = 0, seriesName = "May Moore", seriesStatus = SeriesStatus.SUSPICIOUS,
    )

    @Test
    fun `la surcharge prime sur la valeur derivee et marque le livre`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book()) }

        OverridePublicationSeriesUseCase(repository)("book-1", "  Les Enquêtes de May Moore ", 1f)

        val overridden = repository.getById("book-1")!!
        assertEquals("Les Enquêtes de May Moore", overridden.seriesName)
        assertEquals(1f, overridden.seriesIndex)
        assertEquals("les enquetes de may moore", overridden.seriesNormalizedKey)
        assertTrue(overridden.seriesManualOverride)
        assertEquals(SeriesStatus.VALID, overridden.seriesStatus)
    }

    @Test
    fun `une surcharge survit au backfill`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book()) }
        OverridePublicationSeriesUseCase(repository)("book-1", "Ma Saga")

        BackfillSeriesMetadataUseCase(repository)()

        assertEquals("Ma Saga", repository.getById("book-1")!!.seriesDisplayName)
    }

    @Test
    fun `un nom nul retire le livre de sa serie`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book()) }

        OverridePublicationSeriesUseCase(repository)("book-1", "   ")

        val cleared = repository.getById("book-1")!!
        assertNull(cleared.seriesName)
        assertNull(SeriesGrouping.keyOf(cleared))
    }

    @Test
    fun `un index negatif est refuse`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book()) }

        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { OverridePublicationSeriesUseCase(repository)("book-1", "Saga", -1f) }
        }
    }

    @Test
    fun `la version de derivation est a jour apres la surcharge`() = runTest {
        val repository = FakePublicationRepository().apply { insert(book()) }

        OverridePublicationSeriesUseCase(repository)("book-1", "Ma Saga")

        assertEquals(SeriesNormalizer.DERIVATION_VERSION, repository.getById("book-1")!!.seriesDerivedVersion)
    }
}
