package com.inktone.feature.library

import androidx.compose.ui.platform.LocalDensity
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.inkToneTopAppBarColors
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.reducedMotionDuration
import com.inktone.core.designsystem.rememberAppHaptics
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.InkToneShapes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.semantics.selected
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.Button
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.BackHandler
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneFirstBookState
import com.inktone.core.designsystem.InkToneErrorState
import com.inktone.core.ui.UiText
import com.inktone.core.ui.percentText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.Publication
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.service.ImportProgress
import com.inktone.domain.service.SyncFailureReason
import com.inktone.domain.service.SyncOperationResult
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * Tache 9bis.4 — reconstruction complete : drawer (filtres/series/tags),
 * recherche titre/auteur integree, tri, bascule grille/liste, carte
 * "reprendre la lecture" proeminente, favoris, squelette de chargement.
 * Remplace la grille nue de la Tache 6.6.
 *
 * `onNavigateToReader` : câblé par l'appelant (`InkToneNavHost`, Tâche
 * 9bis.2).
 *
 * Transition de contenu partagee (couverture -> Reader, `SharedTransitionLayout`)
 * volontairement PAS implementee ici : necessiterait de faire passer un
 * `SharedTransitionScope` a travers tout `InkToneNavHost` (changement
 * invasif) pour un rendu que cette session ne peut pas verifier
 * visuellement (pas d'emulateur/device disponible) - reporte plutot que
 * livre sans verification reelle (Blueprint §17.2, le code fait foi).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onNavigateToReader: (publicationId: String, autoStartTts: Boolean) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
    onImportClick: () -> Unit = {},
    onFindFreeBooks: () -> Unit = {},
    onNavigateToSeriesDetail: (String) -> Unit = {},
    onNavigateToGenres: () -> Unit = {},
    // Lot 19 — « Synchroniser avec le cloud » non configuré bascule vers
    // l'écran de configuration de la sync (UX §Bottom sheet 3-points).
    onOpenSync: () -> Unit = {},
    // Audit UX A3 — recherche dans le texte de tous les livres.
    onOpenTextSearch: () -> Unit = {},
    // Filtre demandé par l'écran Lecture : non lus (vrai) ou tous (faux) ; `null`, aucune demande.
    showUnreadRequest: Boolean? = null,
    onShowUnreadHandled: () -> Unit = {},
) {
    LaunchedEffect(showUnreadRequest) {
        val showUnread = showUnreadRequest ?: return@LaunchedEffect
        viewModel.onIntent(LibraryIntent.SetSearchActive(false))
        viewModel.onIntent(LibraryIntent.ChangeFilter(if (showUnread) FilterMode.UNREAD else FilterMode.ALL))
        onShowUnreadHandled()
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Aucun rafraîchissement au retour d'un autre écran : la grille et ses
    // badges de progression dérivent de deux flux Room combinés
    // (`LibraryViewModel.observePublications`) et se mettent à jour seuls. Le
    // rejeu qui vivait ici reposait `isLoading` et faisait clignoter la grille
    // entière en shimmer à chaque retour du Lecteur.

    // Ressources lues au moment de l'effet, dans la langue courante (hors composition).
    val resources = LocalContext.current.resources
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LibraryEffect.NavigateToReader -> onNavigateToReader(effect.publicationId, effect.autoStartTts)
                is LibraryEffect.NavigateToSync -> onOpenSync()
                is LibraryEffect.RandomBookUnavailable -> scope.launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.library_random_unavailable))
                }
                // Audit UX B15 : rien n'indiquait qu'une synchronisation était en cours,
                // et l'échec s'affichait sans motif.
                is LibraryEffect.SyncStarted -> scope.launch {
                    snackbarHostState.showSnackbar(resources.getString(R.string.library_sync_in_progress), duration = SnackbarDuration.Indefinite)
                }
                is LibraryEffect.SyncCompleted -> scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(syncResultMessage(effect.result).resolve(resources))
                }
            }
        }
    }

    // Le retour système ferme la recherche au lieu de quitter l'application.
    BackHandler(enabled = state.isSearchActive) {
        viewModel.onIntent(LibraryIntent.SetSearchActive(false))
    }
    // Même chose pour le détail d'import : le retour équivaut à « OK ».
    BackHandler(enabled = state.showImportDetails) {
        viewModel.onIntent(LibraryIntent.DismissImportResults)
    }

    // La barre se replie au défilement et revient dès qu'on remonte : en
    // paysage, barre et puces mangeaient la hauteur utile.
    val topBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    // Après les autres : en sélection, le retour en sort avant de fermer la recherche.
    BackHandler(enabled = state.isSelecting) { viewModel.onIntent(LibraryIntent.ClearSelection) }
    var showDeleteSelection by remember { mutableStateOf(false) }
    if (showDeleteSelection) {
        val selection = state.selectedPublications
        if (selection.isEmpty()) {
            showDeleteSelection = false
        } else {
            DeleteSelectionDialog(
                books = selection,
                onConfirm = { showDeleteSelection = false; viewModel.onIntent(LibraryIntent.DeleteSelection) },
                onDismiss = { showDeleteSelection = false },
            )
        }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        // Messages au-dessus de la barre d'onglets, qui flotte sur le contenu.
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = LocalBottomBarInset.current)) },
        topBar = {
            if (state.isSelecting) {
                val selection = state.selectedPublications
                SelectionTopBar(
                    count = state.selectedIds.size,
                    allSelected = state.selectedIds.size == state.displayedPublications.size,
                    allFavorite = selection.all { it.isFavorite },
                    allPinned = selection.all { it.isPinned },
                    onClose = { viewModel.onIntent(LibraryIntent.ClearSelection) },
                    onToggleAll = { viewModel.onIntent(LibraryIntent.ToggleSelectAll) },
                    onToggleFavorite = { viewModel.onIntent(LibraryIntent.ToggleSelectionFavorite) },
                    onTogglePin = { viewModel.onIntent(LibraryIntent.ToggleSelectionPin) },
                    onDelete = { showDeleteSelection = true },
                    scrollBehavior = topBarScrollBehavior,
                )
            } else LibraryTopBar(
                searchQuery = state.searchQuery,
                onSearchQueryChange = { viewModel.onIntent(LibraryIntent.SetSearchQuery(it)) },
                isSearchActive = state.isSearchActive,
                onSearchActiveChange = { viewModel.onIntent(LibraryIntent.SetSearchActive(it)) },
                sortOrder = state.sortOrder,
                onSortOrderChange = { viewModel.onIntent(LibraryIntent.SetSortOrder(it)) },
                layoutMode = state.layoutMode,
                onLayoutModeChange = { viewModel.onIntent(LibraryIntent.SetLayoutMode(it)) },
                selectedFormats = state.selectedFormats,
                onToggleFormat = { viewModel.onIntent(LibraryIntent.ToggleFileFormat(it)) },
                onClearFormats = { viewModel.onIntent(LibraryIntent.ClearFileFormats) },
                // Lot 19 — actions du menu 3-points
                onOpenRandomBook = { viewModel.onIntent(LibraryIntent.OpenRandomBook) },
                onOpenTextSearch = onOpenTextSearch,
                onSyncNow = { viewModel.onIntent(LibraryIntent.SyncNow) },
                onImport = onImportClick,
                scrollBehavior = topBarScrollBehavior,
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            // Lot 5 — résumé de fin d'import ou bannière de progression.
            // Pas de résumé ici quand les détails sont ouverts :
            // ImportResultDetail affiche déjà son propre en-tête résumé
            // (double affichage sinon).
            if (state.importResults.isNotEmpty() && !state.showImportDetails) {
                ImportResultSummary(
                    results = state.importResults,
                    onDetailsClick = { viewModel.onIntent(LibraryIntent.OpenImportDetails) },
                    onDismiss = { viewModel.onIntent(LibraryIntent.DismissImportResults) },
                )
            }
            // Affichée même quand le résumé d'un import précédent n'a pas été
            // fermé : un nouvel import lancé entre-temps progressait sans
            // aucun signe à l'écran. Se masque d'elle-même hors import.
            ImportProgressBanner(state.importProgress)

            // Fixes sous la barre : le filtre actif reste visible et modifiable
            // pendant le défilement, même quand il ne renvoie aucun livre.
            // Masquées sur une bibliothèque vide sans filtre : rien à filtrer.
            val isLibraryEmpty = state.publications.isEmpty() &&
                state.activeFilter == FilterMode.ALL && state.filterValue == null
            if (!state.showImportDetails && !(state.isLoading && state.publications.isEmpty()) && !isLibraryEmpty) {
                LibraryFilterChips(
                    activeFilter = state.activeFilter,
                    onSelectFilter = { viewModel.onIntent(LibraryIntent.ChangeFilter(it)) },
                    // Les comptes portent sur toute la bibliothèque : pendant une recherche, ils seraient faux.
                    counts = state.filterCounts.takeIf { state.searchQuery.isBlank() },
                    series = state.availableSeries,
                    seriesCounts = state.seriesCounts,
                    onNavigateToSeriesDetail = onNavigateToSeriesDetail,
                    onNavigateToGenres = onNavigateToGenres,
                    selectedFormats = state.selectedFormats,
                    onRemoveFormat = { viewModel.onIntent(LibraryIntent.ToggleFileFormat(it)) },
                )
            }

            // Lot 5 — détail des résultats d'import
            if (state.showImportDetails && state.importResults.isNotEmpty()) {
                ImportResultDetail(
                    results = state.importResults,
                    onOpenPublication = { id ->
                        viewModel.onIntent(LibraryIntent.OpenPublication(id))
                    },
                    onDismiss = { viewModel.onIntent(LibraryIntent.DismissImportResults) },
                )
            } else when {
                // Premier chargement : le splash ne le couvre plus depuis que
                // Lecture est l'onglet de départ. Changement de filtre :
                // l'ancienne grille reste affichée jusqu'à l'arrivée de la nouvelle.
                state.isLoading && state.publications.isEmpty() -> LibrarySkeleton(state.layoutMode)
                state.errorMessage != null -> ErrorState(
                    message = state.errorMessage!!.resolve(),
                    onRetry = { viewModel.onIntent(LibraryIntent.Refresh) },
                    onDismiss = { viewModel.onIntent(LibraryIntent.DismissError) },
                )
                state.displayedPublications.isEmpty() -> EmptyState(
                    hasActiveImport = state.importProgress.isActive,
                    onImportClick = onImportClick,
                    onFindFreeBooks = onFindFreeBooks,
                    searchQuery = state.searchQuery,
                    isFiltered = state.activeFilter != FilterMode.ALL || state.selectedFormats.isNotEmpty(),
                    onShowAllBooks = {
                        viewModel.onIntent(LibraryIntent.ChangeFilter(FilterMode.ALL))
                        viewModel.onIntent(LibraryIntent.ClearFileFormats)
                    },
                )
                else -> {
                    LibraryContent(
                        state = state,
                        onOpen = { id -> viewModel.onIntent(LibraryIntent.OpenPublication(id)) },
                        onToggleFavorite = { id, isFavorite -> viewModel.onIntent(LibraryIntent.ToggleFavorite(id, isFavorite)) },
                        onTogglePin = { id, isPinned -> viewModel.onIntent(LibraryIntent.TogglePin(id, isPinned)) },
                        onDelete = { id -> viewModel.onIntent(LibraryIntent.DeletePublication(id)) },
                        onSetReadingStatus = { id, isRead -> viewModel.onIntent(LibraryIntent.SetReadingStatus(id, isRead)) },
                        onChangeLanguage = { id, language -> viewModel.onIntent(LibraryIntent.ChangeLanguage(id, language)) },
                        onToggleSelection = { id -> viewModel.onIntent(LibraryIntent.ToggleSelection(id)) },
                    )
                }
            }
        }
    }
}

