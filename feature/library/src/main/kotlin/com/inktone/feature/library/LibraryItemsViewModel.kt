package com.inktone.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.model.LibraryItem
import com.inktone.domain.model.LibraryItemFilter
import com.inktone.domain.model.LibraryItemSortOrder
import com.inktone.domain.model.LibraryItemType
import com.inktone.domain.repository.LibraryItemRepository
import com.inktone.domain.usecase.DeleteLibraryItemUseCase
import com.inktone.domain.usecase.GetAnnotationPassageUseCase
import com.inktone.domain.usecase.ToggleLibraryItemPinUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryItemsViewModel @Inject constructor(
    private val libraryItemRepository: LibraryItemRepository,
    private val deleteLibraryItem: DeleteLibraryItemUseCase,
    private val toggleLibraryItemPin: ToggleLibraryItemPinUseCase,
    private val getAnnotationPassage: GetAnnotationPassageUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryItemsUiState())
    val state: StateFlow<LibraryItemsUiState> = _state.asStateFlow()

    private val _effects = Channel<LibraryItemsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        // Tache 4.4 — recherche/filtre/tri au niveau requete : un
        // changement de l'un des trois relance l'observation SQL, jamais
        // un filter() sur une liste deja chargee en memoire.
        // AUDIT_REACTIVITE_UX §6.1 — visibleLimit s'ajoute à la clé : une
        // requête bornée, relancée avec une borne plus large sur LoadMore,
        // jamais une requête sans fin par défaut.
        viewModelScope.launch {
            _state.map { LibraryItemsQueryKey(it.filter, it.searchQuery, it.sortOrder, it.visibleLimit) }
                .distinctUntilChanged()
                .flatMapLatest { key ->
                    libraryItemRepository.observe(key.filter, key.searchQuery, key.sortOrder, key.limit).map { key.searchQuery to it }
                }
                .collect { (query, items) -> _state.value = _state.value.copy(items = items, displayedQuery = query, isLoading = false) }
        }
    }

    fun onIntent(intent: LibraryItemsIntent) {
        when (intent) {
            is LibraryItemsIntent.SetSearchQuery -> _state.value = _state.value.copy(
                searchQuery = intent.query,
                visibleLimit = LIBRARY_ITEMS_PAGE_SIZE,
            )
            is LibraryItemsIntent.ToggleSearchExpanded -> _state.value = _state.value.copy(
                isSearchExpanded = !_state.value.isSearchExpanded,
                searchQuery = if (_state.value.isSearchExpanded) "" else _state.value.searchQuery,
                visibleLimit = LIBRARY_ITEMS_PAGE_SIZE,
            )
            is LibraryItemsIntent.SetFilter -> _state.value = _state.value.copy(
                filter = intent.filter,
                visibleLimit = LIBRARY_ITEMS_PAGE_SIZE,
            )
            is LibraryItemsIntent.SetSortOrder -> _state.value = _state.value.copy(
                sortOrder = intent.sortOrder,
                visibleLimit = LIBRARY_ITEMS_PAGE_SIZE,
            )
            is LibraryItemsIntent.OpenItem -> viewModelScope.launch { openItem(intent.item) }
            is LibraryItemsIntent.CreateFreeNote -> viewModelScope.launch {
                _effects.send(LibraryItemsEffect.OpenFreeNote(null))
            }
            is LibraryItemsIntent.RequestDelete -> _state.value = _state.value.copy(pendingDelete = intent.item)
            is LibraryItemsIntent.CancelDelete -> _state.value = _state.value.copy(pendingDelete = null)
            is LibraryItemsIntent.ConfirmDelete -> confirmDelete()
            is LibraryItemsIntent.TogglePin -> viewModelScope.launch {
                toggleLibraryItemPin(intent.item.type, intent.item.id, !intent.item.isPinned)
            }
            is LibraryItemsIntent.CopyPassage -> viewModelScope.launch { deliverPassage(intent.item, share = false) }
            is LibraryItemsIntent.SharePassage -> viewModelScope.launch { deliverPassage(intent.item, share = true) }
            is LibraryItemsIntent.LoadMore -> {
                if (!_state.value.canLoadMore) return
                _state.value = _state.value.copy(visibleLimit = _state.value.visibleLimit + LIBRARY_ITEMS_PAGE_SIZE)
            }
        }
    }

    /** Passage entier d'un surlignage ou d'une note, relu dans le livre : l'extrait affiché est borné. */
    private suspend fun deliverPassage(item: LibraryItem, share: Boolean) {
        val publicationId = item.publicationId
        val start = item.startLocator
        val end = item.endLocator
        val passage = if (publicationId != null && start != null && end != null) {
            getAnnotationPassage(publicationId, start, end, item.excerpt)
        } else {
            null
        }
        _effects.send(
            when {
                passage == null -> LibraryItemsEffect.PassageUnavailable
                share -> LibraryItemsEffect.SharePassage(passage, item.note)
                else -> LibraryItemsEffect.CopyPassage(passage.text, passage.isComplete)
            },
        )
    }

    private fun confirmDelete() {
        val item = _state.value.pendingDelete ?: return
        _state.value = _state.value.copy(pendingDelete = null)
        viewModelScope.launch { deleteLibraryItem(item.type, item.id) }
    }

    private data class LibraryItemsQueryKey(
        val filter: LibraryItemFilter,
        val searchQuery: String,
        val sortOrder: LibraryItemSortOrder,
        val limit: Int,
    )

    private suspend fun openItem(item: LibraryItem) {
        if (item.type == LibraryItemType.FREE_NOTE) {
            _effects.send(LibraryItemsEffect.OpenFreeNote(item.id))
            return
        }
        val publicationId = item.publicationId ?: return
        val locator = item.startLocator ?: return
        _effects.send(
            LibraryItemsEffect.NavigateToReader(
                publicationId = publicationId,
                resourceHref = locator.resourceHref,
                chapterIndex = locator.chapterIndex,
                charOffset = locator.charOffset,
            ),
        )
    }
}
