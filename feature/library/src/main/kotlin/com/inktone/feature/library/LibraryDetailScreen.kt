package com.inktone.feature.library

import com.inktone.core.designsystem.InkToneProgressBar
import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR

/**
 * Écran de détail Séries/Genres/Étiquettes (UX §Menu déroulant du titre, écran de
 * détail partagé) — un seul écran pour les trois catégories, lot 2a.4.
 * Icônes conservées : recherche et filtre uniquement, ni 3-points ni
 * hamburger (on n'est plus au niveau racine de la Bibliothèque).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryDetailScreen(
    category: LibraryDetailCategory,
    value: String,
    onNavigateToReader: (String) -> Unit,
    onBack: () -> Unit,
    onEditMetadata: (String) -> Unit = {},
    viewModel: LibraryDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(category, value) {
        viewModel.onIntent(LibraryDetailIntent.Load(category, value))
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LibraryDetailEffect.NavigateToReader -> onNavigateToReader(effect.publicationId)
            }
        }
    }

    // La clé d'une série peut disparaître pendant qu'on la consulte (dernier livre supprimé,
    // recalcul après import) : revenir à la liste des séries plutôt qu'afficher une liste vide.
    LaunchedEffect(state.isLoading, state.publications.isEmpty()) {
        // publications, pas displayedPublications : une recherche sans résultat ne doit pas
        // fermer l'écran, une série dont tous les livres ont disparu, si.
        if (!state.isLoading && state.publications.isEmpty()) onBack()
    }

    var showFilterDialog by remember { mutableStateOf(false) }
    var showDeleteSelection by remember { mutableStateOf(false) }
    var showRenameTag by remember { mutableStateOf(false) }
    var showDeleteTag by remember { mutableStateOf(false) }

    // Le retour système ferme la recherche avant de quitter l'écran.
    BackHandler(enabled = state.isSearchActive) {
        viewModel.onIntent(LibraryDetailIntent.SetSearchActive(false))
    }
    // Après celui de la recherche : en sélection, le retour en sort d'abord.
    BackHandler(enabled = state.isSelecting) { viewModel.onIntent(LibraryDetailIntent.ClearSelection) }
    if (showDeleteSelection) {
        val selection = state.selectedPublications
        if (selection.isEmpty()) {
            showDeleteSelection = false
        } else {
            DeleteSelectionDialog(
                books = selection,
                onConfirm = { showDeleteSelection = false; viewModel.onIntent(LibraryDetailIntent.DeleteSelection) },
                onDismiss = { showDeleteSelection = false },
            )
        }
    }

    val topBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

    Scaffold(
        topBar = {
            if (state.isSelecting) {
                val selection = state.selectedPublications
                SelectionTopBar(
                    count = state.selectedIds.size,
                    allSelected = state.selectedIds.size == state.displayedPublications.size,
                    allFavorite = selection.all { it.isFavorite },
                    allPinned = selection.all { it.isPinned },
                    allRead = selection.all { it.finishedAt != null },
                    onClose = { viewModel.onIntent(LibraryDetailIntent.ClearSelection) },
                    onToggleAll = { viewModel.onIntent(LibraryDetailIntent.ToggleSelectAll) },
                    onToggleFavorite = { viewModel.onIntent(LibraryDetailIntent.ToggleSelectionFavorite) },
                    onTogglePin = { viewModel.onIntent(LibraryDetailIntent.ToggleSelectionPin) },
                    onToggleRead = { viewModel.onIntent(LibraryDetailIntent.ToggleSelectionRead) },
                    onEditTags = { viewModel.onIntent(LibraryDetailIntent.OpenSelectionTagEditor) },
                    onDelete = { showDeleteSelection = true },
                    scrollBehavior = topBarScrollBehavior,
                    onEditGenres = if (state.category == LibraryDetailCategory.GENRE) {
                        { viewModel.onIntent(LibraryDetailIntent.OpenSelectionGenreEditor) }
                    } else {
                        null
                    },
                )
            } else if (state.isSearchActive) {
                val searchFocusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    if (state.searchQuery.isEmpty()) searchFocusRequester.requestFocus()
                }
                TopAppBar(
                    title = {
                        TextField(
                            shape = InkToneTextField.searchShape,
                            colors = InkToneTextField.searchColors(),
                            value = state.searchQuery,
                            onValueChange = { viewModel.onIntent(LibraryDetailIntent.SetSearchQuery(it)) },
                            modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                            placeholder = { Text(stringResource(R.string.library_detail_search_placeholder)) },
                            leadingIcon = { AppIcon(AppSymbol.Search, contentDescription = null, tint = InkToneTextField.searchIconTint) },
                            singleLine = true,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.onIntent(LibraryDetailIntent.SetSearchActive(false)) }) {
                            AppIcon(AppSymbol.Back, contentDescription = stringResource(R.string.library_detail_close))
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                stringResource(
                                    when (category) {
                                        LibraryDetailCategory.SERIES -> R.string.library_detail_series
                                        LibraryDetailCategory.GENRE -> R.string.library_detail_genre
                                        LibraryDetailCategory.TAG -> R.string.library_detail_tag
                                    },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                when (category) {
                                    // La route transporte la clé canonique : l'écran affiche le
                                    // libellé retenu par le regroupement, jamais la clé brute.
                                    LibraryDetailCategory.GENRE -> stringResource(genreLabelRes(value))
                                    LibraryDetailCategory.SERIES -> state.seriesDisplayName ?: value
                                    // Après un renommage, la route garde l'ancien nom : l'état porte le nouveau.
                                    LibraryDetailCategory.TAG -> state.value.ifEmpty { value }
                                },
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.onIntent(LibraryDetailIntent.SetSearchActive(true)) }) {
                            AppIcon(AppSymbol.Search, contentDescription = stringResource(R.string.library_search))
                        }
                        // Une série se lit dans l'ordre de ses tomes : ni tri ni filtre de format.
                        if (category != LibraryDetailCategory.SERIES) {
                            IconButton(onClick = { showFilterDialog = true }) {
                                AppIcon(AppSymbol.Filter, contentDescription = stringResource(R.string.library_filter))
                            }
                        }
                        if (category == LibraryDetailCategory.TAG) {
                            TagMenuButton(onRename = { showRenameTag = true }, onDelete = { showDeleteTag = true })
                        }
                    },
                    colors = inkToneTopAppBarColors(),
                )
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            // Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, M3) : avant le fix,
            // une série/genre sans livre ou pendant le chargement affichait
            // un écran blanc sans message ni spinner.
            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.displayedPublications.isEmpty() -> InkToneEmptyState(
                    icon = AppSymbol.Books,
                    title = stringResource(R.string.library_detail_empty),
                )
                else -> {
                    val showSeriesHeader = state.category == LibraryDetailCategory.SERIES &&
                        state.searchQuery.isBlank() && !state.isSelecting
                    val browsingSeries = state.seriesRows.isNotEmpty()
                    val rows = if (browsingSeries) {
                        state.seriesRows
                    } else {
                        state.displayedPublications.map { SeriesDetailRow.Volume(it.id) }
                    }
                    val byId = remember(state.displayedPublications) {
                        state.displayedPublications.associateBy { it.id }
                    }
                    val listState = rememberLazyListState()
                    ScrollToTopOnNewQuery(state.searchQuery) { listState.requestScrollToItem(0) }
                    LazyColumn(state = listState, contentPadding = PaddingValues(InkToneSpacing.sm).withBottomBarInset()) {
                        if (showSeriesHeader) {
                            item(key = "series-header") {
                                SeriesDetailHeader(
                                    state = state,
                                    onOpen = { id -> viewModel.onIntent(LibraryDetailIntent.OpenPublication(id)) },
                                )
                            }
                        }
                        items(rows, key = { row ->
                            when (row) {
                                is SeriesDetailRow.Volume -> "volume-${row.id}"
                                is SeriesDetailRow.MissingTomes -> "missing-${row.from}"
                                SeriesDetailRow.UnnumberedHeader -> "unnumbered-header"
                            }
                        }) { row ->
                            when (row) {
                                is SeriesDetailRow.Volume -> {
                                    val publication = byId[row.id] ?: return@items
                                    val tap: (String) -> Unit = if (state.isSelecting) {
                                        { id -> viewModel.onIntent(LibraryDetailIntent.ToggleSelection(id)) }
                                    } else {
                                        { id -> viewModel.onIntent(LibraryDetailIntent.OpenPublication(id)) }
                                    }
                                    PublicationListRow(
                                        publication = publication,
                                        onClick = { tap(publication.id) },
                                        onToggleFavorite = {
                                            viewModel.onIntent(LibraryDetailIntent.ToggleFavorite(publication.id, !publication.isFavorite))
                                        },
                                        progressPercent = state.progressMap[publication.id] ?: 0,
                                        onTogglePin = {
                                            viewModel.onIntent(LibraryDetailIntent.TogglePin(publication.id, !publication.isPinned))
                                        },
                                        onDelete = { viewModel.onIntent(LibraryDetailIntent.DeletePublication(publication.id)) },
                                        onSetReadingStatus = { isRead ->
                                            viewModel.onIntent(LibraryDetailIntent.SetReadingStatus(publication.id, isRead))
                                        },
                                        onLongClick = { viewModel.onIntent(LibraryDetailIntent.ToggleSelection(publication.id)) },
                                        isSelected = if (state.isSelecting) publication.id in state.selectedIds else null,
                                        onEditMetadata = { onEditMetadata(publication.id) },
                                        isRead = state.category == LibraryDetailCategory.SERIES && publication.finishedAt != null,
                                        onEditTags = { viewModel.onIntent(LibraryDetailIntent.OpenTagEditor(publication.id)) },
                                        onEditGenres = if (state.category == LibraryDetailCategory.GENRE) {
                                            { viewModel.onIntent(LibraryDetailIntent.OpenGenreEditor(publication.id)) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                                is SeriesDetailRow.MissingTomes -> MissingTomesRow(row.from, row.to)
                                SeriesDetailRow.UnnumberedHeader -> UnnumberedVolumeHeader()
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterDialog) {
        LibraryFilterDialog(
            sortOrder = state.sortOrder,
            onSortOrderChange = { viewModel.onIntent(LibraryDetailIntent.SetSortOrder(it)) },
            selectedFormats = state.selectedFormats,
            onToggleFormat = { viewModel.onIntent(LibraryDetailIntent.ToggleFileFormat(it)) },
            onClearFormats = { viewModel.onIntent(LibraryDetailIntent.ClearFileFormats) },
            onDismiss = { showFilterDialog = false },
            showStatusFilter = false,
            showLayoutSection = false,
        )
    }

    state.tagEditor?.let { editor ->
        TagEditorSheet(
            state = editor,
            onSetTag = { name, tagged -> viewModel.onIntent(LibraryDetailIntent.SetTag(name, tagged)) },
            onDismiss = { viewModel.onIntent(LibraryDetailIntent.CloseTagEditor) },
        )
    }
    state.genreEditor?.let { editor ->
        GenreEditorSheet(
            state = editor,
            onSetGenre = { genre, chosen -> viewModel.onIntent(LibraryDetailIntent.SetGenre(genre, chosen)) },
            onRestoreDeduced = { viewModel.onIntent(LibraryDetailIntent.RestoreDeducedGenres) },
            onDismiss = { viewModel.onIntent(LibraryDetailIntent.CloseGenreEditor) },
        )
    }
    if (showRenameTag) {
        RenameTagDialog(
            current = state.value,
            libraryTags = state.libraryTags,
            onConfirm = { name -> showRenameTag = false; viewModel.onIntent(LibraryDetailIntent.RenameTag(name)) },
            onDismiss = { showRenameTag = false },
        )
    }
    if (showDeleteTag) {
        DeleteTagDialog(
            name = state.value,
            bookCount = state.publications.size,
            onConfirm = { showDeleteTag = false; viewModel.onIntent(LibraryDetailIntent.DeleteTag) },
            onDismiss = { showDeleteTag = false },
        )
    }
}

/**
 * En-tête éditorial du détail d'une série : la couverture de référence (le
 * tome ciblé, la même que la carte de la grille), le résumé de progression et
 * un CTA unique — Continuer, Commencer ou Relire, toujours vers un tome précis.
 */
