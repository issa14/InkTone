package com.inktone.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.emphasized
import com.inktone.core.designsystem.reducedMotionDuration

/**
 * Barre de navigation basse.
 *
 * L'onglet actif se repère à trois signes, jamais à la couleur seule : la pastille
 * `primaryContainer` (violet de la marque, à la place du `secondaryContainer` gris-violet
 * par défaut, peu distinct en clair), le glyphe plein, et le libellé en `primary` et en gras.
 * Fond `surfaceContainerLow` et filet du haut à 6 % de `onSurface` : la barre se détache du
 * contenu comme les cartes ([com.inktone.core.designsystem.InkToneCard]), sans ombre.
 */
@Composable
fun InkToneNavigationBar(
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = scheme.onPrimaryContainer,
        selectedTextColor = scheme.primary,
        indicatorColor = scheme.primaryContainer,
        unselectedIconColor = scheme.onSurfaceVariant,
        unselectedTextColor = scheme.onSurfaceVariant,
    )
    Column(modifier) {
        HorizontalDivider(thickness = 1.dp, color = scheme.onSurface.copy(alpha = HAIRLINE_ALPHA))
        NavigationBar(containerColor = scheme.surfaceContainerLow, tonalElevation = 0.dp) {
            TopLevelDestination.entries.forEach { tab ->
                val isSelected = tab == selected
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onSelect(tab) },
                    icon = { TabIcon(tab.symbol, isSelected) },
                    label = { TabLabel(tab.label, isSelected) },
                    alwaysShowLabel = true,
                    colors = itemColors,
                )
            }
        }
    }
}

/** Contour vers plein en fondu, au rythme de la pastille ; instantané si les animations sont coupées. */
@Composable
private fun TabIcon(symbol: AppSymbol, isSelected: Boolean) {
    // Le libellé nomme l'onglet pour TalkBack : l'icône n'en ajoute pas.
    Crossfade(
        targetState = isSelected,
        animationSpec = tween(reducedMotionDuration(Motion.DURATION_STANDARD_MS)),
        label = "glyphe d'onglet",
    ) { filled ->
        AppIcon(symbol, contentDescription = null, selected = filled)
    }
}

/**
 * Échelle de police plafonnée à 1,5 (Lot Navigation basse, A.8) : au-delà, un
 * quart de largeur ne contient plus « Lecture ». Le reste de l'app suit la
 * police système sans plafond.
 */
@Composable
private fun TabLabel(text: String, isSelected: Boolean) {
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelMedium
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TAB_LABEL_MAX_FONT_SCALE)),
    ) {
        Text(text, style = if (isSelected) style.emphasized() else style, maxLines = 1)
    }
}

internal const val TAB_LABEL_MAX_FONT_SCALE = 1.5f

/** Filet de séparation avec le contenu, même opacité que celui des cartes informatives. */
private const val HAIRLINE_ALPHA = 0.06f
