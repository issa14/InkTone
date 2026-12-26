package com.inktone.core.designsystem

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.tappableElementIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

/**
 * Encarts des barres système comptés même quand elles sont masquées. Le Lecteur les masque ;
 * le système ne rend leur place qu'à la fin de sa propre animation, bien après le début du
 * retour. Un écran qui la réserve d'avance est déjà en place au lieu de sauter d'un cran.
 */
@OptIn(ExperimentalLayoutApi::class)
object ReservedInsets {
    val statusBars: WindowInsets
        @Composable get() = WindowInsets.statusBarsIgnoringVisibility

    val navigationBars: WindowInsets
        @Composable get() = WindowInsets.navigationBarsIgnoringVisibility

    /**
     * Encart d'une barre qui flotte au-dessus du bas de l'écran. Le trait de gestes n'occupe que le
     * bas de sa zone et ne se touche pas : la barre y descend à moitié. Des boutons de navigation,
     * eux, gardent toute leur place.
     */
    val floatingBar: WindowInsets
        @Composable get() {
            val density = LocalDensity.current
            val navigation = WindowInsets.navigationBarsIgnoringVisibility
            val bottom = floatingBarBottom(
                navigation = navigation.getBottom(density),
                tappable = WindowInsets.tappableElementIgnoringVisibility.getBottom(density),
            )
            return navigation.only(WindowInsetsSides.Horizontal).union(WindowInsets(bottom = bottom))
        }

    /** Équivalent de `TopAppBarDefaults.windowInsets`. */
    val topAppBar: WindowInsets
        @Composable get() = WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
}

/** Place à laisser sous une barre flottante, en pixels ; [tappable] est nul en navigation par gestes. */
internal fun floatingBarBottom(navigation: Int, tappable: Int): Int = if (tappable > 0) navigation else navigation / 2
