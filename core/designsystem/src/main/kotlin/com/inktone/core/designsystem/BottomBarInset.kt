package com.inktone.core.designsystem

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Hauteur de ce qui flotte au bas de l'écran (barre d'onglets en pilule, mini-lecteur, encart
 * de navigation système compris), `0.dp` quand rien ne flotte.
 *
 * Le contenu défile SOUS la barre flottante : un écran l'ajoute à la fin de son contenu
 * défilant (marge basse d'une liste, espace final d'une colonne) pour que son dernier élément
 * remonte au-dessus d'elle, et en décale ses boutons flottants et ses messages. Il ne l'applique
 * jamais en `padding` autour du contenu, qui s'arrêterait alors au-dessus de la barre.
 */
val LocalBottomBarInset = staticCompositionLocalOf { 0.dp }

/** [this] avec la hauteur de [LocalBottomBarInset] ajoutée en bas : marge d'une liste qui défile sous la barre. */
@Composable
fun PaddingValues.withBottomBarInset(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding(),
        end = calculateEndPadding(direction),
        bottom = calculateBottomPadding() + LocalBottomBarInset.current,
    )
}
