package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingPeriod
import com.inktone.domain.model.ReadingSession
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.TimeZone

class GetPeriodStatisticsUseCaseTest {

    // Fuseau positif : les bornes « à minuit heure locale » diffèrent de minuit UTC.
    private val zone = ZoneId.of("Europe/Paris")
    private lateinit var defaultTimeZone: TimeZone
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 27, 12, 0).atZone(zone).toInstant(), zone)

    private val publications = FakePublicationRepository()
    private val sessions = FakeReadingSessionRepository()
    private val useCase = GetPeriodStatisticsUseCase(sessions, publications, clock)

    private val november = ReadingPeriod.Month(YearMonth.of(2026, 11))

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

    private suspend fun book(id: String, title: String = id, finishedAt: Long? = null) = publications.insert(
        Publication(
            id = id, title = title, format = PublicationFormat.EPUB,
            fileUri = "content://$id", fileHash = id, fileSize = 10, chapterCount = 3, importDate = 0L,
            finishedAt = finishedAt,
        ),
    )

    private var sessionCount = 0

    private suspend fun session(
        publicationId: String,
        startedAt: Long,
        visualMinutes: Long = 0,
        ttsMinutes: Long = 0,
        visualWords: Int = 0,
    ) = sessions.insert(
        ReadingSession(
            id = "s${sessionCount++}", publicationId = publicationId, startedAt = startedAt,
            endedAt = startedAt + 1, mode = if (ttsMinutes > 0) ReadingMode.AUDIO else ReadingMode.VISUAL,
            wordsRead = visualWords, visualWordsRead = visualWords,
            visualDurationMs = visualMinutes * 60_000, ttsDurationMs = ttsMinutes * 60_000,
        ),
    )

    @Test
    fun le_mois_commence_et_finit_a_minuit_heure_locale() = runTest {
        book("a")
        session("a", at(2026, 10, 31, 23, 30), visualMinutes = 40)
        session("a", at(2026, 11, 1, 0, 10), visualMinutes = 20)
        session("a", at(2026, 11, 30, 23, 50), ttsMinutes = 30)
        session("a", at(2026, 12, 1, 0, 5), ttsMinutes = 90)

        val stats = useCase(november)

        assertEquals(20 * 60_000L, stats.visualMs)
        assertEquals(30 * 60_000L, stats.ttsMs)
        assertEquals(listOf("2026-11-01", "2026-11-30"), stats.dailyStats.map { it.date })
    }

    @Test
    fun un_livre_compte_comme_lu_a_partir_de_quinze_minutes() = runTest {
        book("quatorze")
        book("quinze")
        session("quatorze", at(2026, 11, 3, 20), visualMinutes = 14)
        // Lecture et écoute s'additionnent pour atteindre le seuil.
        session("quinze", at(2026, 11, 4, 20), visualMinutes = 10)
        session("quinze", at(2026, 11, 5, 20), ttsMinutes = 5)

        assertEquals(listOf("quinze"), useCase(november).booksRead.map { it.publicationId })
    }

    @Test
    fun les_livres_lus_vont_du_plus_lu_au_moins_lu_avec_leur_titre() = runTest {
        book("court", title = "Un court")
        book("long", title = "Un long")
        session("court", at(2026, 11, 3, 20), visualMinutes = 20)
        session("long", at(2026, 11, 4, 20), ttsMinutes = 120)

        val books = useCase(november).booksRead

        assertEquals(listOf("Un long", "Un court"), books.map { it.title })
        assertEquals(120 * 60_000L, books.first().durationMs)
    }

    @Test
    fun un_livre_retire_de_la_bibliotheque_n_est_pas_liste() = runTest {
        session("retire", at(2026, 11, 3, 20), visualMinutes = 60)

        val stats = useCase(november)

        assertTrue(stats.booksRead.isEmpty())
        assertEquals("son temps compte toujours", 60 * 60_000L, stats.visualMs)
    }

    @Test
    fun la_vitesse_ne_porte_que_sur_les_seances_lues_a_l_ecran_de_la_periode() = runTest {
        book("a")
        session("a", at(2026, 11, 3, 20), visualMinutes = 10, visualWords = 2_000)
        session("a", at(2026, 10, 3, 20), visualMinutes = 10, visualWords = 9_000)
        session("a", at(2026, 11, 4, 20), ttsMinutes = 60)

        assertEquals(200, useCase(november).averageWpm)
    }

    @Test
    fun une_periode_sans_lecture_est_vide_et_sans_vitesse() = runTest {
        val stats = useCase(november)

        assertEquals(0L, stats.visualMs + stats.ttsMs)
        assertTrue(stats.booksRead.isEmpty())
        assertNull(stats.averageWpm)
        assertTrue("un mois n'a pas de totaux mensuels", stats.monthlyTotalsMs.isEmpty())
    }

    @Test
    fun une_annee_donne_douze_totaux_mensuels() = runTest {
        book("a")
        session("a", at(2026, 1, 1, 0, 30), visualMinutes = 30)
        session("a", at(2026, 11, 3, 20), ttsMinutes = 90)
        session("a", at(2025, 12, 31, 23, 0), visualMinutes = 500)

        val totals = useCase(ReadingPeriod.Year(2026)).monthlyTotalsMs

        assertEquals(12, totals.size)
        assertEquals(30 * 60_000L, totals[0])
        assertEquals(90 * 60_000L, totals[10])
        assertEquals(120 * 60_000L, totals.sum())
    }

    @Test
    fun un_livre_termine_dans_la_periode_compte_meme_sous_le_seuil() = runTest {
        book("fini-court", finishedAt = at(2026, 11, 4, 22))
        book("fini-avant", finishedAt = at(2026, 10, 30, 22))
        book("long")
        session("fini-court", at(2026, 11, 4, 21), visualMinutes = 5)
        session("fini-avant", at(2026, 11, 5, 21), visualMinutes = 40)
        session("long", at(2026, 11, 6, 21), visualMinutes = 60)

        val books = useCase(november).booksRead

        assertEquals(listOf("long", "fini-avant", "fini-court"), books.map { it.publicationId })
        assertEquals(listOf("fini-court"), books.filter { it.finishedInPeriod }.map { it.publicationId })
    }
}
