package com.inktone.feature.opds

import kotlinx.coroutines.flow.first
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.model.CatalogKind
import com.inktone.domain.model.OpdsCatalog
import com.inktone.domain.model.OpdsItem
import com.inktone.domain.usecase.AddCatalogUseCase
import com.inktone.domain.usecase.BrowseOpdsFeedUseCase
import com.inktone.domain.usecase.CatalogDetection
import com.inktone.domain.usecase.DetectCatalogUseCase
import com.inktone.domain.usecase.DownloadOpdsBookUseCase
import com.inktone.domain.usecase.GetCatalogsUseCase
import com.inktone.domain.usecase.OpdsBrowseResult
import com.inktone.domain.usecase.RemoveCatalogUseCase
import com.inktone.domain.usecase.SearchOpdsFeedUseCase
import com.inktone.domain.usecase.UpdateCatalogUseCase
import com.inktone.domain.service.OpdsDownloadObserver
import com.inktone.domain.service.OpdsHttpClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Lot 13, tâche 13.5 — pilote l'écran OPDS (ADR-012, MVI). Un seul
 * `StateFlow<OpdsUiState>` (jamais deux flux divergents) ; la pile de
 * navigation (`urlStack`) est un `ArrayDeque<String>` d'URLs — un état
 * de présentation pur, jamais persisté comme position de lecture
 * (ADR-023 : la navigation OPDS ne touche jamais `Locator`).
 */
