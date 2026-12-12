package com.inktone.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.usecase.OverridePublicationSeriesUseCase
import com.inktone.domain.usecase.UpdatePublicationMetadataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Correction du titre et des auteurs d'un livre (point P2). Un auteur par ligne dans le champ ;
 * les lignes vides sont retirées à l'enregistrement par le use case.
 */
@HiltViewModel
class PublicationInfoViewModel @Inject constructor(
    private val publicationRepository: PublicationRepository,
    private val updateMetadata: UpdatePublicationMetadataUseCase,
    private val overrideSeries: OverridePublicationSeriesUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(PublicationInfoUiState())
    val state: StateFlow<PublicationInfoUiState> = _state.asStateFlow()

    private val _effects = Channel<PublicationInfoEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    fun onIntent(intent: PublicationInfoIntent) {
        when (intent) {
            is PublicationInfoIntent.Load -> load(intent.publicationId)
            is PublicationInfoIntent.SetTitle -> _state.value = _state.value.copy(title = intent.title)
            is PublicationInfoIntent.SetAuthors -> _state.value = _state.value.copy(authorsText = intent.authors)
            is PublicationInfoIntent.SetSeries -> _state.value = _state.value.copy(seriesName = intent.seriesName)
            is PublicationInfoIntent.SetSeriesIndex -> _state.value = _state.value.copy(seriesIndexText = intent.index)
            PublicationInfoIntent.Save -> save()
        }
    }

    private fun load(publicationId: String) {
        if (_state.value.publicationId == publicationId) return
        viewModelScope.launch {
            val publication = publicationRepository.getById(publicationId)
            if (publication == null) {
                _state.value = _state.value.copy(publicationId = publicationId, isLoading = false, missing = true)
                _effects.send(PublicationInfoEffect.Missing)
                return@launch
            }
            _state.value = PublicationInfoUiState(
                publicationId = publicationId,
                isLoading = false,
                title = publication.title,
                authorsText = publication.authors.joinToString("\n"),
                seriesName = publication.seriesDisplayName ?: publication.seriesName.orEmpty(),
                seriesIndexText = publication.seriesIndex?.let { index ->
                    // 3.0 s'affiche « 3 », 1.5 garde sa décimale.
                    if (index == index.toInt().toFloat()) index.toInt().toString() else index.toString()
                }.orEmpty(),
            )
        }
    }

    private fun save() {
        val state = _state.value
        val publicationId = state.publicationId ?: return
        if (!state.canSave || !state.isSeriesIndexValid) return
        viewModelScope.launch {
            updateMetadata(publicationId, state.title, state.authorsText.lineSequence().toList())
            overrideSeries(
                publicationId = publicationId,
                seriesName = state.seriesName.trim().takeIf { it.isNotEmpty() },
                seriesIndex = state.parsedSeriesIndex,
            )
            _effects.send(PublicationInfoEffect.Saved)
        }
    }
}
