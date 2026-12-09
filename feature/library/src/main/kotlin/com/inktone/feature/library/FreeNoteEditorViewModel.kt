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
import com.inktone.feature.library.di.LibraryApplicationScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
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
    private val savedStateHandle: SavedStateHandle,
    private val getFreeNote: GetFreeNoteUseCase,
    private val saveFreeNote: SaveFreeNoteUseCase,
    private val deleteFreeNote: DeleteFreeNoteUseCase,
    private val publicationRepository: PublicationRepository,
    private val libraryItemRepository: LibraryItemRepository,
    @LibraryApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val initialNoteId: String? = savedStateHandle.get<String>(NOTE_ID_KEY)

    private val _state = MutableStateFlow(FreeNoteEditorUiState())
    val state: StateFlow<FreeNoteEditorUiState> = _state.asStateFlow()

    private val _effects = Channel<FreeNoteEditorEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var autoSaveJob: Job? = null
    private var hasSavedOnce = false

    /** Modifié depuis le dernier enregistrement. */
    private var isDirty = false
    private var isDeleted = false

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
                    isLoading = false,
                    availableBooks = books,
                )
            } else {
                // L'identifiant d'une nouvelle note survit à la mort du processus : la reprise
                // enrichit la même note au lieu d'en créer une seconde.
                val noteId = initialNoteId ?: UUID.randomUUID().toString().also { savedStateHandle[NOTE_ID_KEY] = it }
                _state.value = _state.value.copy(
                    noteId = noteId,
                    isNewNote = true,
                    createdAt = now,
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
        isDirty = true
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(AUTO_SAVE_DEBOUNCE_MS)
            val current = _state.value
            // Une note vidée en cours de frappe garde sa dernière version ; elle n'est supprimée qu'à la sortie.
            if (!current.isLoading && current.hasContent) write(current)
        }
    }

    private fun saveNowAndExit() {
        autoSaveJob?.cancel()
        viewModelScope.launch {
            finishEditing(_state.value)
            _effects.send(FreeNoteEditorEffect.NavigateBack)
        }
    }

    /** Sortie de l'éditeur : enregistre ce qui ne l'est pas encore, et supprime une note vidée. */
    private suspend fun finishEditing(snapshot: FreeNoteEditorUiState) {
        if (snapshot.isLoading || isDeleted) return
        if (!snapshot.hasContent) {
            if (hasSavedOnce) {
                deleteFreeNote(snapshot.noteId)
                isDeleted = true
            }
            return
        }
        if (isDirty) write(snapshot)
    }

    private suspend fun write(snapshot: FreeNoteEditorUiState) {
        val now = System.currentTimeMillis()
        saveFreeNote(
            FreeNote(
                id = snapshot.noteId,
                title = snapshot.title.trim().takeIf { it.isNotEmpty() },
                content = snapshot.content,
                publicationId = snapshot.publicationId,
                color = snapshot.color,
                isPinned = snapshot.isPinned,
                createdAt = snapshot.createdAt.takeIf { it > 0L } ?: now,
                updatedAt = now,
            ),
        )
        hasSavedOnce = true
        if (_state.value == snapshot) isDirty = false
        _state.value = _state.value.copy(isNewNote = false)
    }

    // Sortie autrement que par Retour (onglet, tâche fermée) : la dernière frappe est quand même écrite.
    override fun onCleared() {
        autoSaveJob?.cancel()
        val snapshot = _state.value
        applicationScope.launch { finishEditing(snapshot) }
        super.onCleared()
    }

    private fun confirmDelete() {
        autoSaveJob?.cancel()
        val id = _state.value.noteId
        _state.value = _state.value.copy(showDeleteDialog = false)
        isDeleted = true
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
        private const val NOTE_ID_KEY = "noteId"
        private const val AUTO_SAVE_DEBOUNCE_MS = 400L
    }
}