@HiltViewModel
class OpdsViewModel @Inject constructor(
    getCatalogsUseCase: GetCatalogsUseCase,
    private val addCatalog: AddCatalogUseCase,
    private val detectCatalog: DetectCatalogUseCase,
    private val removeCatalog: RemoveCatalogUseCase,
    private val updateCatalog: UpdateCatalogUseCase,
    private val browse: BrowseOpdsFeedUseCase,
    private val search: SearchOpdsFeedUseCase,
    private val downloadBook: DownloadOpdsBookUseCase,
    private val downloadObserver: OpdsDownloadObserver,
    /** Exposé à l'écran pour construire l'ImageLoader Coil des couvertures (interface domaine, comme `epubResourceResolver` du reader). */
    val httpClient: OpdsHttpClient,
) : ViewModel() {

    private val catalogs = getCatalogsUseCase()

    /** Pile des URLs parcourues dans le flux courant — racine en bas. */
    private val urlStack = ArrayDeque<String>()

    /** Titres alignés sur [urlStack] pour le fil d'Ariane du flux. */
    private val titleStack = ArrayDeque<String>()

    private var currentCatalogId: String? = null

    /** Vrai quand l'utilisateur regarde des résultats de recherche : le retour re-navigue, ne dépile pas. */
    private var isSearchResult = false

    private val navigation = MutableStateFlow<OpdsUiState>(OpdsUiState.Dashboard())

    // Téléchargements de cette session, par lien d'acquisition ; les événements du
    // worker ne portent que le titre, d'où la table titre -> lien (audit UX C10).
    private val downloads = MutableStateFlow<Map<String, OpdsBookDownload>>(emptyMap())
    private val hrefByTitle = mutableMapOf<String, String>()

    val state: StateFlow<OpdsUiState> = combine(navigation, catalogs, downloads) { nav, list, dl ->
        when (nav) {
            is OpdsUiState.Dashboard -> nav.copy(catalogs = list, isLoading = false)
            is OpdsUiState.Feed -> nav.copy(downloads = dl)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OpdsUiState.Dashboard())

    private val _effects = MutableSharedFlow<OpdsEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<OpdsEffect> = _effects

    init {
        // Fin de téléchargement (worker → UI) : snackbar « Lire maintenant ».
        viewModelScope.launch {
            downloadObserver.observe().collect { event ->
                hrefByTitle.remove(event.bookTitle)?.let { href ->
                    downloads.value = if (event.success) {
                        downloads.value + (href to OpdsBookDownload.DONE)
                    } else {
                        downloads.value - href
                    }
                }
                if (event.success) {
                    val publicationId = event.publicationId
                    if (publicationId != null) {
                        _effects.emit(OpdsEffect.DownloadComplete(event.bookTitle, publicationId))
                    }
                } else {
                    _effects.emit(OpdsEffect.ShowMessage(downloadFailureMessage(event.bookTitle, event.failure)))
                }
            }
        }
    }

    fun onIntent(intent: OpdsIntent) {
        when (intent) {
            is OpdsIntent.OpenCatalog -> openCatalog(intent.catalog)
            is OpdsIntent.OpenNavigation -> openNavigation(intent.item)
            OpdsIntent.GoBack -> goBack()
            OpdsIntent.OpenAddSheet -> updateDashboard { it.copy(sheet = CatalogSheet()) }
            is OpdsIntent.OpenEditSheet -> updateDashboard { it.copy(sheet = CatalogSheet(editing = intent.catalog)) }
            OpdsIntent.DismissSheet -> {
                // Feuille fermée pendant la sonde : l'ajout abandonné n'enregistre rien.
                detection?.cancel()
                updateDashboard { it.copy(sheet = null) }
            }
            is OpdsIntent.AddCatalog -> detectAndAdd(intent)
            OpdsIntent.OpenFreeBooks -> viewModelScope.launch { openFreeBooks() }
            is OpdsIntent.AddSuggestedCatalog -> viewModelScope.launch {
                addCatalog(intent.name, intent.rootUrl, null, null, intent.kind)
            }
            is OpdsIntent.RemoveCatalog -> viewModelScope.launch { removeCatalog(intent.id) }
            is OpdsIntent.UpdateCatalog -> {
                updateDashboard { it.copy(sheet = null) }
                viewModelScope.launch {
                    updateCatalog(intent.id, intent.name, intent.rootUrl, intent.username, intent.password, intent.kind)
                }
            }
            is OpdsIntent.LoadNextPage -> loadNextPage(intent.nextPageUrl)
            OpdsIntent.RetryFeed -> urlStack.lastOrNull()?.let { loadFeed(it) }
            is OpdsIntent.Search -> doSearch(intent.query)
            is OpdsIntent.DownloadBook -> onDownloadBook(intent.item)
        }
    }

    private var detection: Job? = null

    private fun updateDashboard(transform: (OpdsUiState.Dashboard) -> OpdsUiState.Dashboard) {
        val dashboard = navigation.value as? OpdsUiState.Dashboard ?: return
        navigation.value = transform(dashboard)
    }

    /** Sonde l'adresse puis enregistre le flux OPDS trouvé, ou le site web. */
    private fun detectAndAdd(intent: OpdsIntent.AddCatalog) {
        val sheet = (navigation.value as? OpdsUiState.Dashboard)?.sheet ?: return
        if (sheet.isChecking) return
        updateDashboard { it.copy(sheet = sheet.copy(isChecking = true, error = null)) }
        detection = viewModelScope.launch {
            val message: UiText? = when (val detection = detectCatalog(intent.rootUrl, intent.username, intent.password)) {
                is CatalogDetection.Opds -> {
                    addCatalog(intent.name, detection.feedUrl, intent.username, intent.password, CatalogKind.OPDS)
                    if (detection.foundInPage) UiText(R.string.opds_feed_found, intent.name) else null
                }
                is CatalogDetection.WebSite -> {
                    addCatalog(intent.name, detection.url, null, null, CatalogKind.WEB)
                    UiText(R.string.opds_added_as_web, intent.name)
                }
                is CatalogDetection.Failure -> return@launch showSheetError(opdsFailureMessage(detection.discovery.reason))
                CatalogDetection.CredentialsWithoutFeed -> return@launch showSheetError(UiText(R.string.opds_credentials_without_feed))
            }
            updateDashboard { it.copy(sheet = null) }
            message?.let { _effects.emit(OpdsEffect.ShowMessage(it)) }
        }
    }

    private fun showSheetError(message: UiText) {
        updateDashboard { dashboard ->
            dashboard.copy(sheet = dashboard.sheet?.copy(isChecking = false, error = message))
        }
    }

    private fun onDownloadBook(item: OpdsItem.Book) {
        viewModelScope.launch {
            when (val result = downloadBook(item, currentCatalogId)) {
                is com.inktone.domain.usecase.DownloadOpdsBookResult.Scheduled -> {
                    hrefByTitle[item.title] = item.acquisitionHref
                    downloads.value = downloads.value + (item.acquisitionHref to OpdsBookDownload.IN_PROGRESS)
                    _effects.emit(OpdsEffect.ShowMessage(UiText(R.string.opds_download_started, item.title)))
                }
                is com.inktone.domain.usecase.DownloadOpdsBookResult.Failure ->
                    _effects.emit(OpdsEffect.ShowMessage(opdsFailureMessage(result.reason)))
            }
        }
    }

    private suspend fun openFreeBooks() {
        val catalog = catalogs.first().firstOrNull { it.rootUrl == FreeBooksCatalog.URL }
            ?: run {
                val id = addCatalog(FreeBooksCatalog.NAME, FreeBooksCatalog.URL, null, null, CatalogKind.OPDS)
                catalogs.first { list -> list.any { it.id == id } }.first { it.id == id }
            }
        openCatalog(catalog)
    }

    private fun openCatalog(catalog: OpdsCatalog) {
        if (catalog.kind == CatalogKind.WEB) {
            viewModelScope.launch { _effects.emit(OpdsEffect.OpenWebCatalog(catalog.id)) }
            return
        }
        browse.resetSession()
        urlStack.clear()
        titleStack.clear()
        currentCatalogId = catalog.id
        isSearchResult = false
        urlStack.addLast(catalog.rootUrl)
        titleStack.addLast(catalog.name)
        loadFeed(catalog.rootUrl)
    }

    private fun openNavigation(item: OpdsItem.Navigation) {
        isSearchResult = false
        urlStack.addLast(item.href)
        titleStack.addLast(item.title)
        loadFeed(item.href)
    }

    private fun goBack() {
        if (isSearchResult) {
            // Retour depuis les résultats de recherche : re-naviguer sur le flux courant.
            isSearchResult = false
            if (urlStack.isEmpty()) {
                navigation.value = OpdsUiState.Dashboard()
            } else {
                loadFeed(urlStack.last())
            }
            return
        }
        if (urlStack.isEmpty()) {
            viewModelScope.launch { _effects.emit(OpdsEffect.CloseScreen) }
            return
        }
        urlStack.removeLast()
        titleStack.removeLast()
        if (urlStack.isEmpty()) {
            currentCatalogId = null
            navigation.value = OpdsUiState.Dashboard()
        } else {
            loadFeed(urlStack.last())
        }
    }

    private fun loadFeed(url: String) {
        val parentTitle = titleStack.lastOrNull().orEmpty()
        navigation.value = OpdsUiState.Feed(
            title = UiText.Verbatim(parentTitle),
            isLoading = true,
            catalogId = currentCatalogId,
        )
        viewModelScope.launch {
            when (val result = browse(url, currentCatalogId)) {
                is OpdsBrowseResult.Success -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(
                        title = UiText.Verbatim(result.feed.title.ifBlank { parentTitle }),
                        items = result.feed.items,
                        nextPageUrl = result.feed.nextPageUrl,
                        searchTemplateUrl = result.feed.searchTemplateUrl,
                        isLoading = false,
                        error = null,
                    )
                }
                is OpdsBrowseResult.Failure -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(isLoading = false, error = OpdsErrorUi(result.reason, opdsFailureMessage(result.reason)))
                }
                OpdsBrowseResult.LoopDetected -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(isLoading = false)
                }
            }
        }
    }

    private fun loadNextPage(nextPageUrl: String) {
        val current = navigation.value as? OpdsUiState.Feed ?: return
        if (current.isLoadingMore) return
        navigation.value = current.copy(isLoadingMore = true, error = null)
        viewModelScope.launch {
            when (val result = browse.loadNextPage(nextPageUrl, currentCatalogId)) {
                is OpdsBrowseResult.Success -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(
                        items = s.items + result.feed.items,
                        nextPageUrl = result.feed.nextPageUrl,
                        isLoadingMore = false,
                    )
                }
                OpdsBrowseResult.LoopDetected -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(isLoadingMore = false, nextPageUrl = null)
                }
                is OpdsBrowseResult.Failure -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(isLoadingMore = false, error = OpdsErrorUi(result.reason, opdsFailureMessage(result.reason)))
                }
            }
        }
    }

    private fun doSearch(query: String) {
        val current = navigation.value as? OpdsUiState.Feed ?: return
        val template = current.searchTemplateUrl ?: return
        isSearchResult = true
        navigation.value = current.copy(
            title = UiText(R.string.opds_search_title, query),
            items = emptyList(),
            isLoading = true,
            isLoadingMore = false,
            error = null,
        )
        viewModelScope.launch {
            when (val result = search(query, template, currentCatalogId)) {
                is OpdsBrowseResult.Success -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(
                        items = result.feed.items,
                        nextPageUrl = result.feed.nextPageUrl,
                        isLoading = false,
                    )
                }
                OpdsBrowseResult.LoopDetected -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(isLoading = false)
                }
                is OpdsBrowseResult.Failure -> {
                    val s = navigation.value as? OpdsUiState.Feed ?: return@launch
                    navigation.value = s.copy(isLoading = false, error = OpdsErrorUi(result.reason, opdsFailureMessage(result.reason)))
                }
            }
        }
    }
}

/** Livres gratuits en français, téléchargeables sans compte : Gutenberg filtré par langue. */
internal object FreeBooksCatalog {
    const val NAME = "Project Gutenberg (français)"
    const val URL = "https://www.gutenberg.org/ebooks/search.opds/?query=l.fr"
}
