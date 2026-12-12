package com.inktone.feature.library

import androidx.compose.foundation.border
import com.inktone.core.designsystem.emphasized
import androidx.compose.ui.semantics.contentDescription
import com.inktone.domain.model.PublicationFormat
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.LibraryCounts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource

/**
 * Filtres directs, par fréquence d'usage : un geste, et le filtre actif reste
 * visible (audit UX P1, navigation). Séries et Genres, qui ouvrent une
 * liste au lieu de filtrer, viennent après.
 */
private val DirectFilters = listOf(
    FilterMode.ALL,
    FilterMode.IN_PROGRESS,
    FilterMode.FAVORITES,
    FilterMode.UNREAD,
    FilterMode.READ,
)

/**
 * Rangée de filtres de la Bibliothèque. Séries et Genres ne filtrent pas
 * directement : Séries ouvre la liste de ses valeurs, Genres son écran,
 * chaque valeur menant à son écran de détail.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryFilterChips(
    activeFilter: FilterMode,
    onSelectFilter: (FilterMode) -> Unit,
    counts: LibraryCounts?,
    series: List<com.inktone.domain.model.SeriesGroup>,
    onNavigateToSeriesDetail: (String) -> Unit,
    onNavigateToGenres: () -> Unit,
    selectedFormats: Set<PublicationFormat> = emptySet(),
    onRemoveFormat: (PublicationFormat) -> Unit = {},
) {
    var isSeriesSheetOpen by remember { mutableStateOf(false) }

    SlidingFilterRow(
        options = DirectFilters.map { it to stringResource(it.labelRes()) },
        selected = activeFilter,
        onSelect = onSelectFilter,
        // Les comptes portent sur toute la bibliothèque : avec un format actif, ils seraient faux.
        countOf = { if (selectedFormats.isEmpty()) counts?.of(it) else null },
        // Le format se choisit dans la feuille de tri ; actif, il se voit et se retire ici (audit UX 5).
        leading = { selectedFormats.forEach { format -> ActiveFormatPill(format) { onRemoveFormat(format) } } },
    ) {
        // Les statuts filtrent sur place ; ce qui suit ouvre une liste.
        Box(
            Modifier
                .padding(horizontal = InkToneSpacing.sm)
                .size(width = 1.dp, height = 20.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        if (series.any { it.status != com.inktone.domain.model.SeriesStatus.IGNORED }) {
            GroupPill(stringResource(R.string.library_series), AppSymbol.ArrowDropDown) { isSeriesSheetOpen = true }
        }
        // Toujours là : l'écran Genres porte sur toute la bibliothèque, quel que soit le filtre.
        GroupPill(stringResource(R.string.genres_title), AppSymbol.ChevronRight, onNavigateToGenres)
    }

    if (isSeriesSheetOpen) {
        ModalBottomSheet(onDismissRequest = { isSeriesSheetOpen = false }) {
            Text(
                stringResource(R.string.library_series),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm).semantics { heading() },
            )
            // Décision prise hors de l'écran : les catégories génériques ne sont jamais listées.
            // Les entrées ambiguës restent visibles, signalées — jamais supprimées.
            val listed = series.filter { it.status != com.inktone.domain.model.SeriesStatus.IGNORED }
            LazyColumn(contentPadding = PaddingValues(bottom = InkToneSpacing.xxl)) {
                items(listed, key = { it.key }) { group ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { isSeriesSheetOpen = false; onNavigateToSeriesDetail(group.key) }
                            .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
                    ) {
                        Text(
                            if (group.status == com.inktone.domain.model.SeriesStatus.SUSPICIOUS) {
                                stringResource(R.string.library_series_entry_unverified, group.displayName, group.bookCount)
                            } else {
                                stringResource(R.string.library_series_entry, group.displayName, group.bookCount)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (group.volumeCount > group.bookCount) {
                            Text(
                                stringResource(R.string.library_series_volumes_hint, group.volumeCount),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupPill(label: String, symbol: AppSymbol, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = PillTouchInset)
            .padding(start = PillHorizontalPadding, end = PillHorizontalPadding - InkToneSpacing.xs, top = PillVerticalPadding, bottom = PillVerticalPadding),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppIcon(
            symbol,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ActiveFormatPill(format: PublicationFormat, onRemove: () -> Unit) {
    val label = stringResource(format.labelRes())
    val removeLabel = stringResource(R.string.library_remove_format_filter, label)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(end = InkToneSpacing.xs)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = removeLabel, onClick = onRemove)
            .semantics { contentDescription = removeLabel }
            .padding(vertical = PillTouchInset)
            // Contour, pas de fond : la pilule pleine désigne déjà le filtre de statut actif.
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
            .padding(start = PillHorizontalPadding, end = PillHorizontalPadding - InkToneSpacing.xs, top = PillVerticalPadding, bottom = PillVerticalPadding),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge.emphasized(), color = MaterialTheme.colorScheme.onSurface)
        AppIcon(
            AppSymbol.Close,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = InkToneSpacing.xs).size(18.dp),
        )
    }
}