/** Barre du mode sélection : nombre de livres, puis les actions qui s'appliquent à tous. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    allSelected: Boolean,
    allFavorite: Boolean,
    allPinned: Boolean,
    onClose: () -> Unit,
    onToggleAll: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                AppIcon(AppSymbol.Close, contentDescription = stringResource(R.string.library_selection_close))
            }
        },
        // Le nombre seul : « 12 sélectionnés » ne tient pas à côté de quatre actions. TalkBack lit la phrase.
        title = {
            val label = pluralStringResource(R.plurals.library_selection_count, count, count)
            Text(
                NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(count),
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = label },
            )
        },
        actions = {
            IconButton(onClick = onToggleAll) {
                AppIcon(
                    AppSymbol.SelectAll,
                    contentDescription = stringResource(if (allSelected) R.string.library_deselect_all else R.string.library_select_all),
                )
            }
            IconButton(onClick = onToggleFavorite) {
                AppIcon(
                    AppSymbol.Favorite,
                    contentDescription = stringResource(if (allFavorite) R.string.book_favorite_remove else R.string.book_favorite_add),
                    selected = allFavorite,
                )
            }
            IconButton(onClick = onTogglePin) {
                AppIcon(
                    AppSymbol.Pin,
                    contentDescription = stringResource(if (allPinned) R.string.book_unpin else R.string.book_pin),
                    selected = allPinned,
                )
            }
            IconButton(onClick = onDelete) {
                AppIcon(AppSymbol.Delete, contentDescription = stringResource(R.string.book_remove))
            }
        },
        scrollBehavior = scrollBehavior,
        colors = inkToneTopAppBarColors(),
    )
}

/** Un seul livre : la confirmation habituelle, à son titre. Plusieurs : leur nombre. */
@Composable
private fun DeleteSelectionDialog(books: List<Publication>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    if (books.size == 1) {
        DeleteConfirmationDialog(publicationTitle = books.single().title, onConfirm = onConfirm, onDismiss = onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.book_remove_many_title, books.size, books.size)) },
        text = { Text(stringResource(R.string.book_remove_many_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.book_remove_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
        },
    )
}

