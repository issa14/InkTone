package com.inktone.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.usecase.DeleteFreeNoteUseCase
import com.inktone.domain.usecase.GetFreeNoteUseCase
import com.inktone.domain.usecase.ReadTextAloudUseCase
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.usecase.SaveFreeNoteUseCase
import com.inktone.feature.library.di.LibraryApplicationScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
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
    private val annotationRepository: AnnotationRepository,
    private val readTextAloud: ReadTextAloudUseCase,
    @LibraryApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val initialNoteId: String? = savedStateHandle.get<String>(NOTE_ID_KEY)

    private val _state = MutableStateFlow(FreeNoteEditorUiState())
    val state: StateFlow<FreeNoteEditorUiState> = _state.asStateFlow()

    private val _effects = Channel<FreeNoteEditorEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var autoSaveJob: Job? = null
    private var readAloudJob: Job? = null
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
                    citations = existing.citations,
                    color = existing.color,
                    isPinned = existing.isPinned,
                    createdAt = existing.createdAt,
                    updatedAt = existing.updatedAt,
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
                if (intent.content == _state.value.content) return
                dropVanishedCitations(intent.content)
                _state.value = _state.value.copy(content = intent.content)
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.SelectBook -> {
                _state.value = _state.value.copy(
                    publicationId = intent.publication?.id,
                    publicationTitle = intent.publication?.title,
                    isBookPickerOpen = false,
                    bookQuery = "",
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
                _state.value = _state.value.copy(isBookPickerOpen = true, bookQuery = "")
            }
            is FreeNoteEditorIntent.CloseBookPicker -> {
                _state.value = _state.value.copy(isBookPickerOpen = false, bookQuery = "")
            }
            is FreeNoteEditorIntent.SetBookQuery -> {
                _state.value = _state.value.copy(bookQuery = intent.query)
            }
            is FreeNoteEditorIntent.OpenQuotePicker -> openQuotePicker()
            is FreeNoteEditorIntent.CloseQuotePicker -> {
                _state.value = _state.value.copy(isQuotePickerOpen = false, quoteQuery = "")
            }
            is FreeNoteEditorIntent.ToggleColorPicker -> {
                _state.value = _state.value.copy(isColorPickerOpen = !_state.value.isColorPickerOpen)
            }
            is FreeNoteEditorIntent.RestoreCitations -> {
                val known = _state.value.citations.associateBy { it.id }
                _state.value = _state.value.copy(citations = _state.value.citations + intent.citations.filter { it.id !in known })
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.HighlightInserted -> {
                val citation = FreeNoteCitation(
                    id = UUID.randomUUID().toString(),
                    annotationId = intent.quote.id,
                    publicationId = intent.quote.publicationId,
                    publicationTitle = intent.quote.publicationTitle,
                    excerpt = intent.quote.excerpt,
                    locator = intent.quote.locator,
                )
                _state.value = _state.value.copy(
                    isQuotePickerOpen = false,
                    quoteQuery = "",
                    citations = _state.value.citations + citation,
                    // Si la note n'était liée à aucun livre, l'associer automatiquement au livre cité.
                    publicationId = _state.value.publicationId ?: intent.quote.publicationId,
                    publicationTitle = _state.value.publicationTitle ?: intent.quote.publicationTitle,
                )
                scheduleAutoSave()
            }
            is FreeNoteEditorIntent.SetQuoteQuery -> {
                _state.value = _state.value.copy(quoteQuery = intent.query)
            }
            is FreeNoteEditorIntent.RequestDelete -> {
                _state.value = _state.value.copy(showDeleteDialog = true)
            }
            is FreeNoteEditorIntent.CancelDelete -> {
                _state.value = _state.value.copy(showDeleteDialog = false)
            }
            is FreeNoteEditorIntent.ConfirmDelete -> confirmDelete()
            is FreeNoteEditorIntent.SaveNowAndExit -> saveNowAndExit()
            is FreeNoteEditorIntent.ToggleReadAloud -> toggleReadAloud(intent.fallbackLanguageTag)
        }
    }

    /**
     * Effacer une citation, c'est effacer son texte (audit UX P2) : la ligne d'attribution disparue
     * détache le lien, et l'effet émis porte de quoi la remettre à sa place.
     */
    private fun dropVanishedCitations(newContent: String) {
        val current = _state.value
        if (current.citations.isEmpty()) return
        val previous = current.content
        val vanished = current.citations.filter { citation ->
            findCitationTextRanges(newContent, listOf(citation)).isEmpty()
        }
        if (vanished.isEmpty()) return
        val ranges = findCitationTextRanges(previous, vanished).associateBy { it.citation.id }
        val removals = vanished.map { citation ->
            val range = ranges[citation.id]
            CitationRemoval(
                citation = citation,
                beforeContext = range?.let { previous.substring((it.blockStart - ContextLength).coerceAtLeast(0), it.blockStart).trim() }.orEmpty(),
                afterContext = range?.let { previous.substring(it.blockEnd, (it.blockEnd + ContextLength).coerceAtMost(previous.length)).trim() }.orEmpty(),
            )
        }
        _state.value = current.copy(citations = current.citations - vanished.toSet())
        _effects.trySend(FreeNoteEditorEffect.CitationsRemoved(removals))
    }

    /** Tous les passages surlignés ou annotés, ceux du livre de la note d'abord, puis les plus récents. */
    private fun openQuotePicker() {
        viewModelScope.launch {
            val current = _state.value
            val titles = current.availableBooks.associate { it.id to it.title }
            val quotes = annotationRepository.getAll()
                .filter { !it.excerpt.isNullOrBlank() }
                .sortedWith(
                    compareByDescending<Annotation> { it.publicationId == current.publicationId }
                        .thenByDescending { it.createdAt },
                )
                .map {
                    QuoteCandidate(
                        id = it.id,
                        excerpt = it.excerpt!!.trim(),
                        publicationId = it.publicationId,
                        publicationTitle = titles[it.publicationId],
                        locator = it.startLocator,
                    )
                }
            _state.value = _state.value.copy(isQuotePickerOpen = true, availableQuotes = quotes, quoteQuery = "")
        }
    }

    /** Langue de la note : celle de son livre, sinon celle de l'interface. */
    private fun toggleReadAloud(fallbackLanguageTag: String) {
        if (readAloudJob?.isActive == true) {
            readAloudJob?.cancel()
            return
        }
        val current = _state.value
        val bookLanguage = current.availableBooks.firstOrNull { it.id == current.publicationId }?.language
        val language = ContentLanguage.ofBook(bookLanguage ?: fallbackLanguageTag)
        val paragraphs = speakableParagraphs(current.title, current.content)
        if (paragraphs.isEmpty()) return
        _state.value = _state.value.copy(isReadingAloud = true)
        readAloudJob = viewModelScope.launch {
            try {
                readTextAloud(paragraphs, language)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _effects.send(FreeNoteEditorEffect.ReadAloudFailed)
            } finally {
                _state.value = _state.value.copy(isReadingAloud = false)
            }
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
                citations = snapshot.citations,
                color = snapshot.color,
                isPinned = snapshot.isPinned,
                createdAt = snapshot.createdAt.takeIf { it > 0L } ?: now,
                updatedAt = now,
            ),
        )
        hasSavedOnce = true
        if (_state.value == snapshot) isDirty = false
        _state.value = _state.value.copy(isNewNote = false, updatedAt = now)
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

    companion object {
        private const val NOTE_ID_KEY = "noteId"
        private const val AUTO_SAVE_DEBOUNCE_MS = 400L

        /** Longueur du voisinage gardé pour retrouver la place d'une citation annulée. */
        private const val ContextLength = 32
    }
}

private val SpokenMarkers = Regex("^(#{1,6} |- \\[[ x]] |- |> )")

/** Titre puis lignes du texte, sans les marques Markdown, qu'une voix lirait telles quelles. */
internal fun speakableParagraphs(title: String, content: String): List<String> {
    val heading = title.trim().takeIf { it.isNotEmpty() }?.let { if (it.last() in ".!?…") it else "$it." }
    val lines = content.lines().map { SpokenMarkers.replace(it.trim(), "").trim() }.filter { it.isNotEmpty() }
    return listOfNotNull(heading) + lines
}
