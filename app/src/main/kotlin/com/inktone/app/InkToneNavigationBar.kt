package com.inktone.app

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.inktone.core.designsystem.AppIcon

/**
 * Barre de navigation basse : valeurs M3 par défaut, soit `surfaceContainer`
 * pour le fond et `secondaryContainer` (violet sourd) pour la pastille de
 * l'onglet actif. Libellés toujours visibles ; glyphe plein sur l'onglet actif.
 */
@Composable
fun InkToneNavigationBar(
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationBar(modifier = modifier) {
        TopLevelDestination.entries.forEach { tab ->
            val isSelected = tab == selected
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelect(tab) },
                // Le libellé nomme l'onglet pour TalkBack : l'icône n'en ajoute pas.
                icon = { AppIcon(tab.symbol, contentDescription = null, selected = isSelected) },
                label = { TabLabel(tab.label) },
                alwaysShowLabel = true,
            )
        }
    }
}

/**
 * Échelle de police plafonnée à 1,5 (Lot Navigation basse, A.8) : au-delà, un
 * quart de largeur ne contient plus « Lecture ». Le reste de l'app suit la
 * police système sans plafond.
 */
@Composable
private fun TabLabel(text: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(TAB_LABEL_MAX_FONT_SCALE)),
    ) {
        Text(text, maxLines = 1)
    }
}

internal const val TAB_LABEL_MAX_FONT_SCALE = 1.5f