// ──── #7 TopBar primary + #1 SearchBar collapsible + #4 BottomSheet ────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryTopBar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSearchActive: Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    sortOrder: LibrarySortOrder,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    layoutMode: LibraryLayoutMode,
    onLayoutModeChange: (LibraryLayoutMode) -> Unit,
    selectedFormats: Set<com.inktone.domain.model.PublicationFormat>,
    onToggleFormat: (com.inktone.domain.model.PublicationFormat) -> Unit,
    onClearFormats: () -> Unit,
    // Lot 19 — actions du menu 3-points
    onOpenRandomBook: () -> Unit = {},
    onOpenTextSearch: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onImport: () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    var showFilterDialog by remember { mutableStateOf(false) }
    var showActionsSheet by remember { mutableStateOf(false) }
    val colorScheme = MaterialTheme.colorScheme
    val isLight = colorScheme.background.luminance() >= 0.5f
    val hasCustomSort = sortOrder != LibrarySortOrder.RECENTLY_ADDED

    SearchPillTopBar(
        query = searchQuery,
        onQueryChange = onSearchQueryChange,
        isActive = isSearchActive,
        onActiveChange = onSearchActiveChange,
        restPlaceholder = stringResource(R.string.library_search_rest),
        activePlaceholder = stringResource(R.string.library_search_active),
        actions = {
            // Tri, type de fichier et mise en page : le statut se filtre par
            // les puces, « Filtrer » annonçait ce que la fenêtre ne fait pas.
            IconButton(onClick = { showFilterDialog = true }) {
                AppIcon(
                    AppSymbol.Sort,
                    contentDescription = if (hasCustomSort) {
                        stringResource(
                            R.string.library_display_and_sort_active,
                            stringResource(sortOrder.labelRes()),
                        )
                    } else {
                        stringResource(R.string.library_display_and_sort)
                    },
                    tint = if (isLight && hasCustomSort) colorScheme.primary else colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { showActionsSheet = true }) {
                AppIcon(AppSymbol.MoreActions, contentDescription = stringResource(R.string.library_book_actions))
            }
        },
        scrollBehavior = scrollBehavior,
        colors = inkToneTopAppBarColors(),
    )

    // ──── Popup de filtrage (lot 2a.2) ────
    if (showFilterDialog) {
        LibraryFilterDialog(
            sortOrder = sortOrder,
            onSortOrderChange = onSortOrderChange,
            // Statut : rangée de puces de l'écran, pas de doublon ici.
            showStatusFilter = false,
            layoutMode = layoutMode,
            onLayoutModeChange = onLayoutModeChange,
            selectedFormats = selectedFormats,
            onToggleFormat = onToggleFormat,
            onClearFormats = onClearFormats,
            onDismiss = { showFilterDialog = false },
        )
    }

    // ──── #4 Menu 3-points → ModalBottomSheet ────
    if (showActionsSheet) {
        val sheetState = rememberModalBottomSheetState()
        ModalBottomSheet(
            onDismissRequest = { showActionsSheet = false },
            sheetState = sheetState,
        ) {
            Column(Modifier.padding(bottom = InkToneSpacing.xxl)) {
                Text(stringResource(R.string.library_title), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm).semantics { heading() })
                // Recherche dans le document, distincte de la recherche titre/auteur de la barre.
                // En tête du menu plutôt qu'en bouton flottant : on importe rarement et par lots,
                // alors qu'on ouvre un livre chaque jour. La bibliothèque vide garde son bouton.
                ActionSheetItem(stringResource(R.string.library_import_books), AppSymbol.LibraryAdd) { showActionsSheet = false; onImport() }
                ActionSheetItem(stringResource(R.string.library_search_books), AppSymbol.FindInPage) { showActionsSheet = false; onOpenTextSearch() }
                ActionSheetItem(stringResource(R.string.library_random_book), AppSymbol.Reading) { showActionsSheet = false; onOpenRandomBook() }
                ActionSheetItem(stringResource(R.string.library_sync_now), AppSymbol.Sync) { showActionsSheet = false; onSyncNow() }
            }
        }
    }
}

