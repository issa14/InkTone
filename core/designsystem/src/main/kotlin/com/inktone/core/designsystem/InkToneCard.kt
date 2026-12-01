package com.inktone.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.dp

/**
 * Carte d'InkTone, la seule à employer dans les écrans.
 *
 * La profondeur vient d'un filet très discret et d'un palier de luminosité,
 * jamais d'une ombre : posées sans contour sur un fond uni, les cartes
 * semblaient flotter, surtout en thème clair. Une carte cliquable
 * ([onClick] non nul) prend un palier de plus que la carte informative, pour
 * que l'œil distingue ce qui s'active de ce qui se lit.
 *
 * @param interactive à forcer quand la carte gère elle-même ses gestes
 *   (appui long via `combinedClickable`) au lieu de passer [onClick].
 * @param containerColor fond sémantique (état, erreur, mise en avant) ; par
 *   défaut, celui du rôle de la carte.
 * @param border contour de sélection ; par défaut, le filet du rôle.
 */
@Composable
fun InkToneCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    interactive: Boolean = onClick != null,
    containerColor: Color = Color.Unspecified,
    border: BorderStroke? = null,
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container = when {
        containerColor.isSpecified -> containerColor
        interactive -> scheme.surfaceContainer
        else -> scheme.surfaceContainerLow
    }
    val colors = CardDefaults.cardColors(containerColor = container)
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    val stroke = border ?: BorderStroke(
        width = HairlineBorderWidth,
        color = scheme.onSurface.copy(alpha = if (interactive) InteractiveHairlineAlpha else InformativeHairlineAlpha),
    )
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = stroke, content = content)
    } else {
        Card(modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = stroke, content = content)
    }
}

/** Filet perceptible sans dessiner de cadre : 4 à 6 % du premier plan. */
private val HairlineBorderWidth = 0.5.dp
private const val InformativeHairlineAlpha = 0.06f
private const val InteractiveHairlineAlpha = 0.10f
