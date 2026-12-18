package com.inktone.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.usecase.ChangePublicationLanguageUseCase
import com.inktone.domain.usecase.OverridePublicationSeriesUseCase
import com.inktone.domain.usecase.UpdatePublicationMetadataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import com.inktone.domain.model.Publication
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Correction du titre, des auteurs, de la série et de la langue d'un livre (point P2) ; la
 * couverture et la fiche en ligne, appliquées sans attendre l'enregistrement, s'y règlent aussi. Un auteur
 * par ligne dans le champ ; les lignes vides sont retirées à l'enregistrement par le use case.
 * Une série modifiée devient une correction manuelle, que ni import ni recalcul n'écrasent.
 */
@HiltViewModel
class PublicationInfoViewModel @Inject constructor(
    private val publicationRepository: PublicationRepository,
    private val updateMetadata: UpdatePublicationMetadataUseCase,
    private val changeLanguage: ChangePublicationLanguageUseCase,
    private val overrideSeries: OverridePublicationSeriesUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(PublicationInfoUiState())
    val state: StateFlow<PublicationInfoUiState> = _state.asStateFlow()

    private val _effects = Channel<PublicationInfoEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private val loadedId = MutableStateFlow<String?>(null)

    /**
     * Le livre tel qu'il est en base, suivi en continu : sa couverture et sa fiche en ligne
     * s'appliquent aussitôt, à côté d'un formulaire qui n'est écrit qu'à l'enregistrement.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val publication: StateFlow<Publication?> = loadedId.filterNotNull()
        .flatMapLatest { id -> publicationRepository.observeAll().map { all -> all.firstOrNull { it.id == id } } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onIntent(intent: PublicationInfoIntent) {
        when (intent) {
            is PublicationInfoIntent.Load -> load(intent.publicationId)
            is PublicationInfoIntent.SetTitle -> _state.value = _state.value.copy(title = intent.title)
            is PublicationInfoIntent.SetAuthors -> _state.value = _state.value.copy(authorsText = intent.authors)
            is PublicationInfoIntent.SetLanguage -> _state.value = _state.value.copy(language = intent.language)
            is PublicationInfoIntent.SetSeriesName -> _state.value = _state.value.copy(seriesName = intent.name)
            is PublicationInfoIntent.SetVolume -> _state.value = _state.value.copy(volumeText = intent.text)
            PublicationInfoIntent.Save -> save()
        }
    }

    private fun load(publicationId: String) {
        if (_state.value.publicationId == publicationId) return
        loadedId.value = publicationId
        viewModelScope.launch {
            val publication = publicationRepository.getById(publicationId)
            if (publication == null) {
                _state.value = _state.value.copy(publicationId = publicationId, isLoading = false, missing = true)
                _effects.send(PublicationInfoEffect.Missing)
                return@launch
            }
            // Corrigée à la main, la série est le nom saisi ; sinon le libellé que le regroupement affiche.
            val seriesName = if (publication.seriesManualOverride) {
                publication.seriesName
            } else {
                publication.seriesDisplayName ?: publication.seriesName
            }.orEmpty()
            val volume = volumeText(publication.seriesEffectiveIndex)
            _state.value = PublicationInfoUiState(
                publicationId = publicationId,
                isLoading = false,
                title = publication.title,
                authorsText = publication.authors.joinToString("\n"),
                language = publication.contentLanguage,
                loadedLanguage = publication.contentLanguage,
                seriesName = seriesName,
                volumeText = volume,
                loadedSeriesName = seriesName,
                loadedVolumeText = volume,
                isSeriesManual = publication.seriesManualOverride,
            )
        }
    }

    private fun save() {
        val state = _state.value
        val publicationId = state.publicationId ?: return
        if (!state.canSave) return
        viewModelScope.launch {
            updateMetadata(publicationId, state.title, state.authorsText.lineSequence().toList())
            // Changer de langue jette l'analyse du livre : seulement sur un choix explicite.
            if (state.language != state.loadedLanguage) changeLanguage(publicationId, state.language)
            if (state.seriesChanged) overrideSeries(publicationId, state.seriesName, state.volume)
            _effects.send(PublicationInfoEffect.Saved)
        }
    }
}
