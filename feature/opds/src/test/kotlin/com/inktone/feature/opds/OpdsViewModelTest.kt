package com.inktone.feature.opds

import com.inktone.core.testing.fake.FakeOpdsCatalogRepository
import com.inktone.core.testing.fake.FakeOpdsCredentialsStore
import com.inktone.core.testing.fake.FakeOpdsDownloadObserver
import com.inktone.core.testing.fake.FakeOpdsDownloadScheduler
import com.inktone.core.testing.fake.FakeOpdsFeedParser
import com.inktone.core.testing.fake.FakeOpdsHttpClient
import com.inktone.core.ui.UiText
import com.inktone.domain.model.OpdsCatalog
import com.inktone.domain.service.OpdsParseResult
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsFetchResult
import com.inktone.domain.model.OpdsItem
import com.inktone.domain.model.OpdsFeed
import com.inktone.domain.service.OpdsDownloadEvent
import com.inktone.domain.service.OpdsDownloadFailure
import com.inktone.domain.usecase.AddCatalogUseCase
import com.inktone.domain.usecase.BrowseOpdsFeedUseCase
import com.inktone.domain.usecase.DownloadOpdsBookUseCase
import com.inktone.domain.usecase.GetCatalogsUseCase
import com.inktone.domain.usecase.RemoveCatalogUseCase
import com.inktone.domain.usecase.SearchOpdsFeedUseCase
import com.inktone.domain.usecase.UpdateCatalogUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lot 13 — tâche 13.8 : transition Dashboard↔Feed, pile de retour, fermeture d'écran quand la pile est vide (données mockées, pas de réseau). */
@OptIn(ExperimentalCoroutinesApi::class)
class OpdsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }

    @After fun tearDown() { Dispatchers.resetMain() }

    private fun catalog(id: String) = OpdsCatalog(
        id = id, name = "Catalogue $id", rootUrl = "https://example.com/$id.opds",
        searchTemplateUrl = null, hasCredentials = false,
    )

    private fun viewModel(
        repo: FakeOpdsCatalogRepository,
        observer: FakeOpdsDownloadObserver = FakeOpdsDownloadObserver(),
        http: FakeOpdsHttpClient = FakeOpdsHttpClient(),
        parser: FakeOpdsFeedParser = FakeOpdsFeedParser(),
    ) = OpdsViewModel(
        getCatalogsUseCase = GetCatalogsUseCase(repo),
        addCatalog = AddCatalogUseCase(repo, FakeOpdsCredentialsStore()),
        removeCatalog = RemoveCatalogUseCase(repo, FakeOpdsCredentialsStore()),
        updateCatalog = UpdateCatalogUseCase(repo, FakeOpdsCredentialsStore()),
        browse = BrowseOpdsFeedUseCase(http, parser, repo),
        search = SearchOpdsFeedUseCase(BrowseOpdsFeedUseCase(http, parser, repo)),
        downloadBook = DownloadOpdsBookUseCase(FakeOpdsDownloadScheduler()),
        downloadObserver = observer,
        httpClient = FakeOpdsHttpClient(),
    )

    /** Souscrit à l'état pour démarrer le `stateIn(WhileSubscribed)` — sinon `state.value` reste l'état initial. */
    private fun kotlinx.coroutines.test.TestScope.collectState(vm: OpdsViewModel): kotlinx.coroutines.Job =
        launch(dispatcher) { vm.state.collect {} }

    @Test
    fun le_tableau_de_bord_affiche_les_catalogues_du_repository() = runTest {
        val repo = FakeOpdsCatalogRepository()
        repo.add(catalog("cat-1"))
        repo.add(catalog("cat-2"))

        val vm = viewModel(repo)
        val job = collectState(vm)
        dispatcher.scheduler.advanceUntilIdle()

        val state = vm.state.value as OpdsUiState.Dashboard
        assertEquals(listOf("cat-1", "cat-2"), state.catalogs.map { it.id })

        job.cancel()
    }

    @Test
    fun ouvrir_un_catalogue_passe_en_feed_puis_retour_revient_au_dashboard() = runTest {
        val repo = FakeOpdsCatalogRepository()
        repo.add(catalog("cat-1"))
        val vm = viewModel(repo)
        val job = collectState(vm)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(OpdsIntent.OpenCatalog(catalog("cat-1")))
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.state.value is OpdsUiState.Feed)

        vm.onIntent(OpdsIntent.GoBack)
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(vm.state.value is OpdsUiState.Dashboard)

        job.cancel()
    }

    @Test
    fun retour_sur_dashboard_ferme_l_ecran_quand_la_pile_est_vide() = runTest {
        val repo = FakeOpdsCatalogRepository()
        val vm = viewModel(repo)
        val job = collectState(vm)
        dispatcher.scheduler.advanceUntilIdle()

        var effect: OpdsEffect? = null
        val effectJob = launch(dispatcher) { vm.effects.collect { effect = it } }
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(OpdsIntent.GoBack)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(OpdsEffect.CloseScreen, effect)
        effectJob.cancel()
        job.cancel()
    }

    @Test
    fun l_echec_d_un_telechargement_dit_sa_cause() = runTest {
        val observer = FakeOpdsDownloadObserver()
        val vm = viewModel(FakeOpdsCatalogRepository(), observer)
        val job = collectState(vm)
        dispatcher.scheduler.advanceUntilIdle()

        val effects = mutableListOf<OpdsEffect>()
        val effectJob = launch(dispatcher) { vm.effects.collect { effects += it } }
        dispatcher.scheduler.advanceUntilIdle()

        observer.publish(OpdsDownloadEvent("Dune", null, false, OpdsDownloadFailure.DRM_PROTECTED))
        observer.publish(OpdsDownloadEvent("Emma", null, false))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(
            listOf(
                OpdsEffect.ShowMessage(UiText(R.string.opds_download_failed_cause, "Dune", UiText(R.string.opds_cause_drm))),
                OpdsEffect.ShowMessage(UiText(R.string.opds_download_failed, "Emma")),
            ),
            effects,
        )
        effectJob.cancel()
        job.cancel()
    }

    /** Audit UI P1-7 : un nouvel essai efface l'erreur, qui suspend la pagination automatique. */
    @Test
    fun un_nouvel_essai_de_page_suivante_efface_l_erreur_du_precedent() = runTest {
        val repo = FakeOpdsCatalogRepository()
        repo.add(catalog("cat-1"))
        var nextPageFails = true
        val http = FakeOpdsHttpClient(onFetch = { url, _ ->
            if (url == NEXT_PAGE && nextPageFails) {
                OpdsFetchResult.Failure(OpdsFailureReason.NOT_FOUND, "404")
            } else {
                OpdsFetchResult.Success(url, url)
            }
        })
        val parser = FakeOpdsFeedParser(onParse = { body, _ ->
            val item = OpdsItem.Navigation(title = body, href = "$body/item")
            OpdsParseResult.Success(
                OpdsFeed(title = "t", items = listOf(item), nextPageUrl = NEXT_PAGE.takeIf { body != NEXT_PAGE }, searchTemplateUrl = null),
            )
        })
        val vm = viewModel(repo, http = http, parser = parser)
        val job = collectState(vm)
        vm.onIntent(OpdsIntent.OpenCatalog(catalog("cat-1")))
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(OpdsIntent.LoadNextPage(NEXT_PAGE))
        dispatcher.scheduler.advanceUntilIdle()
        // Message fermé, dérivé du motif : jamais le texte du client HTTP (P1-13).
        assertEquals(UiText(R.string.opds_error_not_found), (vm.state.value as OpdsUiState.Feed).error?.message)

        nextPageFails = false
        vm.onIntent(OpdsIntent.LoadNextPage(NEXT_PAGE))
        dispatcher.scheduler.advanceUntilIdle()
        val feed = vm.state.value as OpdsUiState.Feed
        assertEquals(null, feed.error)
        assertEquals(2, feed.items.size)

        job.cancel()
    }

    private companion object {
        const val NEXT_PAGE = "https://example.com/page2"
    }
}
