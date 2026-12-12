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

    private fun book(
        id: String,
        series: String?,
        index: Float? = null,
        title: String = "Livre $id",
        subjects: List<String> = emptyList(),
    ) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
        seriesName = series, seriesIndex = index, subjects = subjects,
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
    fun `un livre sans metadonnee de serie en recoit une, proposee a verifier`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", series = null, title = "L'école des sorciers", subjects = listOf("Harry Potter")))
            insert(book("2", series = null, title = "La chambre des secrets", subjects = listOf("Harry Potter")))
        }

        val outcome = BackfillSeriesMetadataUseCase(repository)()

        assertEquals(2, outcome.inferred)
        val first = repository.getById("1")!!
        assertEquals("harry potter", first.seriesNormalizedKey)
        assertEquals("Harry Potter", first.seriesDisplayName)
        assertEquals(SeriesStatus.SUSPICIOUS, first.seriesStatus)
        // La déduction ne touche pas la donnée brute.
        assertNull(first.seriesName)
    }

    @Test
    fun `une vraie metadonnee n'est jamais remplacee par une deduction`() = runTest {
        val repository = FakePublicationRepository().apply {
            insert(book("1", series = "Les Chroniques du Vide", index = 1f, subjects = listOf("Harry Potter")))
            insert(book("2", series = null, title = "La chambre des secrets", subjects = listOf("Harry Potter")))
            insert(book("3", series = null, title = "Le prisonnier d'Azkaban", subjects = listOf("Harry Potter")))
        }

        BackfillSeriesMetadataUseCase(repository)()

        val declared = repository.getById("1")!!
        assertEquals("Les Chroniques du Vide", declared.seriesDisplayName)
        assertEquals(SeriesStatus.VALID, declared.seriesStatus)
        assertEquals("harry potter", repository.getById("2")!!.seriesNormalizedKey)
    }

    @Test
    fun `un livre deja derive a l'ancienne version est repris pour la deduction`() = runTest {
        // Cas réel du téléphone : la première passe (version 1, sans déduction) a marqué les
        // livres « traités » sans leur trouver de série. Sans changement de version, ils
        // n'auraient jamais reçu de proposition.
        val repository = FakePublicationRepository().apply {
            insert(
                book("1", series = null, title = "Harry Potter - T01 - L'école des sorciers")
                    .copy(seriesDerivedVersion = 1),
            )
            insert(
                book("2", series = null, title = "Harry Potter - T02 - La chambre des secrets")
                    .copy(seriesDerivedVersion = 1),
            )
        }

        val outcome = BackfillSeriesMetadataUseCase(repository)()

        assertEquals(2, outcome.inferred)
        assertEquals("harry potter", repository.getById("1")!!.seriesNormalizedKey)
        assertEquals(1f, repository.getById("1")!!.seriesIndex)
        assertEquals(2f, repository.getById("2")!!.seriesIndex)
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
