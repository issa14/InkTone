package com.inktone.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.model.DictionaryInstallOutcome
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.OnlineDictionaryCatalog
import com.inktone.domain.usecase.InstallOnlineDictionaryUseCase
import com.inktone.domain.valueobject.ContentLanguage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Normalizer
import javax.inject.Inject

data class DictionaryCatalogUiState(
    /** Connus sans réseau : toujours proposés, même si la liste des traductions n'arrive pas. */
    val definitions: List<OnlineDictionary> = emptyList(),
    /** Traductions. `null` tant que la liste n'est pas arrivée, ou si elle n'a pas pu l'être ([isUnreachable]). */
    val dictionaries: List<OnlineDictionary>? = null,
    val isUnreachable: Boolean = false,
    val installed: List<InstalledDictionary> = emptyList(),
    /** Langues des livres de la bibliothèque : leurs dictionnaires passent en tête. */
    val bookLanguages: Set<String> = emptySet(),
    val query: String = "",
    val installingId: String? = null,
    val progress: Float = 0f,
    /** Échec du dernier téléchargement, montré sous le dictionnaire [failedId]. */
    val message: UiText? = null,
    val failedId: String? = null,
)

sealed interface DictionaryCatalogIntent {
    data object Retry : DictionaryCatalogIntent
    data class Search(val query: String) : DictionaryCatalogIntent
    data class Install(val dictionary: OnlineDictionary) : DictionaryCatalogIntent
}

@HiltViewModel
class DictionaryCatalogViewModel @Inject constructor(
    private val catalog: OnlineDictionaryCatalog,
    private val install: InstallOnlineDictionaryUseCase,
    dictionaryRepository: DictionaryRepository,
    publicationRepository: PublicationRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(DictionaryCatalogUiState(definitions = catalog.definitions()))
    val state: StateFlow<DictionaryCatalogUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            dictionaryRepository.observe().collect { installed -> _state.update { it.copy(installed = installed) } }
        }
        viewModelScope.launch {
            val languages = publicationRepository.observeAll().first().mapNotNull { ContentLanguage.parse(it.language)?.code }.toSet()
            _state.update { it.copy(bookLanguages = languages) }
        }
        load()
    }

    fun onIntent(intent: DictionaryCatalogIntent) {
        when (intent) {
            DictionaryCatalogIntent.Retry -> load()
            is DictionaryCatalogIntent.Search -> _state.update { it.copy(query = intent.query) }
            is DictionaryCatalogIntent.Install -> install(intent.dictionary)
        }
    }

    private fun load() {
        _state.update { it.copy(isUnreachable = false) }
        viewModelScope.launch {
            val dictionaries = catalog.list()?.takeIf { it.isNotEmpty() }
            _state.update { it.copy(dictionaries = dictionaries, isUnreachable = dictionaries == null) }
        }
    }

    private fun install(dictionary: OnlineDictionary) {
        if (_state.value.installingId != null) return
        _state.update { it.copy(installingId = dictionary.id, progress = 0f, message = null) }
        viewModelScope.launch {
            val outcome = install(dictionary) { progress -> _state.update { it.copy(progress = progress) } }
            val message = when (outcome) {
                DictionaryInstallOutcome.Installed -> null
                DictionaryInstallOutcome.Unreachable -> UiText(R.string.dictionary_catalog_download_unreachable)
                DictionaryInstallOutcome.Failed -> UiText(R.string.dictionary_catalog_download_failed)
            }
            _state.update { it.copy(installingId = null, message = message, failedId = dictionary.id) }
        }
    }
}

/**
 * Dictionnaires dont une langue porte un nom qui commence par la recherche. D'abord ceux qui expliquent la
 * langue d'un livre de la bibliothèque dans celle de l'app, puis ceux qui n'ont qu'un des deux.
 */
internal fun catalogEntries(
    dictionaries: List<OnlineDictionary>,
    query: String,
    bookLanguages: Set<String>,
    appLanguage: String,
    languageName: (String) -> String,
): List<OnlineDictionary> {
    val words = query.searchable().split(' ', '-').filter { it.isNotBlank() }
    return dictionaries
        .filter { dictionary ->
            val names = listOf(dictionary.sourceLanguage, dictionary.targetLanguage).map { languageName(it).searchable() }
            words.all { word -> names.any { it.startsWith(word) } }
        }
        .sortedWith(
            compareByDescending<OnlineDictionary> { dictionary ->
                var rank = 0
                if (dictionary.targetLanguage == appLanguage) rank += 2
                if (dictionary.sourceLanguage in bookLanguages) rank += 2
                if (dictionary.sourceLanguage == appLanguage || dictionary.targetLanguage in bookLanguages) rank += 1
                rank
            }.thenBy { languageName(it.sourceLanguage).searchable() }.thenBy { languageName(it.targetLanguage).searchable() },
        )
}

private fun String.searchable(): String =
    Normalizer.normalize(trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
