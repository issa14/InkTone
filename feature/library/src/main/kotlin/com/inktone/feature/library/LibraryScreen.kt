package com.inktone.feature.library

import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.core.designsystem.LocalBottomBarInset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.reducedMotionDuration
import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.core.designsystem.InkToneTextField
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.formatPercent
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneErrorState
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
    onNavigateToSeriesDetail: (String) -> Unit = {},
    onNavigateToTagDetail: (String) -> Unit = {},
    // Lot 19 — « Synchroniser avec le cloud » non configuré bascule vers
    // l'écran de configuration de la sync (UX §Bottom sheet 3-points).
    onOpenSync: () -> Unit = {},
    // Audit UX A3 — recherche dans le texte de tous les livres.
    onOpenTextSearch: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Aucun rafraîchissement au retour d'un autre écran : la grille et ses
    // badges de progression dérivent de deux flux Room combinés
    // (`LibraryViewModel.observePublications`) et se mettent à jour seuls. Le
    // rejeu qui vivait ici reposait `isLoading` et faisait clignoter la grille
    // entière en shimmer à chaque retour du Lecteur.

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LibraryEffect.NavigateToReader -> onNavigateToReader(effect.publicationId, effect.autoStartTts)
                is LibraryEffect.NavigateToSync -> onOpenSync()
                is LibraryEffect.RandomBookUnavailable -> scope.launch {
                    snackbarHostState.showSnackbar("Aucun livre à ouvrir")
                }
                // Audit UX B15 : rien n'indiquait qu'une synchronisation était en cours,
                // et l'échec s'affichait sans motif.
                is LibraryEffect.SyncStarted -> scope.launch {
                    snackbarHostState.showSnackbar("Synchronisation en cours…", duration = SnackbarDuration.Indefinite)
                }
                is LibraryEffect.SyncCompleted -> scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(syncResultMessage(effect.result))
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

    Scaffold(
        modifier = Modifier.nestedScroll(topBarScrollBehavior.nestedScrollConnection),
        // Messages au-dessus de la barre d'onglets, qui flotte sur le contenu.
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = LocalBottomBarInset.current)) },
        topBar = {
            LibraryTopBar(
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
                    series = state.availableSeries,
                    seriesCounts = state.seriesCounts,
                    tags = state.availableTags,
                    tagCounts = state.tagCounts,
                    onNavigateToSeriesDetail = onNavigateToSeriesDetail,
                    onNavigateToTagDetail = onNavigateToTagDetail,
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
                    message = state.errorMessage!!,
                    onRetry = { viewModel.onIntent(LibraryIntent.Refresh) },
                    onDismiss = { viewModel.onIntent(LibraryIntent.DismissError) },
                )
                state.displayedPublications.isEmpty() -> EmptyState(
                    hasActiveImport = state.importProgress.isActive,
                    onImportClick = onImportClick,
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
                    )
                }
            }
        }
    }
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

    // Pas de titre : la recherche, toujours visible en pilule, en tient lieu. Au toucher,
    // la loupe devient un retour et le champ s'élargit sur la place des actions.
    val focusManager = LocalFocusManager.current
    LaunchedEffect(isSearchActive) {
        if (!isSearchActive) focusManager.clearFocus()
    }
    val fieldEndPadding by animateDpAsState(if (isSearchActive) InkToneSpacing.md else 0.dp, label = "searchEnd")
    TopAppBar(
        title = {
            val searchColors = InkToneTextField.searchColors()
            val searchShape = InkToneTextField.searchShape
            val interactionSource = remember { MutableInteractionSource() }
            // Champ de base habillé du décor Material : le TextField impose 56 dp de haut,
            // trop massif en tête d'écran au-dessus des puces.
            BasicTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                interactionSource = interactionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = fieldEndPadding)
                    .height(SearchFieldHeight)
                    .onFocusChanged { if (it.isFocused && !isSearchActive) onSearchActiveChange(true) },
            ) { innerTextField ->
                TextFieldDefaults.DecorationBox(
                    value = searchQuery,
                    innerTextField = innerTextField,
                    enabled = true,
                    singleLine = true,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interactionSource,
                    placeholder = {
                        Text(
                            if (isSearchActive) "Titre, auteur, série, étiquette…" else "Rechercher un livre",
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Crossfade(targetState = isSearchActive, label = "searchLeading") { active ->
                            if (active) {
                                IconButton(onClick = { onSearchActiveChange(false) }) {
                                    AppIcon(AppSymbol.Back, contentDescription = "Fermer la recherche")
                                }
                            } else {
                                AppIcon(AppSymbol.Search, contentDescription = null)
                            }
                        }
                    },
                    trailingIcon = if (isSearchActive && searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                AppIcon(AppSymbol.Close, contentDescription = "Effacer")
                            }
                        }
                    } else {
                        null
                    },
                    shape = searchShape,
                    colors = searchColors,
                    contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(top = 0.dp, bottom = 0.dp),
                )
            }
        },
        actions = {
            AnimatedVisibility(
                visible = !isSearchActive,
                enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
                exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start),
            ) {
                Row {
                    // Tri, type de fichier et mise en page : le statut se filtre par
                    // les puces, « Filtrer » annonçait ce que la fenêtre ne fait pas.
                    IconButton(onClick = { showFilterDialog = true }) {
                        AppIcon(AppSymbol.Sort, contentDescription = "Affichage et tri")
                    }
                    IconButton(onClick = { showActionsSheet = true }) {
                        AppIcon(AppSymbol.MoreActions, contentDescription = "Actions")
                    }
                }
            }
        },
        // Pendant une recherche, le champ reste en place au défilement des résultats.
        scrollBehavior = if (isSearchActive) null else scrollBehavior,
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
                Text("Bibliothèque", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm).semantics { heading() })
                // Icône de document, pas la loupe de la barre : celle-ci cherche
                // titre et auteur, celle-là le texte (libellé : glossaire).
                // En tête du menu plutôt qu'en bouton flottant : on importe rarement et par lots,
                // alors qu'on ouvre un livre chaque jour. La bibliothèque vide garde son bouton.
                ActionSheetItem("Importer des livres", AppSymbol.Add) { showActionsSheet = false; onImport() }
                ActionSheetItem("Rechercher dans les livres", AppSymbol.Article) { showActionsSheet = false; onOpenTextSearch() }
                ActionSheetItem("Ouvrir un livre au hasard", AppSymbol.Reading) { showActionsSheet = false; onOpenRandomBook() }
                ActionSheetItem("Synchroniser avec le cloud", AppSymbol.Sync) { showActionsSheet = false; onSyncNow() }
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

