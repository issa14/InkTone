package com.inktone.feature.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.util.lerp
import com.inktone.core.designsystem.Motion
import com.inktone.feature.reader.selection.SelectionHandle
import com.inktone.feature.reader.selection.dragHandle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

private const val DOUBLE_TAP_ANIMATION_MS = 250

/** Zoom et déplacement courants d'une page, lus à la phase de dessin seulement. */
@Stable
internal class FixedPageZoomState(
    private val scope: CoroutineScope,
    initialViewport: Size = Size.Zero,
    initialAspect: Float = 0f,
) {
    var transform by mutableStateOf(FixedPageTransform())
        private set
    var viewport by mutableStateOf(initialViewport)
        private set
    var pageAspect by mutableFloatStateOf(initialAspect)
        private set

    private var animation: Job? = null

    val fitted: Size get() = fittedPageSize(pageAspect, viewport)

    fun updateViewport(size: Size) {
        viewport = size
        transform = transform.bounded(fitted, viewport)
    }

    fun updatePageAspect(aspect: Float) {
        pageAspect = aspect
        transform = transform.bounded(fitted, viewport)
    }

    fun reset() {
        stopAnimation()
        transform = FixedPageTransform()
    }

    fun stopAnimation() {
        animation?.cancel()
        animation = null
    }

    fun zoomBy(zoom: Float, centroid: Offset, pan: Offset) {
        transform = transform.zoomedBy(zoom, centroid, pan, fitted, viewport)
    }

    fun panBy(pan: Offset) {
        transform = transform.copy(offset = transform.offset + pan).bounded(fitted, viewport)
    }

    fun onDoubleTap(tap: Offset, reduceMotion: Boolean) {
        stopAnimation()
        val start = transform
        val target = start.doubleTapTarget(tap, fitted, viewport)
        if (reduceMotion) {
            transform = target
            return
        }
        animation = scope.launch {
            Animatable(0f).animateTo(1f, tween(DOUBLE_TAP_ANIMATION_MS, easing = Motion.StandardEasing)) {
                transform = FixedPageTransform(
                    lerp(start.scale, target.scale, value),
                    lerp(start.offset, target.offset, value),
                ).bounded(fitted, viewport)
            }
        }
    }

    /** Laisse la page glisser ; sans effet si les animations sont réduites. */
    fun fling(velocity: Velocity, density: Density, reduceMotion: Boolean) {
        if (reduceMotion || !transform.isZoomed) return
        stopAnimation()
        animation = scope.launch {
            val decay = splineBasedDecay<Offset>(density)
            Animatable(transform.offset, Offset.VectorConverter)
                .animateDecay(Offset(velocity.x, velocity.y), decay) {
                    transform = transform.copy(offset = value).bounded(fitted, viewport)
                }
        }
    }
}

/**
 * Gestes d'une page PDF. Un glissement à un doigt sur une page non zoomée, ou
 * zoomée mais déjà contre son bord, n'est pas consommé : le pager le reçoit.
 */
