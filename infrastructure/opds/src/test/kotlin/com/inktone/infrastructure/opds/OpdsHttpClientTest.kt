package com.inktone.infrastructure.opds

import com.inktone.core.testing.fake.FakeOpdsCredentialsStore
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsDownloadResult
import com.inktone.domain.service.OpdsFetchResult
import com.inktone.domain.service.WebDownloadContext
import kotlinx.coroutines.test.runTest
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Lot 13, tâche 13.2.8 — injection Basic Auth conditionnelle, requête sans credentials sans en-tête. */
class OpdsHttpClientTest {

    private val server = MockWebServer()

    @Before fun setUp() { server.start() }

    @After fun tearDown() { server.shutdown() }

    private val client = OkHttpClient.Builder().build()

    private val noCookies = object : WebCookieSource {
        override fun cookieHeaderFor(url: String): String? = null
    }

    /** Cookies de vue web connus pour les seules adresses commençant par [prefix]. */
    private fun cookiesFor(prefix: String, header: String) = object : WebCookieSource {
        override fun cookieHeaderFor(url: String): String? = header.takeIf { url.startsWith(prefix) }
    }

    @Test
    fun fetch_avec_credentials_stockes_pose_l_en_tete_authorization_basic() = runTest {
        val store = FakeOpdsCredentialsStore().apply { setCredentials("cat-1", "alice", "s3cret") }
        val http = DefaultOpdsHttpClient(client, store, noCookies)
        server.enqueue(MockResponse().setBody("<feed/>"))

        http.fetch(server.url("/catalog.opds").toString(), "cat-1")

        val recorded = server.takeRequest()
        assertEquals(Credentials.basic("alice", "s3cret"), recorded.getHeader("Authorization"))
    }

    @Test
    fun fetch_sans_catalogId_ne_pose_aucun_en_tete() = runTest {
        val store = FakeOpdsCredentialsStore().apply { setCredentials("cat-1", "alice", "s3cret") }
        val http = DefaultOpdsHttpClient(client, store, noCookies)
        server.enqueue(MockResponse().setBody("<feed/>"))

        http.fetch(server.url("/catalog.opds").toString(), null)

        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Authorization"))
    }

    @Test
    fun fetch_avec_catalogId_sans_credentials_stockes_ne_pose_aucun_en_tete() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies)
        server.enqueue(MockResponse().setBody("<feed/>"))

        http.fetch(server.url("/catalog.opds").toString(), "cat-inconnu")

        val recorded = server.takeRequest()
        assertNull(recorded.getHeader("Authorization"))
    }

    @Test
    fun fetch_sur_401_renvoie_unauthorized() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies)
        server.enqueue(MockResponse().setResponseCode(401))

        val result = http.fetch(server.url("/catalog.opds").toString(), "cat-1")

        assertTrue(result is OpdsFetchResult.Failure)
        assertEquals(OpdsFailureReason.UNAUTHORIZED, (result as OpdsFetchResult.Failure).reason)
    }

    @Test
    fun fetch_refuse_par_le_serveur_est_un_refus_et_non_une_panne_reseau() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))

        val result = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies).fetch(server.url("/opds").toString(), null)

        assertEquals(OpdsFailureReason.BLOCKED, (result as OpdsFetchResult.Failure).reason)
    }

    @Test
    fun fetch_sur_erreur_serveur_est_une_erreur_serveur() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        val result = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies).fetch(server.url("/opds").toString(), null)

        assertEquals(OpdsFailureReason.SERVER_ERROR, (result as OpdsFetchResult.Failure).reason)
    }

    @Test
    fun fetch_sur_un_flux_opds_2_rend_son_corps_json() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies)
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/opds+json").setBody("""{"metadata":{}}"""),
        )

        val result = http.fetch(server.url("/catalog").toString(), "cat-1")

        assertEquals("""{"metadata":{}}""", (result as OpdsFetchResult.Success).body)
    }
    @Test
    fun un_telechargement_web_reprend_page_user_agent_et_cookies_de_la_vue_web() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), cookiesFor(server.url("/").toString(), "sid=abc; lang=fr"))
        server.enqueue(MockResponse().setHeader("Content-Type", "application/epub+zip").setBody("PK"))

        val result = http.download(
            server.url("/livre.epub").toString(), "web-1",
            WebDownloadContext(pageUrl = "https://site.example/livres.htm", userAgent = "Mozilla/5.0 WebView"),
        )

        assertTrue(result is OpdsDownloadResult.Success)
        val recorded = server.takeRequest()
        assertEquals("https://site.example/livres.htm", recorded.getHeader("Referer"))
        assertEquals("Mozilla/5.0 WebView", recorded.getHeader("User-Agent"))
        assertEquals("sid=abc; lang=fr", recorded.getHeader("Cookie"))
    }

    @Test
    fun les_cookies_de_la_vue_web_ne_suivent_pas_une_redirection_vers_un_autre_hote() = runTest {
        val other = MockWebServer().apply { start() }
        try {
            val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), cookiesFor(server.url("/").toString(), "sid=abc"))
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/livre.epub")))
            other.enqueue(MockResponse().setHeader("Content-Type", "application/epub+zip").setBody("PK"))

            http.download(server.url("/telecharger").toString(), "web-1", WebDownloadContext(null, null))

            assertEquals("sid=abc", server.takeRequest().getHeader("Cookie"))
            assertNull(other.takeRequest().getHeader("Cookie"))
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun un_telechargement_opds_n_envoie_aucun_cookie_de_la_vue_web() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), cookiesFor(server.url("/").toString(), "sid=abc"))
        server.enqueue(MockResponse().setHeader("Content-Type", "application/epub+zip").setBody("PK"))

        http.download(server.url("/livre.epub").toString(), "cat-1")

        assertNull(server.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun une_page_html_recue_a_la_place_du_fichier_est_refusee() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies)
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody("<html><body>Connexion</body></html>"))

        val result = http.download(server.url("/livre.epub").toString(), "web-1", WebDownloadContext(null, null))

        assertEquals(OpdsFailureReason.RECEIVED_WEB_PAGE, (result as OpdsDownloadResult.Failure).reason)
    }

    @Test
    fun une_page_html_servie_comme_fichier_binaire_est_refusee() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies)
        server.enqueue(MockResponse().setHeader("Content-Type", "application/octet-stream").setBody("\n  <!DOCTYPE html><html></html>"))

        val result = http.download(server.url("/get?id=1").toString(), "cat-1")

        assertEquals(OpdsFailureReason.RECEIVED_WEB_PAGE, (result as OpdsDownloadResult.Failure).reason)
    }

    @Test
    fun un_texte_brut_reste_un_fichier_telecharge() = runTest {
        val http = DefaultOpdsHttpClient(client, FakeOpdsCredentialsStore(), noCookies)
        server.enqueue(MockResponse().setHeader("Content-Type", "text/plain; charset=utf-8").setBody("Il était une fois."))

        val result = http.download(server.url("/conte.txt").toString(), "web-1", WebDownloadContext(null, null))

        assertTrue(result is OpdsDownloadResult.Success)
    }
}
