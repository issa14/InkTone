package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesSource
import com.inktone.domain.model.SeriesStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Titres réels des sept EPUB du téléphone (`/sdcard/My library/Harry_Potter_Tome_N_...`).
 *
 * Leur OPF ne porte **ni** `calibre:series`, **ni** `belongs-to-collection`, **ni** `dc:subject` :
 * le nom de série n'existe que dans le titre. Ces cas figent la lecture du motif.
 */
class HarryPotterRealTitlesTest {

    private val realTitles = listOf(
        "Harry Potter - T01 - Harry Potter à l'école des sorciers",
        "Harry Potter - T02 - Harry Potter et la chambre des secrets",
        "Harry Potter - T03 - Harry Potter et le prisonnier d'Azkaban",
        "Harry Potter - T04 - Harry Potter et la coupe de feu",
        "Harry Potter - T05 - Harry Potter et l'ordre du Phénix",
        "Harry Potter - T06 - Harry Potter et le prince de sang-mêlé",
        "Harry Potter - T07 - Harry Potter et les reliques de la mort",
    )

    private fun books() = realTitles.mapIndexed { index, title ->
        Publication(
            id = "hp-$index", title = title, authors = listOf("J.K. Rowling"), format = PublicationFormat.EPUB,
            fileUri = "content://hp/$index", fileHash = "hash-$index", fileSize = 1,
            chapterCount = 1, importDate = 0, seriesName = null, subjects = emptyList(),
        )
    }

    @Test
    fun `les titres reels sont deduits comme une seule serie Harry Potter`() {
        val resolved = SeriesResolver.resolve(books())

        assertEquals(7, resolved.size)
        assertEquals(setOf("Harry Potter"), resolved.values.map { it.displayName }.toSet())
        assertEquals(setOf("harry potter"), resolved.values.map { it.key }.toSet())
        assertEquals(setOf(SeriesSource.TITLE_MARKER), resolved.values.map { it.source }.toSet())
    }

    @Test
    fun `le tome est lu dans le titre`() {
        val resolved = SeriesResolver.resolve(books())
        assertEquals((1..7).map { it.toFloat() }, realTitles.indices.map { resolved.getValue("hp-$it").index })
    }

    @Test
    fun `le regroupement donne une serie valide de sept tomes`() {
        val books = books()
        val resolved = SeriesResolver.resolve(books)
        val derived = books.map { publication ->
            val assignment = resolved.getValue(publication.id)
            publication.copy(
                seriesNormalizedKey = assignment.key,
                seriesDisplayName = assignment.displayName,
                seriesStatus = assignment.status,
                seriesSource = assignment.source,
                seriesDerivedIndex = assignment.index,
            )
        }

        val group = SeriesGrouping.group(derived).single()

        assertEquals("Harry Potter", group.displayName)
        assertEquals(7, group.bookCount)
        assertEquals(7, group.volumeCount)
        assertEquals(SeriesStatus.VALID, group.status)
    }
}