@Composable
private fun ActionSheetItem(label: String, icon: AppSymbol, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(InkToneSpacing.lg))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

internal fun LibraryLayoutMode.icon() = when (this) {
    LibraryLayoutMode.GRID_COVERS -> AppSymbol.CoverOnly
    LibraryLayoutMode.GRID_DETAILED -> AppSymbol.ViewGrid
    LibraryLayoutMode.LIST -> AppSymbol.ViewList
}

/** Largeur minimale d'une cellule de grille, marges comprises. */
private val GridCellMinWidth = 120.dp

/** Seuil de la classe de largeur « moyenne » de Material 3. */
private val MediumWidthBreakpoint = 600.dp

private val LibraryListPadding = PaddingValues(InkToneSpacing.sm)

@Composable
private fun LibraryContent(
    state: LibraryUiState,
    onOpen: (String) -> Unit,
    onToggleFavorite: (String, Boolean) -> Unit,
    onTogglePin: (String, Boolean) -> Unit,
    onDelete: (String) -> Unit,
    onSetReadingStatus: (String, Boolean) -> Unit,
    onChangeLanguage: (String, ContentLanguage) -> Unit,
    onToggleSelection: (String) -> Unit,
) = BoxWithConstraints {
    // En sélection, un appui coche ou décoche au lieu d'ouvrir le livre.
    val tap: (String) -> Unit = if (state.isSelecting) onToggleSelection else onOpen
    fun selectionOf(id: String): Boolean? = if (state.isSelecting) id in state.selectedIds else null

    // Au moins 3 colonnes (UX §Bibliothèque état peuplé), davantage quand la
    // largeur le permet, 2 en grande police (titres lisibles, audit UX 27). Nombre fixé ici plutôt que par `Adaptive` : la largeur
    // de couverture en découle, et Coil décode à cette taille exacte.
    val gridWidth = maxWidth - InkToneSpacing.sm * 2
    val gridColumns = gridColumnsFor(maxWidth, LocalDensity.current.fontScale)
    val coverWidth = gridWidth / gridColumns - InkToneSpacing.sm * 2
    // Liste en deux colonnes dès la largeur moyenne de Material (600 dp) : une
    // rangée étirée sur tablette ou en paysage éloigne le titre de ses actions.
    val listColumns = listColumnsFor(maxWidth)

    // Fermer la recherche ramène la grille en haut : sinon elle reste calée sur le
    // premier résultat, et les livres qui le précèdent passent au-dessus de l'écran.
    val gridState = rememberLazyGridState()
    var wasSearching by remember { mutableStateOf(state.isSearchActive) }
    LaunchedEffect(state.isSearchActive) {
        if (wasSearching && !state.isSearchActive) gridState.scrollToItem(0)
        wasSearching = state.isSearchActive
    }

    when (state.layoutMode) {
        LibraryLayoutMode.GRID_COVERS -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                state = gridState,
                contentPadding = LibraryListPadding.withBottomBarInset(),
            ) {
                gridItems(state.displayedPublications, key = { it.id }) { publication ->
                    val progressPercent = state.progressMap[publication.id] ?: 0
                    Column(Modifier.padding(InkToneSpacing.sm)) {
                        BookCover(
                            crossfade = false,
                            publication = publication,
                            onClick = { tap(publication.id) },
                            onToggleFavorite = { onToggleFavorite(publication.id, !publication.isFavorite) },
                            showTitle = false,
                            progressPercent = progressPercent,
                            isStarted = publication.id in state.startedPublicationIds,
                            onTogglePin = { onTogglePin(publication.id, !publication.isPinned) },
                            onDelete = { onDelete(publication.id) },
                            onSetReadingStatus = { isRead -> onSetReadingStatus(publication.id, isRead) },
                            onChangeLanguage = { onChangeLanguage(publication.id, it) },
                            decodeWidth = coverWidth,
                            onLongClick = { onToggleSelection(publication.id) },
                            isSelected = selectionOf(publication.id),
                        )
                        CoverProgressLine(progressPercent, Modifier.padding(top = CoverProgressGap))
                    }
                }
            }
        }

        LibraryLayoutMode.GRID_DETAILED -> {
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                state = gridState,
                contentPadding = LibraryListPadding.withBottomBarInset(),
            ) {
                gridItems(state.displayedPublications, key = { it.id }) { publication ->
                    BookGridCell(
                        publication = publication,
                        onClick = { tap(publication.id) },
                        onToggleFavorite = { onToggleFavorite(publication.id, !publication.isFavorite) },
                        progressPercent = state.progressMap[publication.id] ?: 0,
                        isStarted = publication.id in state.startedPublicationIds,
                        onTogglePin = { onTogglePin(publication.id, !publication.isPinned) },
                        onDelete = { onDelete(publication.id) },
                        onSetReadingStatus = { isRead -> onSetReadingStatus(publication.id, isRead) },
                        onChangeLanguage = { onChangeLanguage(publication.id, it) },
                        decodeWidth = coverWidth,
                        onLongClick = { onToggleSelection(publication.id) },
                        isSelected = selectionOf(publication.id),
                        modifier = Modifier.padding(InkToneSpacing.sm),
                    )
                }
            }
        }

        LibraryLayoutMode.LIST -> {
            LazyVerticalGrid(columns = GridCells.Fixed(listColumns), state = gridState, contentPadding = LibraryListPadding.withBottomBarInset()) {
                gridItems(state.displayedPublications, key = { it.id }) { publication ->
                    PublicationListRow(
                        publication = publication,
                        onClick = { tap(publication.id) },
                        onToggleFavorite = { onToggleFavorite(publication.id, !publication.isFavorite) },
                        progressPercent = state.progressMap[publication.id] ?: 0,
                        onTogglePin = { onTogglePin(publication.id, !publication.isPinned) },
                        onDelete = { onDelete(publication.id) },
                        onSetReadingStatus = { isRead -> onSetReadingStatus(publication.id, isRead) },
                        onChangeLanguage = { onChangeLanguage(publication.id, it) },
                        onLongClick = { onToggleSelection(publication.id) },
                        isSelected = selectionOf(publication.id),
                    )
                }
            }
        }
    }
}

