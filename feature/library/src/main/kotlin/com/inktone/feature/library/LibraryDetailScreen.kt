package com.inktone.feature.library

import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR

/**
 * Écran de détail Séries/Genres (UX §Menu déroulant du titre, écran de
 * détail partagé) — un seul écran pour les deux catégories, lot 2a.4.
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
                    onDelete = { showDeleteSelection = true },
                    scrollBehavior = topBarScrollBehavior,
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
                                stringResource(if (category == LibraryDetailCategory.SERIES) R.string.library_detail_series else R.string.library_detail_genre),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                when (category) {
                                    // La route transporte la clé canonique : l'écran affiche le
                                    // libellé retenu par le regroupement, jamais la clé brute.
                                    LibraryDetailCategory.GENRE -> stringResource(genreLabelRes(value))
                                    LibraryDetailCategory.SERIES -> state.seriesDisplayName ?: value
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
                        IconButton(onClick = { showFilterDialog = true }) {
                            AppIcon(AppSymbol.Filter, contentDescription = stringResource(R.string.library_filter))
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
                else -> LazyColumn(contentPadding = PaddingValues(InkToneSpacing.sm).withBottomBarInset()) {
                    items(state.displayedPublications, key = { it.id }) { publication ->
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
                            onChangeLanguage = { viewModel.onIntent(LibraryDetailIntent.ChangeLanguage(publication.id, it)) },
                            onLongClick = { viewModel.onIntent(LibraryDetailIntent.ToggleSelection(publication.id)) },
                            isSelected = if (state.isSelecting) publication.id in state.selectedIds else null,
                            onEditMetadata = { onEditMetadata(publication.id) },
                        )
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
            showVolumeSort = category == LibraryDetailCategory.SERIES,
        )
    }
}
