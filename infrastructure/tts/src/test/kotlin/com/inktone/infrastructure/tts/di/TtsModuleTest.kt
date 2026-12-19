package com.inktone.infrastructure.tts.di

import com.inktone.domain.service.EdgeServiceStatus
import com.inktone.domain.service.EdgeServiceStatusSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TtsModuleTest {

    // Variante play (ADR-035) : sans infrastructure/tts-edge, Edge est tenue pour indisponible.
    @Test
    fun sans_module_edge_le_service_edge_est_indisponible() = runTest {
        assertFalse(TtsModule.provideEdgeServiceStatusSource(emptySet()).current().enabled)
    }

    @Test
    fun avec_module_edge_son_etat_fait_foi() = runTest {
        val published = EdgeServiceStatus(enabled = true, message = "ok")

        assertEquals(published, TtsModule.provideEdgeServiceStatusSource(setOf(EdgeServiceStatusSource { published })).current())
    }

    @Test
    fun sans_module_edge_aucun_moteur_edge() {
        assertEquals(null, TtsModule.provideEdgeEngine(emptySet()))
    }
}
