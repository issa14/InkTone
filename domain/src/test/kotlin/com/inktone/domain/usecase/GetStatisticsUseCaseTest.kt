package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class GetStatisticsUseCaseTest {

    // Bug historique (dette streak/jour calendaire) : le calcul du streak
    // decalait le jour calendaire d'un jour sur tout fuseau UTC positif.
    // Fixer un fuseau positif ici est la condition qui declenche le bug —
    // aucun des tests originaux ne le faisait.
    private val zone = ZoneId.of("Africa/Porto-Novo") // UTC+1, sans DST
    private lateinit var defaultTimeZone: TimeZone

    @Before
    fun fixerLeFuseauParDefaut() {
        defaultTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
    }

    @After
    fun restaurerLeFuseauParDefaut() {
        TimeZone.setDefault(defaultTimeZone)
    }

    @Test
    fun livre_termine_reutilise_exactement_la_definition_de_FilterMode_READ() = runTest {
        val publicationRepository = FakePublicationRepository()
        val readingSessionRepository = FakeReadingSessionRepository()

        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Termine", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "h1", fileSize = 10, chapterCount = 3, importDate = 0L,
            ),
        )
        publicationRepository.insert(
            Publication(
                id = "pub-2", title = "En cours", format = PublicationFormat.EPUB,
                fileUri = "content://y", fileHash = "h2", fileSize = 10, chapterCount = 3, importDate = 0L,
            ),
        )
        // pub-1 : dernier chapitre atteint (chapterIndex 2 == chapterCount-1) -> termine.
        publicationRepository.setChapterProgress("pub-1", 2)
        // pub-2 : pas encore au dernier chapitre -> pas termine.
        publicationRepository.setChapterProgress("pub-2", 0)

        readingSessionRepository.insert(
            ReadingSession(
                id = "s1", publicationId = "pub-1", startedAt = 0L, endedAt = 1000L,
                mode = ReadingMode.VISUAL, visualDurationMs = 1000L,
            ),
        )

        val useCase = GetStatisticsUseCase(readingSessionRepository, publicationRepository)
        val result = useCase().first()

        assertEquals(1, result.booksFinished)
        assertEquals(1000L, result.totalVisualMs)
    }

    @Test
    fun serie_de_jours_consecutifs_incluant_aujourd_hui() = runTest {
        val publicationRepository = FakePublicationRepository()
        val readingSessionRepository = FakeReadingSessionRepository()

        val today = LocalDate.of(2026, 8, 10)
        val clock = Clock.fixed(today.atTime(9, 0).atZone(zone).toInstant(), zone)
        val now = clock.millis()
        val oneDayMs = TimeUnit.DAYS.toMillis(1)

        readingSessionRepository.insert(
            ReadingSession(
                id = "s1", publicationId = "p", startedAt = now, endedAt = now,
                mode = ReadingMode.AUDIO, ttsDurationMs = 0L,
            ),
        )
        readingSessionRepository.insert(
            ReadingSession(
                id = "s2", publicationId = "p", startedAt = now - oneDayMs, endedAt = now - oneDayMs,
                mode = ReadingMode.AUDIO, ttsDurationMs = 0L,
            ),
        )

        val useCase = GetStatisticsUseCase(readingSessionRepository, publicationRepository, clock)
        val result = useCase().first()

        assertEquals(2, result.currentStreakDays)
        assertEquals(2, result.maxStreakDays) // pas plus de 2 jours dans le fake
    }

    @Test
    fun serie_de_jours_consecutifs_se_terminant_hier_rien_lu_aujourd_hui() = runTest {
        // Non-regression du bug de production (dette streak/jour calendaire) :
        // aucun des tests precedents ne couvrait "rien lu aujourd'hui" — c'est
        // exactement le cas ou l'ancien calcul (SimpleDateFormat + division en
        // jours UTC) retombait a 0 sur tout fuseau a decalage positif.
        val publicationRepository = FakePublicationRepository()
        val readingSessionRepository = FakeReadingSessionRepository()

        val today = LocalDate.of(2026, 8, 10)
        // "Maintenant" = ce matin, avant toute lecture du jour.
        val clock = Clock.fixed(today.atTime(7, 30).atZone(zone).toInstant(), zone)

        // Serie de 3 jours consecutifs se terminant hier (08-09, 08-08, 08-07).
        listOf(1L, 2L, 3L).forEachIndexed { index, daysAgo ->
            val instant = today.minusDays(daysAgo).atTime(20, 0).atZone(zone).toInstant()
            readingSessionRepository.insert(
                ReadingSession(
                    id = "s$index", publicationId = "p",
                    startedAt = instant.toEpochMilli(), endedAt = instant.toEpochMilli(),
                    mode = ReadingMode.AUDIO, ttsDurationMs = 0L,
                ),
            )
        }

        val useCase = GetStatisticsUseCase(readingSessionRepository, publicationRepository, clock)
        val result = useCase().first()

        assertEquals(3, result.currentStreakDays)
        assertEquals(3, result.maxStreakDays)
    }

    @Test
    fun totalVisualMs_et_totalTtsMs_sont_separes() = runTest {
        val publicationRepository = FakePublicationRepository()
        val readingSessionRepository = FakeReadingSessionRepository()

        readingSessionRepository.insert(
            ReadingSession(
                id = "s1", publicationId = "p", startedAt = 0L, endedAt = 1000L,
                mode = ReadingMode.VISUAL, visualDurationMs = 500L, ttsDurationMs = 0L,
            ),
        )
        readingSessionRepository.insert(
            ReadingSession(
                id = "s2", publicationId = "p", startedAt = 0L, endedAt = 1000L,
                mode = ReadingMode.AUDIO, visualDurationMs = 0L, ttsDurationMs = 300L,
            ),
        )

        val result = GetStatisticsUseCase(readingSessionRepository, publicationRepository)().first()

        assertEquals(500L, result.totalVisualMs)
        assertEquals(300L, result.totalTtsMs)
        assertEquals(800L, result.totalVisualMs + result.totalTtsMs)
    }

    @Test
    fun avec_un_intervalle_les_statistiques_se_recalculent() = kotlinx.coroutines.runBlocking {
        val readingSessionRepository = FakeReadingSessionRepository()
        val useCase = GetStatisticsUseCase(
            readingSessionRepository, FakePublicationRepository(), refreshIntervalMs = 20L,
        )
        val results = mutableListOf<StatisticsResult>()
        useCase().take(2).collect { result ->
            results += result
            if (results.size == 1) {
                readingSessionRepository.insert(
                    ReadingSession(
                        id = "s1", publicationId = "p", startedAt = 0L, endedAt = 1000L,
                        mode = ReadingMode.VISUAL, visualDurationMs = 1000L,
                    ),
                )
            }
        }

        assertEquals(0L, results[0].totalVisualMs)
        assertEquals(1000L, results[1].totalVisualMs)
    }

    /** Audit UX D32 : la série se gagnait en cinq secondes d'écran. */
    @Test
    fun la_serie_ne_compte_que_les_jours_ou_l_objectif_est_atteint() = runTest {
        val today = LocalDate.of(2026, 8, 10)
        val clock = Clock.fixed(today.atTime(9, 0).atZone(zone).toInstant(), zone)
        val now = clock.millis()
        val day = TimeUnit.DAYS.toMillis(1)
        val sessions = FakeReadingSessionRepository()
        fun session(id: String, startedAt: Long, visualMs: Long) = ReadingSession(
            id = id, publicationId = "p", startedAt = startedAt, endedAt = startedAt + visualMs,
            mode = ReadingMode.VISUAL, visualDurationMs = visualMs,
        )
        sessions.insert(session("a", now, 31 * 60_000L))            // aujourd'hui : objectif atteint
        sessions.insert(session("b", now - day, 5_000L))            // hier : cinq secondes seulement
        val preferences = com.inktone.core.testing.fake.FakePreferencesRepository()
        preferences.update { it.copy(dailyGoalMinutes = 30) }

        val withGoal = GetStatisticsUseCase(sessions, FakePublicationRepository(), clock, preferencesRepository = preferences)().first()
        val withoutGoal = GetStatisticsUseCase(sessions, FakePublicationRepository(), clock)().first()

        assertEquals(1, withGoal.currentStreakDays)
        assertEquals(2, withoutGoal.currentStreakDays)
    }

    // ───── Vitesse de lecture : lecture à l'écran seulement (audit UX D29 c) ─────

    /** [visualWords] : part des mots lue à l'écran ; par défaut tous sans narration, aucun avec. */
    private fun wpmSession(
        id: String, wordsRead: Int, visualMs: Long = 0, ttsMs: Long = 0,
        visualWords: Int = if (ttsMs == 0L) wordsRead else 0,
    ) = ReadingSession(
        id = id, publicationId = "pub-1", startedAt = 0L, endedAt = visualMs + ttsMs,
        mode = if (ttsMs > 0) ReadingMode.AUDIO else ReadingMode.VISUAL,
        wordsRead = wordsRead, visualDurationMs = visualMs, ttsDurationMs = ttsMs, visualWordsRead = visualWords,
    )

    private suspend fun averageWpmOf(vararg sessions: ReadingSession): Int {
        val repository = FakeReadingSessionRepository()
        sessions.forEach { repository.insert(it) }
        return GetStatisticsUseCase(repository, FakePublicationRepository()).invoke().first().averageWpm
    }

    @Test
    fun vitesse_de_lecture_est_calculee_sur_la_lecture_visuelle() = runTest {
        // 600 mots en 2 minutes de lecture visuelle → 300 mots/min.
        assertEquals(300, averageWpmOf(wpmSession("s1", wordsRead = 600, visualMs = TimeUnit.MINUTES.toMillis(2))))
    }

    @Test
    fun vitesse_de_lecture_ne_garde_que_la_part_visuelle_d_un_fragment_mixte() = runTest {
        // Un fragment mixte compte 3000 mots dont 600 lus à l'écran en 2 min : seule sa part
        // visuelle entre dans la vitesse (1200 mots en 4 min).
        assertEquals(
            300,
            averageWpmOf(
                wpmSession("s1", wordsRead = 600, visualMs = TimeUnit.MINUTES.toMillis(2)),
                wpmSession("s2", wordsRead = 3000, visualWords = 600, visualMs = TimeUnit.MINUTES.toMillis(2), ttsMs = TimeUnit.MINUTES.toMillis(1)),
            ),
        )
    }

    @Test
    fun vitesse_de_lecture_ignore_les_fragments_narres() = runTest {
        // La « vitesse » d'un fragment narré n'est que celle du synthétiseur, réglée par l'utilisateur.
        assertEquals(0, averageWpmOf(wpmSession("s1", wordsRead = 600, ttsMs = TimeUnit.MINUTES.toMillis(2))))
    }
}
