package com.inktone.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.model.DictionaryChoice
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.valueobject.ContentLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DictionariesUiState(
    /** `null` tant que la liste n'est pas lue : l'état vide ne clignote pas à l'ouverture. */
    val dictionaries: List<InstalledDictionary>? = null,
    val isImporting: Boolean = false,
    /** Issue du dernier import, réussi ou non. */
    val message: UiText? = null,
    /** Ce qu'ouvre « Définir », par langue de livre ; une langue absente se choisit à la première utilisation. */
    val choices: Map<ContentLanguage, DictionaryChoice> = emptyMap(),
)

sealed interface DictionariesIntent {
    data class Import(val uris: List<String>) : DictionariesIntent
    data class Delete(val id: String) : DictionariesIntent
    data class Choose(val language: ContentLanguage, val choice: DictionaryChoice) : DictionariesIntent
}

@HiltViewModel
class DictionariesViewModel @Inject constructor(
    private val repository: DictionaryRepository,
    private val preferences: PreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DictionariesUiState())
    val state: StateFlow<DictionariesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observe().collect { dictionaries -> _state.update { it.copy(dictionaries = dictionaries) } }
        }
        viewModelScope.launch {
            preferences.observe().collect { saved -> _state.update { it.copy(choices = saved.dictionaryChoices) } }
        }
    }

    fun onIntent(intent: DictionariesIntent) {
        when (intent) {
            is DictionariesIntent.Import -> import(intent.uris)
            is DictionariesIntent.Choose -> viewModelScope.launch {
                preferences.update { it.copy(dictionaryChoices = it.dictionaryChoices + (intent.language to intent.choice)) }
            }
            is DictionariesIntent.Delete -> viewModelScope.launch {
                _state.update { it.copy(message = null) }
                repository.delete(intent.id)
            }
        }
    }

    private fun import(uris: List<String>) {
        if (uris.isEmpty() || _state.value.isImporting) return
        _state.update { it.copy(isImporting = true, message = null) }
        viewModelScope.launch {
            val message = repository.import(uris).fold(
                onSuccess = { added -> UiText(R.string.dictionaries_added, added.joinToString { it.name }) },
                onFailure = { UiText(R.string.dictionaries_import_failed) },
            )
            _state.update { it.copy(isImporting = false, message = message) }
        }
    }
}
