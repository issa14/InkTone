package com.inktone.feature.library

import androidx.compose.foundation.layout.PaddingValues
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.domain.model.excerptForDisplay
import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.core.designsystem.annotationMarkerColor

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.rememberAppHaptics
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.positionText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.LibraryItem
import com.inktone.domain.model.LibraryItemFilter
import com.inktone.domain.model.LibraryItemSortOrder
import com.inktone.domain.model.LibraryItemType
import com.inktone.domain.valueobject.isFixedPage

/**
 * Lot 4, tâche 4.6 — reconstruction complète de l'écran (remplace
 * `GlobalBookmarksScreen`, qui n'affichait que les signets alors que le
 * titre promettait aussi les notes — voir `LOT_4_MARQUE_PAGES_NOTES.md`).
 * Scaffold propre (pas `BackScaffold`, trop rigide pour la recherche
 * repliable et le menu de tri de la cible).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryItemsScreen(
    onNavigateToReader: (publicationId: String, resourceHref: String, chapterIndex: Int, charOffset: Int) -> Unit,
    onOpenFreeNote: (noteId: String?) -> Unit = {},
    viewModel: LibraryItemsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is LibraryItemsEffect.NavigateToReader ->
                    onNavigateToReader(effect.publicationId, effect.resourceHref, effect.chapterIndex, effect.charOffset)
                is LibraryItemsEffect.OpenFreeNote ->
                    onOpenFreeNote(effect.noteId)
            }
        }
    }

    // Le retour système ferme la recherche au lieu de quitter l'écran.
    BackHandler(enabled = state.isSearchExpanded) {
        viewModel.onIntent(LibraryItemsIntent.ToggleSearchExpanded)
    }

    Scaffold(
        topBar = {
            SearchPillTopBar(
                query = state.searchQuery,
                onQueryChange = { viewModel.onIntent(LibraryItemsIntent.SetSearchQuery(it)) },
                isActive = state.isSearchExpanded,
                onActiveChange = { active ->
                    if (active != state.isSearchExpanded) viewModel.onIntent(LibraryItemsIntent.ToggleSearchExpanded)
                },
                restPlaceholder = stringResource(R.string.notes_search_rest),
                activePlaceholder = stringResource(R.string.notes_search_active),
                actions = {
                    SortMenuButton(
                        sortOrder = state.sortOrder,
                        onSortOrderSelected = { viewModel.onIntent(LibraryItemsIntent.SetSortOrder(it)) },
                    )
                },
                colors = inkToneTopAppBarColors(),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { viewModel.onIntent(LibraryItemsIntent.CreateFreeNote) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(bottom = LocalBottomBarInset.current),
            ) {
                AppIcon(AppSymbol.Add, contentDescription = stringResource(R.string.free_note_create))
            }
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            SlidingFilterRow(
                options = ItemFilters.map { (filter, label) -> filter to stringResource(label) },
                selected = state.filter,
                onSelect = { viewModel.onIntent(LibraryItemsIntent.SetFilter(it)) },
            )

            when {
                // Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, M5) : l'écran
                // s'ouvrait BLANC pendant le chargement (isLoading -> Unit) ;
                // la première émission Room peut prendre un instant.
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.items.isEmpty() -> LibraryItemsEmptyState(
                    isFiltered = state.searchQuery.isNotBlank() || state.filter != LibraryItemFilter.ALL,
                )
                else -> {
                    val listState = rememberLazyListState()

                    // AUDIT_REACTIVITE_UX §6.1 — la requête est bornée
                    // (LibraryItemsViewModel.visibleLimit) ; ce déclencheur
                    // relève la borne quand le dernier élément visible
                    // approche du bas, même patron que la pagination OPDS
                    // (OpdsFeedScreen.FeedGrid).
                    LaunchedEffect(listState, state.items.size, state.canLoadMore) {
                        if (!state.canLoadMore) return@LaunchedEffect
                        snapshotFlow {
                            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                            last >= listState.layoutInfo.totalItemsCount - 5
                        }.collect { nearEnd ->
                            if (nearEnd) viewModel.onIntent(LibraryItemsIntent.LoadMore)
                        }
                    }

                    LazyColumn(
                        Modifier.fillMaxSize().padding(horizontal = InkToneSpacing.lg),
                        state = listState,
                        // La dernière note remonte au-dessus de la barre d'onglets, qui flotte dessus.
                        contentPadding = PaddingValues(bottom = LocalBottomBarInset.current),
                    ) {
                        // Tri alphabétique : regroupées par livre sous un en-tête. Tri par date : un fil
                        // chronologique sans en-têtes, où un livre reviendrait sinon à chaque alternance ;
                        // chaque ligne porte alors son livre.
                        val groupedByBook = state.sortOrder == LibraryItemSortOrder.ALPHABETICAL
                        state.items.forEachIndexed { index, item ->
                            if (groupedByBook && (index == 0 || state.items[index - 1].publicationId != item.publicationId)) {
                                item(key = "header:${item.id}", contentType = "header") {
                                    BookHeader(
                                        title = when {
                                            item.type == LibraryItemType.FREE_NOTE && item.publicationId == null ->
                                                stringResource(R.string.notes_free_notebook_header)
                                            else -> item.publicationTitle?.cleanedForDisplay()
                                                ?: stringResource(R.string.notes_deleted_book)
                                        },
                                        isFirst = index == 0,
                                    )
                                }
                            }
                            item(key = item.id, contentType = "entry") {
                                LibraryItemRow(
                                item = item,
                                showsBook = !groupedByBook,
                                onClick = { viewModel.onIntent(LibraryItemsIntent.OpenItem(item)) },
                                onTogglePin = { viewModel.onIntent(LibraryItemsIntent.TogglePin(item)) },
                                onRequestDelete = { viewModel.onIntent(LibraryItemsIntent.RequestDelete(item)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    state.pendingDelete?.let { item ->
        DeleteLibraryItemDialog(
            item = item,
            onConfirm = { viewModel.onIntent(LibraryItemsIntent.ConfirmDelete) },
            onDismiss = { viewModel.onIntent(LibraryItemsIntent.CancelDelete) },
        )
    }
}

/**
 * État vide, structuré (retour Issa, vérification device) : plus de
 * texte flottant seul au centre — icône + titre en gras + sous-titre
 * explicatif, même patron que l'état vide de la Bibliothèque.
 */