internal fun LibraryLayoutMode.label() = when (this) {
    LibraryLayoutMode.GRID_COVERS -> "Couvertures seules"
    LibraryLayoutMode.GRID_DETAILED -> "Grille détaillée"
    LibraryLayoutMode.LIST -> "Liste"
}

internal fun LibrarySortOrder.label() = when (this) {
    LibrarySortOrder.RECENTLY_ADDED -> "Date d'import"
    LibrarySortOrder.TITLE -> "Titre"
    LibrarySortOrder.AUTHOR -> "Auteur"
    LibrarySortOrder.RECENTLY_OPENED -> "Récents"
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
) = BoxWithConstraints {
    // Au moins 3 colonnes (UX §Bibliothèque état peuplé), davantage quand la
    // largeur le permet. Nombre fixé ici plutôt que par `Adaptive` : la largeur
    // de couverture en découle, et Coil décode à cette taille exacte.
    val gridWidth = maxWidth - InkToneSpacing.sm * 2
    val gridColumns = gridColumnsFor(maxWidth)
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
                            publication = publication,
                            onClick = { onOpen(publication.id) },
                            onToggleFavorite = { onToggleFavorite(publication.id, !publication.isFavorite) },
                            showTitle = false,
                            progressPercent = progressPercent,
                            isStarted = publication.id in state.startedPublicationIds,
                            onTogglePin = { onTogglePin(publication.id, !publication.isPinned) },
                            onDelete = { onDelete(publication.id) },
                            decodeWidth = coverWidth,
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
                        onClick = { onOpen(publication.id) },
                        onToggleFavorite = { onToggleFavorite(publication.id, !publication.isFavorite) },
                        progressPercent = state.progressMap[publication.id] ?: 0,
                        isStarted = publication.id in state.startedPublicationIds,
                        onTogglePin = { onTogglePin(publication.id, !publication.isPinned) },
                        onDelete = { onDelete(publication.id) },
                        decodeWidth = coverWidth,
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
                        onClick = { onOpen(publication.id) },
                        onToggleFavorite = { onToggleFavorite(publication.id, !publication.isFavorite) },
                        progressPercent = state.progressMap[publication.id] ?: 0,
                        onTogglePin = { onTogglePin(publication.id, !publication.isPinned) },
                        onDelete = { onDelete(publication.id) },
                    )
                }
            }
        }
    }
}

