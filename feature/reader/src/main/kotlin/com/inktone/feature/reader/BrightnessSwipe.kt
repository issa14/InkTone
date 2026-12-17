package com.inktone.feature.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Glissement vertical le long du bord gauche : règle la luminosité, comme Moon+ ou ReadEra.
 * Lu en passe Initial : une fois le geste reconnu vertical, ses mouvements sont consommés avant
 * le texte, le pager et le défilement, qui n'y voient plus ni appui ni glissement. Un geste
 * d'abord horizontal, ou à deux doigts, leur est rendu. Les rappels sont des clés du geste :
 * l'appelant les garde stables.
 */
internal fun Modifier.brightnessSwipe(
    enabled: Boolean,
    startValue: () -> Float,
    onChange: (Float) -> Unit,
    onEnd: (Float) -> Unit,
): Modifier = if (!enabled) {
    this
} else {
    pointerInput(startValue, onChange, onEnd) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.x > size.width * BRIGHTNESS_STRIP_FRACTION) return@awaitEachGesture
            val slop = viewConfiguration.touchSlop
            var dx = 0f
            var dy = 0f
            var anchorY = 0f
            var start = 0f
            var value: Float? = null
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (value == null && event.changes.size > 1) return@awaitEachGesture
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    value?.let {
                        change.consume()
                        onEnd(it)
                    }
                    break
                }
                if (value == null) {
                    dx += change.position.x - change.previousPosition.x
                    dy += change.position.y - change.previousPosition.y
                    when {
                        abs(dy) > slop && abs(dy) > abs(dx) * VERTICAL_RATIO -> {
                            anchorY = change.position.y
                            start = startValue()
                        }
                        abs(dx) > slop -> return@awaitEachGesture
                        else -> continue
                    }
                }
                val next = brightnessAfterSwipe(start, anchorY - change.position.y, size.height.toFloat())
                if (next != value) onChange(next)
                value = next
                change.consume()
            }
        }
    }
}

/** Luminosité après un glissement de [dragUpPx] vers le haut ; [heightPx] × 0,6 parcourt toute l'échelle. */
internal fun brightnessAfterSwipe(start: Float, dragUpPx: Float, heightPx: Float): Float {
    if (heightPx <= 0f) return start
    return (start + dragUpPx / (heightPx * FULL_RANGE_FRACTION)).coerceIn(MIN_SWIPE_BRIGHTNESS, 1f)
}

/** Niveau affiché pendant le glissement, en haut de la page. */
@Composable
internal fun BrightnessSwipeIndicator(value: Float, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = InkToneSpacing.md, vertical = InkToneSpacing.sm),
        ) {
            AppIcon(AppSymbol.Brightness, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(InkToneSpacing.sm))
            Text(
                stringResource(R.string.brightness_swipe_level, (value * 100).roundToInt()),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** Bande du bord gauche où le glissement règle la luminosité. */
private const val BRIGHTNESS_STRIP_FRACTION = 0.10f

/** Un glissement plus vertical qu'horizontal d'au moins ce rapport : pas une diagonale de page. */
private const val VERTICAL_RATIO = 1.5f

private const val FULL_RANGE_FRACTION = 0.6f

/** Même plancher que la barre du panneau : à zéro l'écran serait noir. */
private const val MIN_SWIPE_BRIGHTNESS = 0.01f