@Composable
private fun LibraryItemsEmptyState(isFiltered: Boolean) {
    InkToneEmptyState(
        icon = AppSymbol.Bookmark,
        title = stringResource(if (isFiltered) R.string.notes_empty_filtered_title else R.string.notes_empty_title),
        message = stringResource(if (isFiltered) R.string.notes_empty_filtered_message else R.string.notes_empty_message),
    )
}

private val ItemFilters = listOf(
    LibraryItemFilter.ALL to R.string.notes_filter_all,
    LibraryItemFilter.BOOKMARK to R.string.notes_filter_bookmarks,
    LibraryItemFilter.HIGHLIGHT to R.string.notes_filter_highlights,
    LibraryItemFilter.NOTE to R.string.notes_filter_notes,
    LibraryItemFilter.FREE_NOTE to R.string.notes_filter_free,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortMenuButton(sortOrder: LibraryItemSortOrder, onSortOrderSelected: (LibraryItemSortOrder) -> Unit) {
    var isMenuExpanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isMenuExpanded = true }) {
            AppIcon(AppSymbol.Sort, contentDescription = stringResource(R.string.notes_sort))
        }
        DropdownMenu(expanded = isMenuExpanded, onDismissRequest = { isMenuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.notes_sort_chronological)) },
                onClick = { onSortOrderSelected(LibraryItemSortOrder.CHRONOLOGICAL); isMenuExpanded = false },
                trailingIcon = { if (sortOrder == LibraryItemSortOrder.CHRONOLOGICAL) AppIcon(AppSymbol.Success,  contentDescription = null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.notes_sort_alphabetical)) },
                onClick = { onSortOrderSelected(LibraryItemSortOrder.ALPHABETICAL); isMenuExpanded = false },
                trailingIcon = { if (sortOrder == LibraryItemSortOrder.ALPHABETICAL) AppIcon(AppSymbol.Success,  contentDescription = null) },
            )
        }
    }
}

