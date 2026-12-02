package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import com.inktone.feature.reader.selection.SelectionHandle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageHandleDragTest {

    @Test
    fun `la loupe vise au-dessus du doigt et vers l'interieur, puis disparait au lacher`() = runTest {
        val looked = mutableListOf<Offset>()
        var changed: Pair<Int, Int>? = null
        val drag = PageHandleDrag(
            scope = this,
            textOffsetAt = { looked += it; 50 },
            currentSelection = { 10..20 },
            onSelectionChanged = { anchor, focus -> changed = anchor to focus },
        )

        drag.onDrag(SelectionHandle.END, Offset(300f, 400f), handleRadius = 10f)
        testScheduler.advanceUntilIdle()

        assertEquals(Offset(290f, 370f), drag.target)
        assertEquals(listOf(Offset(290f, 370f)), looked)
        assertEquals(10 to 50, changed)

        drag.onDrag(SelectionHandle.END, null, handleRadius = 10f)
        assertNull(drag.target)
        assertEquals(false, drag.isDragging)
    }

    @Test
    fun `la poignee de debut vise vers la droite`() = runTest {
        val drag = PageHandleDrag(this, { 5 }, { 10..20 }, { _, _ -> })
        drag.onDrag(SelectionHandle.START, Offset(100f, 400f), handleRadius = 10f)
        testScheduler.advanceUntilIdle()
        assertEquals(Offset(110f, 370f), drag.target)
    }
}
