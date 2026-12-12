package com.inktone.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.EntryRowGlyph
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.domain.model.Publication

/**
 * Grille des séries de la bibliothèque : une carte par saga, illustrée par sa
 * pile de couvertures, son statut et sa progression — puis, en bas, les sagas
 * à un seul tome et les noms à vérifier, en rangées compactes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesScreen(
    onNavigateToSeries: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: SeriesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SeriesEffect.NavigateToSeries -> onNavigateToSeries(effect.key)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            stringResource(R.string.library_series),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextField(
                            value = state.searchQuery,
                            onValueChange = { viewModel.onIntent(SeriesIntent.SetSearchQuery(it)) },
                            shape = InkToneTextField.searchShape,
                            colors = InkToneTextField.searchColors(),
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.library_series_search_placeholder)) },
                            singleLine = true,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.isEmpty -> InkToneEmptyState(
                    icon = AppSymbol.Books,
                    title = stringResource(R.string.library_series_empty_title),
                    message = stringResource(R.string.library_series_empty_message),
                )
                else -> SeriesContent(
                    state = state,
                    onOpenSeries = { viewModel.onIntent(SeriesIntent.OpenSeries(it)) },
                    onStatusFilter = { viewModel.onIntent(SeriesIntent.SetStatusFilter(it)) },
                    onSortMode = { viewModel.onIntent(SeriesIntent.SetSortMode(it)) },
                )
            }
        }
    }
}

@Composable
private fun SeriesContent(
    state: SeriesUiState,
    onOpenSeries: (String) -> Unit,
    onStatusFilter: (SeriesStatusFilter) -> Unit,
    onSortMode: (SeriesSortMode) -> Unit,
) = BoxWithConstraints {
    val columns = genreColumnsFor(maxWidth, LocalDensity.current.fontScale)
    val cardWidth = (maxWidth - InkToneSpacing.screenHorizontal * 2 - InkToneSpacing.md * (columns - 1)) / columns
    val coverWidth = ((cardWidth - InkToneSpacing.md * 2 - StackSpread * 2) * 0.5f).coerceAtLeast(44.dp)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(
            horizontal = InkToneSpacing.screenHorizontal,
            vertical = InkToneSpacing.sm,
        ).withBottomBarInset(),
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
            SeriesControlRow(
                statusFilter = state.statusFilter,
                sortMode = state.sortMode,
                onStatusFilter = onStatusFilter,
                onSortMode = onSortMode,
            )
        }
        if (state.isFilteredEmpty) {
            item(key = "filtered-empty", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(R.string.library_series_filtered_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = InkToneSpacing.lg),
                )
            }
        }
        items(state.grid, key = { it.key }) { summary ->
            SeriesCard(summary, coverWidth, onClick = { onOpenSeries(summary.key) })
        }
        if (state.singleVolume.isNotEmpty()) {
            item(key = "single", span = { GridItemSpan(maxLineSpan) }) {
                SeriesSection(
                    title = stringResource(R.string.library_series_single_volume_title),
                    hint = stringResource(R.string.library_series_single_volume_hint),
                    rows = state.singleVolume,
                    onOpenSeries = onOpenSeries,
                )
            }
        }
        if (state.toVerify.isNotEmpty()) {
            item(key = "verify", span = { GridItemSpan(maxLineSpan) }) {
                SeriesSection(
                    title = stringResource(R.string.library_series_to_verify_title),
                    hint = stringResource(R.string.library_series_to_verify_hint),
                    rows = state.toVerify,
                    onOpenSeries = onOpenSeries,
                )
            }
        }
    }
}

/**
 * Statut en chips à choix unique (un filtre se voit d'un coup d'œil) ; le tri,
 * qui n'est pas un filtre, passe par un menu discret sous les chips.
 */
