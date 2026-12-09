package com.inktone.feature.opds

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.service.OpdsDownloadObserver
import com.inktone.domain.usecase.DownloadWebBookUseCase
import com.inktone.domain.usecase.GetCatalogsUseCase
import com.inktone.domain.usecase.WebBookDownloadResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Pilote la vue web d'un catalogue site web (plan Catalogues web, tâche 1.5, MVI).
 * Les téléchargements que la page déclenche passent par [DownloadWebBookUseCase] ;
 * leur fin, publiée par le worker, n'est annoncée que pour ceux lancés ici.
 */
@HiltViewModel
class WebCatalogViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    getCatalogs: GetCatalogsUseCase,
    private val downloadWebBook: DownloadWebBookUseCase,
    downloadObserver: OpdsDownloadObserver,
) : ViewModel() {

    private val catalogId: String = checkNotNull(savedStateHandle[CATALOG_ID_KEY]) { "catalogId manquant" }

    private val _state = MutableStateFlow(WebCatalogUiState())
    val state: StateFlow<WebCatalogUiState> = _state.asStateFlow()

    private val _effects = Channel<WebCatalogEffect>(Channel.BUFFERED)
    val effects: Flow<WebCatalogEffect> = _effects.receiveAsFlow()

    /** Titres des téléchargements lancés depuis cet écran, en attente de leur fin. */
    private val pendingTitles = mutableListOf<String>()

    init {
        viewModelScope.launch {
            val catalog = getCatalogs().first().firstOrNull { it.id == catalogId }
            if (catalog == null) {
                _effects.send(WebCatalogEffect.Close)
            } else {
                _state.update { it.copy(catalogName = catalog.name, startUrl = catalog.rootUrl) }
            }
        }
        viewModelScope.launch {
            downloadObserver.observe().collect { event ->
                if (!pendingTitles.remove(event.bookTitle)) return@collect
                val publicationId = event.publicationId
                when {
                    event.success && publicationId != null ->
                        _effects.send(WebCatalogEffect.DownloadComplete(event.bookTitle, publicationId))
                    !event.success ->
                        _effects.send(WebCatalogEffect.ShowMessage(downloadFailureMessage(event.bookTitle, event.failure)))
                }
            }
        }
    }

    fun onIntent(intent: WebCatalogIntent) {
        when (intent) {
            is WebCatalogIntent.UrlChanged -> _state.update { it.copy(currentUrl = intent.url) }
            is WebCatalogIntent.TitleReceived -> _state.update { it.copy(pageTitle = intent.title.ifBlank { null }) }
            is WebCatalogIntent.ProgressChanged -> _state.update { it.copy(progress = intent.progress.coerceIn(0, 100)) }
            is WebCatalogIntent.DownloadRequested -> requestDownload(intent)
        }
    }

    private fun requestDownload(intent: WebCatalogIntent.DownloadRequested) {
        val result = downloadWebBook(intent.url, intent.fileName, intent.mimeType, catalogId, intent.pageUrl, intent.userAgent)
        val message = when (result) {
            is WebBookDownloadResult.Scheduled -> {
                pendingTitles += result.bookTitle
                UiText(R.string.opds_download_started, result.bookTitle)
            }
            WebBookDownloadResult.UnsupportedFormat -> UiText(R.string.opds_web_unsupported_format)
            WebBookDownloadResult.NotDownloadable -> UiText(R.string.opds_web_not_downloadable)
        }
        viewModelScope.launch { _effects.send(WebCatalogEffect.ShowMessage(message)) }
    }

    companion object {
        /** Nom de l'argument de la route `WebCatalogRoute` (module app). */
        const val CATALOG_ID_KEY = "catalogId"
    }
}
