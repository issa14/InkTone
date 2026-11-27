package com.inktone.feature.statistics

import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeStatisticsExportService
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.usecase.GetCurrentBookUseCase
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.GetPeriodStatisticsUseCase
import com.inktone.domain.usecase.StatisticsUiState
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
            preferencesRepository = FakePreferencesRepository(),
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
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
        )

        val state = vm.state.first { it is StatisticsUiState.Ready }
        val ready = state as StatisticsUiState.Ready

        // Les durées brutes sont transformées en Strings formatées
        assertEquals("0\u202Fmin", ready.kpi.totalVisualTimeFormatted)
        assertEquals("0\u202Fmin", ready.kpi.totalTtsTimeFormatted)
        assertTrue(ready.kpi.currentStreakDays >= 0)
        assertTrue(ready.kpi.averageWpm >= 0)
    }

    @Test
    fun livre_en_cours_est_null_sans_session() = runTest {
        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = FakePreferencesRepository(),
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
            preferencesRepository = FakePreferencesRepository(),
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
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
        )

        val state = vm.state.first { it is StatisticsUiState.Ready }
        val ready = state as StatisticsUiState.Ready

        assertEquals("1\u202Fh\u202F00", ready.kpi.totalVisualTimeFormatted)
        assertEquals("30\u202Fmin", ready.kpi.totalTtsTimeFormatted)
    }

    // ───── Tache 7.1 — objectif quotidien branché sur les préférences ─────

    @Test
    fun objectif_quotidien_utilise_la_preference_et_pas_la_valeur_en_dur() = runTest {
        val prefsRepo = FakePreferencesRepository()
        prefsRepo.update(prefsRepo.get().copy(dailyGoalMinutes = 45))

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = prefsRepo,
            exportService = FakeStatisticsExportService(),
        )

        val state = vm.state.first { it is StatisticsUiState.Ready }
        val ready = state as StatisticsUiState.Ready

        assertEquals(45, ready.kpi.dailyGoalMinutes)
    }

    @Test
    fun objectif_quotidien_se_recalibre_sans_redemarrage_quand_la_preference_change() = runTest {
        val prefsRepo = FakePreferencesRepository()

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(FakeReadingSessionRepository(), FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = prefsRepo,
            exportService = FakeStatisticsExportService(),
        )

        val initial = vm.state.first { it is StatisticsUiState.Ready } as StatisticsUiState.Ready
        assertEquals(30, initial.kpi.dailyGoalMinutes)

        // L'utilisateur règle 45 min dans les Réglages, sans redémarrer l'app :
        // le même ViewModel doit refléter le changement.
        prefsRepo.update(prefsRepo.get().copy(dailyGoalMinutes = 45))

        val updated = vm.state.first { (it as? StatisticsUiState.Ready)?.kpi?.dailyGoalMinutes == 45 } as StatisticsUiState.Ready
        assertEquals(45, updated.kpi.dailyGoalMinutes)
    }

    // ───── Vitesse de lecture (chantier statistiques V1) ─────

    @Test
    fun vitesse_de_lecture_est_calculee_sur_la_lecture_visuelle() = runTest {
        val readingSessionRepo = FakeReadingSessionRepository()
        // 600 mots en 2 minutes de lecture visuelle → 300 mots/min.
        readingSessionRepo.insert(
            session("s1", "pub-1", 0L, wordsRead = 600, visualMs = TimeUnit.MINUTES.toMillis(2)),
        )

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(readingSessionRepo, FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(readingSessionRepo, FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(readingSessionRepo, FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
        )

        val ready = vm.state.first { it is StatisticsUiState.Ready } as StatisticsUiState.Ready

        assertEquals(300, ready.kpi.averageWpm)
    }

    @Test
    fun vitesse_de_lecture_ne_garde_que_la_part_visuelle_d_un_fragment_mixte() = runTest {
        val readingSessionRepo = FakeReadingSessionRepository()
        // 600 mots lus seuls en 2 min ; un fragment mixte compte 3000 mots dont 600 lus à l'écran
        // en 2 min : seule sa part visuelle entre dans la vitesse (1200 mots en 4 min).
        readingSessionRepo.insert(
            session("s1", "pub-1", 0L, wordsRead = 600, visualMs = TimeUnit.MINUTES.toMillis(2)),
        )
        readingSessionRepo.insert(
            session(
                "s2", "pub-1", 1L, wordsRead = 3000, visualWords = 600,
                visualMs = TimeUnit.MINUTES.toMillis(2), ttsMs = TimeUnit.MINUTES.toMillis(1),
            ),
        )

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(readingSessionRepo, FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(readingSessionRepo, FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(readingSessionRepo, FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
        )

        val ready = vm.state.first { it is StatisticsUiState.Ready } as StatisticsUiState.Ready

        assertEquals(300, ready.kpi.averageWpm)
    }

    @Test
    fun vitesse_de_lecture_ignore_les_fragments_narres() = runTest {
        val readingSessionRepo = FakeReadingSessionRepository()
        // Écoute seule : la « vitesse » d'un fragment narré n'est que celle du
        // synthétiseur, réglée par l'utilisateur. La compter reviendrait à lui
        // afficher son propre réglage sous le nom de vitesse de lecture.
        readingSessionRepo.insert(
            session("s1", "pub-1", 0L, wordsRead = 600, ttsMs = TimeUnit.MINUTES.toMillis(2)),
        )

        val vm = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(readingSessionRepo, FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(readingSessionRepo, FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(readingSessionRepo, FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
        )

        val ready = vm.state.first { it is StatisticsUiState.Ready } as StatisticsUiState.Ready

        assertEquals(
            "aucune vitesse ne doit être déduite d'une écoute — l'écran affiche alors un tiret",
            0,
            ready.kpi.averageWpm,
        )
    }

    @Test
    fun libelle_de_regularite_reflete_l_assiduite_reelle() = runTest {
        val noStreak = FakeReadingSessionRepository()
        val vmNoStreak = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(noStreak, FakePublicationRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(noStreak, FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(noStreak, FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
        )
        val readyNoStreak = vmNoStreak.state.first { it is StatisticsUiState.Ready } as StatisticsUiState.Ready

        val longStreak = FakeReadingSessionRepository()
        val now = fixedNow
        val oneDayMs = TimeUnit.DAYS.toMillis(1)
        for (i in 0 until 8) {
            longStreak.insert(session("streak-$i", "pub-1", now - i * oneDayMs, visualMs = 1_000L))
        }
        val vmLongStreak = StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(longStreak, FakePublicationRepository(), clock),
            getPeriodStatistics = GetPeriodStatisticsUseCase(longStreak, FakePublicationRepository(), clock),
            getCurrentBook = GetCurrentBookUseCase(longStreak, FakePublicationRepository(), FakeReadingStateRepository()),
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
            clock = clock,
        )
        val readyLongStreak = vmLongStreak.state.first { it is StatisticsUiState.Ready } as StatisticsUiState.Ready

        // Le libellé n'est pas constant : il varie avec la série réelle.
        assertNotEquals(readyNoStreak.kpi.regularityLabel, readyLongStreak.kpi.regularityLabel)
    }

    // ───── Période civile ─────

    private fun periodViewModel(sessions: FakeReadingSessionRepository, publications: FakePublicationRepository = FakePublicationRepository()) =
        StatisticsViewModel(
            getStatistics = GetStatisticsUseCase(sessions, publications, clock),
            getCurrentBook = GetCurrentBookUseCase(sessions, publications, FakeReadingStateRepository()),
            getPeriodStatistics = GetPeriodStatisticsUseCase(sessions, publications, clock),
            preferencesRepository = FakePreferencesRepository(),
            exportService = FakeStatisticsExportService(),
            clock = clock,
        )

    private suspend fun StatisticsViewModel.readyFor(title: String) =
        state.first { (it as? StatisticsUiState.Ready)?.period?.title == title } as StatisticsUiState.Ready

    @Test
    fun l_ecran_s_ouvre_sur_le_mois_en_cours_sans_mois_suivant() = runTest {
        val ready = periodViewModel(FakeReadingSessionRepository()).readyFor("Août 2026")

        assertEquals(false, ready.period.canGoNext)
        assertEquals("Aucune lecture en août 2026", ready.period.emptyMessage)
    }

    @Test
    fun le_resume_compte_les_livres_lus_et_rattache_la_vitesse_a_la_lecture() = runTest {
        val sessions = FakeReadingSessionRepository()
        val publications = FakePublicationRepository()
        publications.insert(publication("pub-1"))
        sessions.insert(session("a", "pub-1", fixedNow, wordsRead = 4_000, visualMs = 20 * 60_000L))
        sessions.insert(session("b", "pub-1", fixedNow + 1, ttsMs = 100 * 60_000L))

        val ready = periodViewModel(sessions, publications).readyFor("Août 2026")

        assertEquals(null, ready.period.emptyMessage)
        assertEquals(1, ready.period.booksReadCount)
        assertEquals("2 h 00", ready.period.totalFormatted.replace('\u202F', ' '))
        assertEquals("1 h 40 d'écoute", ready.period.listening?.replace('\u202F', ' '))
        assertEquals("200 mots/min en lecture", ready.period.speed?.replace('\u202F', ' '))
    }

    @Test
    fun la_navigation_passe_d_un_mois_a_l_autre_et_ne_depasse_pas_aujourd_hui() = runTest {
        val vm = periodViewModel(FakeReadingSessionRepository())
        vm.readyFor("Août 2026")

        vm.onIntent(StatisticsIntent.NextPeriod)
        vm.onIntent(StatisticsIntent.PreviousPeriod)
        val july = vm.readyFor("Juillet 2026")

        assertEquals(true, july.period.canGoNext)
    }

    @Test
    fun passer_a_l_annee_puis_aux_mois_revient_au_mois_en_cours_ou_a_decembre() = runTest {
        val vm = periodViewModel(FakeReadingSessionRepository())
        vm.readyFor("Août 2026")

        vm.onIntent(StatisticsIntent.ShowYears)
        vm.readyFor("2026")
        vm.onIntent(StatisticsIntent.ShowMonths)
        vm.readyFor("Août 2026")

        vm.onIntent(StatisticsIntent.ShowYears)
        vm.onIntent(StatisticsIntent.PreviousPeriod)
        vm.readyFor("2025")
        vm.onIntent(StatisticsIntent.ShowMonths)
        vm.readyFor("Décembre 2025")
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

        val books = periodViewModel(sessions, publications).readyFor("Août 2026").period.books

        assertEquals(listOf("long", "court"), books.map { it.id })
        assertEquals("1 h 30", books.first().durationFormatted.replace('\u202F', ' '))
    }

    @Test
    fun la_vue_annee_ouvre_le_mois_touche() = runTest {
        val vm = periodViewModel(FakeReadingSessionRepository())
        vm.readyFor("Août 2026")

        vm.onIntent(StatisticsIntent.ShowYears)
        vm.readyFor("2026")
        vm.onIntent(StatisticsIntent.OpenMonth(3))
        vm.readyFor("Mars 2026")
    }

    @Test
    fun la_vue_annee_resume_chaque_mois_par_son_temps_et_ses_jours_lus() = runTest {
        val sessions = FakeReadingSessionRepository()
        val oneDay = TimeUnit.DAYS.toMillis(1)
        sessions.insert(session("a", "pub-1", fixedNow, visualMs = 30 * 60_000L))
        sessions.insert(session("b", "pub-1", fixedNow - oneDay, ttsMs = 45 * 60_000L))
        val vm = periodViewModel(sessions)
        vm.readyFor("Août 2026")
        vm.onIntent(StatisticsIntent.ShowYears)

        val months = vm.readyFor("2026").period.months

        assertEquals(12, months.size)
        val august = months[7]
        assertEquals(75 * 60_000L, august.totalMs)
        assertEquals(2, august.readDays)
        assertTrue(august.isCurrent)
        assertTrue(months[8].isFuture)
        assertEquals("Juillet : aucune lecture", months[6].description)
    }

    @Test
    fun le_resume_dit_combien_de_livres_ont_ete_termines_et_l_etagere_les_coche() = runTest {
        val sessions = FakeReadingSessionRepository()
        val publications = FakePublicationRepository()
        publications.insert(publication("fini").copy(finishedAt = fixedNow))
        publications.insert(publication("en-cours"))
        sessions.insert(session("a", "fini", fixedNow - 1, visualMs = 20 * 60_000L))
        sessions.insert(session("b", "en-cours", fixedNow, visualMs = 40 * 60_000L))

        val period = periodViewModel(sessions, publications).readyFor("Août 2026").period

        assertEquals(2, period.booksReadCount)
        assertEquals(1, period.finishedCount)
        assertEquals(listOf(false, true), period.books.map { it.isFinished })
    }
}