@Composable
private fun SeriesControlRow(
    statusFilter: SeriesStatusFilter,
    sortMode: SeriesSortMode,
    onStatusFilter: (SeriesStatusFilter) -> Unit,
    onSortMode: (SeriesSortMode) -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    Column {
        Row(
            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            SeriesStatusFilter.entries.forEach { filter ->
                FilterChip(
                    selected = statusFilter == filter,
                    onClick = { onStatusFilter(filter) },
                    label = { Text(stringResource(filter.labelRes())) },
                )
            }
        }
        Box(Modifier.align(Alignment.End)) {
            TextButton(onClick = { sortMenuOpen = true }) {
                AppIcon(
                    AppSymbol.Sort,
                    contentDescription = null,
                    modifier = Modifier.padding(end = InkToneSpacing.xs).size(18.dp),
                )
                Text(stringResource(R.string.library_series_sort_label, stringResource(sortMode.labelRes())))
            }
            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                SeriesSortMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(stringResource(mode.labelRes())) },
                        onClick = {
                            sortMenuOpen = false
                            onSortMode(mode)
                        },
                        trailingIcon = if (mode == sortMode) {
                            { AppIcon(AppSymbol.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

private fun SeriesStatusFilter.labelRes(): Int = when (this) {
    SeriesStatusFilter.ALL -> R.string.library_series_chip_all
    SeriesStatusFilter.IN_PROGRESS -> R.string.library_series_chip_in_progress
    SeriesStatusFilter.NOT_STARTED -> R.string.library_series_chip_not_started
    SeriesStatusFilter.FINISHED -> R.string.library_series_chip_finished
}

private fun SeriesSortMode.labelRes(): Int = when (this) {
    SeriesSortMode.ALPHABETICAL -> R.string.library_series_chip_az
    SeriesSortMode.MOST_VOLUMES -> R.string.library_series_chip_most_volumes
    SeriesSortMode.RECENTLY_READ -> R.string.library_series_sort_recently_read
}

@Composable
private fun SeriesCard(summary: SeriesSummary, coverWidth: Dp, onClick: () -> Unit) {
    val statusText = seriesStatusText(summary.progress)
    val counterText = if (summary.progress.hasNumberedVolumes) {
        pluralStringResource(
            R.plurals.library_series_volumes_read_of,
            summary.progress.numberedCount,
            summary.progress.numberedReadCount,
            summary.progress.numberedCount,
        )
    } else {
        pluralStringResource(R.plurals.library_series_volumes_count, summary.bookCount, summary.bookCount)
    }
    val description = stringResource(R.string.library_series_card_description, summary.displayName, statusText, counterText)
    InkToneCard(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            // La pile de couvertures illustre : TalkBack n'annonce que la série,
            // son statut et sa progression, en un seul bouton.
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            },
    ) {
        Column(Modifier.padding(InkToneSpacing.md)) {
            SeriesStack(summary.covers, coverWidth)
            Text(
                summary.displayName,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = InkToneSpacing.sm),
            )
            summary.mainAuthor?.let { author ->
                Text(
                    author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SeriesStatusBadge(summary.progress)
            if (summary.progress.hasNumberedVolumes) {
                LinearProgressIndicator(
                    progress = {
                        summary.progress.numberedReadCount.toFloat() / summary.progress.numberedCount
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = InkToneSpacing.sm)
                        .height(3.dp),
                )
                Text(
                    counterText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = InkToneSpacing.xs),
                )
            }
        }
    }
}

/** Libellé du statut, partagé entre la carte (a11y) et la pastille. */
@Composable
private fun seriesStatusText(progress: SeriesProgress): String = when (progress.status) {
    SeriesSagaStatus.EN_COURS -> progress.targetedIndex
        ?.let { stringResource(R.string.library_series_status_in_progress, tomeLabel(it) ?: "") }
        ?: stringResource(R.string.library_series_status_in_progress_plain)
    SeriesSagaStatus.TERMINEE -> stringResource(R.string.library_series_status_finished)
    SeriesSagaStatus.A_DEMARRER -> stringResource(R.string.library_series_status_to_start)
}

/** Pastille de statut : un point teinté, pas de couleur qui crie. */
@Composable
private fun SeriesStatusBadge(progress: SeriesProgress) {
    val dotColor = when (progress.status) {
        SeriesSagaStatus.EN_COURS -> MaterialTheme.colorScheme.primary
        SeriesSagaStatus.TERMINEE -> MaterialTheme.colorScheme.tertiary
        SeriesSagaStatus.A_DEMARRER -> MaterialTheme.colorScheme.outline
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = InkToneSpacing.sm),
    ) {
        Box(
            Modifier
                .size(InkToneSpacing.sm)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            seriesStatusText(progress),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = InkToneSpacing.xs),
        )
    }
}

/**
 * Pile éditoriale : la couverture du tome ciblé, nette, devant deux plaques
 * teintées par la couleur de repli des couvertures suivantes. Les plaques
 * suffisent au repère de profondeur, et trois couvertures complètes par carte
 * font perdre la fluidité sur la cible Snapdragon 680 (mesuré au spike).
 */
@Composable
private fun SeriesStack(publications: List<Publication>, coverWidth: Dp, modifier: Modifier = Modifier) {
    val stack = publications.take(3)
    val coverHeight = coverWidth / 0.7f
    Box(
        modifier = modifier
            .width(coverWidth + StackSpread * 2)
            .height(coverHeight + StackSpread * 2),
    ) {
        for (depth in stack.indices.reversed()) {
            val publication = stack[depth]
            if (depth == 0) {
                BookCover(
                    publication = publication,
                    onClick = null,
                    onToggleFavorite = {},
                    modifier = Modifier.width(coverWidth),
                    showTitle = false,
                    showOverlays = false,
                    decodeWidth = coverWidth,
                    crossfade = false,
                )
            } else {
                Box(
                    Modifier
                        .width(coverWidth)
                        .height(coverHeight)
                        .offset(x = StackSpread * depth, y = StackSpread * depth)
                        .graphicsLayer {
                            alpha = if (depth == 1) 0.65f else 0.38f
                            rotationZ = if (depth == 1) 1.5f else 2.5f
                        }
                        .clip(RoundedCornerShape(6.dp))
                        .background(coverPlaceholderColor(publication.title)),
                )
            }
        }
    }
}

@Composable
private fun SeriesSection(
    title: String,
    hint: String,
    rows: List<SeriesSummary>,
    onOpenSeries: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = InkToneSpacing.md)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            hint,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InkToneCard(Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm)) {
            rows.forEachIndexed { index, summary ->
                if (index > 0) {
                    HorizontalDivider(Modifier.padding(horizontal = InkToneSpacing.lg))
                }
                SeriesRow(summary, onClick = { onOpenSeries(summary.key) })
            }
        }
    }
}

@Composable
private fun SeriesRow(summary: SeriesSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(summary.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            summary.mainAuthor?.let { author ->
                Text(
                    author,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            pluralStringResource(R.plurals.library_series_volumes_count, summary.volumeCount, summary.volumeCount),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EntryRowGlyph(AppSymbol.ChevronRight)
    }
}

private val StackSpread = InkToneSpacing.sm
