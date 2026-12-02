package com.inktone.core.designsystem

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.runtime.Composable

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

    /** Équivalent de `TopAppBarDefaults.windowInsets`. */
    val topAppBar: WindowInsets
        @Composable get() = WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
}
