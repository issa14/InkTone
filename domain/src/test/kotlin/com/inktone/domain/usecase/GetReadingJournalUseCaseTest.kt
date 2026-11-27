package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

class GetReadingJournalUseCaseTest {

    private val zone = ZoneId.of("Europe/Paris")
    private lateinit var defaultTimeZone: TimeZone
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 27, 12, 0).atZone(zone).toInstant(), zone)

    private val publications = FakePublicationRepository()
    private val sessions = FakeReadingSessionRepository()
    private val useCase = GetReadingJournalUseCase(sessions, publications, clock)

    @Before
    fun fixerLeFuseauParDefaut() {
        // Le faux dépôt date les séances dans le fuseau par défaut, comme SQLite en 'localtime'.
        defaultTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
    }

    @After
    fun restaurerLeFuseauParDefaut() {
        TimeZone.setDefault(defaultTimeZone)
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private suspend fun book(id: String) = publications.insert(
        Publication(
            id = id, title = "Titre $id", format = PublicationFormat.EPUB,
            fileUri = "content://$id", fileHash = id, fileSize = 10, chapterCount = 3, importDate = 0L,
        ),
    )

    private var count = 0

    private suspend fun session(publicationId: String, startedAt: Long, visualMinutes: Long = 0, ttsMinutes: Long = 0) =
        sessions.insert(
            ReadingSession(
                id = "s${count++}", publicationId = publicationId, startedAt = startedAt, endedAt = startedAt + 1,
                mode = if (ttsMinutes > 0) ReadingMode.AUDIO else ReadingMode.VISUAL,
                visualDurationMs = visualMinutes * 60_000, ttsDurationMs = ttsMinutes * 60_000,
            ),
        )

    @Test
    fun un_livre_figure_a_un_jour_a_partir_de_cinq_minutes_dans_la_journee() = runTest {
        book("quatre")
        book("cinq")
        session("quatre", at(2026, 11, 3, 20), visualMinutes = 4)
        session("cinq", at(2026, 11, 3, 21), visualMinutes = 3)
        session("cinq", at(2026, 11, 3, 22), ttsMinutes = 2)
        // Les quatre minutes du lendemain ne s'ajoutent pas à celles de la veille.
        session("quatre", at(2026, 11, 4, 9), visualMinutes = 4)

        val journal = useCase(2026)

        assertEquals(listOf("cinq"), journal.booksByDate.getValue(LocalDate.of(2026, 11, 3)).map { it.publicationId })
        assertTrue(LocalDate.of(2026, 11, 4) !in journal.booksByDate)
        assertEquals("le temps du jour compte tous les livres", 9L, journal.minutesByDate.getValue(LocalDate.of(2026, 11, 3)))
    }

    @Test
    fun les_livres_d_un_jour_vont_du_plus_lu_au_moins_lu() = runTest {
        book("a")
        book("b")
        session("a", at(2026, 11, 3, 20), visualMinutes = 10)
        session("b", at(2026, 11, 3, 21), ttsMinutes = 50)

        val day = useCase(2026).booksByDate.getValue(LocalDate.of(2026, 11, 3))

        assertEquals(listOf("b", "a"), day.map { it.publicationId })
        assertEquals("Titre b", day.first().title)
    }

    @Test
    fun une_seance_appartient_au_jour_de_son_debut_et_l_annee_s_arrete_a_minuit_local() = runTest {
        book("a")
        session("a", at(2025, 12, 31, 23, 50), visualMinutes = 30)
        session("a", at(2026, 1, 1, 0, 5), visualMinutes = 30)
        session("a", at(2027, 1, 1, 0, 5), visualMinutes = 30)

        val journal = useCase(2026)

        assertEquals(setOf(LocalDate.of(2026, 1, 1)), journal.booksByDate.keys)
        assertEquals(setOf(LocalDate.of(2026, 1, 1)), journal.minutesByDate.keys)
    }

    @Test
    fun un_livre_retire_n_apparait_pas_mais_son_temps_compte() = runTest {
        session("retire", at(2026, 11, 3, 20), visualMinutes = 40)

        val journal = useCase(2026)

        assertTrue(journal.booksByDate.isEmpty())
        assertEquals(40L, journal.minutesByDate.getValue(LocalDate.of(2026, 11, 3)))
    }
}
