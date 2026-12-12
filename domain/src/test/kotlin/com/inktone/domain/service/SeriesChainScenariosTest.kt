package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Les formes réelles rencontrées dans les EPUB, jouées de bout en bout : métadonnée brute →
 * normalisation → regroupement. Chaque scénario doit produire UN groupe « Harry Potter ».
 */
class SeriesChainScenariosTest {

    private var counter = 0

    private fun book(title: String, series: String?, index: Float?, subjects: List<String> = emptyList()) = Publication(
        id = "id-${counter++}", title = title, format = PublicationFormat.EPUB,
        fileUri = "content://x", fileHash = "hash-$counter", fileSize = 1, chapterCount = 1,
        importDate = 0, seriesName = series, seriesIndex = index, subjects = subjects,
    )

    private fun derive(publication: Publication): Publication {
        val canonical = SeriesNormalizer.canonicalize(publication.seriesName, publication.seriesIndex, publication.authors)
            ?: return publication
        return publication.copy(
            seriesNormalizedKey = canonical.normalizedKey,
            seriesDisplayName = canonical.displayName,
            seriesStatus = canonical.status,
            seriesDerivedVersion = SeriesNormalizer.DERIVATION_VERSION,
            seriesIndex = publication.seriesIndex ?: canonical.index,
        )
    }

    private fun assertSingleHarryPotterGroup(books: List<Publication>) {
        val groups = SeriesGrouping.group(books.map(::derive))
        val potter = groups.filter { it.displayName.contains("Potter", ignoreCase = true) }
        assertEquals("un seul groupe Potter attendu, vu ${groups.map { it.displayName }}", 1, potter.size)
        assertEquals(7, potter.single().bookCount)
        assertEquals("Harry Potter", potter.single().displayName)
        assertEquals(SeriesStatus.VALID, potter.single().status)
    }

    @Test
    fun `sept livres avec le meme nom de serie et des tomes`() {
        assertSingleHarryPotterGroup(
            (1..7).map { book("Titre $it", series = "Harry Potter", index = it.toFloat()) },
        )
    }

    @Test
    fun `sept livres avec le numero de tome colle au nom`() {
        assertSingleHarryPotterGroup(
            (1..7).map { book("Titre $it", series = "Harry Potter 0$it", index = null) },
        )
    }

    @Test
    fun `sept livres avec le marqueur de tome dans le nom de serie`() {
        assertSingleHarryPotterGroup(
            (1..7).map { book("Titre $it", series = "Harry Potter - Tome $it : un titre", index = null) },
        )
    }

    @Test
    fun `sept livres sans metadonnee de serie mais avec le sujet commun`() {
        val books = (1..7).map { book("Harry Potter tome $it", series = null, index = null, subjects = listOf("Harry Potter")) }
        val inferred = SeriesInference.infer(books, books)
        val derived = books.map { publication ->
            val guess = inferred[publication.id]
            publication.copy(
                seriesNormalizedKey = guess?.key,
                seriesDisplayName = guess?.displayName,
                seriesStatus = SeriesStatus.SUSPICIOUS,
            )
        }
        val groups = SeriesGrouping.group(derived)
        assertEquals(1, groups.size)
        assertEquals(7, groups.single().bookCount)
        assertEquals(SeriesStatus.VALID, groups.single().status)
    }

    @Test
    fun `sept livres sans metadonnee ni sujet mais un prefixe de titre commun`() {
        val titles = listOf(
            "Harry Potter à l'école des sorciers",
            "Harry Potter et la chambre des secrets",
            "Harry Potter et le prisonnier d'Azkaban",
            "Harry Potter et la coupe de feu",
            "Harry Potter et l'ordre du Phénix",
            "Harry Potter et le prince de sang-mêlé",
            "Harry Potter et les reliques de la mort",
        )
        val books = titles.map { book(it, series = null, index = null) }

        val inferred = SeriesInference.infer(books, books)

        assertEquals(7, inferred.size)
        assertEquals("Harry Potter", inferred.values.first().displayName)
    }
}
