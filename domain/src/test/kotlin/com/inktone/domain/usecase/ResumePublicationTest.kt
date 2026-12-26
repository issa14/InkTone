package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.model.ReadingState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Règle du livre de reprise — SEULE définition partagée par la carte
 * « Reprendre la lecture » et par le mini-lecteur, qui doit savoir s'il
 * ferait doublon avec elle.
 */
class ResumePublicationTest {

    private fun publication(id: String, lastOpened: Long?) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.EPUB,
        fileUri = "content://$id", fileHash = "hash-$id", fileSize = 1L,
        chapterCount = 1, importDate = 0L, lastOpened = lastOpened,
    )

    @Test
    fun retourne_le_livre_ouvert_le_plus_recemment() {
        val livres = listOf(
            publication("ancien", 1_000L),
            publication("recent", 3_000L),
            publication("moyen", 2_000L),
        )
        assertEquals("recent", livres.resumePublication(emptyList())?.id)
    }

    @Test
    fun ignore_les_livres_jamais_ouverts() {
        // Un livre importé mais jamais ouvert n'a rien à reprendre : sans ce
        // filtre, `maxByOrNull` sur un `lastOpened` nul le ferait remonter.
        val livres = listOf(publication("jamais-ouvert", null), publication("ouvert", 500L))
        assertEquals("ouvert", livres.resumePublication(emptyList())?.id)
    }

    @Test
    fun nul_quand_aucun_livre_n_a_jamais_ete_ouvert() {
        assertNull(listOf(publication("a", null), publication("b", null)).resumePublication(emptyList()))
    }

    @Test
    fun nul_sur_une_bibliotheque_vide() {
        assertNull(emptyList<Publication>().resumePublication(emptyList()))
    }

    /** PDF de trois pages : terminé quand la position atteint la dernière. */
    private fun pdf(id: String, lastOpened: Long) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.PDF,
        fileUri = "content://$id", fileHash = "hash-$id", fileSize = 1L,
        chapterCount = 3, importDate = 0L, lastOpened = lastOpened,
    )

    private fun position(id: String, page: Int) =
        ReadingState(id, Locator(resourceHref = "p$page", chapterIndex = page, charOffset = 0), lastReadAt = 0L)

    @Test
    fun un_livre_termine_n_est_plus_le_livre_de_reprise() {
        val livres = listOf(pdf("en-cours", 1_000L), pdf("termine", 3_000L))

        assertEquals("en-cours", livres.resumePublication(listOf(position("en-cours", 1), position("termine", 2)))?.id)
        assertNull("tout est terminé", livres.resumePublication(listOf(position("en-cours", 2), position("termine", 2))))
    }

    @Test
    fun un_livre_termine_relu_depuis_le_debut_redevient_le_livre_de_reprise() {
        val livres = listOf(pdf("autre", 1_000L), pdf("relu", 3_000L))

        assertEquals("relu", livres.resumePublication(listOf(position("autre", 1), position("relu", 0)))?.id)
    }

    @Test
    fun ecouter_apres_une_bande_dessinee_reprend_le_livre_d_avant() = runTest {
        val publications = FakePublicationRepository()
        publications.insert(publication("roman", 1_000L))
        publications.insert(publication("bd", 2_000L).copy(format = PublicationFormat.CBZ))
        val resume = ObserveResumePublicationUseCase(publications, FakeReadingStateRepository())

        assertEquals("bd", resume().first()?.id)
        assertEquals("roman", resume.toListen().first()?.id)
    }
}
