package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.model.ReadingState
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Rattrapage de la date de fin des livres terminés avant MIGRATION_45_46. */
class BackfillFinishedDatesUseCaseTest {

    private val publications = FakePublicationRepository()
    private val states = FakeReadingStateRepository()
    private val sessions = FakeReadingSessionRepository()
    private val backfill = BackfillFinishedDatesUseCase(publications, states, sessions)

    /** PDF de trois pages : terminé à la dernière. */
    private suspend fun pdf(id: String, finishedAt: Long? = null) = publications.insert(
        Publication(
            id = id, title = id, format = PublicationFormat.PDF, fileUri = "content://$id",
            fileHash = id, fileSize = 10, chapterCount = 3, importDate = 0L, finishedAt = finishedAt,
        ),
    )

    private suspend fun position(id: String, page: Int, lastReadAt: Long = 0L) = states.save(
        ReadingState(id, Locator(resourceHref = "p$page", chapterIndex = page, charOffset = 0), lastReadAt = lastReadAt),
    )

    private suspend fun sessionEndingAt(id: String, endedAt: Long) = sessions.insert(
        ReadingSession(id = "s-$id-$endedAt", publicationId = id, startedAt = endedAt - 1, endedAt = endedAt, mode = ReadingMode.VISUAL),
    )

    @Test
    fun un_livre_termine_prend_la_fin_de_sa_derniere_seance() = runTest {
        pdf("fini")
        position("fini", page = 2, lastReadAt = 50L)
        sessionEndingAt("fini", 100L)
        sessionEndingAt("fini", 300L)

        assertEquals(1, backfill())
        assertEquals(300L, publications.getById("fini")?.finishedAt)
    }

    @Test
    fun sans_seance_la_date_est_celle_de_la_derniere_position() = runTest {
        pdf("fini")
        position("fini", page = 2, lastReadAt = 50L)

        backfill()

        assertEquals(50L, publications.getById("fini")?.finishedAt)
    }

    @Test
    fun un_livre_en_cours_ou_deja_date_n_est_pas_touche_et_un_second_passage_ne_fait_rien() = runTest {
        pdf("en-cours")
        position("en-cours", page = 1)
        pdf("date", finishedAt = 10L)
        position("date", page = 2)
        sessionEndingAt("date", 999L)

        assertEquals(0, backfill())
        assertNull(publications.getById("en-cours")?.finishedAt)
        assertEquals(10L, publications.getById("date")?.finishedAt)
    }
}
