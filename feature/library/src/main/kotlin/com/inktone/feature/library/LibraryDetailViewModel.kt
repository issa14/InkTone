package com.inktone.feature.library

import com.inktone.domain.usecase.ChangePublicationLanguageUseCase
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.model.FilterMode
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.usecase.DeletePublicationUseCase
import com.inktone.domain.usecase.ToggleFavoriteUseCase
import com.inktone.domain.usecase.TogglePinUseCase
import com.inktone.domain.usecase.SetPublicationReadingStatusUseCase
import com.inktone.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Lot 2a.4 — même patron que [LibraryViewModel] (filtre serveur unique
 * SERIES/GENRE, fixé par la route, jamais changé depuis cet écran) plutôt
 * qu'une réutilisation directe : [LibraryUiState] porte des champs
 * (drawer, disposition) sans rapport avec cet écran à vue Liste fixe.
 */
@HiltViewModel
class LibraryDetailViewModel @Inject constructor(
    private val publicationRepository: PublicationRepository,
    private val readingStateRepository: ReadingStateRepository,
    private val toggleFavorite: ToggleFavoriteUseCase,
    private val togglePin: TogglePinUseCase,
    private val changeLanguage: ChangePublicationLanguageUseCase,
    private val deletePublication: DeletePublicationUseCase,
    // Audit v1.0.0 (P5) — calcul de progression hors Main (injectable
    // pour les tests, voir di/IoDispatcher.kt).
    @IoDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val setPublicationReadingStatus: SetPublicationReadingStatusUseCase =
        SetPublicationReadingStatusUseCase(publicationRepository, readingStateRepository),
    private val genreNames: GenreNames,
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryDetailUiState())
    val state: StateFlow<LibraryDetailUiState> = _state.asStateFlow()

    private val _effects = Channel<LibraryDetailEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var observeJob: Job? = null

    fun onIntent(intent: LibraryDetailIntent) {
        when (intent) {
            is LibraryDetailIntent.Load -> load(intent.category, intent.value)
            is LibraryDetailIntent.OpenPublication -> viewModelScope.launch {
                _effects.send(LibraryDetailEffect.NavigateToReader(intent.publicationId))
            }
            is LibraryDetailIntent.ToggleFavorite -> viewModelScope.launch {
                toggleFavorite(intent.publicationId, intent.isFavorite)
            }
            is LibraryDetailIntent.TogglePin -> viewModelScope.launch {
                togglePin(intent.publicationId, intent.isPinned)
            }
            is LibraryDetailIntent.ChangeLanguage -> viewModelScope.launch {
                changeLanguage(intent.publicationId, intent.language)
            }
            is LibraryDetailIntent.DeletePublication -> viewModelScope.launch {
                deletePublication(intent.publicationId)
            }
            is LibraryDetailIntent.SetReadingStatus -> viewModelScope.launch {
                setPublicationReadingStatus(intent.publicationId, intent.isRead)
            }
            is LibraryDetailIntent.SetSearchQuery -> _state.value = _state.value.copy(searchQuery = intent.query).withDerivedFields(genreNames)
            is LibraryDetailIntent.SetSearchActive -> _state.value = _state.value.copy(
                isSearchActive = intent.active,
                searchQuery = if (intent.active) _state.value.searchQuery else "",
            ).withDerivedFields(genreNames)
            is LibraryDetailIntent.SetSortOrder -> _state.value = _state.value.copy(sortOrder = intent.order).withDerivedFields(genreNames)
            is LibraryDetailIntent.ToggleFileFormat -> _state.value = _state.value.copy(
                selectedFormats = _state.value.selectedFormats.let {
                    if (intent.format in it) it - intent.format else it + intent.format
                },
            ).withDerivedFields(genreNames)
            is LibraryDetailIntent.ClearFileFormats -> _state.value = _state.value.copy(selectedFormats = emptySet()).withDerivedFields(genreNames)
            is LibraryDetailIntent.ToggleSelection -> _state.update { state ->
                val ids = state.selectedIds
                state.copy(selectedIds = if (intent.publicationId in ids) ids - intent.publicationId else ids + intent.publicationId)
            }
            LibraryDetailIntent.ToggleSelectAll -> _state.update { state ->
                val all = state.displayedPublications.mapTo(HashSet()) { it.id }
                state.copy(selectedIds = if (state.selectedIds == all) emptySet() else all)
            }
            LibraryDetailIntent.ClearSelection -> _state.update { it.copy(selectedIds = emptySet()) }
            LibraryDetailIntent.ToggleSelectionFavorite -> actOnSelection { books ->
                val favorite = !books.all { it.isFavorite }
                books.forEach { toggleFavorite(it.id, favorite) }
            }
            LibraryDetailIntent.ToggleSelectionPin -> actOnSelection { books ->
                val pinned = !books.all { it.isPinned }
                books.forEach { togglePin(it.id, pinned) }
            }
            LibraryDetailIntent.DeleteSelection -> actOnSelection { books ->
                books.forEach { deletePublication(it.id) }
            }
            LibraryDetailIntent.ToggleSelectionRead -> actOnSelection { books ->
                val read = !books.all { it.finishedAt != null }
                books.forEach { setPublicationReadingStatus(it.id, read) }
            }
        }
    }

    /** Quitte la sélection tout de suite, puis applique [action] aux livres qu'elle contenait. */
    private fun actOnSelection(action: suspend (List<com.inktone.domain.model.Publication>) -> Unit) {
        val books = _state.value.selectedPublications
        _state.update { it.copy(selectedIds = emptySet()) }
        if (books.isNotEmpty()) viewModelScope.launch { action(books) }
    }

    private fun load(category: LibraryDetailCategory, value: String) {
        if (_state.value.category == category && _state.value.value == value) return
        observeJob?.cancel()
        _state.value = _state.value.copy(category = category, value = value, isLoading = true)
        val filterMode = when (category) {
            LibraryDetailCategory.SERIES -> FilterMode.SERIES
            LibraryDetailCategory.GENRE -> FilterMode.GENRE
        }
        // Une série se lit dans l'ordre de ses tomes ; un genre garde l'ordre d'import.
        _state.value = _state.value.copy(
            category = category,
            value = value,
            sortOrder = if (category == LibraryDetailCategory.SERIES) LibrarySortOrder.VOLUME else LibrarySortOrder.RECENTLY_ADDED,
        )
        observeJob = viewModelScope.launch {
            // Positions observées, plus lues une seule fois : pour un genre, le
            // flux des publications ne réémet pas quand seule une position
            // change, et la progression restait celle de l'arrivée sur
            // l'écran — au retour du Lecteur, le livre qu'on venait de lire
            // affichait encore son ancien pourcentage. Même combinaison que
            // LibraryViewModel.observePublications.
            combine(
                publicationRepository.observeFiltered(filterMode, value),
                readingStateRepository.observeAll(),
            ) { publications, readingStates -> publications to readingStates }.collect { (publications, readingStates) ->
                // Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, P5) — même fix
                // que LibraryViewModel : boucle O(n) hors Main.
                val (progressMap, startedIds) = withContext(defaultDispatcher) {
                    computeProgressMap(publications, readingStates) to startedPublicationIds(readingStates)
                }
                _state.value = _state.value.copy(
                    publications = publications,
                    progressMap = progressMap,
                    startedIds = startedIds,
                    isLoading = false,
                ).withDerivedFields(genreNames)
            }
        }
    }
}
