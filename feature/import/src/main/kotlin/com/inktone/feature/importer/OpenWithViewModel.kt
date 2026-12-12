package com.inktone.feature.importer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.SeriesRecomputeScheduler
import com.inktone.domain.usecase.ImportPublicationUseCase
import com.inktone.domain.usecase.ImportResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * « Ouvrir avec InkTone » depuis une autre application. Le fichier n'est lisible que le temps
 * de cette ouverture : l'import, qui commence par le copier dans l'application, se fait donc
 * tout de suite, pas en tâche de fond. Un livre déjà présent (même contenu) s'ouvre tel quel.
 */
@HiltViewModel
class OpenWithViewModel @Inject constructor(
    private val importPublication: ImportPublicationUseCase,
    private val fileStorageService: FileStorageService,
    private val seriesRecomputeScheduler: SeriesRecomputeScheduler,
) : ViewModel() {

    private val _state = MutableStateFlow<OpenWithState>(OpenWithState.Idle)
    val state: StateFlow<OpenWithState> = _state.asStateFlow()

    private val _bookToOpen = Channel<String>(Channel.BUFFERED)
    /** Livre à ouvrir dans le Lecteur, une fois importé ou retrouvé. */
    val bookToOpen: Flow<String> = _bookToOpen.receiveAsFlow()

    private var job: Job? = null

    fun onIntent(intent: OpenWithIntent) {
        when (intent) {
            is OpenWithIntent.Open -> open(intent.uri)
            OpenWithIntent.Cancel -> {
                job?.cancel()
                _state.value = OpenWithState.Idle
            }
            OpenWithIntent.DismissFailure -> _state.value = OpenWithState.Idle
        }
    }

    private fun open(uri: String) {
        job?.cancel()
        job = viewModelScope.launch {
            val fileName = fileStorageService.getFileName(uri) ?: uri.substringAfterLast('/')
            _state.value = OpenWithState.Opening(fileName.substringBeforeLast('.', fileName))
            val result = try {
                importPublication(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportResult.Corrupted(e.message ?: "")
            }
            _state.value = when (result) {
                is ImportResult.Success -> OpenWithState.Idle.also {
                    // Un seul livre importé hors worker : une passe globale suffit, regroupée
                    // par WorkManager avec les demandes voisines.
                    seriesRecomputeScheduler.schedule()
                    _bookToOpen.send(result.publication.id)
                }
                is ImportResult.Duplicate -> OpenWithState.Idle.also { _bookToOpen.send(result.existingPublicationId) }
                is ImportResult.DrmProtected -> OpenWithState.Failed(UiText(R.string.open_with_failure_drm))
                is ImportResult.Corrupted -> OpenWithState.Failed(UiText(R.string.open_with_failure_corrupted))
                is ImportResult.UnsupportedFormat -> OpenWithState.Failed(UiText(R.string.open_with_failure_unsupported))
            }
        }
    }
}

sealed interface OpenWithState {
    data object Idle : OpenWithState

    /** Import en cours ; [title] est le nom du fichier sans son extension. */
    data class Opening(val title: String) : OpenWithState
    data class Failed(val message: UiText) : OpenWithState
}

sealed interface OpenWithIntent {
    data class Open(val uri: String) : OpenWithIntent
    data object Cancel : OpenWithIntent
    data object DismissFailure : OpenWithIntent
}
