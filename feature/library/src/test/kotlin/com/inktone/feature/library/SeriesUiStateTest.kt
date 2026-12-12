package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.SeriesSource
import com.inktone.domain.model.SeriesStatus
import com.inktone.domain.valueobject.Locator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesUiStateTest {

    private fun book(
        id: String,
        title: String = "Tome $id",
        series: String = "La Saga",
        index: Float? = null,
        finished: Boolean = false,
        author: String = "Auteur",
        status: SeriesStatus? = null,
    ) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
        authors = listOf(author), seriesName = series, seriesIndex = index,
        seriesDisplayName = series, seriesNormalizedKey = series.lowercase(),
        seriesStatus = status ?: SeriesStatus.VALID,
        seriesSource = SeriesSource.METADATA, seriesDerivedIndex = index,
        finishedAt = if (finished) 1L else null,
    )

    private fun readingState(publicationId: String) =
        ReadingState(publicationId, Locator("page-1", chapterIndex = 0, charOffset = 0), lastReadAt = 0L)

    private fun state(vararg summaries: SeriesSummary) =
        SeriesUiState(isLoading = false, summaries = summaries.toList()).withDerivedFields()

    @Test
    fun `les resumes regroupent, illustrent avec le tome cible en premier et portent l'auteur`() {
        val books = listOf(
            book("1", series = "Dune", index = 1f, finished = true, author = "Frank Herbert"),
            book("2", series = "Dune", index = 2f, author = "Frank Herbert"),
            book("3", series = "Dune", index = 3f, author = "Kevin J. Anderson"),
        )
        val summaries = seriesSummaries(books, listOf(readingState("2")))

        val summary = summaries.single()
        assertEquals("Dune", summary.displayName)
        assertEquals("Frank Herbert", summary.mainAuthor)
        assertEquals(3, summary.volumeCount)
        // T2 entamé non terminé : il est la cible, sa couverture ouvre la pile.
        assertEquals("2", summary.progress.targetedPublicationId)
        assertEquals(listOf("2", "1", "3"), summary.covers.map { it.id })
        assertEquals(SeriesSagaStatus.EN_COURS, summary.progress.status)
    }

    @Test
    fun `les categories generiques ne forment aucune entree`() {
        val summaries = seriesSummaries(
            listOf(book("1", series = "Littérature", status = SeriesStatus.IGNORED)),
            emptyList(),
        )

        assertTrue(summaries.isEmpty())
    }

    @Test
    fun `une serie suspecte va a la section a verifier meme a un seul tome`() {
        val summaries = seriesSummaries(
            listOf(
                book("1", series = "Mila Vasquez", index = null, status = SeriesStatus.SUSPICIOUS),
                book("2", series = "Seule", index = 1f),
            ),
            emptyList(),
        )
        val display = SeriesUiState(isLoading = false, summaries = summaries).withDerivedFields()

        assertEquals(listOf("Mila Vasquez"), display.toVerify.map { it.displayName })
        assertEquals(listOf("Seule"), display.singleVolume.map { it.displayName })
        assertTrue(display.grid.isEmpty())
    }

    @Test
    fun `la recherche porte sur le nom et l'auteur, insensible aux accents`() {
        val summaries = seriesSummaries(
            listOf(
                book("1", series = "Les Gardiens des Âmes", index = 1f, author = "Zoé Martin"),
                book("2", series = "Les Gardiens des Âmes", index = 2f, author = "Zoé Martin"),
                book("3", series = "Dune", index = 1f, author = "Frank Herbert"),
                book("4", series = "Dune", index = 2f, author = "Frank Herbert"),
            ),
            emptyList(),
        )

        assertEquals(
            listOf("Les Gardiens des Âmes"),
            state(*summaries.toTypedArray()).copy(searchQuery = "ame").withDerivedFields().grid.map { it.displayName },
        )
        assertEquals(
            listOf("Dune"),
            state(*summaries.toTypedArray()).copy(searchQuery = "herbert").withDerivedFields().grid.map { it.displayName },
        )
        assertEquals(
            listOf("Les Gardiens des Âmes"),
            state(*summaries.toTypedArray()).copy(searchQuery = "zoe").withDerivedFields().grid.map { it.displayName },
        )
    }

    @Test
    fun `le tri A-Z et Plus de tomes ordonnent la grille`() {
        val summaries = seriesSummaries(
            listOf(
                book("1", series = "Zeta", index = 1f),
                book("2", series = "Zeta", index = 2f),
                book("3", series = "Zeta", index = 3f),
                book("4", series = "Zeta", index = 4f),
                book("5", series = "Alpha", index = 1f),
                book("6", series = "Alpha", index = 2f),
                book("7", series = "Alpha", index = 3f),
                book("8", series = "Écho", index = 1f),
                book("9", series = "Écho", index = 2f),
            ),
            emptyList(),
        )

        assertEquals(
            listOf("Alpha", "Écho", "Zeta"),
            state(*summaries.toTypedArray()).grid.map { it.displayName },
        )
        assertEquals(
            listOf("Zeta", "Alpha", "Écho"),
            state(*summaries.toTypedArray())
                .copy(sortMode = SeriesSortMode.MOST_VOLUMES).withDerivedFields()
                .grid.map { it.displayName },
        )
    }

    @Test
    fun `le filtre de statut ne garde que les sagas du statut choisi`() {
        val summaries = seriesSummaries(
            listOf(
                book("1", series = "Entamée", index = 1f, finished = true),
                book("2", series = "Entamée", index = 2f),
                book("3", series = "Vierge", index = 1f),
                book("4", series = "Vierge", index = 2f),
                book("5", series = "Finie", index = 1f, finished = true),
                book("6", series = "Finie", index = 2f, finished = true),
            ),
            listOf(readingState("2")),
        )
        fun gridFor(filter: SeriesStatusFilter) = SeriesUiState(isLoading = false, summaries = summaries)
            .copy(statusFilter = filter).withDerivedFields().grid.map { it.displayName }

        assertEquals(listOf("Entamée", "Finie", "Vierge"), gridFor(SeriesStatusFilter.ALL))
        assertEquals(listOf("Entamée"), gridFor(SeriesStatusFilter.IN_PROGRESS))
        assertEquals(listOf("Vierge"), gridFor(SeriesStatusFilter.NOT_STARTED))
        assertEquals(listOf("Finie"), gridFor(SeriesStatusFilter.FINISHED))
        // Les comptes des pilules portent sur toutes les séries, quel que soit le filtre actif.
        assertEquals(
            mapOf(
                SeriesStatusFilter.ALL to 3,
                SeriesStatusFilter.IN_PROGRESS to 1,
                SeriesStatusFilter.NOT_STARTED to 1,
                SeriesStatusFilter.FINISHED to 1,
            ),
            SeriesUiState(isLoading = false, summaries = summaries)
                .copy(statusFilter = SeriesStatusFilter.FINISHED).withDerivedFields().statusCounts,
        )
    }

    @Test
    fun `le tri Lues recemment met la derniere lue en tete et les jamais lues en A-Z`() {
        val summaries = seriesSummaries(
            listOf(
                book("1", series = "Ancienne", index = 1f),
                book("2", series = "Ancienne", index = 2f),
                book("3", series = "Récente", index = 1f),
                book("4", series = "Récente", index = 2f),
                book("5", series = "Zèbre", index = 1f),
                book("6", series = "Zèbre", index = 2f),
                book("7", series = "Abeille", index = 1f),
                book("8", series = "Abeille", index = 2f),
            ),
            listOf(
                readingState("1").copy(lastReadAt = 100L),
                readingState("4").copy(lastReadAt = 300L),
                // La plus récente des lectures d'une série fait foi.
                readingState("3").copy(lastReadAt = 50L),
            ),
        )
        val display = SeriesUiState(isLoading = false, summaries = summaries)
            .copy(sortMode = SeriesSortMode.RECENTLY_READ).withDerivedFields()

        assertEquals(listOf("Récente", "Ancienne", "Abeille", "Zèbre"), display.grid.map { it.displayName })
    }

    @Test
    fun `un filtre qui ne garde rien n'est pas une bibliotheque sans serie`() {
        val summaries = seriesSummaries(
            listOf(book("1", series = "Vierge", index = 1f), book("2", series = "Vierge", index = 2f)),
            emptyList(),
        )
        val display = SeriesUiState(isLoading = false, summaries = summaries)
            .copy(statusFilter = SeriesStatusFilter.FINISHED).withDerivedFields()

        assertTrue(display.grid.isEmpty())
        assertFalse(display.isEmpty)
        assertTrue(display.isFilteredEmpty)
    }
}
