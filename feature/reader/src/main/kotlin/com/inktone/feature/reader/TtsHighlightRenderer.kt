package com.inktone.feature.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.inktone.core.designsystem.reducedMotionDuration
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Construit un [Path] composé de pilules arrondies ligne par ligne pour une
 * plage absolue, avec un léger padding horizontal et vertical.
 * Utilisé pour le surlignage de la phrase narrée et le repli multi-ligne.
 */
internal fun absoluteRangeRoundedPath(
    layout: TextLayoutResult,
    pageOffsetRange: IntRange,
    absoluteRange: IntRange,
    cornerRadiusPx: Float,
    horizontalPadPx: Float,
    verticalPadPx: Float = 0f,
): Path? {
    val textLength = layout.layoutInput.text.length
    val localStart = (absoluteRange.first - pageOffsetRange.first).coerceAtLeast(0)
    val localEndExclusive = (absoluteRange.last + 1 - pageOffsetRange.first).coerceAtMost(textLength)
    if (localStart >= localEndExclusive) return null

    val startLine = layout.getLineForOffset(localStart)
    val endLine = layout.getLineForOffset(localEndExclusive - 1)
    val path = Path()
    val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)

    for (line in startLine..endLine) {
        val lineStart = max(localStart, layout.getLineStart(line))
        val lineEnd = min(localEndExclusive, layout.getLineEnd(line, visibleEnd = true))
        if (lineStart >= lineEnd) continue

        val x1 = layout.getHorizontalPosition(lineStart, usePrimaryDirection = true)
        val x2 = layout.getHorizontalPosition(lineEnd, usePrimaryDirection = true)
        val left = min(x1, x2) - horizontalPadPx
        val right = max(x1, x2) + horizontalPadPx
        if (right <= left) continue

        val top = layout.getLineTop(line) - verticalPadPx
        val bottom = layout.getLineBottom(line) + verticalPadPx
        path.addRoundRect(RoundRect(left, top, right, bottom, corner))
    }
    return if (path.isEmpty) null else path
}

/**
 * Retourne le rectangle englobant d'un mot sur une seule ligne, ou `null` si
 * le mot est hors page ou coupé sur plusieurs lignes.
 */
internal fun singleLineWordRect(
    layout: TextLayoutResult,
    pageOffsetRange: IntRange,
    absoluteRange: IntRange,
    horizontalPadPx: Float,
    verticalPadPx: Float,
): Rect? {
    val textLength = layout.layoutInput.text.length
    val localStart = (absoluteRange.first - pageOffsetRange.first).coerceAtLeast(0)
    val localEndExclusive = (absoluteRange.last + 1 - pageOffsetRange.first).coerceAtMost(textLength)
    if (localStart >= localEndExclusive) return null

    val startLine = layout.getLineForOffset(localStart)
    val endLine = layout.getLineForOffset(localEndExclusive - 1)
    if (startLine != endLine) return null

    val x1 = layout.getHorizontalPosition(localStart, usePrimaryDirection = true)
    val x2 = layout.getHorizontalPosition(localEndExclusive, usePrimaryDirection = true)
    val left = min(x1, x2) - horizontalPadPx
    val right = max(x1, x2) + horizontalPadPx
    if (right <= left) return null

    return Rect(
        left = left,
        top = layout.getLineTop(startLine) - verticalPadPx,
        right = right,
        bottom = layout.getLineBottom(startLine) + verticalPadPx,
    )
}

/**
 * État d'animation du surlignage mot-à-mot, lu uniquement dans `onDrawBehind`
 * pour animer sans déclencher de recomposition du texte.
 */
@Stable
internal class WordHighlightDrawState {
    var previousRect by mutableStateOf<Rect?>(null)
    var targetRect by mutableStateOf<Rect?>(null)
    var sameLineTransition by mutableStateOf(false)
    val progress = Animatable(1f)

