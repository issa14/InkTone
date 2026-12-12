package com.inktone.infrastructure.opds

import com.inktone.domain.service.CatalogDiscovery
import com.inktone.domain.service.OpdsCredentials
import com.inktone.domain.service.OpdsFailureReason
import kotlinx.coroutines.test.runTest
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Détection de la nature d'une adresse de catalogue (plan Catalogues web, tâche 1.3). */
class HttpCatalogProbeTest {

    private val server = MockWebServer()
    private val probe = HttpCatalogProbe(OkHttpClient.Builder().build())

    @Before fun setUp() { server.start() }

    @After fun tearDown() { server.shutdown() }

    private fun url(path: String) = server.url(path).toString()

    private fun html(head: String) = MockResponse()
        .setHeader("Content-Type", "text/html; charset=utf-8")
        .setBody("<!DOCTYPE html><html><head><title>Livres</title>$head</head><body>Accueil</body></html>")

    @Test
    fun un_flux_atom_annonce_par_son_type_est_un_flux_opds() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/atom+xml;profile=opds-catalog").setBody("<feed/>"))

        assertEquals(CatalogDiscovery.Opds(url("/opds"), foundInPage = false), probe.probe(url("/opds"), null))
    }

    @Test
    fun un_flux_atom_servi_en_text_xml_est_reconnu_a_son_contenu() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "text/xml")
                .setBody("<?xml version=\"1.0\"?>\n<feed xmlns=\"http://www.w3.org/2005/Atom\"></feed>"),
        )

        assertEquals(CatalogDiscovery.Opds(url("/opds"), foundInPage = false), probe.probe(url("/opds"), null))
    }

    @Test
    fun un_flux_opds_2_json_est_un_flux_opds() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/opds+json").setBody("{\"publications\":[]}"))

        assertEquals(CatalogDiscovery.Opds(url("/opds2"), foundInPage = false), probe.probe(url("/opds2"), null))
    }

    @Test
    fun une_page_qui_annonce_un_flux_atom_donne_ce_flux_resolu() = runTest {
        server.enqueue(
            html(
                "<link rel=\"related\" href=\"../opds/catalog.xml\" " +
                    "type=\"application/atom+xml;profile=opds-catalog;kind=navigation\" title=\"OPDS\">",
            ),
        )

        assertEquals(
            CatalogDiscovery.Opds(url("/opds/catalog.xml"), foundInPage = true),
            probe.probe(url("/site/index.html"), null),
        )
    }

    @Test
    fun une_page_qui_annonce_les_deux_formats_donne_le_flux_atom() = runTest {
        server.enqueue(
            html(
                "<link rel=\"alternate\" href=\"/opds2.json\" type=\"application/opds+json\">" +
                    "<link rel=\"alternate\" href=\"/opds.xml\" type=\"application/atom+xml;profile=opds-catalog\">",
            ),
        )

        assertEquals(CatalogDiscovery.Opds(url("/opds.xml"), foundInPage = true), probe.probe(url("/"), null))
    }

    @Test
    fun une_page_sans_flux_annonce_est_un_site_web() = runTest {
        server.enqueue(html("<link rel=\"stylesheet\" href=\"/style.css\" type=\"text/css\">"))

        assertEquals(CatalogDiscovery.WebSite(url("/")), probe.probe(url("/"), null))
    }

    @Test
    fun une_page_xhtml_n_est_pas_prise_pour_un_flux_atom() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/xhtml+xml")
                .setBody("<?xml version=\"1.0\"?><html xmlns=\"http://www.w3.org/1999/xhtml\"><head></head><body><feed/></body></html>"),
        )

        assertEquals(CatalogDiscovery.WebSite(url("/")), probe.probe(url("/"), null))
    }

    @Test
    fun un_refus_d_acces_au_client_vaut_site_web() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("Just a moment..."))

        assertEquals(CatalogDiscovery.WebSite(url("/")), probe.probe(url("/"), null))
    }

    @Test
    fun une_authentification_requise_est_un_echec_type() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))

        val result = probe.probe(url("/opds"), null)

        assertTrue(result is CatalogDiscovery.Failure && result.reason == OpdsFailureReason.UNAUTHORIZED)
    }

    @Test
    fun les_identifiants_sont_poses_en_basic() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/atom+xml").setBody("<feed/>"))

        probe.probe(url("/opds"), OpdsCredentials("alice", "s3cret"))

        assertEquals(Credentials.basic("alice", "s3cret"), server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun une_adresse_invalide_est_un_echec_type_distinct_du_reseau() = runTest {
        val result = probe.probe("https://hote invalide/", null)

        assertTrue(result is CatalogDiscovery.Failure && result.reason == OpdsFailureReason.INVALID_ADDRESS)
    }

    @Test
    fun une_page_de_verification_anti_robot_vaut_site_web() = runTest {
        server.enqueue(MockResponse().setResponseCode(503).setHeader("cf-mitigated", "challenge").setBody("<html></html>"))

        assertEquals(CatalogDiscovery.WebSite(url("/")), probe.probe(url("/"), null))
    }

    @Test
    fun une_verification_reconnue_a_sa_page_vaut_site_web() = runTest {
        server.enqueue(MockResponse().setResponseCode(503).setBody("<html><title>Just a moment...</title></html>"))

        assertEquals(CatalogDiscovery.WebSite(url("/")), probe.probe(url("/"), null))
    }

    @Test
    fun une_erreur_du_serveur_n_est_pas_une_panne_reseau() = runTest {
        server.enqueue(MockResponse().setResponseCode(503).setBody("Maintenance"))

        val result = probe.probe(url("/opds"), null)

        assertTrue(result is CatalogDiscovery.Failure && result.reason == OpdsFailureReason.SERVER_ERROR)
    }

    @Test
    fun trop_de_requetes_est_un_refus_du_serveur() = runTest {
        server.enqueue(MockResponse().setResponseCode(429))

        val result = probe.probe(url("/opds"), null)

        assertTrue(result is CatalogDiscovery.Failure && result.reason == OpdsFailureReason.BLOCKED)
    }

    @Test
    fun un_cookie_pose_avant_une_redirection_est_renvoye_et_rompt_la_boucle() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.getHeader("Cookie")?.contains("session=ok") == true) {
                    MockResponse().setHeader("Content-Type", "application/atom+xml").setBody("<feed/>")
                } else {
                    MockResponse().setResponseCode(302).setHeader("Set-Cookie", "session=ok; Path=/").setHeader("Location", "/opds")
                }
        }

        assertEquals(CatalogDiscovery.Opds(url("/opds"), foundInPage = false), probe.probe(url("/opds"), null))
    }

    @Test
    fun une_boucle_de_redirections_est_une_erreur_du_serveur() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(302).setHeader("Location", "/opds")
        }

        val result = probe.probe(url("/opds"), null)

        assertTrue(result is CatalogDiscovery.Failure && result.reason == OpdsFailureReason.SERVER_ERROR)
    }

    @Test
    fun aucun_cookie_ne_passe_d_une_sonde_a_l_autre() = runTest {
        server.enqueue(MockResponse().setHeader("Set-Cookie", "session=ok; Path=/").setHeader("Content-Type", "application/atom+xml").setBody("<feed/>"))
        server.enqueue(MockResponse().setHeader("Content-Type", "application/atom+xml").setBody("<feed/>"))

        probe.probe(url("/opds"), null)
        probe.probe(url("/opds"), null)

        server.takeRequest()
        assertEquals(null, server.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun un_serveur_injoignable_est_une_panne_reseau() = runTest {
        val unreachable = url("/opds")
        server.shutdown()

        val result = probe.probe(unreachable, null)

        assertTrue(result is CatalogDiscovery.Failure && result.reason == OpdsFailureReason.NETWORK)
    }
}
