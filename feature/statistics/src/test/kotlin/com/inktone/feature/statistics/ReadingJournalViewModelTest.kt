package com.inktone.feature.statistics

import androidx.lifecycle.SavedStateHandle
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.usecase.GetReadingJournalUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingJournalViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val zone = ZoneId.of("Europe/Paris")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 8, 10, 12, 0).atZone(zone).toInstant(), zone)
    private lateinit var defaultTimeZone: TimeZone

    private val sessions = FakeReadingSessionRepository()
    private val publications = FakePublicationRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        // Le faux dépôt date les séances dans le fuseau par défaut, comme SQLite en 'localtime'.
        defaultTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(defaultTimeZone)
    }

    private fun viewModel(year: Int, month: Int) = ReadingJournalViewModel(
        savedStateHandle = SavedStateHandle(mapOf("year" to year, "month" to month)),
        getReadingJournal = GetReadingJournalUseCase(sessions, publications, clock),
        preferencesRepository = FakePreferencesRepository(),
        clock = clock,
    )

    private suspend fun ReadingJournalViewModel.readyFor(year: Int) =
        state.first { (it as? ReadingJournalUiState.Ready)?.year == year } as ReadingJournalUiState.Ready

    @Test
    fun l_annee_en_cours_s_arrete_au_mois_en_cours_et_s_ouvre_sur_le_mois_demande() = runTest {
        val ready = viewModel(2026, 3).readyFor(2026)

        assertEquals((1..8).toList(), ready.months.map { it.month })
        assertEquals(3, ready.focusMonth)
        assertFalse(ready.canGoNextYear)
    }

    @Test
    fun une_annee_passee_montre_ses_douze_mois_et_s_ouvre_sur_decembre() = runTest {
        val vm = viewModel(2026, 8)
        vm.readyFor(2026)

        vm.onIntent(ReadingJournalIntent.PreviousYear)
        val previous = vm.readyFor(2025)

        assertEquals(12, previous.months.size)
        assertEquals(12, previous.focusMonth)
        assertTrue(previous.canGoNextYear)
    }

    @Test
    fun l_annee_suivante_ne_depasse_pas_l_annee_en_cours() = runTest {
        val vm = viewModel(2026, 8)
        vm.readyFor(2026)

        vm.onIntent(ReadingJournalIntent.NextYear)

        assertEquals(2026, vm.readyFor(2026).year)
    }

    @Test
    fun chaque_jour_porte_ses_livres_et_l_objectif_atteint() = runTest {
        publications.insert(
            Publication(
                id = "a", title = "Un livre", format = PublicationFormat.EPUB,
                fileUri = "content://a", fileHash = "a", fileSize = 10, chapterCount = 3, importDate = 0L,
            ),
        )
        val start = LocalDateTime.of(2026, 8, 3, 20, 0).atZone(zone).toInstant().toEpochMilli()
        sessions.insert(
            ReadingSession(
                id = "s", publicationId = "a", startedAt = start, endedAt = start + 1,
                mode = ReadingMode.VISUAL, visualDurationMs = 40 * 60_000L,
            ),
        )

        val august = viewModel(2026, 8).readyFor(2026).months.last()
        val day = august.days.single { it.date == LocalDate.of(2026, 8, 3) }

        assertEquals(listOf("Un livre"), day.books.map { it.title })
        assertTrue("40 min pour un objectif de 30", day.goalReached)
        assertTrue(august.days.single { it.date == LocalDate.of(2026, 8, 10) }.isToday)
        assertTrue(august.days.single { it.date == LocalDate.of(2026, 8, 11) }.isFuture)
    }

    @Test
    fun toucher_un_jour_lu_ouvre_son_panneau_et_un_jour_vide_ne_fait_rien() = runTest {
        publications.insert(
            Publication(
                id = "a", title = "Un livre", format = PublicationFormat.EPUB,
                fileUri = "content://a", fileHash = "a", fileSize = 10, chapterCount = 3, importDate = 0L,
            ),
        )
        val start = LocalDateTime.of(2026, 8, 5, 20, 0).atZone(zone).toInstant().toEpochMilli()
        sessions.insert(
            ReadingSession(
                id = "s", publicationId = "a", startedAt = start, endedAt = start + 1,
                mode = ReadingMode.AUDIO, ttsDurationMs = 70 * 60_000L,
            ),
        )
        val vm = viewModel(2026, 8)
        vm.readyFor(2026)

        vm.onIntent(ReadingJournalIntent.SelectDay(LocalDate.of(2026, 8, 5)))
        val panel = vm.state.first { (it as? ReadingJournalUiState.Ready)?.selectedDay != null } as ReadingJournalUiState.Ready
        assertEquals("Mercredi 5 août", panel.selectedDay?.title)
        assertEquals("1 h 10", panel.selectedDay?.books?.single()?.durationFormatted?.replace('\u202F', ' '))

        vm.onIntent(ReadingJournalIntent.DismissDay)
        vm.state.first { (it as? ReadingJournalUiState.Ready)?.selectedDay == null }

        vm.onIntent(ReadingJournalIntent.SelectDay(LocalDate.of(2026, 8, 6)))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, (vm.state.value as ReadingJournalUiState.Ready).selectedDay)
    }
}
