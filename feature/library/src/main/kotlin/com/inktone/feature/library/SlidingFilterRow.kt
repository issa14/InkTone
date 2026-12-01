package com.inktone.feature.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.rememberAppHaptics
import kotlin.math.roundToInt

/**
 * Rangée de filtres des onglets Livres et Notes. Un seul repère : la pilule du filtre
 * actif, qui glisse d'un libellé à l'autre ; les autres filtres ne sont que du texte.
 * Bord à bord, 16 dp d'entrée alignés sur le contenu, et un fondu aux bords quand la
 * rangée continue. [trailing] accueille ce qui suit les filtres (Séries, Étiquettes).
 */
@Composable
internal fun <T : Any> SlidingFilterRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val pillBounds = remember { mutableStateMapOf<T, Rect>() }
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
            pillBounds[selected]?.let { bounds -> SlidingIndicator(bounds) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                options.forEach { (value, label) ->
                    FilterPill(
                        label = label,
                        selected = selected == value,
                        onClick = { onSelect(value) },
                        modifier = Modifier.onPlaced { pillBounds[value] = it.boundsInParent() },
                    )
                }
                trailing()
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
    val haptics = rememberAppHaptics()
    val color by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pillText",
    )
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        maxLines = 1,
        modifier = modifier
            .clip(CircleShape)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = {
                    if (!selected) haptics.tick()
                    onClick()
                },
            )
            .padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
    )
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

internal val PillHorizontalPadding = 14.dp
internal val PillVerticalPadding = 8.dp
