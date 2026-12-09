package com.inktone.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.LibraryItem
import com.inktone.domain.model.LibraryItemFilter
import com.inktone.domain.model.LibraryItemSortOrder
import com.inktone.domain.model.LibraryItemType
import com.inktone.domain.model.Publication
import com.inktone.domain.repository.LibraryItemRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.usecase.DeleteFreeNoteUseCase
import com.inktone.domain.usecase.GetFreeNoteUseCase
import com.inktone.domain.usecase.SaveFreeNoteUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class FreeNoteEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getFreeNote: GetFreeNoteUseCase,
    private val saveFreeNote: SaveFreeNoteUseCase,
    private val deleteFreeNote: DeleteFreeNoteUseCase,
    private val publicationRepository: PublicationRepository,
    private val libraryItemRepository: LibraryItemRepository,
) : ViewModel() {

    private val initialNoteId: String? = savedStateHandle.get<String>("noteId")

    private val _state = MutableStateFlow(FreeNoteEditorUiState())
    val state: StateFlow<FreeNoteEditorUiState> = _state.asStateFlow()

    private val _effects = Channel<FreeNoteEditorEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var autoSaveJob: Job? = null
    private var hasSavedOnce = false

    init {
        viewModelScope.launch {
            val books = publicationRepository.observeAll().first()
            val existing = initialNoteId?.let { getFreeNote(it) }
            val now = System.currentTimeMillis()
            if (existing != null) {
                hasSavedOnce = true
                val pubTitle = existing.publicationId?.let { id ->
                    books.firstOrNull { it.id == id }?.title
                }
                _state.value = _state.value.copy(
                    noteId = existing.id,
                    isNewNote = false,
                    title = existing.title.orEmpty(),
                    content = existing.content,
                    publicationId = existing.publicationId,
                    publicationTitle = pubTitle,
                    color = existing.color,
                    isPinned = existing.isPinned,
                    createdAt = existing.createdAt,
                    updatedAt = existing.updatedAt,
                    isLoading = false,
                    availableBooks = books,
                )
            } else {
                _state.value = _state.value.copy(
                    noteId = initialNoteId ?: UUID.randomUUID().toString(),
                    isNewNote = true,
                    createdAt = now,
                    updatedAt = now,
                    isLoading = false,
                    availableBooks = books,
                )
            }
        }
    }

    fun onIntent(intent: FreeNoteEditorIntent) {
        when (intent) {
            is FreeNoteEditorIntent.SetTitle -> {
                _state.value = _state.value.copy(title = intent.title)
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.SetContent -> {
                _state.value = _state.value.copy(content = intent.content)
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.AppendText -> {
                val current = _state.value.content
                val separator = if (current.isEmpty() || current.endsWith("\n")) "" else "\n"
                _state.value = _state.value.copy(content = current + separator + intent.snippet)
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.SelectBook -> {
                _state.value = _state.value.copy(
                    publicationId = intent.publication?.id,
                    publicationTitle = intent.publication?.title,
                    isBookPickerOpen = false,
                )
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.SelectColor -> {
                _state.value = _state.value.copy(
                    color = intent.color,
                    isColorPickerOpen = false,
                )
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.TogglePin -> {
                _state.value = _state.value.copy(isPinned = !_state.value.isPinned)
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.OpenBookPicker -> {
                _state.value = _state.value.copy(isBookPickerOpen = true)
            }
            is FreeNoteEditorIntent.CloseBookPicker -> {
                _state.value = _state.value.copy(isBookPickerOpen = false)
            }
            is FreeNoteEditorIntent.OpenQuotePicker -> openQuotePicker()
            is FreeNoteEditorIntent.CloseQuotePicker -> {
                _state.value = _state.value.copy(isQuotePickerOpen = false)
            }
            is FreeNoteEditorIntent.ToggleColorPicker -> {
                _state.value = _state.value.copy(isColorPickerOpen = !_state.value.isColorPickerOpen)
            }
            is FreeNoteEditorIntent.InsertHighlight -> {
                val quote = formatHighlightQuote(intent.item)
                val current = _state.value.content
                val separator = if (current.isEmpty() || current.endsWith("\n")) "" else "\n\n"
                _state.value = _state.value.copy(
                    content = current + separator + quote,
                    isQuotePickerOpen = false,
                    // Si la note n'était liée à aucun livre, l'associer automatiquement au livre cité.
                    publicationId = _state.value.publicationId ?: intent.item.publicationId,
                    publicationTitle = _state.value.publicationTitle ?: intent.item.publicationTitle,
                )
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.RequestDelete -> {
                _state.value = _state.value.copy(showDeleteDialog = true)
            }
            is FreeNoteEditorIntent.CancelDelete -> {
                _state.value = _state.value.copy(showDeleteDialog = false)
            }
            is FreeNoteEditorIntent.ConfirmDelete -> confirmDelete()
            is FreeNoteEditorIntent.SaveNowAndExit -> saveNowAndExit()
        }
    }

    private fun openQuotePicker() {
        viewModelScope.launch {
            val allItems = libraryItemRepository.observe(
                filter = LibraryItemFilter.ALL,
                searchQuery = "",
                sortOrder = LibraryItemSortOrder.CHRONOLOGICAL,
                limit = 200,
            ).first()
            val linkedPubId = _state.value.publicationId
            val quotes = allItems.filter { item ->
                (item.type == LibraryItemType.HIGHLIGHT || item.type == LibraryItemType.NOTE) &&
                    !item.excerpt.isNullOrBlank() &&
                    (linkedPubId == null || item.publicationId == linkedPubId)
            }
            _state.value = _state.value.copy(
                isQuotePickerOpen = true,
                availableHighlights = quotes,
            )
        }
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS)
            persistIfEligible()
        }
    }

    private fun saveNowAndExit() {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            persistIfEligible()
            _effects.send(FreeNoteEditorEffect.NavigateBack)
        }
    }

    private suspend fun persistIfEligible() {
        val current = _state.value
        if (current.isLoading || current.noteId.isBlank()) return
        if (!current.hasContent && !hasSavedOnce) return

        val now = System.currentTimeMillis()
        _state.value = current.copy(isSaving = true, updatedAt = now)
        saveFreeNote(
            FreeNote(
                id = current.noteId,
                title = current.title.trim().takeIf { it.isNotEmpty() },
                content = current.content,
                publicationId = current.publicationId,
                color = current.color,
                isPinned = current.isPinned,
                createdAt = current.createdAt.takeIf { it > 0L } ?: now,
                updatedAt = now,
            ),
        )
        hasSavedOnce = true
        _state.value = _state.value.copy(isSaving = false, isNewNote = false)
    }

    private fun confirmDelete() {
        autoSaveJob?.cancel()
        val id = _state.value.noteId
        _state.value = _state.value.copy(showDeleteDialog = false)
        viewModelScope.launch {
            if (hasSavedOnce && id.isNotBlank()) {
                deleteFreeNote(id)
            }
            _effects.send(FreeNoteEditorEffect.NavigateBack)
        }
    }

    private fun formatHighlightQuote(item: LibraryItem): String {
        val excerpt = item.excerpt?.trim().orEmpty()
        val source = item.publicationTitle?.trim()?.takeIf { it.isNotEmpty() }
        val attribution = if (source != null) "\n— $source" else ""
        return "> « $excerpt »$attribution\n"
    }

    companion object {
        private const val AUTO_SAVE_DEBOUNCE_MS = 400L
    }
}
