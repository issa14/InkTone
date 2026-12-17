package com.inktone.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class BrightnessSwipeTest {

    @Test
    fun `glisser vers le haut eclaircit, vers le bas assombrit`() {
        assertEquals(0.6f, brightnessAfterSwipe(0.5f, 120f, 2_000f), 0.0001f)
        assertEquals(0.4f, brightnessAfterSwipe(0.5f, -120f, 2_000f), 0.0001f)
    }

    @Test
    fun `six dixiemes de la hauteur parcourent toute l echelle, bornee`() {
        assertEquals(1f, brightnessAfterSwipe(0f, 1_200f, 2_000f), 0.0001f)
        assertEquals(1f, brightnessAfterSwipe(0.8f, 1_000f, 2_000f), 0.0001f)
        assertEquals(0.01f, brightnessAfterSwipe(0.2f, -1_000f, 2_000f), 0.0001f)
    }

    @Test
    fun `une hauteur nulle laisse la luminosite`() {
        assertEquals(0.3f, brightnessAfterSwipe(0.3f, 50f, 0f), 0.0001f)
    }
}
