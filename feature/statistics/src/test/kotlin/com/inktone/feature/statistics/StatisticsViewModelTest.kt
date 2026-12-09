package com.inktone.feature.statistics

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeStatisticsExportService
import com.inktone.core.ui.UiText
import com.inktone.core.ui.durationText
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.usecase.GetCurrentBookUseCase
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.GetPeriodStatisticsUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.YearMonth
import com.inktone.domain.model.ReadingPeriod
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    // Dette streak/jour calendaire : fillMissingDays/computeVariation utilisent
    // LocalDate.now(clock) — fixer l'horloge sur un fuseau a decalage positif
    // (aucun des tests originaux ne le faisait) elimine la course a la
    // frontiere de minuit et la dependance au fuseau de la machine hote.
    private val zone = ZoneId.of("Africa/Porto-Novo") // UTC+1, sans DST
    private val today = LocalDate.of(2026, 8, 10)
    private val clock = Clock.fixed(today.atTime(9, 0).atZone(zone).toInstant(), zone)
    private val fixedNow = clock.millis()
    private lateinit var defaultTimeZone: TimeZone

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        // FakeReadingSessionRepository derive ses dates du fuseau par defaut
        // de la JVM (comme le fait la vraie requete SQL 'localtime') : il
        // doit correspondre au fuseau du Clock fixe ci-dessus pour que les
        // deux calculs de "jour calendaire" restent coherents entre eux.
        defaultTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(defaultTimeZone)
    }

    private fun publication(id: String, chapterCount: Int = 10) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.EPUB,
        fileUri = "content://$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = chapterCount, importDate = 0L,
    )

    /** [visualWords] : part des mots lue à l'écran ; par défaut tous sans narration, aucun avec. */
    private fun session(
        id: String, publicationId: String, startedAt: Long, wordsRead: Int = 0, visualMs: Long = 0, ttsMs: Long = 0,
        visualWords: Int = if (ttsMs == 0L) wordsRead else 0,
    ) = ReadingSession(
        id = id, publicationId = publicationId, startedAt = startedAt, endedAt = startedAt + visualMs + ttsMs,
        mode = if (ttsMs > 0) ReadingMode.AUDIO else ReadingMode.VISUAL,
        wordsRead = wordsRead, visualDurationMs = visualMs, ttsDurationMs = ttsMs, visualWordsRead = visualWords,
    )

    @Test
    fun etat_initial_est_Loading() = runTest {
        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), FakeReadingStateRepository()),
            exportService = FakeStatisticsExportService(),
        )

        // Tant que le combine n'a pas émis, l'état initial (seed) de stateIn est Loading
        assertTrue(vm.state.value is StatisticsUiState.Loading)
    }

    @Test
    fun passe_a_Ready_avec_des_KPIs_formattes() = runTest {
        val readingSessionRepo = FakeReadingSessionRepository()

        // Une session pour avoir des stats non nulles
        readingSessionRepo.insert(
            ReadingSession("s1", "pub-1", System.currentTimeMillis(), System.currentTimeMillis() + 60_000,
                ReadingMode.VISUAL, visualDurationMs = 30_000, ttsDurationMs = 0),
        )

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(readingSessionRepo, FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(readingSessionRepo, FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(readingSessionRepo, FakePublicationRepository(), FakeReadingStateRepository()),
            exportService = FakeStatisticsExportService(),
        )

        val state = vm.state.first { it is StatisticsUiState.Ready }
        val ready = state as StatisticsUiState.Ready

        assertEquals(0L, ready.kpi.totalVisualMinutes)
        assertEquals(0L, ready.kpi.totalTtsMinutes)
    }

    @Test
    fun livre_en_cours_est_null_sans_session() = runTest {
        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), FakeReadingStateRepository()),
            exportService = FakeStatisticsExportService(),
        )

        val state = vm.state.first { it is StatisticsUiState.Ready }
        val ready = state as StatisticsUiState.Ready
        assertEquals(null, ready.currentBook)
    }

    @Test
    fun livre_en_cours_affiche_titre_et_progression() = runTest {
        val readingSessionRepo = FakeReadingSessionRepository()
        val publicationRepo = FakePublicationRepository()
        // Livre en cours = dernier ouvert, comme la carte « Reprendre » (audit UX D33).
        publicationRepo.insert(publication("pub-1", chapterCount = 5).copy(lastOpened = 1L))

        readingSessionRepo.insert(
            ReadingSession("s1", "pub-1", System.currentTimeMillis(), System.currentTimeMillis() + 60_000,
                ReadingMode.VISUAL, visualDurationMs = 30_000),
        )

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(FakeReadingSessionRepository(), publicationRepo),
            getPeriodStatistics = GetPeriodStatisticsUseCase(FakeReadingSessionRepository(), publicationRepo, clock),
            getCurrentBook = GetCurrentBookUseCase(readingSessionRepo, publicationRepo, FakeReadingStateRepository()),
            exportService = FakeStatisticsExportService(),
        )

        val state = vm.state.first { it is StatisticsUiState.Ready }
        val ready = state as StatisticsUiState.Ready
        val book = ready.currentBook

        assertNotNull(book)
        assertEquals("pub-1", book!!.id)
        assertEquals("Titre pub-1", book.title)
    }

    @Test
    fun formatage_des_durees_est_en_heures_et_minutes() = runTest {
        val readingSessionRepo = FakeReadingSessionRepository()
        readingSessionRepo.insert(
            ReadingSession("s1", "pub-1", 0L, 3_600_000L + 1_800_000L, // 1h30
                ReadingMode.VISUAL, visualDurationMs = 3_600_000L, ttsDurationMs = 1_800_000L),
        )

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(readingSessionRepo, FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(readingSessionRepo, FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(readingSessionRepo, FakePublicationRepository(), FakeReadingStateRepository()),
            exportService = FakeStatisticsExportService(),
        )

        val state = vm.state.first { it is StatisticsUiState.Ready }
        val ready = state as StatisticsUiState.Ready

        assertEquals(60L, ready.kpi.totalVisualMinutes)
        assertEquals(30L, ready.kpi.totalTtsMinutes)
    }

    // ───── Tache 7.1 — objectif quotidien branché sur les préférences ─────

    private fun periodViewModel(sessions: FakeReadingSessionRepository, publications: FakePublicationRepository = FakePublicationRepository()) =
        StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(sessions, publications, clock),
            getCurrentBook = GetCurrentBookUseCase(sessions, publications, FakeReadingStateRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(sessions, publications, clock),
            exportService = FakeStatisticsExportService(),
            clock = clock,
        )

    private suspend fun StatisticsViewModel.readyFor(title: UiText) =
        state.first { (it as? StatisticsUiState.Ready)?.period?.title == title } as StatisticsUiState.Ready

    private fun month(year: Int, month: Int) = monthYearText(YearMonth.of(year, month), capitalized = true)

    @Test
    fun l_ecran_s_ouvre_sur_le_mois_en_cours() = runTest {
        val ready = periodViewModel(FakeReadingSessionRepository()).readyFor(month(2026, 8))

        assertEquals(
            UiText(R.string.stats_no_reading_in, monthYearText(YearMonth.of(2026, 8), capitalized = false)),
            ready.period.emptyMessage,
        )
        // Sans lecture, la frise ne propose que le mois en cours.
        assertEquals(listOf(month(2026, 8)), ready.period.choices.map { it.label })
    }

    @Test
    fun la_frise_va_du_premier_mois_lu_au_mois_en_cours_et_nomme_en_entier_le_mois_choisi() = runTest {
        val sessions = FakeReadingSessionRepository()
        val start = LocalDate.of(2025, 11, 20).atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        sessions.insert(session("a", "pub-1", start, visualMs = 60_000L))

        val choices = periodViewModel(sessions).readyFor(month(2026, 8)).period.choices

        assertEquals(10, choices.size)
        assertEquals(shortMonthText(YearMonth.of(2025, 11), withYear = true), choices.first().label)
        assertEquals(shortMonthText(YearMonth.of(2026, 7), withYear = false), choices[8].label)
        assertEquals(month(2026, 8), choices.last().label)
        assertTrue(choices.last().isSelected)
    }

    @Test
    fun le_resume_montre_les_livres_de_la_periode_et_rattache_la_vitesse_a_la_lecture() = runTest {
        val sessions = FakeReadingSessionRepository()
        val publications = FakePublicationRepository()
        publications.insert(publication("pub-1"))
        sessions.insert(session("a", "pub-1", fixedNow, wordsRead = 4_000, visualMs = 20 * 60_000L))
        sessions.insert(session("b", "pub-1", fixedNow + 1, ttsMs = 100 * 60_000L))

        val ready = periodViewModel(sessions, publications).readyFor(month(2026, 8))

        assertEquals(null, ready.period.emptyMessage)
        assertEquals(listOf("pub-1"), ready.period.books.map { it.id })
        assertEquals(durationText(120), ready.period.total)
        assertEquals(UiText(R.string.stats_listening_time, durationText(100)), ready.period.listening)
        assertEquals(UiText(R.string.stats_reading_speed, 200), ready.period.speed)
    }

    @Test
    fun choisir_une_periode_l_affiche_et_jamais_au_dela_d_aujourd_hui() = runTest {
        val vm = periodViewModel(FakeReadingSessionRepository())
        vm.readyFor(month(2026, 8))

        vm.onIntent(StatisticsIntent.SelectPeriod(ReadingPeriod.Month(YearMonth.of(2026, 9))))
        vm.onIntent(StatisticsIntent.SelectPeriod(ReadingPeriod.Month(YearMonth.of(2026, 7))))

        vm.readyFor(month(2026, 7))
    }

    @Test
    fun passer_a_l_annee_puis_aux_mois_revient_au_mois_en_cours_ou_a_decembre() = runTest {
        val vm = periodViewModel(FakeReadingSessionRepository())
        vm.readyFor(month(2026, 8))

        vm.onIntent(StatisticsIntent.ShowYears)
        vm.readyFor(UiText.Verbatim("2026"))
        vm.onIntent(StatisticsIntent.ShowMonths)
        vm.readyFor(month(2026, 8))

        vm.onIntent(StatisticsIntent.ShowYears)
        vm.onIntent(StatisticsIntent.SelectPeriod(ReadingPeriod.Year(2025)))
        vm.readyFor(UiText.Verbatim("2025"))
        vm.onIntent(StatisticsIntent.ShowMonths)
        vm.readyFor(month(2025, 12))
    }

    @Test
    fun l_etagere_range_les_livres_lus_du_plus_lu_au_moins_lu_avec_leur_temps() = runTest {
        val sessions = FakeReadingSessionRepository()
        val publications = FakePublicationRepository()
        publications.insert(publication("court"))
        publications.insert(publication("long"))
        publications.insert(publication("survole"))
        sessions.insert(session("a", "court", fixedNow, visualMs = 20 * 60_000L))
        sessions.insert(session("b", "long", fixedNow + 1, ttsMs = 90 * 60_000L))
        sessions.insert(session("c", "survole", fixedNow + 2, visualMs = 5 * 60_000L))

        val books = periodViewModel(sessions, publications).readyFor(month(2026, 8)).period.books

        assertEquals(listOf("long", "court"), books.map { it.id })
        assertEquals(durationText(90), books.first().duration)
    }

    @Test
    fun le_resume_dit_combien_de_livres_ont_ete_termines_et_l_etagere_les_coche() = runTest {
        val sessions = FakeReadingSessionRepository()
        val publications = FakePublicationRepository()
        publications.insert(publication("fini").copy(finishedAt = fixedNow))
        publications.insert(publication("en-cours"))
        sessions.insert(session("a", "fini", fixedNow - 1, visualMs = 20 * 60_000L))
        sessions.insert(session("b", "en-cours", fixedNow, visualMs = 40 * 60_000L))

        val period = periodViewModel(sessions, publications).readyFor(month(2026, 8)).period

        assertEquals(2, period.books.size)
        assertEquals(1, period.finishedCount)
        assertEquals(listOf(false, true), period.books.map { it.isFinished })
    }
}
