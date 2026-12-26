package com.inktone.data.dictionary

import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.service.DictionaryDownload
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI
import java.security.MessageDigest

class FreeDictionaryCatalogTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()

    // Les adresses du catalogue sont en HTTPS : l'essai les ramène au serveur local.
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val url = chain.request().url.newBuilder().scheme("http").host(server.hostName).port(server.port).build()
        chain.proceed(chain.request().newBuilder().url(url).build())
    }.build()
    private val catalog by lazy { FreeDictionaryCatalog(client, folder.root, "https://freedict.example/catalog.json") }

    @After
    fun tearDown() = server.shutdown()

    private fun entry(name: String, headwords: Int, platform: String = "stardict") = """
        {"name":"$name","headwords":"$headwords","releases":[
          {"platform":"src","URL":"https://freedict.example/src","size":"1","checksum":"x"},
          {"platform":"$platform","URL":"https://freedict.example/$name.tar.xz","size":"218960","checksum":"abc"}]}
    """

    private val content = ByteArray(100_000) { it.toByte() }

    private fun dictionary(checksum: String = sha512(content), size: Int = content.size) =
        OnlineDictionary("fra-spa", "fr", "es", 5_000, size.toLong(), "https://freedict.example/f", checksum)

    private fun sha512(bytes: ByteArray) = MessageDigest.getInstance("SHA-512").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun `la liste garde les dictionnaires StarDict utiles, langues en deux lettres quand elles existent`() = runTest {
        val entries = listOf(entry("fra-spa", 55_747), entry("ast-deu", 1_200), entry("wol-fra", 595), entry("eng-fra", 8_799, "dictd"))
        server.enqueue(MockResponse().setBody("[${entries.joinToString()}, {\"software\":{}}]"))

        val listed = catalog.list()!!

        assertEquals(listOf("fr" to "es", "ast" to "de"), listed.map { it.sourceLanguage to it.targetLanguage })
        assertEquals(218_960L, listed.first().sizeBytes)
        assertEquals("https://freedict.example/fra-spa.tar.xz", listed.first().url)
    }

    @Test
    fun `une panne ou une page de portail Wi-Fi ne donne pas de liste`() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody("<html>Connexion</html>"))

        assertNull(catalog.list())
        assertNull(catalog.list())
    }

    @Test
    fun `un fichier conforme est rendu, puis efface`() = runTest {
        server.enqueue(MockResponse().setBody(okio.Buffer().write(content)))
        val progress = mutableListOf<Float>()

        val ready = catalog.download(dictionary(), progress::add) as DictionaryDownload.Ready

        assertArrayEquals(content, File(URI(ready.localUri)).readBytes())
        assertEquals(1f, progress.last())
        catalog.discard(ready.localUri)
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test
    fun `un fichier altere, trop long ou absent ne laisse rien`() = runTest {
        repeat(2) { server.enqueue(MockResponse().setBody(okio.Buffer().write(content))) }
        server.enqueue(MockResponse().setResponseCode(404))

        assertEquals(DictionaryDownload.Corrupt, catalog.download(dictionary(checksum = "00")) {})
        assertEquals(DictionaryDownload.Corrupt, catalog.download(dictionary(size = 10)) {})
        assertEquals(DictionaryDownload.Unreachable, catalog.download(dictionary()) {})
        assertTrue(folder.root.list()!!.isEmpty())
    }

    @Test
    fun `un dictionnaire installe se reconnait a ses langues`() {
        val installed = listOf(InstalledDictionary("1", "français-español FreeDict+WikDict dictionary (fr-es)", 55_747))

        assertTrue(dictionary().isInstalledIn(installed))
        assertFalse(dictionary().copy(sourceLanguage = "es", targetLanguage = "fr").isInstalledIn(installed))
    }
}
