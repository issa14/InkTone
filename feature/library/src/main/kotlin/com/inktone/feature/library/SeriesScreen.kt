package com.inktone.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.luminance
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
import com.inktone.core.designsystem.InkToneProgressBar
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.EntryRowGlyph
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.cardContainer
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
                            // Même habillage que la pilule de Livres et Notes.
                            colors = InkToneTextField.searchColors(containerColor = MaterialTheme.colorScheme.cardContainer),
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.library_series_search_placeholder)) },
                            leadingIcon = {
                                val colorScheme = MaterialTheme.colorScheme
                                AppIcon(
                                    AppSymbol.Search,
                                    contentDescription = null,
                                    tint = if (colorScheme.background.luminance() >= 0.5f) colorScheme.primary else colorScheme.onSurfaceVariant,
                                )
                            },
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
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            // Fixe sous la barre, comme dans Livres : le filtre actif reste visible au défilement.
            if (!state.isLoading && !state.isEmpty) {
                SeriesControlRow(
                    state = state,
                    onStatusFilter = { viewModel.onIntent(SeriesIntent.SetStatusFilter(it)) },
                    onSortMode = { viewModel.onIntent(SeriesIntent.SetSortMode(it)) },
                )
            }
            Box(Modifier.weight(1f)) {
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
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesContent(
    state: SeriesUiState,
    onOpenSeries: (String) -> Unit,
) = BoxWithConstraints {
    val columns = genreColumnsFor(maxWidth, LocalDensity.current.fontScale)
    val cardWidth = (maxWidth - InkToneSpacing.screenHorizontal * 2 - InkToneSpacing.md * (columns - 1)) / columns
    val stackRoom = cardWidth - InkToneSpacing.md * 2 - StackSpread * 2
    val coverWidth = (stackRoom * StackCoverFraction).coerceIn(44.dp, stackRoom)
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(
            horizontal = InkToneSpacing.screenHorizontal,
            vertical = InkToneSpacing.sm,
        ).withBottomBarInset(),
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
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
 * Même rangée que les filtres de Livres ([SlidingFilterRow]) : statuts à choix
 * unique avec leur compte, puis, après le séparateur, le tri, qui n'est pas un
 * filtre et ouvre un menu — comme Séries et Genres y ouvrent un écran.
 */
@Composable
private fun SeriesControlRow(
    state: SeriesUiState,
    onStatusFilter: (SeriesStatusFilter) -> Unit,
    onSortMode: (SeriesSortMode) -> Unit,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    SlidingFilterRow(
        options = SeriesStatusFilter.entries.map { it to stringResource(it.labelRes()) },
        selected = state.statusFilter,
        onSelect = onStatusFilter,
        // Les comptes portent sur toutes les séries : pendant une recherche, ils seraient faux.
        countOf = { filter -> state.statusCounts[filter].takeIf { state.searchQuery.isBlank() } },
    ) {
        Box(
            Modifier
                .padding(horizontal = InkToneSpacing.sm)
                .size(width = 1.dp, height = 20.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Box {
            GroupPill(
                stringResource(R.string.library_series_sort_label, stringResource(state.sortMode.labelRes())),
                AppSymbol.ArrowDropDown,
                onClick = { sortMenuOpen = true },
            )
            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                SeriesSortMode.entries.forEach { mode ->
                    DropdownMenuItem(
                        text = { Text(stringResource(mode.labelRes())) },
                        onClick = {
                            sortMenuOpen = false
                            onSortMode(mode)
                        },
                        trailingIcon = if (mode == state.sortMode) {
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
        // Hauteurs réservées (titre sur deux lignes, auteur, pied fixe) : toutes
        // les cartes ont la même hauteur et les rangées de la grille s'alignent.
        // La réserve se place sous l'auteur, pas entre titre et auteur.
        val typography = MaterialTheme.typography
        val textBlockHeight = with(LocalDensity.current) {
            typography.titleSmall.lineHeight.toDp() * 2 + typography.bodySmall.lineHeight.toDp()
        }
        Column(Modifier.padding(InkToneSpacing.md)) {
            SeriesStack(summary.covers, coverWidth)
            Column(
                Modifier
                    .padding(top = InkToneSpacing.sm)
                    .height(textBlockHeight),
            ) {
                Text(
                    summary.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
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
            }
            SeriesCardFooter(summary)
        }
    }
}

/**
 * Pied de carte, une information selon le statut. « À démarrer » est le cas
 * courant : il ne porte ni pastille ni jauge, seulement le nombre de tomes.
 * La rangée de la jauge est réservée même vide, pour la hauteur commune.
 */
@Composable
private fun SeriesCardFooter(summary: SeriesSummary) {
    val progress = summary.progress
    val volumeCount = if (progress.hasNumberedVolumes) progress.numberedCount else summary.bookCount
    val volumes = pluralStringResource(R.plurals.library_series_volumes_count, volumeCount, volumeCount)
    Column(Modifier.padding(top = InkToneSpacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when (progress.status) {
                SeriesSagaStatus.EN_COURS -> Text(
                    seriesStatusText(progress),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SeriesSagaStatus.TERMINEE -> {
                    AppIcon(
                        AppSymbol.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(end = InkToneSpacing.xs).size(14.dp),
                    )
                    Text(
                        stringResource(R.string.library_series_status_with_count, seriesStatusText(progress), volumes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                SeriesSagaStatus.A_DEMARRER -> Text(
                    volumes,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(FooterGaugeRowHeight),
        ) {
            if (progress.status == SeriesSagaStatus.EN_COURS && progress.hasNumberedVolumes) {
                InkToneProgressBar(
                    progress = { progress.numberedReadCount.toFloat() / progress.numberedCount },
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp),
                )
                Text(
                    stringResource(R.string.library_series_read_fraction, progress.numberedReadCount, progress.numberedCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = InkToneSpacing.sm),
                )
            }
        }
    }
}

/** Libellé du statut, partagé entre la description a11y de la carte et son pied. */
@Composable
private fun seriesStatusText(progress: SeriesProgress): String = when (progress.status) {
    SeriesSagaStatus.EN_COURS -> progress.targetedIndex
        ?.let { stringResource(R.string.library_series_status_in_progress, tomeLabel(it) ?: "") }
        ?: stringResource(R.string.library_series_status_in_progress_plain)
    SeriesSagaStatus.TERMINEE -> stringResource(R.string.library_series_status_finished)
    SeriesSagaStatus.A_DEMARRER -> stringResource(R.string.library_series_status_to_start)
}

/**
 * Pile éditoriale, centrée : la couverture du tome ciblé, nette, devant les
 * vraies couvertures des deux tomes suivants, plus petites, qui dépassent en
 * haut à droite sous un voile sombre. Les tomes arrière sont décodés à leur
 * taille réduite, sans ombre ni fondu, pour tenir le défilement sur la cible.
 */
@Composable
private fun SeriesStack(publications: List<Publication>, coverWidth: Dp, modifier: Modifier = Modifier) {
    val stack = publications.take(3)
    val coverHeight = coverWidth / CoverAspectRatio
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // Taille fixe quel que soit le nombre de tomes : toutes les cartes s'alignent.
        Box(
            Modifier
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
                        modifier = Modifier
                            .width(coverWidth)
                            .offset(y = StackSpread * 2),
                        showTitle = false,
                        showOverlays = false,
                        decodeWidth = coverWidth,
                        crossfade = false,
                        shelf = true,
                        bookFinish = true,
                    )
                } else {
                    val scale = if (depth == 1) BackCoverScale1 else BackCoverScale2
                    val width = coverWidth * scale
                    val veil = if (depth == 1) BackCoverVeil1 else BackCoverVeil2
                    // Bord droit décalé de depth × spread vers la droite, haut de depth × spread
                    // vers le haut, par rapport à la couverture de devant.
                    BookCover(
                        publication = publication,
                        onClick = null,
                        onToggleFavorite = {},
                        modifier = Modifier
                            .offset(
                                x = coverWidth + StackSpread * depth - width,
                                y = StackSpread * (2 - depth),
                            )
                            .width(width),
                        showTitle = false,
                        showOverlays = false,
                        decodeWidth = width,
                        elevation = 0.dp,
                        crossfade = false,
                        shelf = true,
                        dimAlpha = veil,
                        bookFinish = true,
                    )
                }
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

/** Part de la largeur de carte prise par la couverture de devant. */
private const val StackCoverFraction = 0.62f

/** Échelle et voile des deux couvertures arrière de la pile. */
private const val BackCoverScale1 = 0.92f
private const val BackCoverScale2 = 0.84f
private const val BackCoverVeil1 = 0.25f
private const val BackCoverVeil2 = 0.45f

/** Rangée de la jauge du pied de carte, réservée même vide. */
private val FooterGaugeRowHeight = 16.dp