@Composable
private fun SeriesDetailHeader(state: LibraryDetailUiState, onOpen: (String) -> Unit) {
    val progress = state.seriesProgress ?: return
    val target = progress.targetedPublicationId?.let { id -> state.publications.firstOrNull { it.id == id } }
    val ctaLabel = when (progress.status) {
        SeriesSagaStatus.TERMINEE -> progress.targetedIndex
            ?.let { stringResource(R.string.library_detail_reread, tomeLabel(it) ?: "") }
            ?: stringResource(R.string.library_detail_reread_plain)
        SeriesSagaStatus.A_DEMARRER -> progress.targetedIndex
            ?.let { stringResource(R.string.library_detail_start, tomeLabel(it) ?: "") }
            ?: stringResource(R.string.library_detail_start_plain)
        SeriesSagaStatus.EN_COURS -> progress.targetedIndex
            ?.let { stringResource(R.string.library_detail_continue, tomeLabel(it) ?: "") }
            ?: stringResource(R.string.library_detail_continue_plain)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = InkToneSpacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (target != null) {
                BookCover(
                    publication = target,
                    onClick = null,
                    onToggleFavorite = {},
                    modifier = Modifier.width(HeaderCoverWidth),
                    showTitle = false,
                    showOverlays = false,
                    decodeWidth = HeaderCoverWidth,
                    shelf = true,
                    bookFinish = true,
                )
            }
            // Le nom de la série est déjà dans la barre du haut : l'en-tête ne le répète pas.
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = InkToneSpacing.md),
            ) {
                state.seriesMainAuthor?.let { author ->
                    Text(
                        author,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress.hasNumberedVolumes) {
                    Text(
                        pluralStringResource(
                            R.plurals.library_detail_volumes_finished,
                            progress.numberedCount,
                            progress.numberedReadCount,
                            progress.numberedCount,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = InkToneSpacing.xs),
                    )
                    InkToneProgressBar(
                        progress = { progress.numberedReadCount.toFloat() / progress.numberedCount },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = InkToneSpacing.sm)
                            .height(3.dp),
                    )
                } else {
                    Text(
                        pluralStringResource(R.plurals.genres_book_count, state.publications.size, state.publications.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = InkToneSpacing.xs),
                    )
                }
            }
        }
        Button(
            onClick = { target?.let { onOpen(it.id) } },
            enabled = target != null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = InkToneSpacing.md),
        ) {
            Text(ctaLabel)
        }
    }
}

/** Intercalaire discret : des tomes attendus manquent, le tri n'est pas fautif. */
@Composable
private fun MissingTomesRow(from: Int, to: Int) {
    Text(
        if (from == to) {
            stringResource(R.string.library_detail_missing_volume, from)
        } else {
            stringResource(R.string.library_detail_missing_volumes, from, to)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = InkToneSpacing.md, top = InkToneSpacing.sm, bottom = InkToneSpacing.sm),
    )
}

/** Séparateur calme avant les tomes sans numéro, regroupés en fin de liste. */
@Composable
private fun UnnumberedVolumeHeader() {
    Column(Modifier.fillMaxWidth().padding(vertical = InkToneSpacing.sm)) {
        HorizontalDivider(Modifier.padding(horizontal = InkToneSpacing.md))
        Text(
            stringResource(R.string.library_detail_unnumbered_header),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = InkToneSpacing.md, top = InkToneSpacing.sm),
        )
    }
}

private val HeaderCoverWidth = 64.dp
