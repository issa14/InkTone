package com.inktone.feature.library

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * Filtres directs, par fréquence d'usage : un geste, et le filtre actif reste
 * visible (audit UX P1, navigation). Séries et Étiquettes, qui ouvrent une
 * liste au lieu de filtrer, viennent après.
 */
private val DirectFilters = listOf(
    FilterMode.ALL to "Tous",
    FilterMode.IN_PROGRESS to "En cours",
    FilterMode.FAVORITES to "Favoris",
    FilterMode.UNREAD to "Non lus",
    FilterMode.READ to "Terminés",
)

private enum class GroupSheet { SERIES, TAGS }

/**
 * Rangée de filtres de la Bibliothèque. Séries et Étiquettes ne filtrent pas
 * directement : elles ouvrent la liste de leurs valeurs, chacune menant à son
 * écran de détail — comme le faisait le menu du titre qu'elle remplace.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LibraryFilterChips(
    activeFilter: FilterMode,
    onSelectFilter: (FilterMode) -> Unit,
    series: List<String>,
    seriesCounts: Map<String, Int>,
    tags: List<String>,
    tagCounts: Map<String, Int>,
    onNavigateToSeriesDetail: (String) -> Unit,
    onNavigateToTagDetail: (String) -> Unit,
) {
    var openSheet by remember { mutableStateOf<GroupSheet?>(null) }

    // Un seul repère : la pilule du filtre actif, qui glisse d'un libellé à l'autre ;
    // les autres filtres ne sont que du texte. Bord à bord, 16 dp d'entrée alignés
    // sur les couvertures, et un fondu aux bords quand la rangée continue.
    val scrollState = rememberScrollState()
    val pillBounds = remember { mutableStateMapOf<FilterMode, Rect>() }
    Box(
        Modifier
            .fillMaxWidth()
            .horizontalFadingEdges(scrollState),
    ) {
        Box(
            Modifier
                .horizontalScroll(scrollState)
                .padding(horizontal = InkToneSpacing.sm * 2, vertical = InkToneSpacing.xs),
        ) {
            pillBounds[activeFilter]?.let { bounds -> SlidingIndicator(bounds) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                DirectFilters.forEach { (mode, label) ->
                    FilterPill(
                        label = label,
                        selected = activeFilter == mode,
                        onClick = { onSelectFilter(mode) },
                        modifier = Modifier.onPlaced { pillBounds[mode] = it.boundsInParent() },
                    )
                }
                if (series.isNotEmpty() || tags.isNotEmpty()) {
                    // Les statuts filtrent sur place ; ce qui suit ouvre une liste.
                    Box(
                        Modifier
                            .padding(horizontal = InkToneSpacing.sm)
                            .size(width = 1.dp, height = 20.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                }
                if (series.isNotEmpty()) GroupPill("Séries") { openSheet = GroupSheet.SERIES }
                if (tags.isNotEmpty()) GroupPill("Étiquettes") { openSheet = GroupSheet.TAGS }
            }
        }
    }

    openSheet?.let { sheet ->
        val (title, entries, onNavigate) = when (sheet) {
            GroupSheet.SERIES -> Triple("Séries", series.map { it to (seriesCounts[it] ?: 0) }, onNavigateToSeriesDetail)
            GroupSheet.TAGS -> Triple("Étiquettes", tags.map { it to (tagCounts[it] ?: 0) }, onNavigateToTagDetail)
        }
        ModalBottomSheet(onDismissRequest = { openSheet = null }) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm).semantics { heading() },
            )
            LazyColumn(contentPadding = PaddingValues(bottom = InkToneSpacing.xxl)) {
                items(entries, key = { it.first }) { (name, count) ->
                    Text(
                        "$name ($count)",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { openSheet = null; onNavigate(name) }
                            .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
                    )
                }
            }
        }
    }
}

@Composable
private fun SlidingIndicator(bounds: Rect) {
    val spec = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
    val left by animateFloatAsState(bounds.left, spec, label = "pillLeft")
    val width by animateFloatAsState(bounds.width, spec, label = "pillWidth")
    val density = LocalDensity.current
    Box(
        Modifier
            .offset { IntOffset(left.roundToInt(), bounds.top.roundToInt()) }
            .size(with(density) { width.toDp() }, with(density) { bounds.height.toDp() })
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
    )
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pillText",
    )
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = modifier
            .clip(CircleShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
    )
}

@Composable
private fun GroupPill(label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = PillHorizontalPadding, end = PillHorizontalPadding - 4.dp, top = PillVerticalPadding, bottom = PillVerticalPadding),
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppIcon(
            AppSymbol.ArrowDropDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Efface le contenu en fondu sur un bord tant qu'il reste de quoi défiler de ce côté. */
private fun Modifier.horizontalFadingEdges(state: ScrollState, fade: Dp = 32.dp) = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val w = fade.toPx().coerceAtMost(size.width / 2)
        if (state.value > 0) {
            drawRect(
                brush = Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = 0f, endX = w),
                size = Size(w, size.height),
                blendMode = BlendMode.DstIn,
            )
        }
        if (state.value < state.maxValue) {
            drawRect(
                brush = Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = size.width - w, endX = size.width),
                topLeft = Offset(size.width - w, 0f),
                size = Size(w, size.height),
                blendMode = BlendMode.DstIn,
            )
        }
    }

private val PillHorizontalPadding = 14.dp
private val PillVerticalPadding = 8.dp
