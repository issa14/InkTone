package com.inktone.infrastructure.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ShakeDetectorTest {

    private val strong = 30f // ≈ 3 g
    private val ms = 1_000_000L

    private fun ShakeDetector.peaks(vararg atMs: Long): List<Boolean> =
        atMs.map { onSample(strong, 0f, 0f, it * ms) }

    @Test
    fun `trois pics rapproches font une secousse`() {
        val detector = ShakeDetector()
        assertEquals(listOf(false, false, true), detector.peaks(0, 200, 400))
    }

    @Test
    fun `un mouvement isole ne suffit pas`() {
        val detector = ShakeDetector()
        assertEquals(listOf(false, false), detector.peaks(0, 200))
        assertFalse(detector.onSample(2f, 9.8f, 0f, 400 * ms))
    }

    @Test
    fun `des pics trop espaces ne font pas une secousse`() {
        val detector = ShakeDetector()
        assertEquals(listOf(false, false, false), detector.peaks(0, 700, 1_400))
    }

    @Test
    fun `les echantillons d un meme pic ne comptent qu une fois`() {
        val detector = ShakeDetector()
        assertEquals(listOf(false, false, false, false), detector.peaks(0, 20, 40, 60))
    }

    @Test
    fun `un meme geste ne declenche qu une fois`() {
        val detector = ShakeDetector()
        assertEquals(listOf(false, false, true, false, false, false), detector.peaks(0, 200, 400, 600, 800, 1_000))
        assertEquals(listOf(false, false, true), detector.peaks(2_000, 2_200, 2_400))
    }
}