internal fun Modifier.fixedPageGestures(
    state: FixedPageZoomState,
    reduceMotion: Boolean,
    onTap: (Offset) -> Unit,
    onLongPress: (Offset) -> Unit = {},
    handleAt: (Offset) -> SelectionHandle? = { null },
    onHandleDrag: (SelectionHandle, Offset?) -> Unit = { _, _ -> },
): Modifier = this
    // Placé avant (donc au-dessus de) l'autre : un pincement ou un déplacement
    // consommé plus bas annule l'appui.
    .pointerInput(state, reduceMotion, onTap, onLongPress) {
        detectTapGestures(
            onTap = { onTap(it) },
            onLongPress = { onLongPress(it) },
            onDoubleTap = { tap -> state.onDoubleTap(tap, reduceMotion) },
        )
    }
    .pointerInput(state, reduceMotion, handleAt, onHandleDrag) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            state.stopAnimation()
            // Une poignée de sélection prend tout le geste : ni déplacement de page, ni appui.
            val handle = handleAt(down.position)
            if (handle != null) {
                down.consume()
                do {
                    val event = awaitPointerEvent()
                    event.changes.firstOrNull { it.pressed }?.let { onHandleDrag(handle, it.position) }
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                onHandleDrag(handle, null)
                return@awaitEachGesture
            }
            val tracker = VelocityTracker().apply { addPointerInputChange(down) }
            var pendingPan = Offset.Zero
            var isPanning = false
            var isPinching = false
            var yieldedToPager = false

            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.count { it.pressed }
                when {
                    yieldedToPager -> Unit
                    pressed >= 2 -> {
                        isPinching = true
                        state.zoomBy(event.calculateZoom(), event.calculateCentroid(), event.calculatePan())
                        event.changes.forEach { it.consume() }
                    }
                    pressed == 1 && (isPanning || isPinching) -> {
                        event.changes.first { it.pressed }.let(tracker::addPointerInputChange)
                        state.panBy(event.calculatePan())
                        event.changes.forEach { it.consume() }
                    }
                    pressed == 1 -> {
                        event.changes.first { it.pressed }.let(tracker::addPointerInputChange)
                        pendingPan += event.calculatePan()
                        val pastSlop = hypot(pendingPan.x, pendingPan.y) > viewConfiguration.touchSlop
                        val isHorizontal = abs(pendingPan.x) > abs(pendingPan.y)
                        when {
                            !pastSlop -> Unit
                            !state.transform.isZoomed ->
                                yieldedToPager = abs(pendingPan.x) > viewConfiguration.touchSlop
                            isHorizontal && state.transform.isAtEdgeFor(pendingPan.x, state.fitted, state.viewport) ->
                                yieldedToPager = true
                            else -> {
                                isPanning = true
                                state.panBy(pendingPan)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
            } while (event.changes.any { it.pressed })

            // Pas d'élan après un pincement : les doigts ne se lèvent jamais
            // ensemble, la page partirait de côté.
            if (isPanning && !isPinching) state.fling(tracker.calculateVelocity(), this@pointerInput, reduceMotion)
        }
    }

/**
 * Glissement d'une poignée de sélection sur une page. Le doigt tient le cercle, qui
 * pend sous la ligne et déborde à l'extérieur de la sélection : il vise le bout de la
 * sélection, au-dessus et vers l'intérieur. Chaque position cherche son caractère,
 * la dernière demande l'emportant.
 */
internal class PageHandleDrag(
    private val scope: CoroutineScope,
    private val textOffsetAt: suspend (Offset) -> Int?,
    private val currentSelection: () -> IntRange?,
    private val onSelectionChanged: (anchor: Int, focus: Int) -> Unit,
) {
    var isDragging by mutableStateOf(false)
        private set

    /** Point visé pendant un glissement, où se centre la loupe ; `null` au repos. */
    var target by mutableStateOf<Offset?>(null)
        private set
    private var dragged: SelectionHandle? = null
    private var lookup: Job? = null

    fun onDrag(handle: SelectionHandle, position: Offset?, handleRadius: Float) {
        if (position == null) {
            isDragging = false
            dragged = null
            target = null
            return
        }
        if (!isDragging) {
            isDragging = true
            dragged = handle
        }
        lookup?.cancel()
        lookup = scope.launch {
            val inward = if (dragged == SelectionHandle.END) -handleRadius else handleRadius
            val aimed = position + Offset(inward, -handleRadius * 3)
            target = aimed
            val offset = textOffsetAt(aimed) ?: return@launch
            val range = currentSelection() ?: return@launch
            val current = dragged ?: return@launch
            val caret = if (current == SelectionHandle.END) offset + 1 else offset
            val result = dragHandle(range, current, caret)
            dragged = result.dragged
            onSelectionChanged(result.range.first, result.range.last)
        }
    }
}