    fun draw(
        scope: DrawScope,
        fallbackPath: Path?,
        color: Color,
        cornerRadiusPx: Float,
    ) {
        val glowColor = color.copy(alpha = min(color.alpha, WORD_GLOW_MAX_ALPHA))
        val target = targetRect
        if (target == null) {
            fallbackPath?.let { scope.drawPath(it, glowColor) }
            return
        }
        val t = progress.value
        val prev = previousRect
        val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)
        val featherPx = with(scope) { WORD_GLOW_FEATHER.toPx() }

        if (sameLineTransition && prev != null && t < 1f) {
            val rect = Rect(
                left = lerp(prev.left, target.left, t),
                top = lerp(prev.top, target.top, t),
                right = lerp(prev.right, target.right, t),
                bottom = lerp(prev.bottom, target.bottom, t),
            )
            drawFeatheredGlow(scope, rect, glowColor, corner, featherPx)
        } else if (!sameLineTransition && prev != null && t < 1f) {
            drawFeatheredGlow(scope, prev, glowColor.copy(alpha = glowColor.alpha * (1f - t)), corner, featherPx)
            drawFeatheredGlow(scope, target, glowColor.copy(alpha = glowColor.alpha * t), corner, featherPx)
        } else {
            drawFeatheredGlow(scope, target, glowColor, corner, featherPx)
        }
    }

    private fun drawFeatheredGlow(
        scope: DrawScope,
        rect: Rect,
        color: Color,
        corner: CornerRadius,
        featherPx: Float,
    ) {
        val glowLeft = rect.left - featherPx
        val glowRight = rect.right + featherPx
        val width = glowRight - glowLeft
        if (width <= 0f) return
        val featherFraction = (featherPx / width).coerceIn(0.05f, 0.45f)
        val brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            featherFraction to color,
            (1f - featherFraction) to color,
            1f to Color.Transparent,
            startX = glowLeft,
            endX = glowRight,
        )
        scope.drawRoundRect(
            brush = brush,
            topLeft = Offset(glowLeft, rect.top),
            size = Size(width, rect.height),
            cornerRadius = corner,
        )
    }
}

@Composable
internal fun rememberWordHighlightDrawState(
    highlightedRange: State<IntRange?>,
    layoutProvider: () -> TextLayoutResult?,
    offsetRange: IntRange,
): WordHighlightDrawState {
    val density = LocalDensity.current
    val hPadPx = with(density) { WORD_PAD_H.toPx() }
    val vPadPx = with(density) { WORD_PAD_V.toPx() }
    val durationMs = reducedMotionDuration(WORD_SLIDE_DURATION_MS)
    val drawState = remember(offsetRange) { WordHighlightDrawState() }

    LaunchedEffect(highlightedRange, offsetRange, durationMs) {
        snapshotFlow { highlightedRange.value }.collect { range ->
            val layout = layoutProvider()
            val newRect = if (layout != null && range != null) {
                singleLineWordRect(layout, offsetRange, range, hPadPx, vPadPx)
            } else {
                null
            }
            val prev = drawState.targetRect
            drawState.previousRect = prev
            drawState.targetRect = newRect

            if (newRect == null || durationMs == 0) {
                drawState.sameLineTransition = false
                drawState.progress.snapTo(1f)
            } else {
                drawState.sameLineTransition = prev != null &&
                    abs(prev.center.y - newRect.center.y) < prev.height * 0.6f
                drawState.progress.snapTo(0f)
                drawState.progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = FastOutSlowInEasing),
                )
            }
        }
    }
    return drawState
}

internal val WORD_CORNER_RADIUS = 5.dp
internal val SENTENCE_CORNER_RADIUS = 4.dp
internal val WORD_PAD_H = 2.dp
internal val WORD_PAD_V = 1.dp
internal val SENTENCE_PAD_H = 2.dp
private val WORD_GLOW_FEATHER = 6.dp
private const val WORD_GLOW_MAX_ALPHA = 0.55f
private const val WORD_SLIDE_DURATION_MS = 80
