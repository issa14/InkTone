package com.inktone.feature.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import java.text.NumberFormat
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.emphasized
import com.inktone.core.designsystem.rememberAppHaptics
import kotlin.math.roundToInt

/**
 * Rangée de filtres des onglets Livres et Notes. Le filtre actif se repère à sa pilule,
 * qui glisse d'un libellé à l'autre, et à son libellé gras ; les autres ne sont que du texte.
 * Bord à bord, 16 dp d'entrée alignés sur le contenu, et un fondu aux bords quand la
 * rangée continue. [countOf] ajoute au libellé le nombre d'éléments du filtre, `null` pour
 * aucun. [leading] précède les filtres (filtres actifs posés ailleurs), [trailing] les suit
 * (Séries, Genres).
 */
@Composable
internal fun <T : Any> SlidingFilterRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    countOf: (T) -> Int? = { null },
    leading: @Composable RowScope.() -> Unit = {},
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
                // Pas de marge verticale : celle des pilules est leur zone tactile.
                .padding(horizontal = InkToneSpacing.sm * 2),
        ) {
            pillBounds[selected]?.let { bounds -> SlidingIndicator(bounds) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                leading()
                options.forEach { (value, label) ->
                    FilterPill(
                        label = label,
                        count = countOf(value),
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
    val colorScheme = MaterialTheme.colorScheme
    val isLight = colorScheme.background.luminance() >= 0.5f
    Box(
        Modifier
            .offset { IntOffset(left.roundToInt(), (bounds.top + PillTouchInset.toPx()).roundToInt()) }
            .size(with(density) { width.toDp() }, with(density) { bounds.height.toDp() } - PillTouchInset * 2)
            .background(
                if (isLight) colorScheme.primaryContainer else colorScheme.secondaryContainer,
                CircleShape,
            )
            .then(
                if (isLight) {
                    Modifier.border(1.dp, colorScheme.primary.copy(alpha = SELECTED_PILL_BORDER_ALPHA), CircleShape)
                } else {
                    Modifier
                },
            ),
    )
}

@Composable
private fun FilterPill(label: String, count: Int?, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberAppHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val selectedColor = if (colorScheme.background.luminance() >= 0.5f) {
        colorScheme.primary
    } else {
        colorScheme.onSecondaryContainer
    }
    val color by animateColorAsState(
        if (selected) selectedColor else colorScheme.onSurfaceVariant,
        label = "pillText",
    )
    val locale = LocalConfiguration.current.locales[0]
    val formattedCount = remember(count, locale) { count?.let { NumberFormat.getIntegerInstance(locale).format(it) } }
    val countStyle = MaterialTheme.typography.bodySmall
    val text = if (formattedCount == null) {
        AnnotatedString(label)
    } else {
        // Le compte en retrait du libellé : plus petit et plus léger, il précise le filtre
        // sans le concurrencer ; l'opacité seule ne le peut pas (déjà au plancher de 4,5:1).
        buildAnnotatedString {
            append(label)
            append('\u00A0')
            withStyle(
                countStyle.toSpanStyle().copy(color = color.copy(alpha = COUNT_ALPHA), fontFeatureSettings = "tnum"),
            ) { append(formattedCount) }
        }
    }
    val style = MaterialTheme.typography.labelLarge
    // Largeur réservée à la version grasse : passer un libellé en gras ne décale pas la rangée.
    Box(
        contentAlignment = Alignment.Center,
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
            .padding(vertical = PillTouchInset)
            .padding(horizontal = PillHorizontalPadding, vertical = PillVerticalPadding),
    ) {
        Text(
            text = text,
            style = style.emphasized(),
            maxLines = 1,
            modifier = Modifier.alpha(0f).clearAndSetSemantics {},
        )
        // Le filtre actif se lit à la pilule et au libellé gras, comme InkToneSegmentedControl.
        Text(
            text = text,
            style = if (selected) style.emphasized() else style,
            color = color,
            maxLines = 1,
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

internal val PillHorizontalPadding = 14.dp

/** Atténuation du compte : reste au-dessus de 4,5:1 sur le fond de la rangée. */
private const val COUNT_ALPHA = 0.8f
private const val SELECTED_PILL_BORDER_ALPHA = 0.42f

internal val PillVerticalPadding = 8.dp

/** Zone tactile autour de la pilule visible : 48 dp de haut sans grossir la pilule (audit UX 8). */
internal val PillTouchInset = 7.dp
