package com.inktone.feature.reader

import com.inktone.domain.model.FixedPageRegion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class FixedPageCropTest {

    /** Vignette blanche de 100 × 200 avec de l'encre sur les rectangles donnés (x1, y1, x2, y2 exclus). */
    private fun page(vararg ink: IntArray): ByteBuffer {
        val buffer = ByteBuffer.allocate(100 * 200 * 4)
        for (y in 0 until 200) for (x in 0 until 100) {
            val dark = ink.any { (x1, y1, x2, y2) -> x in x1 until x2 && y in y1 until y2 }
            val value = (if (dark) 20 else 250).toByte()
            buffer.put(value).put(value).put(value).put(-1)
        }
        return buffer
    }

    private fun assertFrame(expected: PageFrame, actual: PageFrame?) {
        checkNotNull(actual)
        assertEquals(expected.left, actual.left, 0.001f)
        assertEquals(expected.top, actual.top, 0.001f)
        assertEquals(expected.right, actual.right, 0.001f)
        assertEquals(expected.bottom, actual.bottom, 0.001f)
    }

    @Test
    fun `le cadre englobe l'encre avec une petite marge`() {
        assertFrame(PageFrame(0.18f, 0.08f, 0.82f, 0.92f), inkFrame(page(intArrayOf(20, 20, 80, 180)), 100, 200))
    }

    @Test
    fun `une page blanche n'a pas de cadre`() {
        assertNull(inkFrame(page(), 100, 200))
    }

    @Test
    fun `un bord de numerisation n'est pas rogne`() {
        assertFrame(PageFrame(0f, 0f, 0.72f, 1f), inkFrame(page(intArrayOf(0, 0, 2, 200), intArrayOf(30, 30, 70, 170)), 100, 200))
    }

    @Test
    fun `le cadre commun ignore la page la plus debordante`() {
        val text = PageFrame(0.2f, 0.1f, 0.8f, 0.9f)
        val plate = PageFrame(0.01f, 0.01f, 0.99f, 0.99f)
        assertEquals(text, commonFrame(List(5) { text } + plate))
        assertNull("trop peu de pages pour écarter la planche : rien à rogner", commonFrame(List(3) { text } + plate))
        assertEquals(plate, text.union(plate))
    }

    @Test
    fun `sans marge a gagner on ne rogne pas`() {
        assertNull(commonFrame(listOf(PageFrame(0.01f, 0.01f, 0.99f, 0.99f))))
        assertNull(commonFrame(emptyList()))
    }

    @Test
    fun `une region de la page rognee est placee dans la page entiere`() {
        val frame = PageFrame(0.2f, 0.1f, 0.8f, 0.9f)
        val whole = frame.toWholePage(FixedPageRegion(600, 800, left = 30, top = 40, widthPx = 100, heightPx = 50))
        assertEquals(1000, whole.pageWidthPx)
        assertEquals(1000, whole.pageHeightPx)
        assertEquals(230, whole.left)
        assertEquals(140, whole.top)
        assertEquals(100, whole.widthPx)
        val full = FixedPageRegion.wholePage(600, 800)
        assertEquals(full, PageFrame.FULL.toWholePage(full))
    }

    @Test
    fun `l'echantillon d'une parite saute la couverture et s'etale sur le livre`() {
        assertEquals(listOf(2, 4), framePageSamples(6, parity = 0))
        val samples = framePageSamples(1_000, parity = 1)
        assertEquals(6, samples.size)
        assertTrue(samples.all { it % 2 == 1 })
        assertEquals(3, samples.first())
        assertEquals(999, samples.last())
    }
}
