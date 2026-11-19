package com.inktone.app

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
                label = { Text(tab.label, maxLines = 1) },
                alwaysShowLabel = true,
            )
        }
    }
}
