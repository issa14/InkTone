package com.inktone.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Sélecteur à choix unique d'InkTone : une pilule creusée où un curseur clair glisse
 * sous l'option choisie. Remplace le `SegmentedButton` Material 3, dont les bordures
 * et la coche alourdissaient les réglages courts (marges, langue, période, minuteur).
 *
 * Segments de largeur égale : ceux du plus long libellé, ou la largeur imposée par
 * l'appelant (`fillMaxWidth`) répartie à parts égales. Le choix se lit au curseur et
 * au libellé en violet gras, jamais à la couleur seule. TalkBack lit un groupe de
 * boutons radio.
 *
 * @param selected option choisie ; `null` quand aucune ne l'est (minuteur non armé) :
 *   le curseur disparaît.
 * @param onSelect appelé aussi sur l'option déjà choisie, comme le `SegmentedButton` remplacé :
 *   « Autre » du minuteur s'en sert pour refermer sa roue.
 * @param isEnabled options indisponibles : grisées et inactives.
 * @param compact variante basse, pour un sélecteur secondaire posé à côté d'un titre.
 */
@Composable
fun <T> InkToneSegmentedControl(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    optionLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    isEnabled: (T) -> Boolean = { true },
    compact: Boolean = false,
) {
    require(options.isNotEmpty()) { "Un sélecteur sans option n'a rien à choisir." }
    val scheme = MaterialTheme.colorScheme
    val colors = remember(scheme) { segmentedControlColors(scheme) }
    val trackPadding = if (compact) COMPACT_TRACK_PADDING else TRACK_PADDING
    val segmentMinHeight = if (compact) COMPACT_SEGMENT_HEIGHT else SEGMENT_HEIGHT
    val textStyle = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge

    val selectedIndex = options.indexOf(selected)
    val thumbPosition = remember { Animatable(selectedIndex.coerceAtLeast(0).toFloat()) }
    var thumbVisible by remember { mutableStateOf(selectedIndex >= 0) }
    val slide = Motion.tween<Float>()
    LaunchedEffect(selectedIndex) {
        when {
            selectedIndex < 0 -> thumbVisible = false
            // Un curseur qui réapparaît se pose sur place : glisser depuis l'ancien choix mentirait.
            !thumbVisible -> {
                thumbPosition.snapTo(selectedIndex.toFloat())
                thumbVisible = true
            }
            else -> thumbPosition.animateTo(selectedIndex.toFloat(), slide)
        }
    }

    Layout(
        content = {
            Box(
                Modifier
                    .graphicsLayer { alpha = if (thumbVisible) 1f else 0f }
                    .shadow(THUMB_ELEVATION, PillShape)
                    .background(colors.thumb, PillShape),
            )
            options.forEach { option ->
                val isSelected = option == selected
                val enabled = isEnabled(option)
                val textColor by animateColorAsState(
                    targetValue = when {
                        !enabled -> scheme.onSurface.copy(alpha = DISABLED_ALPHA)
                        isSelected -> colors.selectedText
                        else -> scheme.onSurfaceVariant
                    },
                    animationSpec = Motion.tween(Motion.DURATION_FAST_MS),
                    label = "libellé de segment",
                )
                Box(
                    modifier = Modifier
                        .clip(PillShape)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        )
                        .padding(horizontal = InkToneSpacing.md),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = optionLabel(option),
                        style = if (isSelected) textStyle.emphasized() else textStyle,
                        color = textColor,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        modifier = modifier
            .clip(PillShape)
            .background(colors.track)
            .border(HAIRLINE_WIDTH, scheme.onSurface.copy(alpha = HAIRLINE_ALPHA), PillShape)
            .selectableGroup(),
    ) { measurables, constraints ->
        val thumb = measurables.first()
        val segments = measurables.drop(1)
        val padding = trackPadding.roundToPx()
        val count = segments.size
        val natural = segments.maxOf { it.maxIntrinsicWidth(Constraints.Infinity) }
        val widest = if (constraints.hasBoundedWidth) (constraints.maxWidth - 2 * padding) / count else natural
        val narrowest = ((constraints.minWidth - 2 * padding) / count).coerceIn(0, widest)
        val segmentWidth = natural.coerceIn(narrowest, widest)
        val segmentHeight = maxOf(
            segmentMinHeight.roundToPx(),
            segments.maxOf { it.maxIntrinsicHeight(segmentWidth) },
        )
        val cell = Constraints.fixed(segmentWidth, segmentHeight)
        val thumbPlaceable = thumb.measure(cell)
        val segmentPlaceables = segments.map { it.measure(cell) }
        layout(segmentWidth * count + 2 * padding, segmentHeight + 2 * padding) {
            // Position lue au placement : le glissement ne recompose ni ne remesure rien.
            thumbPlaceable.placeRelative(padding + (thumbPosition.value * segmentWidth).roundToInt(), padding)
            segmentPlaceables.forEachIndexed { index, placeable ->
                placeable.placeRelative(padding + index * segmentWidth, padding)
            }
        }
    }
}

internal class SegmentedControlColors(val track: Color, val thumb: Color, val selectedText: Color)

/**
 * Couleurs tirées de la surface, du texte et de l'accent seuls : les panneaux du Lecteur
 * réécrivent ces trois rôles selon le thème de lecture mais aplatissent les conteneurs
 * (`ReadingThemeScope`), où piste et curseur se confondaient avec le panneau.
 *
 * En clair, curseur blanc cassé et libellé à l'accent ; en sombre, curseur teinté de
 * l'accent et libellé au texte du thème, l'accent clair n'atteignant pas 4,5:1 sur un
 * curseur gris (Obsidienne : 2,5:1 à 4,3:1). Le libellé est rapproché du texte tant
 * qu'il n'atteint pas 4,5:1 (accent Sépia : 4,2:1).
 */
internal fun segmentedControlColors(scheme: ColorScheme): SegmentedControlColors {
    val surface = scheme.surface
    val track: Color
    val thumb: Color
    val label: Color
    if (scheme.isLight) {
        track = lerp(surface, scheme.onSurface, LIGHT_TRACK_DEPTH)
        thumb = lerp(surface, Color.White, LIGHT_THUMB_LIFT)
        label = scheme.primary
    } else {
        track = lerp(surface, Color.Black, DARK_TRACK_DEPTH)
        thumb = lerp(surface, scheme.primary, DARK_THUMB_TINT)
        label = scheme.onSurface
    }
    var share = 0f
    var selectedText = label
    while (share < 1f && calculateContrastRatio(thumb, selectedText) < MIN_LABEL_CONTRAST) {
        share += LABEL_STEP
        selectedText = lerp(label, scheme.onSurface, share.coerceAtMost(1f))
    }
    return SegmentedControlColors(track, thumb, selectedText)
}

private const val LIGHT_TRACK_DEPTH = 0.06f
private const val LIGHT_THUMB_LIFT = 0.7f
private const val DARK_TRACK_DEPTH = 0.4f
private const val DARK_THUMB_TINT = 0.28f
private const val MIN_LABEL_CONTRAST = 4.5
private const val LABEL_STEP = 0.1f

private val PillShape = RoundedCornerShape(percent = 50)

/** 40 + 2 × 4 dp : la pilule atteint la cible tactile de 48 dp. */
private val SEGMENT_HEIGHT = 40.dp
private val TRACK_PADDING = 4.dp

/** Variante d'appoint : 28 + 2 × 2 dp, la hauteur de l'ancien sélecteur de période. */
private val COMPACT_SEGMENT_HEIGHT = 28.dp
private val COMPACT_TRACK_PADDING = 2.dp

/** Ombre douce du curseur en clair ; en sombre, c'est sa teinte d'accent qui le détache. */
private val THUMB_ELEVATION = 1.dp

/** Même filet que la barre d'onglets et les cartes cliquables. */
private val HAIRLINE_WIDTH = 0.5.dp
private const val HAIRLINE_ALPHA = 0.10f

private const val DISABLED_ALPHA = 0.38f