/** La cellule s'élargit avec la police : à 2,0, trois colonnes coupaient titres et auteurs. */
internal fun gridColumnsFor(width: Dp, fontScale: Float): Int {
    val cellWidth = GridCellMinWidth * fontScale.coerceAtLeast(1f)
    val minimum = if (fontScale > LargeFontScale) 2 else 3
    return max(minimum, ((width - InkToneSpacing.sm * 2) / cellWidth).toInt())
}

private const val LargeFontScale = 1.3f

private fun listColumnsFor(width: Dp): Int = if (width < MediumWidthBreakpoint) 1 else 2

/**
 * Premier chargement : la forme de la grille ou de la liste à venir plutôt
 * qu'un indicateur seul au centre. Pulsation douce, figée quand les
 * animations système sont désactivées.
 */
@Composable
private fun LibrarySkeleton(layoutMode: LibraryLayoutMode) {
    val loadingLabel = stringResource(R.string.library_loading)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clearAndSetSemantics { contentDescription = loadingLabel },
    ) {
        val pulseMs = reducedMotionDuration(Motion.DURATION_SLOW_MS * 2)
        val alpha = if (pulseMs == 0) {
            0.6f
        } else {
            rememberInfiniteTransition(label = "squelette").animateFloat(
                initialValue = 0.4f,
                targetValue = 0.8f,
                animationSpec = infiniteRepeatable(tween(pulseMs, easing = Motion.StandardEasing), RepeatMode.Reverse),
                label = "opacité",
            ).value
        }
        val fill = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)
        val isList = layoutMode == LibraryLayoutMode.LIST
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isList) listColumnsFor(maxWidth) else gridColumnsFor(maxWidth, LocalDensity.current.fontScale)),
            contentPadding = LibraryListPadding.withBottomBarInset(),
            userScrollEnabled = false,
        ) {
            items(SkeletonItemCount) {
                if (isList) {
                    Row(Modifier.padding(InkToneSpacing.sm)) {
                        Box(Modifier.size(width = 72.dp, height = 102.dp).background(fill, MaterialTheme.shapes.small))
                        Column(
                            Modifier.padding(start = InkToneSpacing.md).weight(1f),
                            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
                        ) {
                            SkeletonLine(fill, widthFraction = 0.8f)
                            SkeletonLine(fill, widthFraction = 0.5f)
                        }
                    }
                } else {
                    Column(Modifier.padding(InkToneSpacing.sm), verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xs)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).background(fill, MaterialTheme.shapes.small))
                        if (layoutMode == LibraryLayoutMode.GRID_DETAILED) {
                            SkeletonLine(fill, widthFraction = 0.9f)
                            SkeletonLine(fill, widthFraction = 0.6f)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkeletonLine(fill: Color, widthFraction: Float) {
    Box(Modifier.fillMaxWidth(widthFraction).height(12.dp).background(fill, MaterialTheme.shapes.extraSmall))
}

private const val SkeletonItemCount = 12

/**
 * Cellule du mode « Grille détaillée » — couverture, puis titre et auteur
 * SOUS elle.
 *
 * Le texte est délibérément placé sous la jaquette et non en surimpression
 * (`BookCover(showTitle = true)`, chemin resté inutilisé) : superposer du
 * blanc sur une illustration arbitraire est illisible dès qu'elle est
 * claire, et recouvrir l'illustration va contre la raison même d'afficher
 * une couverture.
 *
 * La hauteur du bloc texte est **constante** et non dictée par le contenu :
 * dans une `LazyVerticalGrid`, une rangée prend la hauteur de sa cellule la
 * plus haute — un titre sur une ligne à côté d'un titre sur deux décalerait
 * toute la rangée. Elle est obtenue par `minLines` (titre sur deux lignes,
 * auteur toujours présent) et non par une hauteur en dp : celle-ci rognait
 * l'auteur dès que l'échelle de police dépassait 1.
 *
 * Deux zones cliquables distinctes (couverture, légende) plutôt qu'un
 * `clickable` sur la Column : [BookCover] pose déjà le sien sur la
 * couverture, l'imbriquer donnerait deux ondulations superposées pour un
 * seul tap.
 */
@Composable
private fun BookGridCell(
    publication: Publication,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    progressPercent: Int,
    isStarted: Boolean,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onSetReadingStatus: (Boolean) -> Unit,
    onChangeLanguage: (ContentLanguage) -> Unit,
    decodeWidth: Dp,
    onLongClick: () -> Unit,
    isSelected: Boolean?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        BookCover(
            crossfade = false,
            publication = publication,
            onClick = onClick,
            onToggleFavorite = onToggleFavorite,
            showTitle = false,
            progressPercent = progressPercent,
            isStarted = isStarted,
            onTogglePin = onTogglePin,
            onDelete = onDelete,
            onSetReadingStatus = onSetReadingStatus,
            onChangeLanguage = onChangeLanguage,
            decodeWidth = decodeWidth,
            onLongClick = onLongClick,
            isSelected = isSelected,
        )
        CoverProgressLine(progressPercent, Modifier.padding(top = CoverProgressGap))
        Column(
            modifier = Modifier
                // Titre et auteur sont déjà dans l'annonce de la couverture, qui
                // porte la même action : pas de seconde cible pour TalkBack.
                .clearAndSetSemantics {}
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(top = InkToneSpacing.sm),
        ) {
            // Titre et auteur se distinguent par le poids et la couleur plutôt que par la
            // taille. Pas de seconde ligne réservée : l'auteur suit son titre, et la grille
            // donne déjà à chaque rangée la hauteur de sa cellule la plus haute.
            Text(
                text = publication.title.cleanedForDisplay(),
                style = CellTitleStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (publication.authors.isNotEmpty()) {
                Text(
                    text = publication.authors.cleanedAuthorsForDisplay(),
                    style = CellAuthorStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private val CoverProgressGap = 6.dp

private val CellTitleStyle: TextStyle
    @Composable get() = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, lineHeight = 17.sp)

private val CellAuthorStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodySmall.copy(letterSpacing = 0.sp)

/**
 * Rangée compacte pour le mode Liste — couverture miniature à gauche,
 * titre + auteur à droite, 3-points à l'extrême droite, barre de
 * progression pleine largeur sous la rangée. Favori : témoin seul, la
 * bascule vit dans le menu (3-points ou appui long), comme sur les
 * couvertures des grilles. `internal` (lot 2a.4) : réutilisée telle quelle
 * par l'écran de détail Séries/Genres, pas de duplication.
 */
@Composable
internal fun PublicationListRow(
    publication: Publication,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    progressPercent: Int = 0,
    onTogglePin: () -> Unit = {},
    onDelete: () -> Unit = {},
    onSetReadingStatus: (Boolean) -> Unit = {},
    onChangeLanguage: ((ContentLanguage) -> Unit)? = null,
    // Sélection multiple : voir les paramètres du même nom de [BookCover].
    onLongClick: (() -> Unit)? = null,
    isSelected: Boolean? = null,
) {
    var showActionsSheet by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val haptics = rememberAppHaptics()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isSelected == true) {
                    Modifier.background(MaterialTheme.colorScheme.secondaryContainer, InkToneShapes.medium)
                } else {
                    Modifier
                },
            )
            .semantics { if (isSelected != null) selected = isSelected }
            .combinedClickable(
                onClick = onClick,
                onLongClick = { haptics.longPress(); onLongClick?.invoke() ?: run { showActionsSheet = true } },
                onLongClickLabel = stringResource(if (onLongClick != null) R.string.library_select_book else R.string.library_book_actions),
            )
            // Avec la marge de la liste (`sm`), le contenu est à 16 dp du bord.
            .padding(InkToneSpacing.sm),
    ) {
        // Alignement en haut, pas au centre : la couverture (102dp) est plus
        // haute que le bloc titre/auteur/3-points depuis
        // l'agrandissement x1.5 — centré, ce groupe paraissait tassé trop
        // bas par rapport à la couverture (retour device, lot 2b).
        Row(verticalAlignment = Alignment.Top) {
            // Couverture miniature — 72dp de large, ratio 0.7 (x1.5 — bloc par
            // livre jugé trop étroit en vérification device, lot 2b)
            Box(modifier = Modifier.size(width = 72.dp, height = 102.dp)) {
                BookCover(
                    crossfade = false,
                    publication = publication,
                    onClick = null,
                    onToggleFavorite = {},
                    showTitle = false,
                    showOverlays = false,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = InkToneSpacing.md),
            ) {
                Row {
                    // Témoin d'épinglage : la miniature n'a pas de surimpression,
                    // et un livre épinglé remonte en tête sans autre explication.
                    if (publication.isPinned) {
                        AppIcon(
                            AppSymbol.Pin,
                            contentDescription = stringResource(R.string.library_book_pinned_badge),
                            selected = true,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 2.dp, end = InkToneSpacing.xs).size(16.dp),
                        )
                    }
                    Text(
                        publication.title.cleanedForDisplay(),
                        style = MaterialTheme.typography.titleSmall,
                        // Deux lignes : ce mode sert la reconnaissance par le texte
                        // (UX §Bibliothèque), un titre coupé à ~20 caractères la défait.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (publication.isFavorite || publication.authors.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (publication.isFavorite) {
                            AppIcon(
                                AppSymbol.Favorite,
                                contentDescription = stringResource(R.string.library_book_favorite),
                                selected = true,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = InkToneSpacing.xs).size(16.dp),
                            )
                        }
                        Text(
                            publication.authors.cleanedAuthorsForDisplay(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (isSelected != null) {
                // À la place du ⋮, dans sa zone de 48 dp : la rangée entière porte l'appui.
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    SelectionMark(isSelected, onCover = false)
                }
            } else {
                IconButton(onClick = { showActionsSheet = true }) {
                    AppIcon(AppSymbol.MoreActions, contentDescription = stringResource(R.string.library_book_actions_for, publication.title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (progressPercent > 0) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = InkToneSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinearProgressIndicator(
                    progress = { progressPercent / 100f },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    percentText(progressPercent).resolve(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = InkToneSpacing.sm),
                )
            }
        }
    }

    if (showActionsSheet) {
        BookActionsSheet(
            publication = publication,
            onDismiss = { showActionsSheet = false },
            onToggleFavorite = onToggleFavorite,
            onTogglePin = onTogglePin,
            onSetReadingStatus = onSetReadingStatus,
            onShowDetails = { showDetailsSheet = true },
            onRequestDelete = { showDeleteConfirm = true },
        )
    }
    if (showDetailsSheet) {
        BookDetailsSheet(publication = publication, onDismiss = { showDetailsSheet = false }, onChangeLanguage = onChangeLanguage)
    }
    if (showDeleteConfirm) {
        DeleteConfirmationDialog(
            publicationTitle = publication.title,
            onConfirm = { showDeleteConfirm = false; onDelete() },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}



/**
 * Cachée par défaut (`total == 0 && !hasQueuedChunks`, l'état initial de
 * [ImportProgress]). Progression déterminée pour le lot en cours ;
 * indéterminée (`LinearProgressIndicator` sans valeur) quand d'autres
 * lots suivent mais qu'aucun n'est encore `RUNNING` — limitation
 * documentée sur [ImportProgress] (WorkManager n'expose pas la taille
 * d'un lot pas encore démarré).
 */
@Composable
private fun ImportProgressBanner(progress: ImportProgress) {
    if (!progress.isActive) return

    // Même conteneur que le résumé de fin d'import, qui lui succède à la même
    // place. Région annoncée : TalkBack suit l'avancement sans quitter la grille.
    InkToneCard(
        modifier = Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.sm, vertical = InkToneSpacing.xs),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(
            modifier = Modifier
                .padding(InkToneSpacing.md)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
        ) {
            // Un seul livre : « 0/1 » sur une barre vide paraissait figé pendant tout l'import ;
            // le compteur ne dit quelque chose qu'à partir de deux livres (audit UX 11).
            val counted = progress.total > 1
            val label = when {
                counted -> stringResource(R.string.library_import_progress, progress.current, progress.total)
                progress.total > 0 -> stringResource(R.string.library_import_running)
                progress.isRunning -> stringResource(R.string.library_import_running)
                else -> stringResource(R.string.library_import_pending)
            }
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (counted) {
                LinearProgressIndicator(
                    progress = { progress.current.toFloat() / progress.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

// PublicationCard et PublicationListRow remplacés par BookCover (Phase 1b).
// Voir BookCover.kt pour le composant unifié avec Coil, dégradé de repli,
// badge de progression et favori.

// ──── Phase 4 — États vide et erreur ────

/**
 * État bibliothèque vide, textes alignés sur la cible validée (UX
 * §Bibliothèque état vide, lot 2a.6). Texte différent si un import est
 * en cours (l'utilisateur a déjà déclenché un import, pas besoin de lui
 * redemander) — cas absent de la cible, conservé et consigné dans
 * UX_FLOW_DESIGN.md comme ajout plutôt que laissé en zone grise.
 *
 * Bibliothèque réellement vide : [InkToneFirstBookState], le même écran que
 * l'onglet Lecture. Recherche, filtre ou import en cours : [AppSymbol.Books],
 * le glyphe de l'onglet Livres en grand.
 */
@Composable
private fun EmptyState(
    hasActiveImport: Boolean,
    onImportClick: () -> Unit,
    onFindFreeBooks: () -> Unit,
    searchQuery: String = "",
    isFiltered: Boolean = false,
    onShowAllBooks: () -> Unit = {},
) {
    // Une recherche ou un filtre sans résultat n'est pas une bibliothèque
    // vide : ni le même titre, ni l'invitation à importer.
    val isSearchNoResult = searchQuery.isNotBlank() && !hasActiveImport
    val isFilterNoResult = isFiltered && !hasActiveImport && !isSearchNoResult
    if (!hasActiveImport && !isSearchNoResult && !isFilterNoResult) {
        InkToneFirstBookState(
            message = stringResource(R.string.library_empty_formats),
            onImportClick = onImportClick,
            modifier = Modifier.padding(bottom = LocalBottomBarInset.current),
            onFindFreeBooks = onFindFreeBooks,
        )
        return
    }
    InkToneEmptyState(
        icon = AppSymbol.Books,
        title = when {
            hasActiveImport -> stringResource(R.string.library_import_running)
            isSearchNoResult -> stringResource(R.string.library_empty_no_results)
            else -> stringResource(R.string.library_empty_filter)
        },
        message = when {
            hasActiveImport -> stringResource(R.string.library_empty_importing_message)
            isSearchNoResult -> stringResource(R.string.library_empty_no_match, searchQuery)
            else -> null
        },
        action = if (isFilterNoResult) {
            { Button(onClick = onShowAllBooks) { Text(stringResource(R.string.library_show_all_books)) } }
        } else {
            null
        },
    )
}

/**
 * Bannière d'erreur avec message et bouton « Réessayer ».
 * Affichée quand [LibraryUiState.errorMessage] est non-null.
 */
@Composable
private fun ErrorState(message: String, onRetry: () -> Unit, onDismiss: () -> Unit) {
    InkToneErrorState(
        message = message,
        onRetry = onRetry,
        secondaryActionLabel = stringResource(R.string.library_error_dismiss),
        onSecondaryAction = onDismiss,
    )
}

/**
 * Message du résultat d'une synchronisation manuelle. Le motif vient du type
 * d'échec, jamais du texte technique du fournisseur (audit UI P1-13).
 */
internal fun syncResultMessage(result: SyncOperationResult): UiText = when (result) {
    is SyncOperationResult.Success -> UiText(R.string.library_sync_done)
    is SyncOperationResult.Failed -> UiText(
        when (result.reason) {
            SyncFailureReason.INVALID_TOKEN -> R.string.library_sync_failed_token
            SyncFailureReason.QUOTA_EXCEEDED -> R.string.library_sync_failed_quota
            SyncFailureReason.NETWORK -> R.string.library_sync_failed_network
            SyncFailureReason.INSECURE_CONNECTION -> R.string.library_sync_failed_https
            SyncFailureReason.NOT_FOUND -> R.string.library_sync_failed_not_found
            SyncFailureReason.UNKNOWN -> R.string.library_sync_failed
        },
    )
}
