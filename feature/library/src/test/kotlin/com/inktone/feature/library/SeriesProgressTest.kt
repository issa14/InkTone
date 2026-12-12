package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesProgressTest {

    private fun book(
        id: String,
        title: String = "Tome $id",
        index: Float? = null,
        finished: Boolean = false,
    ) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
        seriesSource = SeriesSource.METADATA, seriesDerivedIndex = index,
        finishedAt = if (finished) 1L else null,
    )

    @Test
    fun `une saga dont tous les tomes numerotes sont lus est terminee`() {
        val progress = seriesProgress(
            listOf(book("1", index = 1f, finished = true), book("2", index = 2f, finished = true)),
            startedIds = setOf("1", "2"),
        )

        assertEquals(SeriesSagaStatus.TERMINEE, progress.status)
        assertEquals(listOf(1f, 2f), progress.readIndexes)
        assertEquals(2, progress.numberedCount)
        assertEquals(2, progress.numberedReadCount)
        // Relecture : le CTA propose le premier tome.
        assertEquals("1", progress.targetedPublicationId)
        assertEquals(1f, progress.targetedIndex)
    }

    @Test
    fun `une saga vierge est a demarrer et cible le premier tome`() {
        val progress = seriesProgress(
            listOf(book("1", index = 1f), book("2", index = 2f)),
            startedIds = emptySet(),
        )

        assertEquals(SeriesSagaStatus.A_DEMARRER, progress.status)
        assertEquals(0, progress.numberedReadCount)
        assertEquals("1", progress.targetedPublicationId)
        assertEquals(1f, progress.targetedIndex)
    }

    @Test
    fun `un tome entame puis un tome fini donnent une saga en cours`() {
        val progress = seriesProgress(
            listOf(
                book("1", index = 1f, finished = true),
                book("2", index = 2f),
                book("3", index = 3f),
            ),
            startedIds = setOf("1", "2"),
        )

        assertEquals(SeriesSagaStatus.EN_COURS, progress.status)
        assertEquals(1, progress.numberedReadCount)
        // T2 est entamé non terminé : il est la cible, pas T3.
        assertEquals("2", progress.targetedPublicationId)
        assertEquals(2f, progress.targetedIndex)
    }

    @Test
    fun `un tome entame sans aucun tome fini est en cours, pas a demarrer`() {
        val progress = seriesProgress(
            listOf(book("1", index = 1f), book("2", index = 2f)),
            startedIds = setOf("2"),
        )

        assertEquals(SeriesSagaStatus.EN_COURS, progress.status)
        assertEquals("2", progress.targetedPublicationId)
    }

    @Test
    fun `le compteur ne porte que sur les index entiers`() {
        val progress = seriesProgress(
            listOf(
                book("1", index = 1f, finished = true),
                book("15", index = 1.5f),
                book("3", index = 3f),
            ),
            startedIds = setOf("1"),
        )

        assertEquals(listOf(1f, 3f), progress.numberedIndexes)
        assertEquals(2, progress.numberedCount)
        assertEquals(1, progress.numberedReadCount)
        // Le trou T2 vient des entiers présents, le décimal n'en crée aucun.
        assertEquals(listOf(2f), progress.missingIndexes)
    }

    @Test
    fun `les trous vont du tome 1 au dernier tome present`() {
        // Une série qui commence au T2 a perdu le T1.
        assertEquals(
            listOf(1f, 3f),
            seriesProgress(listOf(book("1", index = 2f), book("2", index = 4f)), emptySet()).missingIndexes,
        )
        assertEquals(
            listOf(3f),
            seriesProgress(
                listOf(book("1", index = 1f), book("2", index = 2f), book("3", index = 4f)),
                emptySet(),
            ).missingIndexes,
        )
        // Un tome 0 (préquelle) n'impose rien ; rien n'est supposé après le dernier.
        assertTrue(
            seriesProgress(listOf(book("0", index = 0f), book("1", index = 1f), book("2", index = 2f)), emptySet())
                .missingIndexes.isEmpty(),
        )
    }

    @Test
    fun `un tome en double n'est lu que quand toutes ses copies le sont`() {
        val progress = seriesProgress(
            listOf(
                book("1a", index = 1f, finished = true),
                book("1b", title = "Tome 1 (révisé)", index = 1f),
            ),
            startedIds = setOf("1a", "1b"),
        )

        assertEquals(1, progress.numberedCount)
        assertEquals(emptyList<Float>(), progress.readIndexes)
        assertEquals(SeriesSagaStatus.EN_COURS, progress.status)
        // La copie non lue est la cible.
        assertEquals("1b", progress.targetedPublicationId)
    }

    @Test
    fun `sans tome numerote, le statut et la cible portent sur tous les volumes`() {
        val progress = seriesProgress(
            listOf(
                book("a", title = "Alpha", finished = true),
                book("b", title = "Bêta"),
            ),
            startedIds = setOf("a"),
        )

        assertEquals(0, progress.numberedCount)
        assertEquals(SeriesSagaStatus.EN_COURS, progress.status)
        assertEquals("b", progress.targetedPublicationId)
        assertNull(progress.targetedIndex)
    }

    @Test
    fun `le repere de tome suit la regle francaise des decimales`() {
        assertEquals("T1", tomeLabel(1f))
        assertEquals("T12", tomeLabel(12f))
        assertEquals("T1,5", tomeLabel(1.5f))
        assertEquals("T2", tomeLabel(2f))
        assertNull(tomeLabel(null))
    }
}