private val SearchFieldHeight = 48.dp

private fun gridColumnsFor(width: Dp): Int =
    max(3, ((width - InkToneSpacing.sm * 2) / GridCellMinWidth).toInt())

private fun listColumnsFor(width: Dp): Int = if (width < MediumWidthBreakpoint) 1 else 2

/**
 * Premier chargement : la forme de la grille ou de la liste à venir plutôt
 * qu'un indicateur seul au centre. Pulsation douce, figée quand les
 * animations système sont désactivées.
 */
@Composable
private fun LibrarySkeleton(layoutMode: LibraryLayoutMode) = BoxWithConstraints(
    Modifier
        .fillMaxSize()
        .clearAndSetSemantics { contentDescription = "Chargement de la bibliothèque" },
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
        columns = GridCells.Fixed(if (isList) listColumnsFor(maxWidth) else gridColumnsFor(maxWidth)),
        contentPadding = LibraryListPadding.withBottomBarInset(),
        userScrollEnabled = false,
    ) {
        items(SkeletonItemCount) {
            if (isList) {
                Row(Modifier.padding(horizontal = InkToneSpacing.md, vertical = InkToneSpacing.sm)) {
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
    decodeWidth: Dp,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        BookCover(
            publication = publication,
            onClick = onClick,
            onToggleFavorite = onToggleFavorite,
            showTitle = false,
            progressPercent = progressPercent,
            isStarted = isStarted,
            onTogglePin = onTogglePin,
            onDelete = onDelete,
            decodeWidth = decodeWidth,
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
 * titre + auteur à droite, cœur et 3-points côte à côte à l'extrême
 * droite (pas empilés — décision affinée de la cible), barre de
 * progression pleine largeur sous la rangée. `internal` (lot 2a.4) :
 * réutilisée telle quelle par l'écran de détail Séries/Tags, pas de
 * duplication.
 */
@Composable
internal fun PublicationListRow(
    publication: Publication,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    progressPercent: Int = 0,
    onTogglePin: () -> Unit = {},
    onDelete: () -> Unit = {},
) {
    var showActionsSheet by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = InkToneSpacing.md, vertical = InkToneSpacing.sm),
    ) {
        // Alignement en haut, pas au centre : la couverture (102dp) est plus
        // haute que le bloc titre/auteur/cœur/3-points depuis
        // l'agrandissement x1.5 — centré, ce groupe paraissait tassé trop
        // bas par rapport à la couverture (retour device, lot 2b).
        Row(verticalAlignment = Alignment.Top) {
            // Couverture miniature — 72dp de large, ratio 0.7 (x1.5 — bloc par
            // livre jugé trop étroit en vérification device, lot 2b)
            Box(modifier = Modifier.size(width = 72.dp, height = 102.dp)) {
                BookCover(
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
                            contentDescription = "Épinglé",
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
                if (publication.authors.isNotEmpty()) {
                    Text(
                        publication.authors.cleanedAuthorsForDisplay(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onToggleFavorite) {
                AppIcon(AppSymbol.Favorite, selected = publication.isFavorite,
                    contentDescription = if (publication.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (publication.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { showActionsSheet = true }) {
                AppIcon(AppSymbol.MoreActions,  contentDescription = "Actions sur « ${publication.title} »", tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    formatPercent(progressPercent),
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
            onShowDetails = { showDetailsSheet = true },
            onRequestDelete = { showDeleteConfirm = true },
        )
    }
    if (showDetailsSheet) {
        BookDetailsSheet(publication = publication, onDismiss = { showDetailsSheet = false })
    }
    if (showDeleteConfirm) {
        DeleteConfirmationDialog(
            publicationTitle = publication.title,
            onConfirm = { showDeleteConfirm = false; onDelete() },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

private fun FilterMode.label() = when (this) {
    FilterMode.ALL -> "Tous"
    FilterMode.FAVORITES -> "Favoris"
    FilterMode.UNREAD -> "Non lus"
    FilterMode.IN_PROGRESS -> "En cours"
    FilterMode.READ -> "Terminés"
    FilterMode.SERIES, FilterMode.TAG, FilterMode.BY_AUTHOR -> name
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
            val label = when {
                progress.total > 0 -> "Import en cours · ${progress.current}/${progress.total}"
                progress.isRunning -> "Import en cours…"
                else -> "Import en attente…"
            }
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (progress.total > 0) {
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
 * Illustration : [AppSymbol.LibraryShelf], variante au trait fin du glyphe
 * de l'entrée « Bibliothèque » du tiroir — l'écran vide et le chemin qui y
 * mène portent le même signe, dans le poids qui convient à chacun (seul et
 * grand ici, en ligne avec d'autres icônes là-bas). Remplace l'étagère à
 * emplacements pointillés dessinée au lot 10
 * (`EmptyLibraryShelfIllustration`), qui disait la même chose en un tracé
 * propre à ce seul écran.
 */
@Composable
private fun EmptyState(
    hasActiveImport: Boolean,
    onImportClick: () -> Unit,
    searchQuery: String = "",
    isFiltered: Boolean = false,
    onShowAllBooks: () -> Unit = {},
) {
    // Une recherche ou un filtre sans résultat n'est pas une bibliothèque
    // vide : ni le même titre, ni l'invitation à importer.
    val isSearchNoResult = searchQuery.isNotBlank() && !hasActiveImport
    val isFilterNoResult = isFiltered && !hasActiveImport && !isSearchNoResult
    InkToneEmptyState(
        icon = AppSymbol.LibraryShelf,
        title = when {
            hasActiveImport -> "Import en cours…"
            isSearchNoResult -> "Aucun résultat"
            isFilterNoResult -> "Aucun livre dans ce filtre"
            else -> "Votre bibliothèque est vide"
        },
        message = when {
            hasActiveImport -> "Vos livres apparaîtront ici une fois l'import terminé."
            isSearchNoResult -> "Aucun livre ne correspond à « $searchQuery »."
            isFilterNoResult -> null
            else -> "EPUB, PDF ou TXT, depuis votre téléphone."
        },
        action = when {
            isFilterNoResult -> { { Button(onClick = onShowAllBooks) { Text("Afficher tous les livres") } } }
            !hasActiveImport && !isSearchNoResult -> { { Button(onClick = onImportClick) { Text("Importer votre premier livre") } } }
            else -> null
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
        secondaryActionLabel = "Ignorer",
        onSecondaryAction = onDismiss,
    )
}

/**
 * Message du résultat d'une synchronisation manuelle. Le motif vient du type
 * d'échec, jamais du texte technique du fournisseur (audit UI P1-13).
 */
internal fun syncResultMessage(result: SyncOperationResult): String = when (result) {
    is SyncOperationResult.Success -> "Synchronisation terminée"
    is SyncOperationResult.Failed -> when (result.reason) {
        SyncFailureReason.INVALID_TOKEN -> "Échec de la synchronisation : reconnectez votre compte."
        SyncFailureReason.QUOTA_EXCEEDED -> "Échec de la synchronisation : l'espace du compte est plein."
        SyncFailureReason.NETWORK -> "Échec de la synchronisation : serveur injoignable."
        SyncFailureReason.NOT_FOUND -> "Échec de la synchronisation : données introuvables sur le serveur."
        SyncFailureReason.UNKNOWN -> "Échec de la synchronisation"
    }
}
