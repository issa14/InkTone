package com.inktone.core.designsystem

import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Jauge de progression d'InkTone : une barre continue, sans le point final ni
 * l'évidement autour de l'avancée que Material 3 dessine par défaut. Seule
 * jauge déterminée de l'app, pour que toutes se ressemblent ; l'indéterminée
 * (sans valeur) reste celle de Material, qui n'a ni point ni évidement.
 */
@Composable
fun InkToneProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = ProgressIndicatorDefaults.linearColor,
    trackColor: Color = ProgressIndicatorDefaults.linearTrackColor,
) {
    LinearProgressIndicator(
        progress = progress,
        modifier = modifier,
        color = color,
        trackColor = trackColor,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}
