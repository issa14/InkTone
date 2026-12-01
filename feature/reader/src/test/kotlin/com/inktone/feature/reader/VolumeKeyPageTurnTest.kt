package com.inktone.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VolumeKeyPageTurnTest {

    private fun active(mode: ReadingMode, enabled: Boolean = true, isPdf: Boolean = false, isPlaying: Boolean = false) =
        volumeKeysDriveReading(enabled, mode, isPdf, isPlaying)

    @Test
    fun actives_dans_les_deux_modes_sauf_reglage_coupe() {
        ReadingMode.entries.forEach { mode ->
            assertTrue(active(mode))
            assertFalse(active(mode, enabled = false))
        }
    }

    @Test
    fun un_pdf_est_toujours_pagine_meme_pendant_la_narration() {
        ReadingMode.entries.forEach { mode ->
            assertTrue(active(mode, isPdf = true, isPlaying = true))
            assertFalse(active(mode, isPdf = true, enabled = false))
        }
    }

    @Test
    fun pendant_la_narration_elles_reglent_le_volume_en_defilement_seulement() {
        assertFalse(active(ReadingMode.SCROLL, isPlaying = true))
        assertTrue(active(ReadingMode.PAGED, isPlaying = true))
    }

    @Test
    fun le_defilement_garde_deux_lignes_de_repere() {
        assertEquals(1_880f, volumeKeyScrollDistance(viewportPx = 2_000, lineHeightPx = 60f), 0.01f)
    }

    @Test
    fun en_tres_grande_police_il_avance_d_un_demi_ecran_au_moins() {
        assertEquals(400f, volumeKeyScrollDistance(viewportPx = 800, lineHeightPx = 300f), 0.01f)
    }
}
