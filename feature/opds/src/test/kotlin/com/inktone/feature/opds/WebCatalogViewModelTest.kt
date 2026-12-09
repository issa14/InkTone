package com.inktone.feature.opds

import androidx.lifecycle.SavedStateHandle
import com.inktone.core.testing.fake.FakeOpdsCatalogRepository
import com.inktone.core.testing.fake.FakeOpdsDownloadObserver
import com.inktone.core.testing.fake.FakeOpdsDownloadScheduler
import com.inktone.core.ui.UiText
import com.inktone.domain.model.CatalogKind
import com.inktone.domain.model.OpdsCatalog
import com.inktone.domain.service.OpdsDownloadEvent
import com.inktone.domain.service.WebDownloadContext
import com.inktone.domain.usecase.DownloadWebBookUseCase
import com.inktone.domain.usecase.GetCatalogsUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Vue web d'un catalogue site web (plan Catalogues web, tâche 1.5). */
@OptIn(ExperimentalCoroutinesApi::class)
class WebCatalogViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeOpdsCatalogRepository()
    private val scheduler = FakeOpdsDownloadScheduler()
    private val observer = FakeOpdsDownloadObserver()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }

    @After fun tearDown() { Dispatchers.resetMain() }

    private fun viewModel(catalogId: String = "web-1") = WebCatalogViewModel(
        savedStateHandle = SavedStateHandle(mapOf(WebCatalogViewModel.CATALOG_ID_KEY to catalogId)),
        getCatalogs = GetCatalogsUseCase(repo),
        downloadWebBook = DownloadWebBookUseCase(scheduler),
        downloadObserver = observer,
    )

    private fun TestScope.collectEffects(vm: WebCatalogViewModel): MutableList<WebCatalogEffect> {
        val effects = mutableListOf<WebCatalogEffect>()
        launch(dispatcher) { vm.effects.collect { effects += it } }
        return effects
    }

    private suspend fun addSite() =
        repo.add(OpdsCatalog("web-1", "BEQ", "https://beq.ebooksgratuits.com/", null, false, CatalogKind.WEB))

    @Test
    fun le_site_s_ouvre_sur_sa_page_d_accueil() = runTest {
        addSite()
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("BEQ", vm.state.value.catalogName)
        assertEquals("https://beq.ebooksgratuits.com/", vm.state.value.startUrl)
    }

    @Test
    fun un_catalogue_introuvable_ferme_l_ecran() = runTest {
        val vm = viewModel("absent")
        val effects = collectEffects(vm)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf<WebCatalogEffect>(WebCatalogEffect.Close), effects)
        coroutineContext.cancelChildren()
    }

    @Test
    fun un_epub_telecharge_par_la_page_rejoint_la_bibliotheque() = runTest {
        addSite()
        val vm = viewModel()
        val effects = collectEffects(vm)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(
            WebCatalogIntent.DownloadRequested(
                "https://beq.ebooksgratuits.com/a/Verne.epub", "Verne.epub", "application/epub+zip",
                pageUrl = "https://beq.ebooksgratuits.com/auteurs/verne.htm", userAgent = "Mozilla/5.0 WebView",
            ),
        )
        dispatcher.scheduler.advanceUntilIdle()
        observer.publish(OpdsDownloadEvent("Verne", "pub-1", true))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf(Triple("https://beq.ebooksgratuits.com/a/Verne.epub", "web-1", "Verne")), scheduler.enqueued)
        assertEquals(
            WebDownloadContext("https://beq.ebooksgratuits.com/auteurs/verne.htm", "Mozilla/5.0 WebView"),
            scheduler.webContexts.single(),
        )
        assertEquals(
            listOf(
                WebCatalogEffect.ShowMessage(UiText(R.string.opds_download_started, "Verne")),
                WebCatalogEffect.DownloadComplete("Verne", "pub-1"),
            ),
            effects,
        )
        coroutineContext.cancelChildren()
    }

    @Test
    fun un_format_non_pris_en_charge_est_explique_sans_rien_lancer() = runTest {
        addSite()
        val vm = viewModel()
        val effects = collectEffects(vm)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(WebCatalogIntent.DownloadRequested("https://ex.com/livre.mobi", "livre.mobi", "application/x-mobipocket-ebook"))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(scheduler.enqueued.isEmpty())
        assertEquals(listOf<WebCatalogEffect>(WebCatalogEffect.ShowMessage(UiText(R.string.opds_web_unsupported_format))), effects)
        coroutineContext.cancelChildren()
    }

    @Test
    fun la_fin_d_un_telechargement_lance_ailleurs_n_est_pas_annoncee() = runTest {
        addSite()
        val vm = viewModel()
        val effects = collectEffects(vm)
        dispatcher.scheduler.advanceUntilIdle()

        observer.publish(OpdsDownloadEvent("Dune", "pub-9", true))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(effects.isEmpty())
        coroutineContext.cancelChildren()
    }

    @Test
    fun la_page_courante_et_son_titre_suivent_la_navigation() = runTest {
        addSite()
        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(WebCatalogIntent.UrlChanged("https://beq.ebooksgratuits.com/auteurs/verne.htm"))
        vm.onIntent(WebCatalogIntent.TitleReceived("Jules Verne"))
        vm.onIntent(WebCatalogIntent.ProgressChanged(40))

        val state = vm.state.value
        assertEquals("https://beq.ebooksgratuits.com/auteurs/verne.htm", state.currentUrl)
        assertEquals("Jules Verne", state.pageTitle)
        assertEquals(40, state.progress)
    }
}
