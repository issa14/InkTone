package com.inktone.feature.reader

import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.NarrationPlayButton
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneShapes
import com.inktone.core.designsystem.R as DesignR

/**
 * Tâche 3e.1 — barre pilule flottante affichée à la place du panneau
 * unifié pendant la lecture TTS. Cinq contrôles dans l'ordre de la cible
 * (UX_FLOW_DESIGN.md §Lecture — couche TTS) : chapitre précédent · phrase
 * précédente · lecture/pause · phrase suivante · chapitre suivant.
 *
 * Les contrôles de chapitre sont désactivés (`enabled = false`), jamais
 * masqués, aux extrémités du livre — une barre dont le nombre d'éléments
 * change sous le doigt est déroutante.
 *
 * Tâche 3e.3 — un balayage vers le bas déclenche
 * [onSwipeDown], redéfini en « mettre en pause » (pas un arrêt réel —
 * décision consignée dans UX_FLOW_DESIGN.md, voir le KDoc de
 * [TtsPillBarCollapsed] pour le contexte).
 */
@Composable
fun TtsPillBar(
    isPlaying: Boolean,
    hasPreviousChapter: Boolean,
    hasNextChapter: Boolean,
    onPreviousChapter: () -> Unit,
    onPreviousSentence: () -> Unit,
    onPlayPause: () -> Unit,
    onNextSentence: () -> Unit,
    onNextChapter: () -> Unit,
    onSwipeDown: () -> Unit,
    modifier: Modifier = Modifier,
    // Couleurs du thème de lecture, comme le panneau unifié : les deux états
    // du même HUD partagent une palette (ThemeColors.barSurface/accent…).
    surfaceColor: Color = MaterialTheme.colorScheme.surface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onAccentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Surface(
        modifier = modifier
            .testTag("TtsPillBar")
            // 304 dp en tout : tient sur 320 dp, taille d'affichage agrandie comprise.
            .padding(horizontal = InkToneSpacing.lg)
            .swipeDownOnce(onSwipeDown),
        color = surfaceColor.copy(alpha = 0.95f),
        shape = CircleShape,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(0.5.dp, contentColor.copy(alpha = 0.14f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = InkToneSpacing.sm, vertical = InkToneSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillAction(
                icon = AppSymbol.ChapterPrevious,
                contentDescription = stringResource(DesignR.string.common_previous_chapter),
                enabled = hasPreviousChapter,
                tint = contentColor,
                onClick = onPreviousChapter,
            )
            PillAction(
                icon = AppSymbol.SentencePrevious,
                contentDescription = stringResource(DesignR.string.common_previous_sentence),
                enabled = true,
                tint = contentColor,
                onClick = onPreviousSentence,
            )
            Box(Modifier.padding(horizontal = InkToneSpacing.xs)) {
                NarrationPlayButton(
                    isPlaying = isPlaying,
                    onClick = onPlayPause,
                    containerColor = accentColor,
                    contentColor = onAccentColor,
                )
            }
            PillAction(
                icon = AppSymbol.SentenceNext,
                contentDescription = stringResource(DesignR.string.common_next_sentence),
                enabled = true,
                tint = contentColor,
                onClick = onNextSentence,
            )
            PillAction(
                icon = AppSymbol.ChapterNext,
                contentDescription = stringResource(DesignR.string.common_next_chapter),
                enabled = hasNextChapter,
                tint = contentColor,
                onClick = onNextChapter,
            )
        }
    }
}

/**
 * Tâche 3e.2 — état replié de [TtsPillBar] après 4 s d'inactivité (délai
 * porté par `ImmersiveReaderChrome`, voir `ReaderScreen.onAutoHide`, pas
 * un second minuteur). Le bouton replié met en pause : le repli survient
 * sans prévenir, Pause doit rester à un appui. Un appui sur la page
 * rappelle les contrôles complets.
 *
 * Tâche 3e.3 — le balayage vers le bas met aussi en pause (pas d'arrêt réel,
 * décision consignée dans UX_FLOW_DESIGN.md).
 */
@Composable
fun TtsPillBarCollapsed(
    onPause: () -> Unit,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onAccentColor: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Box(modifier = modifier.testTag("TtsPillBarCollapsed")) {
        FilledIconButton(
            onClick = onPause,
            modifier = Modifier
                .size(56.dp)
                .swipeDownOnce(onPause),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accentColor),
            shape = InkToneShapes.large,
        ) {
            AppIcon(
                AppSymbol.Pause,
                contentDescription = stringResource(DesignR.string.common_pause),
                tint = onAccentColor,
            )
        }
    }
}

@Composable
private fun PillAction(
    icon: AppSymbol,
    contentDescription: String,
    enabled: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp), // cible tactile minimale (audit UX C3)
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = tint.copy(alpha = 0.87f),
            disabledContentColor = tint.copy(alpha = 0.38f),
        ),
    ) {
        AppIcon(icon, contentDescription = contentDescription)
    }
}

/**
 * Balayage vers le bas de 48 dp : [onSwipeDown] une seule fois par geste. Le seuil franchi, chaque
 * mouvement suivant le redéclenchait (trois pauses pour un balayage).
 */
private fun Modifier.swipeDownOnce(onSwipeDown: () -> Unit): Modifier = pointerInput(onSwipeDown) {
    val thresholdPx = 48.dp.toPx()
    var accumulatedDrag = 0f
    var fired = false
    detectVerticalDragGestures(
        onDragStart = { accumulatedDrag = 0f; fired = false },
        onVerticalDrag = { change, dragAmount ->
            accumulatedDrag += dragAmount
            if (!fired && accumulatedDrag > thresholdPx) {
                fired = true
                change.consume()
                onSwipeDown()
            }
        },
    )
}
