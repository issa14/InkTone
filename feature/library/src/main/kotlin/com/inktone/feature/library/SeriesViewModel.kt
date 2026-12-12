package com.inktone.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Observe toute la bibliothèque, quel que soit le filtre actif de l'écran
 * Livres — même patron que [GenresViewModel]. La dérivation des séries
 * (regroupement, progression, recherche, tri) tourne hors du thread principal.
 */
@HiltViewModel
class SeriesViewModel @Inject constructor(
    publicationRepository: PublicationRepository,
    readingStateRepository: ReadingStateRepository,
    @IoDispatcher defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _state = MutableStateFlow(SeriesUiState())
    val state: StateFlow<SeriesUiState> = _state.asStateFlow()

    private val _effects = Channel<SeriesEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            combine(
                publicationRepository.observeAll(),
                readingStateRepository.observeAll(),
            ) { publications, readingStates -> publications to readingStates }
                .map { (publications, readingStates) -> seriesSummaries(publications, readingStates) }
                .flowOn(defaultDispatcher)
                .collect { summaries ->
                    _state.update { it.copy(summaries = summaries, isLoading = false).withDerivedFields() }
                }
        }
    }

    fun onIntent(intent: SeriesIntent) {
        when (intent) {
            is SeriesIntent.SetSearchQuery ->
                _state.update { it.copy(searchQuery = intent.query).withDerivedFields() }
            is SeriesIntent.SetSortMode ->
                _state.update { it.copy(sortMode = intent.mode).withDerivedFields() }
            is SeriesIntent.ToggleOnlyInProgress ->
                _state.update { it.copy(onlyInProgress = intent.active).withDerivedFields() }
            is SeriesIntent.OpenSeries -> viewModelScope.launch {
                _effects.send(SeriesEffect.NavigateToSeries(intent.key))
            }
        }
    }
}
