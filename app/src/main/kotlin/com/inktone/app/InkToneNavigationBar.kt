package com.inktone.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.cardContainer
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.emphasized
import com.inktone.core.designsystem.reducedMotionDuration
import com.inktone.core.designsystem.rememberAppHaptics

/**
 * Barre d'onglets en pilule, posée au-dessus du contenu qui défile dessous (choix d'Issa,
 * 2026-11-23 : une barre pleine largeur, du même ton que la page, semblait creusée dedans).
 * Ombre douce en clair, filet à 10 % de `onSurface` pour la détacher en sombre, où l'ombre
 * ne se voit pas. L'appelant gère les encarts système et la place qu'elle occupe
 * ([com.inktone.core.designsystem.LocalBottomBarInset]).
 *
 * L'onglet actif se repère à trois signes, jamais à la couleur seule : la pastille
 * `primaryContainer` (violet de la marque, à la place du `secondaryContainer` gris-violet
 * par défaut, peu distinct en clair), le glyphe plein, et le libellé en `primary` et en gras.
 */
@Composable
fun InkToneNavigationBar(
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = rememberAppHaptics()
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = scheme.onPrimaryContainer,
        selectedTextColor = scheme.primary,
        indicatorColor = scheme.primaryContainer,
        unselectedIconColor = scheme.onSurfaceVariant,
        unselectedTextColor = scheme.onSurfaceVariant,
    )
    Surface(
        modifier = modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
        shape = RoundedCornerShape(percent = 50),
        color = scheme.cardContainer,
        shadowElevation = 3.dp,
        border = BorderStroke(HAIRLINE_WIDTH, scheme.onSurface.copy(alpha = HAIRLINE_ALPHA)),
    ) {
        NavigationBar(containerColor = Color.Transparent, tonalElevation = 0.dp, windowInsets = WindowInsets(0)) {
            TopLevelDestination.entries.forEach { tab ->
                val isSelected = tab == selected
                NavigationBarItem(
                    selected = isSelected,
                    onClick = {
                        if (!isSelected) haptics.tick()
                        onSelect(tab)
                    },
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

/** Filet qui détache la pilule du contenu en thème sombre, comme celui des cartes cliquables. */
private val HAIRLINE_WIDTH = 0.5.dp
private const val HAIRLINE_ALPHA = 0.10f
