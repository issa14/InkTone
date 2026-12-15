package com.inktone.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.LibraryCounts
import com.inktone.domain.model.Publication
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.repository.SyncAccountRepository
import com.inktone.domain.service.ImportProgressObserver
import com.inktone.domain.service.ImportResultsStore
import com.inktone.domain.service.ImportSessionStore
import com.inktone.domain.usecase.DeletePublicationUseCase
import com.inktone.domain.usecase.SynchronizeNowUseCase
import com.inktone.domain.usecase.ToggleFavoriteUseCase
import com.inktone.domain.usecase.TogglePinUseCase
import com.inktone.domain.usecase.SetPublicationReadingStatusUseCase
import com.inktone.domain.usecase.TagPublicationsUseCase
import com.inktone.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val publicationRepository: PublicationRepository,
    private val readingStateRepository: ReadingStateRepository,
    private val toggleFavorite: ToggleFavoriteUseCase,
    private val togglePin: TogglePinUseCase,
    private val deletePublication: DeletePublicationUseCase,
    private val importProgressObserver: ImportProgressObserver,
    private val importResultsStore: ImportResultsStore,
    private val importSessionStore: ImportSessionStore,
    private val preferencesRepository: PreferencesRepository,
    // Lot 19 — actions du menu 3-points
    private val synchronizeNow: SynchronizeNowUseCase,
    private val syncAccountRepository: SyncAccountRepository,
    // Audit v1.0.0 (P5) — calcul de progression hors Main (injectable
    // pour les tests, voir di/IoDispatcher.kt).
    @IoDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val genreNames: GenreNames,
    private val setPublicationReadingStatus: SetPublicationReadingStatusUseCase =
        SetPublicationReadingStatusUseCase(publicationRepository, readingStateRepository),
    tagPublications: TagPublicationsUseCase = TagPublicationsUseCase(publicationRepository),
) : ViewModel() {

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private val _effects = Channel<LibraryEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var observeJob: Job? = null

    // §3.5 — debounce de la recherche de bibliothèque (titre/auteur) : chaque
    // frappe ne doit pas rejouer filterAndSort sur toute la bibliothèque.
    private var searchDebounceJob: Job? = null

    /** Toute la bibliothèque, quel que soit le filtre : une seule observation pour les comptes et les étiquettes. */
    private val library = MutableStateFlow<List<Publication>?>(null)
    private val tagEditor = TagEditorController(viewModelScope, library.filterNotNull(), tagPublications, defaultDispatcher)
    private var tagEditorOnSelection = false

    init {
        observePublications(FilterMode.ALL)
        // Les comptes des filtres portent sur toute la bibliothèque, quel que soit le
        // filtre affiché : tirés des livres filtrés, ils seraient faux sous « Favoris ».
        viewModelScope.launch {
            combine(publicationRepository.observeAll(), readingStateRepository.observeAll()) { publications, states ->
                Triple(publications, LibraryCounts.of(publications, states), publications.any { it.tags.isNotEmpty() })
            }
                .distinctUntilChanged()
                // L'échec de lecture est signalé par `observePublications`.
                .catch { }
                .flowOn(defaultDispatcher)
                .collect { (publications, counts, hasTags) ->
                    library.value = publications
                    _state.update { it.copy(filterCounts = counts, hasTags = hasTags) }
                }
        }
        viewModelScope.launch {
            tagEditor.state.collect { editor -> _state.update { it.copy(tagEditor = editor) } }
        }
        // Job independant de observeJob (Tache 6.8) - un changement de
        // filtre ne doit jamais interrompre l'observation de la
        // progression d'import, les deux sont sans rapport.
        viewModelScope.launch {
            importProgressObserver.observe().collect { progress ->
                // Fin d'import : un import était engagé, plus aucun ne l'est.
                // Lu AVANT d'écraser l'état — audit UX D53 : l'ancienne
                // condition relisait la valeur qu'elle venait d'écrire, et un
                // fichier importé seul pouvait ne produire aucun résumé.
                val wasActive = _state.value.importProgress.isActive
                _state.value = _state.value.copy(importProgress = progress)
                if (wasActive && !progress.isActive) {
                    loadImportResults()
                }
            }
        }
        // Lot 6 — la disposition est persistée pour que le préréglage
        // d'accessibilité (SettingsViewModel) puisse la piloter à distance ;
        // toute modification manuelle (SetLayoutMode) est réécrite dans les
        // préférences pour rester la même source de vérité que le préréglage.
        viewModelScope.launch {
            preferencesRepository.observe().collect { prefs ->
                val mode = runCatching { LibraryLayoutMode.valueOf(prefs.libraryLayoutMode) }
                    .getOrDefault(LibraryLayoutMode.GRID_DETAILED)
                if (mode != _state.value.layoutMode) {
                    _state.value = _state.value.copy(layoutMode = mode)
                }
            }
        }
        // Lot 5 — observer le sessionId partagé avec ImportViewModel
        viewModelScope.launch {
            importSessionStore.sessionId.collect { sessionId ->
                _state.value = _state.value.copy(importSessionId = sessionId)
            }
        }
    }

    fun onIntent(intent: LibraryIntent) {
        when (intent) {
            is LibraryIntent.OpenPublication -> viewModelScope.launch {
                _effects.send(LibraryEffect.NavigateToReader(intent.publicationId, intent.autoStartTts))
            }
            is LibraryIntent.ToggleFavorite -> viewModelScope.launch {
                toggleFavorite(intent.publicationId, intent.isFavorite)
            }
            is LibraryIntent.TogglePin -> viewModelScope.launch {
                togglePin(intent.publicationId, intent.isPinned)
            }
            is LibraryIntent.DeletePublication -> viewModelScope.launch {
                deletePublication(intent.publicationId)
            }
            is LibraryIntent.SetReadingStatus -> viewModelScope.launch {
                setPublicationReadingStatus(intent.publicationId, intent.isRead)
            }
            is LibraryIntent.ChangeFilter -> observePublications(intent.filter, intent.value)
            is LibraryIntent.SetSearchQuery -> {
                // §3.5 — la requête est posée immédiatement (le champ de texte
                // affiche ce qui est tapé), mais filterAndSort n'est rejoué
                // qu'après un debounce : une frappe ne re-tri/qu-filtre plus
                // toute la bibliothèque.
                _state.value = _state.value.copy(searchQuery = intent.query)
                searchDebounceJob?.cancel()
                searchDebounceJob = viewModelScope.launch {
                    delay(SEARCH_DEBOUNCE_MS)
                    _state.value = _state.value.withDerivedFields(genreNames)
                }
            }
            is LibraryIntent.SetSearchActive -> {
                if (intent.active) {
                    _state.value = _state.value.copy(isSearchActive = true)
                } else {
                    // Fermer la recherche rend toute la bibliothèque tout de
                    // suite, sans attendre le délai de frappe.
                    searchDebounceJob?.cancel()
                    _state.value = _state.value.copy(isSearchActive = false, searchQuery = "").withDerivedFields(genreNames)
                }
            }
            is LibraryIntent.SetSortOrder -> _state.value = _state.value.copy(sortOrder = intent.order).withDerivedFields(genreNames)
            is LibraryIntent.SetLayoutMode -> {
                _state.value = _state.value.copy(layoutMode = intent.mode)
                viewModelScope.launch {
                    preferencesRepository.update { it.copy(libraryLayoutMode = intent.mode.name) }
                }
            }
            is LibraryIntent.ToggleFileFormat -> _state.value = _state.value.copy(
                selectedFormats = _state.value.selectedFormats.let {
                    if (intent.format in it) it - intent.format else it + intent.format
                },
            ).withDerivedFields(genreNames)
            is LibraryIntent.ClearFileFormats -> _state.value = _state.value.copy(selectedFormats = emptySet()).withDerivedFields(genreNames)
            is LibraryIntent.Refresh -> observePublications(
                _state.value.activeFilter,
                _state.value.filterValue,
            )
            is LibraryIntent.DismissError -> _state.value = _state.value.copy(errorMessage = null)
            is LibraryIntent.DismissImportResults -> {
                _state.value = _state.value.copy(importResults = emptyList(), showImportDetails = false)
                val sessionId = _state.value.importSessionId
                if (sessionId != null) {
                    viewModelScope.launch { importResultsStore.clearSession(sessionId) }
                    importSessionStore.clear()
                }
            }
            is LibraryIntent.OpenImportDetails -> {
                _state.value = _state.value.copy(showImportDetails = true)
            }
            LibraryIntent.OpenRandomBook -> {
                val random = _state.value.displayedPublications.randomOrNull()
                if (random != null) {
                    viewModelScope.launch { _effects.send(LibraryEffect.NavigateToReader(random.id)) }
                } else {
                    viewModelScope.launch { _effects.send(LibraryEffect.RandomBookUnavailable) }
                }
            }
            is LibraryIntent.ToggleSelection -> _state.update { state ->
                val ids = state.selectedIds
                state.copy(selectedIds = if (intent.publicationId in ids) ids - intent.publicationId else ids + intent.publicationId)
            }
            LibraryIntent.ToggleSelectAll -> _state.update { state ->
                val all = state.displayedPublications.mapTo(HashSet()) { it.id }
                state.copy(selectedIds = if (state.selectedIds == all) emptySet() else all)
            }
            LibraryIntent.ClearSelection -> _state.update { it.copy(selectedIds = emptySet()) }
            LibraryIntent.ToggleSelectionFavorite -> actOnSelection { books ->
                val favorite = !books.all { it.isFavorite }
                books.forEach { toggleFavorite(it.id, favorite) }
            }
            LibraryIntent.ToggleSelectionPin -> actOnSelection { books ->
                val pinned = !books.all { it.isPinned }
                books.forEach { togglePin(it.id, pinned) }
            }
            LibraryIntent.DeleteSelection -> actOnSelection { books ->
                books.forEach { deletePublication(it.id) }
            }
            LibraryIntent.ToggleSelectionRead -> actOnSelection { books ->
                val read = !books.all { it.finishedAt != null }
                books.forEach { setPublicationReadingStatus(it.id, read) }
            }
            is LibraryIntent.OpenTagEditor -> {
                tagEditorOnSelection = false
                tagEditor.open(setOf(intent.publicationId))
            }
            LibraryIntent.OpenSelectionTagEditor -> {
                tagEditorOnSelection = true
                tagEditor.open(_state.value.selectedIds)
            }
            LibraryIntent.CloseTagEditor -> {
                // Une sélection étiquetée est une action menée à bien : on en sort, comme après les autres.
                if (tagEditorOnSelection && tagEditor.hasChanged) _state.update { it.copy(selectedIds = emptySet()) }
                tagEditorOnSelection = false
                tagEditor.close()
            }
            is LibraryIntent.SetTag -> tagEditor.setTag(intent.name, intent.tagged)
            LibraryIntent.SyncNow -> viewModelScope.launch {
                // UX §Bottom sheet 3-points (tranché) : si aucun service de
                // sync n'est configuré, le tap ouvre directement l'écran de
                // configuration — jamais un bouton désactivé.
                if (syncAccountRepository.get() == null) {
                    _effects.send(LibraryEffect.NavigateToSync)
                } else {
                    _effects.send(LibraryEffect.SyncStarted)
                    val result = synchronizeNow()
                    _effects.send(LibraryEffect.SyncCompleted(result))
                }
            }
        }
    }

    /** Quitte la sélection tout de suite, puis applique [action] aux livres qu'elle contenait. */
    private fun actOnSelection(action: suspend (List<Publication>) -> Unit) {
        val books = _state.value.selectedPublications
        _state.update { it.copy(selectedIds = emptySet()) }
        if (books.isNotEmpty()) viewModelScope.launch { action(books) }
    }

    /**
     * Charge les résultats d'import depuis [ImportResultsStore] pour
     * la session en cours (Lot 5). Appelé quand l'import se termine.
     */
    private fun loadImportResults() {
        val sessionId = _state.value.importSessionId ?: return
        viewModelScope.launch {
            val results = importResultsStore.getResults(sessionId)
            _state.value = _state.value.copy(importResults = results)
        }
    }

    /**
     * Observe les publications du filtre actif ET leurs positions de reprise.
     *
     * Les deux sont des flux Room combinés : la grille et ses badges de
     * progression se remettent à jour d'eux-mêmes, y compris pendant une
     * narration en arrière-plan alors que cet écran est affiché.
     *
     * L'écran ne rejoue plus cette observation à chaque retour d'un autre
     * écran (l'ancien `refreshOnResume`, supprimé) : la progression venait
     * d'un `getAll()` ponctuel qui, lui, ne se rafraîchissait pas seul. Ce
     * rejeu reposait `isLoading` et substituait le shimmer à la grille entière
     * à chaque retour du Lecteur — un rechargement visible pour rien.
     *
     * [isLoading] n'est donc plus posé qu'au premier chargement et aux
     * changements de filtre, les deux seuls appelants restants : là, le
     * contenu change réellement et le shimmer est légitime.
     */
    private fun observePublications(filter: FilterMode, value: String? = null) {
        observeJob?.cancel()
        _state.value = _state.value.copy(
            isLoading = true,
            activeFilter = filter,
            filterValue = value,
            errorMessage = null,
        )
        observeJob = viewModelScope.launch {
            combine(
                publicationRepository.observeFiltered(filter, value),
                readingStateRepository.observeAll(),
            ) { publications, readingStates -> publications to readingStates }
                .catch { e ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        errorMessage = UiText(R.string.library_load_failed),
                    )
                }
                .collect { (publications, readingStates) ->
                    // Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, P5) : la boucle
                    // O(n) de computeProgressMap s'exécutait sur Main à CHAQUE
                    // émission du Flow Room (500 émissions pendant un import
                    // groupé). Déplacé sur Default ; seules les mises à jour
                    // d'état repassent sur Main.
                    //
                    // AUDIT_REACTIVITE_UX §3.5 — même traitement pour les sept
                    // dérivations (withDerivedFields) : calculées une fois par
                    // émission sur Default, plus rejouées par la composition.
                    //
                    // L'état de base est relu tant qu'il change pendant le calcul :
                    // l'affecter à l'aveugle écrasait une frappe de recherche
                    // survenue entre-temps (audit UX C9).
                    while (true) {
                        val base = _state.value
                        val next = withContext(defaultDispatcher) {
                            val progressMap = computeProgressMap(publications, readingStates)
                            base.copy(
                                publications = publications,
                                progressMap = progressMap,
                                startedPublicationIds = startedPublicationIds(readingStates),
                                isLoading = false,
                            ).withDerivedFields(genreNames)
                        }
                        if (_state.compareAndSet(base, next)) break
                    }
                }
        }
    }
}

/** §3.5 — debounce de la recherche de bibliothèque (titre/auteur). */
private const val SEARCH_DEBOUNCE_MS = 250L