/**
 * Balayage puis confirmation (tâche 4.6) : `confirmValueChange` demande
 * toujours la confirmation et renvoie `false`, donc la carte revient
 * visuellement à sa place — la suppression n'a jamais lieu au geste
 * seul, uniquement après acceptation du dialogue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryItemRow(
    item: LibraryItem,
    showsBook: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState(
        // Course franche plutôt que les 56 dp par défaut : un pouce qui fait défiler la
        // liste un peu en diagonale ne doit pas ouvrir la confirmation.
        positionalThreshold = { totalDistance -> totalDistance * DeleteSwipeThreshold },
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onRequestDelete()
            false
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        // Vers la gauche seulement, comme la corbeille placée à droite : un glissement
        // vers la droite, souvent fortuit en faisant défiler, ne propose plus de supprimer.
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Transparent au repos : seul le balayage révèle la suppression.
            val backgroundColor = if (dismissState.targetValue == SwipeToDismissBoxValue.Settled) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .background(backgroundColor)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                AppIcon(AppSymbol.Delete,  contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) {
        val haptics = rememberAppHaptics()
        val pinLabel = stringResource(if (item.isPinned) R.string.book_unpin else R.string.book_pin)
        val deleteLabel = stringResource(R.string.notes_delete)
        // Sans carte : un trait vertical, dans la couleur du surlignage, marque le passage ;
        // le livre est porté par l'en-tête du groupe, ou par la ligne dans le fil chronologique.
        // Fond opaque pour couvrir le balayage.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                // Épingler est une action rare : elle passe en appui long
                // plutôt que d'occuper un bouton de 48 dp sur CHAQUE ligne.
                // Le retour haptique remplace l'affordance visuelle disparue
                // — sans lui, rien ne confirmerait que l'appui a pris.
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { haptics.tick(); onTogglePin() },
                )
                // Épingler (appui long) et supprimer (balayage) n'avaient
                // aucun équivalent pour TalkBack : deux actions nommées.
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(pinLabel) { onTogglePin(); true },
                        CustomAccessibilityAction(deleteLabel) { onRequestDelete(); true },
                    )
                }
                .height(IntrinsicSize.Min)
                .padding(vertical = EntryVerticalPadding),
        ) {
            Box(
                Modifier
                    .width(QuoteBarWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(colorFor(item) ?: MaterialTheme.colorScheme.outlineVariant),
            )
            Column(Modifier.weight(1f).padding(start = InkToneSpacing.md)) {
                item.excerpt?.let { excerpt ->
                    Text(
                        excerpt.excerptForDisplay(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.note?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        note,
                        style = if (item.type == LibraryItemType.FREE_NOTE) {
                            MaterialTheme.typography.bodySmall
                        } else {
                            MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic)
                        },
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                // Type (glyphe monochrome), chapitre et date sur une ligne discrète.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = InkToneSpacing.xs),
                ) {
                    AppIcon(
                        iconFor(item),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    // Titre du chapitre d'après le sommaire, sinon son rang ; il cède la place
                    // à la date, toujours entière.
                    val locator = item.startLocator
                    val placeLabel = when {
                        item.type == LibraryItemType.FREE_NOTE -> stringResource(R.string.notes_free_label)
                        item.chapterTitle != null -> item.chapterTitle!!
                        locator != null -> positionText(locator.isFixedPage, locator.chapterIndex).resolve()
                        else -> ""
                    }
                    val bookLabel = when {
                        !showsBook || item.publicationId == null -> null
                        else -> item.publicationTitle?.cleanedForDisplay() ?: stringResource(R.string.notes_deleted_book)
                    }
                    val subtitleLabel = listOfNotNull(bookLabel, placeLabel.ifEmpty { null }).joinToString(" · ")
                    Text(
                        subtitleLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp).weight(1f, fill = false),
                    )
                    Text(
                        stringResource(R.string.notes_entry_date, UiText.Date(item.activityAt, "yMMMd").resolve()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            // L'AFFORDANCE disparaît, pas l'ÉTAT : sans ce témoin, rien
            // ne distinguerait plus une ligne épinglée d'une autre, et
            // l'appui long deviendrait une bascule à l'aveugle.
            if (item.isPinned) {
                AppIcon(
                    AppSymbol.Pin,
                    selected = true,
                    contentDescription = stringResource(R.string.library_book_pinned_badge),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = InkToneSpacing.sm).size(16.dp),
                )
            }
        }
    }
}

/** Titre du livre en tête de ses signets et notes, même style que « Récemment ouverts ». */
@Composable
private fun BookHeader(title: String, isFirst: Boolean) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (isFirst) InkToneSpacing.sm else InkToneSpacing.xl, bottom = InkToneSpacing.xs)
            .semantics { heading() },
    )
}

private val QuoteBarWidth = 3.dp
private const val DeleteSwipeThreshold = 0.4f
private val EntryVerticalPadding = 10.dp

private fun iconFor(item: LibraryItem) = when (item.type) {
    LibraryItemType.BOOKMARK -> AppSymbol.Bookmark
    LibraryItemType.HIGHLIGHT -> AppSymbol.Highlight
    LibraryItemType.NOTE -> AppSymbol.Note
    LibraryItemType.FREE_NOTE -> AppSymbol.Article
}

private fun colorFor(item: LibraryItem): Color? = item.color?.let { annotationMarkerColor(it.argb) }

@Composable
private fun DeleteLibraryItemDialog(item: LibraryItem, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val title = when (item.type) {
        LibraryItemType.BOOKMARK -> R.string.notes_delete_bookmark_title
        LibraryItemType.HIGHLIGHT -> R.string.notes_delete_highlight_title
        LibraryItemType.NOTE -> R.string.notes_delete_note_title
        LibraryItemType.FREE_NOTE -> R.string.notes_delete_free_note_title
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { Text(stringResource(R.string.notes_delete_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.notes_delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) } },
    )
}
