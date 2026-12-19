package com.inktone.infrastructure.tts.edge

import com.inktone.domain.service.EdgeServiceStatus
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EdgeServiceStatusStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var cacheFile: File
    private var now = 1_800_000_000_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        cacheFile = File(folder.root, "edge-status.json")
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun store() = EdgeServiceStatusStore(
        OkHttpClient.Builder().build(),
        server.url("/edge-status.json").toString(),
        cacheFile,
    ) { now }

    private fun document(
        enabled: Boolean = true,
        message: String? = null,
        secMsGecVersion: String = "2-150.0.1.2",
        chromiumVersion: String = "150.0.1.2",
    ) = """
        {"schema": 1, "unknown": 0, "edge": {"enabled": $enabled,
          "message": ${message?.let { "\"$it\"" } ?: "null"},
          "secMsGecVersion": "$secMsGecVersion", "chromiumVersion": "$chromiumVersion"}}
    """.trimIndent()

    @Test
    fun applique_l_etat_publie_et_ses_versions() = runTest {
        server.enqueue(MockResponse().setBody(document(enabled = false, message = "Mise à jour en cours")))
        val store = store()

        assertEquals(EdgeServiceStatus(enabled = false, message = "Mise à jour en cours"), store.current())
        assertEquals("2-150.0.1.2", store.protocolVersions.secMsGecVersion)
        assertEquals("150", store.protocolVersions.chromiumMajor)
    }

    @Test
    fun ne_relit_pas_le_reseau_avant_un_jour() = runTest {
        server.enqueue(MockResponse().setBody(document()))
        server.enqueue(MockResponse().setBody(document(enabled = false)))
        val store = store()

        store.current()
        now += EdgeServiceStatusStore.REFRESH_INTERVAL_MILLIS - 1
        assertEquals(EdgeServiceStatus.AVAILABLE, store.current())
        assertEquals(1, server.requestCount)

        now += 1
        assertFalse(store.current().enabled)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun repart_du_cache_disque_sans_reseau_le_meme_jour() = runTest {
        server.enqueue(MockResponse().setBody(document(enabled = false)))
        store().current()

        assertFalse("nouveau processus, même jour", store().current().enabled)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun un_echec_garde_l_etat_precedent_et_n_insiste_pas() = runTest {
        server.enqueue(MockResponse().setBody(document(enabled = false)))
        val store = store()
        store.current()

        now += EdgeServiceStatusStore.REFRESH_INTERVAL_MILLIS
        server.enqueue(MockResponse().setResponseCode(404))
        assertFalse(store.current().enabled)
        assertFalse("pas de nouvel essai à chaque phrase", store.current().enabled)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun sans_reseau_ni_cache_edge_reste_disponible() = runTest {
        server.shutdown()

        assertEquals(EdgeServiceStatus.AVAILABLE, store().current())
    }

    @Test
    fun ignore_une_version_hors_motif() {
        val state = EdgeRemoteState.parse(document(secMsGecVersion = "2-1.0&x=y", chromiumVersion = "abc"))!!

        assertEquals(EdgeTtsClient.SEC_MS_GEC_VERSION, state.versions.secMsGecVersion)
        assertEquals(EdgeTtsClient.CHROMIUM_VERSION, state.versions.chromiumVersion)
    }

    @Test
    fun refuse_un_document_illisible_ou_d_un_autre_schema() {
        assertNull(EdgeRemoteState.parse("<html>"))
        assertNull(EdgeRemoteState.parse("""{"schema": 2, "edge": {"enabled": false}}"""))
    }

    @Test
    fun message_vide_vaut_message_par_defaut() {
        assertNull(EdgeRemoteState.parse(document(enabled = false, message = "  "))!!.status.message)
    }
}
