package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.service.SeriesNormalizer
import com.inktone.domain.model.SeriesSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RecomputeSeriesUseCaseTest {

    private fun book(id: String, title: String, series: String? = null, index: Float? = null) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
        authors = listOf("Blake Pierce"), seriesName = series, seriesIndex = index,
    )

    @Test
    fun `un premier tome seul puis un second rejoignent la meme serie`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", "May Moore T1 : Ne Jamais Fuir"))
        }
        val useCase = RecomputeSeriesUseCase(repository)

        useCase()
        val first = repository.getById("1")!!
        assertEquals(SeriesSource.TITLE_MARKER, first.seriesSource)
        assertEquals("may moore", first.seriesNormalizedKey)

        repository.insert(book("2", "May Moore T2 : Ne Jamais Avouer"))
        useCase()

        val second = repository.getById("2")!!
        assertEquals(first.seriesNormalizedKey, second.seriesNormalizedKey)
        assertEquals(1, SeriesGrouping.group(repository.observeAll().first()).size)
    }

    @Test
    fun `la suppression du dernier livre fait disparaitre le groupe`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", "May Moore T1 : Ne Jamais Fuir"))
        }
        val useCase = RecomputeSeriesUseCase(repository)
        useCase()

        repository.delete("1")
        val outcome = useCase()

        assertEquals(0, outcome.scanned)
        assertNull(repository.getById("1"))
    }

    @Test
    fun `une surcharge manuelle n'est jamais ecrasee`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", "Un titre sans motif"))
            overrideSeries("1", "Ma Saga", 3f)
        }

        RecomputeSeriesUseCase(repository)()

        val after = repository.getById("1")!!
        assertEquals("Ma Saga", after.seriesName)
        assertEquals("Ma Saga", after.seriesDisplayName)
        assertEquals(3f, after.seriesIndex)
        assertEquals(SeriesSource.MANUAL, after.seriesSource)
    }

    @Test
    fun `la deuxieme passe n'ecrit rien`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", "May Moore T1 : Ne Jamais Fuir"))
            insert(book("2", "May Moore T2 : Ne Jamais Avouer"))
        }
        val useCase = RecomputeSeriesUseCase(repository)

        val first = useCase()
        val second = useCase()

        assertEquals(2, first.changed)
        assertEquals(0, second.changed)
        assertEquals(1, second.series)
    }

    @Test
    fun `une integrale rattachee n'herite pas d'un index de catalogue poubelle`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", "La Communauté de l'Anneau", series = "Le Seigneur des Anneaux", index = 1f))
            insert(book("2", "Les Deux Tours", series = "Le Seigneur des Anneaux", index = 2f))
            // Métadonnée poubelle : index de catalogue Calibre, pas un tome.
            insert(book("3", "Le seigneur des anneaux - Intégrale", series = "Littérature", index = 7468f))
        }

        RecomputeSeriesUseCase(repository)()

        val integral = repository.getById("3")!!
        assertEquals(SeriesSource.KNOWN_SERIES, integral.seriesSource)
        assertNull(integral.seriesEffectiveIndex)
        assertEquals(2, SeriesGrouping.group(repository.observeAll().first()).single().volumeCount)
    }

    @Test
    fun `le nom brut et le tome du fichier ne sont jamais reecrits`() = runTest {
        val repository = FakePublicationRepository().apply {
            // Calibre déclare le tome 1 par défaut, le nom dit 02.
            insert(book("1", "Les Immortels 02 - Les Loups Sauvages", series = "Les Immortels 02", index = 1f))
        }

        RecomputeSeriesUseCase(repository)()

        val after = repository.getById("1")!!
        assertEquals("Les Immortels 02", after.seriesName)
        assertEquals(1f, after.seriesIndex)
        assertEquals(2f, after.seriesDerivedIndex)
        assertEquals(2f, after.seriesEffectiveIndex)
        assertEquals(SeriesNormalizer.DERIVATION_VERSION, after.seriesDerivedVersion)
        assertNotNull(after.seriesNormalizedKey)
    }
}
