package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesSource
import com.inktone.domain.model.SeriesStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Scénarios de bout en bout de la chaîne des séries : métadonnée ou titre → résolution globale
 * → regroupement. Chaque scénario doit produire UN groupe, avec le bon nombre de tomes.
 */
class SeriesChainScenariosTest {

    private var counter = 0

    private fun book(
        title: String,
        series: String? = null,
        index: Float? = null,
        authors: List<String> = emptyList(),
        subjects: List<String> = emptyList(),
    ) = Publication(
        id = "id-${counter++}", title = title, authors = authors, format = PublicationFormat.EPUB,
        fileUri = "content://x", fileHash = "hash-$counter", fileSize = 1, chapterCount = 1,
        importDate = 0, seriesName = series, seriesIndex = index, subjects = subjects,
    )

    private fun derive(books: List<Publication>): List<Publication> {
        val resolved = SeriesResolver.resolve(books)
        return books.map { publication ->
            val assignment = resolved[publication.id] ?: return@map publication
            publication.copy(
                seriesNormalizedKey = assignment.key,
                seriesDisplayName = assignment.displayName,
                seriesStatus = assignment.status,
                seriesSource = assignment.source,
                seriesDerivedIndex = assignment.index,
            )
        }
    }

    @Test
    fun `sept livres avec le meme nom de serie et des tomes`() {
        val books = (1..7).map { book("Titre $it", series = "Harry Potter", index = it.toFloat()) }
        val group = SeriesGrouping.group(derive(books)).single()

        assertEquals("Harry Potter", group.displayName)
        assertEquals(7, group.bookCount)
        assertEquals(7, group.volumeCount)
        assertEquals(SeriesStatus.VALID, group.status)
    }

    @Test
    fun `sept livres avec le numero de tome colle au nom`() {
        val books = (1..7).map { book("Titre $it", series = "Harry Potter 0$it") }
        val group = SeriesGrouping.group(derive(books)).single()

        assertEquals("harry potter", group.key)
        assertEquals(7, group.volumeCount)
    }

    @Test
    fun `sept livres avec le marqueur de tome dans le nom de serie`() {
        val books = (1..7).map { book("Titre $it", series = "Harry Potter - Tome $it : un titre") }
        val group = SeriesGrouping.group(derive(books)).single()

        assertEquals("harry potter", group.key)
        assertEquals(7, group.volumeCount)
    }

    @Test
    fun `sept titres reels sans metadonnee forment une seule serie par le motif de titre`() {
        val titles = listOf(
            "Harry Potter - T01 - Harry Potter à l'école des sorciers",
            "Harry Potter - T02 - Harry Potter et la chambre des secrets",
            "Harry Potter - T03 - Harry Potter et le prisonnier d'Azkaban",
            "Harry Potter - T04 - Harry Potter et la coupe de feu",
            "Harry Potter - T05 - Harry Potter et l'ordre du Phénix",
            "Harry Potter - T06 - Harry Potter et le prince de sang-mêlé",
            "Harry Potter - T07 - Harry Potter et les reliques de la mort",
        )
        val books = titles.map { book(it, authors = listOf("J.K. Rowling")) }

        val group = SeriesGrouping.group(derive(books)).single()

        assertEquals("Harry Potter", group.displayName)
        assertEquals(7, group.bookCount)
        assertEquals((1..7).map { it.toFloat() }, derive(books).map { it.seriesEffectiveIndex })
    }

    @Test
    fun `un sujet commun ne suffit plus a inventer une serie`() {
        val books = listOf(
            book("Un livre", subjects = listOf("Harry Potter", "Fantasy")),
            book("Un autre", subjects = listOf("Harry Potter", "Fantasy")),
        )

        assertTrue(SeriesGrouping.group(derive(books)).isEmpty())
    }

    @Test
    fun `un prefixe de titre commun reste un dernier recours suspect`() {
        val books = listOf(
            book("Harry Potter à l'école des sorciers", authors = listOf("J.K. Rowling")),
            book("Harry Potter et la chambre des secrets", authors = listOf("J.K. Rowling")),
        )

        val resolved = SeriesResolver.resolve(books)
        assertEquals(SeriesSource.TITLE_PREFIX, resolved.getValue(books[0].id).source)
        val group = SeriesGrouping.group(derive(books)).single()
        assertEquals(2, group.bookCount)
        // Deux tomes distincts requalifient la déduction en série valide au regroupement.
        assertEquals(SeriesStatus.VALID, group.status)
    }

    @Test
    fun `un prefixe commun entre auteurs differents ne forme pas de serie`() {
        val books = listOf(
            book("Juste avant le bonheur", authors = listOf("Agnès Ledig")),
            book("Juste avant le crépuscule", authors = listOf("Stephen King")),
        )

        assertTrue(SeriesGrouping.group(derive(books)).isEmpty())
    }

    @Test
    fun `une serie declaree d'un seul livre reste visible`() {
        val books = listOf(book("Un titre", series = "May Moore", index = 1f, authors = listOf("Blake Pierce")))

        val group = SeriesGrouping.group(derive(books)).single()
        assertEquals(SeriesStatus.VALID, group.status)
    }

    @Test
    fun `un tome au marqueur explicite etablit la serie meme seul`() {
        val books = listOf(book("Dune - Tome 1", authors = listOf("Frank Herbert")))

        val resolved = SeriesResolver.resolve(books)
        assertEquals(SeriesSource.TITLE_MARKER, resolved.getValue(books[0].id).source)
        assertEquals(SeriesStatus.VALID, SeriesGrouping.group(derive(books)).single().status)
    }

    @Test
    fun `un nombre nu isole reste a confirmer`() {
        val books = listOf(book("Zombie Story 1 – Zombie Island", authors = listOf("David Wellington")))

        assertEquals(SeriesStatus.SUSPICIOUS, SeriesGrouping.group(derive(books)).single().status)
    }

    @Test
    fun `deux exemplaires d'un meme tome explicite restent une serie valide`() {
        val books = listOf(
            book("Les misérables Tome I: Fantine", authors = listOf("Victor Hugo")),
            book("Les misérables Tome I: Fantine", authors = listOf("Victor Hugo")),
        )

        assertEquals(SeriesStatus.VALID, SeriesGrouping.group(derive(books)).single().status)
    }

    @Test
    fun `l'index Calibre par defaut est corrige par le numero ecrit`() {
        val books = listOf(
            book("Les Immortels 01 - La Compagne", series = "Les Immortels 01", index = 1f, authors = listOf("Amanda Bayle")),
            book("Les Immortels 02 - Les Loups Sauvages", series = "Les Immortels 02", index = 1f, authors = listOf("Amanda Bayle")),
        )

        val derived = derive(books)
        val group = SeriesGrouping.group(derived).single()

        assertEquals(setOf(1f, 2f), derived.map { it.seriesEffectiveIndex }.toSet())
        assertEquals(2, group.volumeCount)
    }

    @Test
    fun `un livre sans aucune source ne forme pas de groupe`() {
        val books = listOf(book("Un titre quelconque", authors = listOf("Un Auteur")))
        assertNull(SeriesResolver.resolve(books)[books[0].id])
        assertTrue(SeriesGrouping.group(derive(books)).isEmpty())
    }
}
