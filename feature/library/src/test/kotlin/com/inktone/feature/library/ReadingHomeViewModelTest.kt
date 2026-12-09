package com.inktone.feature.library

import com.inktone.core.testing.fake.FakeVoiceModelDownloadScheduler
import com.inktone.core.testing.fake.FakeVoiceModelDownloadService
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.domain.usecase.NaturalVoiceOfferUseCase
import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.model.ReadingState
import com.inktone.domain.service.PlaybackMetadata
import com.inktone.domain.service.PlaybackSessionState
import com.inktone.domain.usecase.GetCurrentBookUseCase
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** Lot Navigation basse, tâche B.1 — livre en cours, objectif, récents, états vides, actions. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReadingHomeViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-11-22T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneId.systemDefault())

    private val publications = FakePublicationRepository()
    private val readingStates = FakeReadingStateRepository()
    private val sessions = FakeReadingSessionRepository()
    private val preferences = FakePreferencesRepository()
    private val playback = FakePlaybackSession()
    private var voiceModels = FakeVoiceModelDownloadService(installed = true)
    private val voiceScheduler = FakeVoiceModelDownloadScheduler()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun publication(id: String, lastOpened: Long? = null) = Publication(
        id = id, title = "Titre $id", authors = listOf("Auteur $id"), format = PublicationFormat.EPUB,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 10, chapterLengths = ChapterLengths(List(10) { 100 }), importDate = 0L, lastOpened = lastOpened,
    )

    private suspend fun open(id: String, lastOpened: Long, chapterIndex: Int = 1) {
        publications.insert(publication(id, lastOpened))
        readingStates.save(
            ReadingState(
                publicationId = id,
                locator = Locator(resourceHref = "chap$chapterIndex.xhtml", chapterIndex = chapterIndex, charOffset = 0),
                lastReadAt = 0L,
            ),
        )
    }

    private suspend fun finish(id: String, lastOpened: Long) {
        publications.insert(publication(id, lastOpened))
        readingStates.save(
            ReadingState(
                publicationId = id,
                locator = Locator(resourceHref = "chap9.xhtml", chapterIndex = 9, charOffset = 100),
                lastReadAt = 0L,
            ),
        )
    }

    private suspend fun readToday(publicationId: String, minutes: Long) {
        sessions.insert(
            ReadingSession(
                id = "s-$publicationId-$minutes", publicationId = publicationId,
                startedAt = now.toEpochMilli(), endedAt = now.toEpochMilli() + minutes * 60_000L,
                mode = ReadingMode.VISUAL, visualDurationMs = minutes * 60_000L,
            ),
        )
    }

    // Les use cases statistiques calculent sur Dispatchers.Default, hors du
    // planificateur de test : on attend l'état voulu, `advanceUntilIdle` ne le verrait pas.
    private suspend fun ReadingHomeViewModel.loaded() = state.first { !it.isLoading }

    private fun viewModel() = ReadingHomeViewModel(
        publications,
        readingStates,
        GetStatisticsUseCase(sessions, publications, clock, preferencesRepository = preferences),
        GetCurrentBookUseCase(sessions, publications, readingStates),
        preferences,
        playback,
        NaturalVoiceOfferUseCase(preferences, FakeVoiceProfileRepository(), voiceModels, voiceScheduler),
        dispatcher,
    )

    @Test
    fun le_livre_en_cours_est_le_dernier_ouvert_et_quitte_la_bande_des_recents() = runTest {
        open("ancien", lastOpened = 1_000L)
        open("courant", lastOpened = 3_000L)
        open("moyen", lastOpened = 2_000L)
        publications.insert(publication("jamais-ouvert"))

        val vm = viewModel()
        vm.loaded()

        val state = vm.state.value
        assertEquals("courant", state.currentBook?.id)
        assertEquals(listOf("moyen", "ancien"), state.recentBooks.map { it.id })
        assertNotNull(state.currentBookProgressPercent)
    }

    @Test
    fun le_temps_restant_suit_la_regle_des_statistiques() = runTest {
        open("courant", lastOpened = 1_000L, chapterIndex = 5)
        readToday("courant", minutes = 60)

        val vm = viewModel()
        vm.loaded()

        // Moitié du livre en 60 min : il en reste autant.
        assertEquals(60L, vm.state.value.remainingMinutes)
    }

    @Test
    fun objectif_du_jour_atteint_ou_non() = runTest {
        open("courant", lastOpened = 1_000L)
        preferences.update(preferences.get().copy(dailyGoalMinutes = 10))
        readToday("courant", minutes = 7)

        val vm = viewModel()
        vm.loaded()
        val goal = vm.state.value.goal!!
        assertEquals(7L, goal.todayMinutes)
        assertEquals(10, goal.goalMinutes)
        assertFalse(goal.isReached)

        readToday("courant", minutes = 5)
        assertTrue(viewModel().loaded().goal!!.isReached)
    }

    @Test
    fun bibliotheque_vide() = runTest {
        val vm = viewModel()
        vm.loaded()

        assertFalse(vm.state.value.isLoading)
        assertFalse(vm.state.value.hasBooks)
        assertNull(vm.state.value.currentBook)
    }

    @Test
    fun aucun_livre_ouvert_propose_le_dernier_importe_sans_objectif() = runTest {
        publications.insert(publication("premier").copy(importDate = 1L))
        publications.insert(publication("dernier").copy(importDate = 3L))
        publications.insert(publication("deuxieme").copy(importDate = 2L))

        val state = viewModel().loaded()

        assertTrue(state.hasBooks)
        assertNull(state.currentBook)
        assertNull(state.finishedBook)
        assertEquals("dernier", state.suggestedBook?.id)
        assertEquals(listOf("deuxieme", "premier"), state.newBooks.map { it.id })
        assertTrue(state.recentBooks.isEmpty())
        assertNull(state.goal)
    }

    @Test
    fun tout_termine_montre_le_dernier_livre_et_garde_objectif_et_recents() = runTest {
        finish("ancien", lastOpened = 1_000L)
        finish("dernier", lastOpened = 2_000L)

        val state = viewModel().loaded()

        assertNull(state.currentBook)
        assertNull(state.suggestedBook)
        assertEquals("dernier", state.finishedBook?.id)
        assertEquals(listOf("ancien"), state.recentBooks.map { it.id })
        assertNotNull(state.goal)
        assertFalse(state.hasUnreadBooks)
        assertTrue(state.newBooks.isEmpty())
    }

    @Test
    fun un_livre_jamais_commence_est_signale_quand_tout_est_termine() = runTest {
        finish("dernier", lastOpened = 2_000L)
        publications.insert(publication("neuf"))

        assertTrue(viewModel().loaded().hasUnreadBooks)
    }

    @Test
    fun un_livre_en_cours_passe_avant_un_livre_termine_plus_recent() = runTest {
        open("en-cours", lastOpened = 1_000L)
        finish("termine", lastOpened = 2_000L)

        val state = viewModel().loaded()

        assertEquals("en-cours", state.currentBook?.id)
        assertNull(state.finishedBook)
        assertNull(state.suggestedBook)
    }

    @Test
    fun continuer_ouvre_le_lecteur_sur_le_livre_en_cours() = runTest {
        open("courant", lastOpened = 1_000L)
        val vm = viewModel()
        vm.loaded()
        val effects = mutableListOf<ReadingHomeEffect>()
        val job = launch(dispatcher) { vm.effects.collect { effects += it } }
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(ReadingHomeIntent.ContinueReading)
        dispatcher.scheduler.advanceUntilIdle()
        job.cancel()

        assertEquals(listOf(ReadingHomeEffect.NavigateToReader("courant")), effects)
    }

    @Test
    fun ecouter_lance_la_narration_sans_ouvrir_le_lecteur() = runTest {
        open("courant", lastOpened = 1_000L)
        val vm = viewModel()
        vm.loaded()
        val effects = mutableListOf<ReadingHomeEffect>()
        val job = launch(dispatcher) { vm.effects.collect { effects += it } }
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(ReadingHomeIntent.ToggleListening)
        dispatcher.scheduler.advanceUntilIdle()
        job.cancel()

        assertEquals(listOf("courant"), playback.startedNarrations)
        assertTrue(effects.isEmpty())
    }

    @Test
    fun ecouter_le_livre_a_commencer_lance_sa_narration() = runTest {
        publications.insert(publication("neuf"))
        val vm = viewModel()
        vm.loaded()

        vm.onIntent(ReadingHomeIntent.ToggleListening)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("neuf"), playback.startedNarrations)
    }

    @Test
    fun sans_voix_naturelle_ecouter_propose_d_abord_le_choix_de_la_voix() = runTest {
        voiceModels = FakeVoiceModelDownloadService(installed = false)
        publications.insert(publication("neuf"))
        val vm = viewModel()
        vm.loaded()

        vm.onIntent(ReadingHomeIntent.ToggleListening)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("neuf", vm.state.value.voiceOffer?.publicationId)
        assertTrue(playback.startedNarrations.isEmpty())

        vm.onIntent(ReadingHomeIntent.AnswerVoiceOffer(install = true))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, vm.state.value.voiceOffer)
        assertEquals(listOf("neuf"), playback.startedNarrations)
        assertEquals(1, voiceScheduler.startCount)
    }

    @Test
    fun fermer_la_proposition_ne_lance_rien() = runTest {
        voiceModels = FakeVoiceModelDownloadService(installed = false)
        publications.insert(publication("neuf"))
        val vm = viewModel()
        vm.loaded()

        vm.onIntent(ReadingHomeIntent.ToggleListening)
        dispatcher.scheduler.advanceUntilIdle()
        vm.onIntent(ReadingHomeIntent.DismissVoiceOffer)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(null, vm.state.value.voiceOffer)
        assertTrue(playback.startedNarrations.isEmpty())
    }

    @Test
    fun l_etat_du_bouton_ecouter_derive_de_la_session() = runTest {
        open("courant", lastOpened = 1_000L)
        val vm = viewModel()
        vm.loaded()
        assertFalse(vm.state.value.isCurrentBookNarrating)

        playback.metadataFlow.value = PlaybackMetadata(publicationId = "courant", title = "Titre courant")
        playback.sessionStateFlow.value = PlaybackSessionState.PLAYING
        vm.state.first { it.isCurrentBookNarrating }

        vm.onIntent(ReadingHomeIntent.ToggleListening)
        dispatcher.scheduler.advanceUntilIdle()
        // Même livre déjà narré : bascule, jamais un redémarrage à froid.
        assertEquals(1, playback.togglePlayPauseCount)

        playback.sessionStateFlow.value = PlaybackSessionState.PAUSED
        vm.state.first { !it.isCurrentBookNarrating }
    }
}
