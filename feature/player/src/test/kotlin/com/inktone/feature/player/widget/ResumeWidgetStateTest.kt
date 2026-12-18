package com.inktone.feature.player.widget

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.service.NarrationProgress
import com.inktone.domain.service.PlaybackMetadata
import com.inktone.domain.service.PlaybackSessionState
import com.inktone.domain.valueobject.Locator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contenu du widget « Reprendre » : quel livre, quelle ligne, quelle progression. */
class ResumeWidgetStateTest {

    private val resume = Publication(
        id = "pub-1", title = "Rêveries", authors = listOf("Rousseau"), coverUri = "file://c1",
        format = PublicationFormat.PDF, fileUri = "content://fake/pub-1", fileHash = "h1", fileSize = 1L,
        chapterCount = 10, importDate = 0L,
    )

    private fun stateAt(page: Int) = ReadingState(
        publicationId = "pub-1",
        locator = Locator(resourceHref = "p$page", chapterIndex = page, charOffset = 0),
        lastReadAt = 0L,
    )

    private val narrated = PlaybackMetadata(publicationId = "pub-2", title = "Candide", author = "Voltaire", coverUri = "file://c2")

    @Test
    fun sans_narration_montre_le_livre_de_reprise_et_sa_progression() {
        val state = resumeWidgetState(PlaybackSessionState.IDLE, PlaybackMetadata(), null, resume, stateAt(4))
        val book = state.book!!
        assertEquals("pub-1", book.publicationId)
        assertEquals("Rêveries", book.title)
        assertEquals("Rousseau", book.author)
        assertNull(book.chapter)
        assertEquals(40, book.progressPercent)
        assertFalse(state.isPlaying)
    }

    @Test
    fun pendant_la_narration_montre_le_livre_narre_meme_autre_que_celui_de_reprise() {
        val progress = NarrationProgress(chapterTitle = "Chapitre 3", chapterIndex = 2, isFixedPage = false, progression = 0.257f)
        val state = resumeWidgetState(PlaybackSessionState.PLAYING, narrated, progress, resume, stateAt(4))
        val book = state.book!!
        assertEquals("pub-2", book.publicationId)
        assertEquals("Chapitre 3", book.chapter)
        assertEquals(26, book.progressPercent)
        assertEquals("file://c2", book.coverUri)
        assertTrue(state.isPlaying)
    }

    @Test
    fun la_synthese_en_cours_compte_comme_une_lecture() {
        assertTrue(resumeWidgetState(PlaybackSessionState.BUFFERING, narrated, null, resume, null).isPlaying)
    }

    @Test
    fun en_pause_le_livre_narre_reste_affiche() {
        val state = resumeWidgetState(PlaybackSessionState.PAUSED, narrated, null, resume, null)
        assertEquals("pub-2", state.book?.publicationId)
        assertTrue(state.isPaused)
        assertFalse(state.isPlaying)
    }

    @Test
    fun une_narration_arretee_rend_la_place_au_livre_de_reprise() {
        val state = resumeWidgetState(PlaybackSessionState.IDLE, narrated, null, resume, null)
        assertEquals("pub-1", state.book?.publicationId)
        assertNull(state.book?.progressPercent)
    }

    @Test
    fun sans_livre_de_reprise_ni_narration_rien_a_montrer() {
        assertNull(resumeWidgetState(PlaybackSessionState.IDLE, PlaybackMetadata(), null, null, null).book)
    }
}
