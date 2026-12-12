package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Titres réels des sept EPUB du téléphone (`/sdcard/My library/Harry_Potter_Tome_N_...`).
 *
 * Leur OPF ne porte **ni** `calibre:series`, **ni** `belongs-to-collection`, **ni** `dc:subject` :
 * le nom de série n'existe nulle part. Ces cas figent le comportement attendu de la déduction.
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
            id = "hp-$index", title = title, format = PublicationFormat.EPUB,
            fileUri = "content://hp/$index", fileHash = "hash-$index", fileSize = 1,
            chapterCount = 1, importDate = 0, seriesName = null, subjects = emptyList(),
        )
    }

    @Test
    fun `les titres reels sont deduits comme une seule serie Harry Potter`() {
        val all = books()

        val inferred = SeriesInference.infer(all, all)

        assertEquals(7, inferred.size)
        assertEquals(setOf("Harry Potter"), inferred.values.map { it.displayName }.toSet())
        assertEquals(setOf("harry potter"), inferred.values.map { it.key }.toSet())
        assertEquals(InferredSeries.Source.TITLE_PREFIX, inferred.values.first().source)
    }

    @Test
    fun `le tome est lu dans le titre`() {
        val all = books()

        val indexes = all.map { publication ->
            SeriesInference.infer(listOf(publication), all).values.first().index
        }

        assertEquals((1..7).map { it.toFloat() }, indexes)
    }

    @Test
    fun `le regroupement donne une serie valide de sept tomes`() {
        val all = books()
        val inferred = SeriesInference.infer(all, all)
        val derived = all.map { publication ->
            val guess = inferred[publication.id] ?: return@map publication
            publication.copy(
                seriesNormalizedKey = guess.key,
                seriesDisplayName = guess.displayName,
                seriesStatus = SeriesStatus.SUSPICIOUS,
                seriesIndex = guess.index,
                seriesDerivedVersion = SeriesNormalizer.DERIVATION_VERSION,
                title = publication.title,
            )
        }

        val group = SeriesGrouping.group(derived).single()

        assertEquals("Harry Potter", group.displayName)
        assertEquals(7, group.bookCount)
        assertEquals(7, group.volumeCount)
        assertEquals(SeriesStatus.VALID, group.status)
    }
}
