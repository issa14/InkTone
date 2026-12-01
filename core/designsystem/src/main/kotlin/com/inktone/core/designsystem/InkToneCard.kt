package com.inktone.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Carte d'InkTone, la seule à employer dans les écrans.
 *
 * La profondeur vient d'un fond plus clair que l'écran et d'un filet discret,
 * jamais d'une ombre. Toutes les cartes partagent ce fond : ce qui s'active se
 * reconnaît à son contenu (chevron, bouton), deux teintes voisines ne se
 * distinguaient pas.
 *
 * @param containerColor fond sémantique (état, erreur, mise en avant) ; par
 *   défaut, celui des cartes.
 * @param border contour de sélection ; par défaut, le filet.
 */
@Composable
fun InkToneCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = Color.Unspecified,
    border: BorderStroke? = null,
    shape: Shape = InkToneCardShape,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val container = containerColor.takeOrElse { scheme.cardContainer }
    val colors = CardDefaults.cardColors(containerColor = container)
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp, pressedElevation = 0.dp)
    val stroke = border ?: BorderStroke(HairlineBorderWidth, cardHairline(scheme))
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = stroke, content = content)
    } else {
        Card(modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = stroke, content = content)
    }
}

/** Filet chaud en clair ; en sombre, l'arête haute accroche la lumière. */
@Composable
private fun cardHairline(scheme: ColorScheme): Brush {
    if (scheme.isLight) return SolidColor(scheme.outlineVariant.copy(alpha = LightHairlineAlpha))
    val edgeHeight = with(LocalDensity.current) { TopEdgeHeight.toPx() }
    return Brush.verticalGradient(
        listOf(scheme.onSurface.copy(alpha = TopEdgeAlpha), scheme.onSurface.copy(alpha = DarkHairlineAlpha)),
        endY = edgeHeight,
    )
}

private val HairlineBorderWidth = 0.5.dp
private val TopEdgeHeight = 24.dp
private const val LightHairlineAlpha = 0.6f
private const val DarkHairlineAlpha = 0.07f
private const val TopEdgeAlpha = 0.18f
