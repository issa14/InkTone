package com.inktone.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.repository.PublicationRepository
import com.inktone.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Observe toute la bibliothèque, quel que soit le filtre actif de l'écran Livres. */
@HiltViewModel
class TagsViewModel @Inject constructor(
    publicationRepository: PublicationRepository,
    @IoDispatcher defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _state = MutableStateFlow(TagsUiState())
    val state: StateFlow<TagsUiState> = _state.asStateFlow()

    private val _effects = Channel<TagsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            publicationRepository.observeAll()
                .map(::tagsUiState)
                .flowOn(defaultDispatcher)
                .collect { _state.value = it }
        }
    }

    fun onIntent(intent: TagsIntent) {
        when (intent) {
            is TagsIntent.OpenTag -> viewModelScope.launch { _effects.send(TagsEffect.NavigateToTag(intent.name)) }
        }
    }
}
