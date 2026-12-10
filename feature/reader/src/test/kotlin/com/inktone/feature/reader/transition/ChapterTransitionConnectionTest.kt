package com.inktone.feature.reader.transition

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterTransitionConnectionTest {

    @Test
    fun `fling sans transition est laisse au scrollable enfant`() = runTest {
        val connection = connection(ChapterTransitionState())
        val available = Velocity(0f, 1_500f)

        assertEquals(Velocity.Zero, connection.onPreFling(available))
    }

    @Test
    fun `fling apres abandon de transition est laisse au scrollable enfant`() = runTest {
        val state = ChapterTransitionState().apply {
            thresholdPx = 200f
            onDrag(20f, ChapterTransitionDirection.NEXT)
        }
        var cancelled = false
        val connection = connection(
            state = state,
            isSelectionActive = { true },
            onCancel = { cancelled = true },
        )

        assertEquals(Velocity.Zero, connection.onPreFling(Velocity(0f, -1_500f)))
        assertTrue(cancelled)
        assertFalse(state.isDragging)
    }

    private fun connection(
        state: ChapterTransitionState,
        isSelectionActive: () -> Boolean = { false },
        onCancel: () -> Unit = {},
    ) = ChapterTransitionConnection(
        state = state,
        orientation = Orientation.Vertical,
        canPullPrevious = { true },
        canPullNext = { true },
        isSelectionActive = isSelectionActive,
        onCommit = {},
        onCancel = onCancel,
    )
}
