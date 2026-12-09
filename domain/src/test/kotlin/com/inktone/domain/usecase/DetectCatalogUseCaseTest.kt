package com.inktone.domain.usecase

import com.inktone.domain.service.CatalogDiscovery
import com.inktone.domain.service.CatalogProbe
import com.inktone.domain.service.OpdsCredentials
import com.inktone.domain.service.OpdsFailureReason
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DetectCatalogUseCaseTest {

    private class RecordingProbe(private val answer: CatalogDiscovery) : CatalogProbe {
        var url: String? = null
        var credentials: OpdsCredentials? = null
        override suspend fun probe(url: String, credentials: OpdsCredentials?): CatalogDiscovery {
            this.url = url
            this.credentials = credentials
            return answer
        }
    }

    @Test
    fun une_adresse_sans_schema_est_sondee_en_https() = runTest {
        val probe = RecordingProbe(CatalogDiscovery.WebSite("https://beq.ebooksgratuits.com/"))

        DetectCatalogUseCase(probe)("  beq.ebooksgratuits.com ", null, null)

        assertEquals("https://beq.ebooksgratuits.com", probe.url)
    }

    @Test
    fun une_adresse_avec_schema_est_sondee_telle_quelle() = runTest {
        val probe = RecordingProbe(CatalogDiscovery.WebSite("http://ex.com/"))

        DetectCatalogUseCase(probe)("http://ex.com", null, null)

        assertEquals("http://ex.com", probe.url)
    }

    @Test
    fun les_identifiants_saisis_accompagnent_la_sonde() = runTest {
        val probe = RecordingProbe(CatalogDiscovery.Opds("https://ex.com/opds", foundInPage = false))

        val result = DetectCatalogUseCase(probe)("https://ex.com/opds", " alice ", "pw")

        assertEquals(OpdsCredentials("alice", "pw"), probe.credentials)
        assertEquals(CatalogDetection.Opds("https://ex.com/opds", foundInPage = false), result)
    }

    @Test
    fun un_flux_annonce_par_une_page_est_retenu() = runTest {
        val probe = RecordingProbe(CatalogDiscovery.Opds("https://ex.com/opds", foundInPage = true))

        val result = DetectCatalogUseCase(probe)("https://ex.com", null, null)

        assertEquals(CatalogDetection.Opds("https://ex.com/opds", foundInPage = true), result)
    }

    @Test
    fun un_site_web_sans_identifiants_est_un_site_web() = runTest {
        val probe = RecordingProbe(CatalogDiscovery.WebSite("https://ex.com/"))

        assertEquals(CatalogDetection.WebSite("https://ex.com/"), DetectCatalogUseCase(probe)("ex.com", null, null))
    }

    @Test
    fun des_identifiants_pour_un_site_web_sont_signales() = runTest {
        val probe = RecordingProbe(CatalogDiscovery.WebSite("https://ex.com/"))

        assertEquals(CatalogDetection.CredentialsWithoutFeed, DetectCatalogUseCase(probe)("ex.com", "alice", "pw"))
    }

    @Test
    fun un_echec_de_sonde_est_rapporte() = runTest {
        val failure = CatalogDiscovery.Failure(OpdsFailureReason.NETWORK, "injoignable")
        val probe = RecordingProbe(failure)

        assertEquals(CatalogDetection.Failure(failure), DetectCatalogUseCase(probe)("ex.com", null, null))
    }
}
