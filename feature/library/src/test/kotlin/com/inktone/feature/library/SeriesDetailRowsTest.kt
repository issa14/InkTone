package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesSource
import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesDetailRowsTest {

    private fun book(id: String, index: Float?) = Publication(
        id = id, title = "Livre $id", format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
        seriesSource = SeriesSource.METADATA, seriesDerivedIndex = index,
    )

    /** Comme l'écran : trous calculés par [seriesProgress], liste triée par tome. */
    private fun rows(vararg books: Publication): List<SeriesDetailRow> {
        val list = books.toList()
        val sorted = list.filter { it.seriesEffectiveIndex != null }.sortedBy { it.seriesEffectiveIndex } +
            list.filter { it.seriesEffectiveIndex == null }
        return buildSeriesDetailRows(sorted, seriesProgress(list, emptySet()).missingIndexes)
    }

    @Test
    fun `des tomes manquants consecutifs tiennent en un seul intercalaire`() {
        assertEquals(
            listOf(
                SeriesDetailRow.Volume("a"),
                SeriesDetailRow.MissingTomes(2, 3),
                SeriesDetailRow.Volume("b"),
            ),
            rows(book("a", 1f), book("b", 4f)),
        )
    }

    @Test
    fun `un tome 1 manquant est signale en tete`() {
        assertEquals(
            listOf(
                SeriesDetailRow.MissingTomes(1, 1),
                SeriesDetailRow.Volume("b"),
                SeriesDetailRow.MissingTomes(3, 3),
                SeriesDetailRow.Volume("d"),
            ),
            rows(book("b", 2f), book("d", 4f)),
        )
    }

    @Test
    fun `un index decimal garde sa place sans creer de trou`() {
        assertEquals(
            listOf(
                SeriesDetailRow.Volume("a"),
                SeriesDetailRow.Volume("b"),
                SeriesDetailRow.MissingTomes(2, 2),
                SeriesDetailRow.Volume("c"),
            ),
            rows(book("a", 1f), book("b", 1.5f), book("c", 3f)),
        )
    }

    @Test
    fun `les tomes sans numero sont regroupes en fin sous un separateur`() {
        assertEquals(
            listOf(
                SeriesDetailRow.Volume("a"),
                SeriesDetailRow.Volume("b"),
                SeriesDetailRow.UnnumberedHeader,
                SeriesDetailRow.Volume("hs"),
            ),
            rows(book("hs", null), book("a", 1f), book("b", 2f)),
        )
    }

    @Test
    fun `deux exemplaires d'un meme tome ne creent pas de trou`() {
        assertEquals(
            listOf(
                SeriesDetailRow.Volume("a"),
                SeriesDetailRow.Volume("a2"),
                SeriesDetailRow.Volume("b"),
            ),
            rows(book("a", 1f), book("a2", 1f), book("b", 2f)),
        )
    }
}
