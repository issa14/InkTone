package com.inktone.feature.settings

import com.inktone.core.testing.fake.FakeOpdsCatalogRepository
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeSyncAccountRepository
import com.inktone.core.testing.fake.FakeVocabularyRepository
import com.inktone.domain.model.OpdsCatalog
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.Publication
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.model.SyncAccount
import com.inktone.domain.model.SyncProviderId
import com.inktone.domain.model.VocabularyReview
import com.inktone.domain.model.VocabularyWord
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.ObserveLibraryCountsUseCase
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
import java.time.Instant
import java.time.ZoneId

/** Lot Navigation basse, tâche C.2 — objectif, état de synchronisation, catalogues. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlusViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-11-22T12:00:00Z")
    private val clock = Clock.fixed(now, ZoneId.systemDefault())

    private val publications = FakePublicationRepository()
    private val sessions = FakeReadingSessionRepository()
    private val preferences = FakePreferencesRepository()
    private val syncAccount = FakeSyncAccountRepository()
    private val catalogs = FakeOpdsCatalogRepository()
    private val readingStates = FakeReadingStateRepository()
    private val vocabulary = FakeVocabularyRepository()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun viewModel() = PlusViewModel(
        GetStatisticsUseCase(sessions, publications, clock, preferencesRepository = preferences),
        syncAccount,
        catalogs,
        ObserveLibraryCountsUseCase(publications, readingStates),
        vocabulary,
        dispatcher,
        clock,
    )

    // Statistiques calculées sur Dispatchers.Default, hors du planificateur de
    // test : on attend l'état voulu.
    private suspend fun PlusViewModel.loaded() = state.first { !it.isLoading }
    private suspend fun PlusViewModel.withStats() = state.first { it.stats != null }.stats!!

    private suspend fun readToday(minutes: Long) {
        sessions.insert(
            ReadingSession(
                id = "s-$minutes", publicationId = "pub", startedAt = now.toEpochMilli(),
                endedAt = now.toEpochMilli() + minutes * 60_000L, mode = ReadingMode.VISUAL,
                visualDurationMs = minutes * 60_000L,
            ),
        )
    }

    private fun account(lastSyncAt: Long? = null, failed: Boolean = false) = SyncAccount(
        provider = SyncProviderId.GOOGLE_DRIVE, accountLabel = "compte", linkedAt = 0L,
        lastSyncAt = lastSyncAt, lastAutoSyncFailed = failed,
    )

    @Test
    fun apercu_du_mois_en_cours_temps_et_jours_lus() = runTest {
        readToday(7)
        readToday(5)

        val stats = viewModel().withStats()

        assertEquals(12L, stats.monthTotalMinutes)
        assertEquals(1, stats.monthReadDays)
    }

    @Test
    fun synchronisation_non_configuree_sans_compte() = runTest {
        assertEquals(PlusSyncStatus.NotConfigured, viewModel().loaded().sync)
    }

    @Test
    fun synchronisation_jamais_faite_puis_reussie_puis_en_echec() = runTest {
        syncAccount.save(account())
        val vm = viewModel()
        assertEquals(PlusSyncStatus.NeverSynced, vm.loaded().sync)

        syncAccount.save(account(lastSyncAt = 1_000L))
        vm.state.first { it.sync == PlusSyncStatus.Synced(1_000L) }

        // Un échec l'emporte sur la date de la dernière réussite.
        syncAccount.save(account(lastSyncAt = 1_000L, failed = true))
        vm.state.first { it.sync == PlusSyncStatus.Failed }
    }

    @Test
    fun mots_a_reviser_sans_ceux_qui_attendent_encore() = runTest {
        vocabulary.remember(VocabularyWord("phare", "tour lumineuse", null, null, null, null, lookedUpAt = 0L))
        vocabulary.remember(VocabularyWord("houle", "ondulation", null, null, null, null, lookedUpAt = 0L, review = VocabularyReview(1, now.toEpochMilli() + 1)))

        assertEquals(1, viewModel().loaded().wordsToReview)
    }

    @Test
    fun nombre_de_catalogues() = runTest {
        val vm = viewModel()
        assertEquals(0, vm.loaded().catalogCount)

        catalogs.add(OpdsCatalog("a", "Gallica", "https://a.example/opds", null, false))
        catalogs.add(OpdsCatalog("b", "Feedbooks", "https://b.example/opds", null, false))
        vm.state.first { it.catalogCount == 2 }
    }

    @Test
    fun inventaire_de_la_bibliotheque_tenu_a_jour() = runTest {
        val vm = viewModel()
        assertEquals(0, vm.loaded().library?.total)

        publications.insert(book("lu"))
        publications.insert(book("neuf"))
        readingStates.save(ReadingState("lu", Locator("txt", chapterIndex = 0, charOffset = 9_900), lastReadAt = 0L))
        val library = vm.state.first { it.library?.total == 2 && it.library?.finished == 1 }.library!!
        assertEquals(1, library.unread)
    }

    private fun book(id: String) = Publication(
        id = id, title = id, format = PublicationFormat.TXT, fileUri = "content://$id", fileHash = id, fileSize = 1,
        chapterCount = 1, chapterLengths = ChapterLengths(listOf(10_000)), importDate = 0L,
    )
}
