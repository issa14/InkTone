package com.inktone.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

/**
 * Formes des champs de saisie. Passer par ces valeurs plutôt que changer
 * `shapes.extraSmall`, que Material 3 applique aussi aux menus, infobulles
 * et snackbars.
 */
object InkToneTextField {
    /** Champs à contour (formulaires, dialogues). */
    val shape: Shape
        @Composable get() = MaterialTheme.shapes.medium

    /** Champ de recherche rempli, en pilule. */
    val searchShape: Shape
        @Composable get() = MaterialTheme.shapes.extraLarge

    /**
     * Fond de carte, pour une même teinte dans tous les champs de recherche. Sans
     * soulignement : il serait coupé par les coins arrondis de la pilule.
     */
    @Composable
    fun searchColors(): TextFieldColors {
        val container = MaterialTheme.colorScheme.cardContainer
        return TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = container,
            errorContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
        )
    }

    /** Teinte de la loupe (et du retour) en tête de champ : l'accent en thème clair. */
    val searchIconTint: Color
        @Composable get() = MaterialTheme.colorScheme.let { if (it.isLight) it.primary else it.onSurfaceVariant }
}
