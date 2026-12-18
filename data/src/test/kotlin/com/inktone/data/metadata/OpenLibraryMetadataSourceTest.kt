package com.inktone.data.metadata

import com.inktone.domain.model.MetadataQuery
import com.inktone.domain.model.OnlineMetadata
import com.inktone.domain.model.OnlineMetadataLookup
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenLibraryMetadataSourceTest {

    private val server = MockWebServer()
    private val source by lazy { OpenLibraryMetadataSource(OkHttpClient(), server.url("/")) }
    private val query = MetadataQuery("L'étranger", "Albert Camus", "fr")

    @After
    fun tearDown() = server.shutdown()

    private val search = """
        {"docs":[
          {"key":"/works/OL2W","title":"Novels (La chute / L'Étranger)","author_name":["Albert Camus"],"cover_i":8},
          {"key":"/works/OL3W","title":"L eTRANGER","author_name":["Autre Auteur"],"cover_i":9},
          {"key":"/works/OL1W","title":"L’étranger","author_name":["Albert Camus"],"cover_i":13151269}
        ]}
    """.trimIndent()

    @Test
    fun la_fiche_retenue_est_celle_du_meme_titre_et_du_meme_auteur() = runTest {
        server.enqueue(MockResponse().setBody(search))
        server.enqueue(
            MockResponse().setBody(
                """{"description":{"type":"/type/text","value":"*L'Étranger* est le premier roman de Camus. ([source][1])\n\n[1]: https://fr.wikipedia.org"},
                   "subjects":["Fiction","nyt:fiction=2020","Philosophical Novels"],"covers":[-1, 42]}""",
            ),
        )

        val lookup = source.find(query)

        assertEquals(
            OnlineMetadataLookup.Found(
                OnlineMetadata(
                    title = "L’étranger",
                    authors = listOf("Albert Camus"),
                    description = "L'Étranger est le premier roman de Camus.",
                    subjects = listOf("Fiction", "Philosophical Novels"),
                    coverUrl = "https://covers.openlibrary.org/b/id/42-L.jpg",
                ),
            ),
            lookup,
        )
        val sent = server.takeRequest().requestUrl!!
        assertEquals("L'étranger", sent.queryParameter("title"))
        assertEquals("Albert Camus", sent.queryParameter("author"))
        assertEquals("/works/OL1W.json", server.takeRequest().path)
    }

    @Test
    fun aucun_titre_correspondant_rien_n_est_trouve() = runTest {
        server.enqueue(MockResponse().setBody("""{"docs":[{"key":"/works/X","title":"La Peste","author_name":["Albert Camus"]}]}"""))

        assertEquals(OnlineMetadataLookup.NotFound, source.find(query))
    }

    @Test
    fun service_en_erreur_injoignable() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))

        assertEquals(OnlineMetadataLookup.Unreachable, source.find(query))
    }

    @Test
    fun un_sous_titre_ne_cache_pas_le_livre() {
        val match = bestMatch(
            """{"docs":[{"key":"/works/D","title":"Dune: roman","author_name":["Frank Herbert"]}]}""",
            MetadataQuery("Dune", "Frank Herbert", null),
        )
        assertEquals("/works/D", match?.workKey)
    }

    @Test
    fun une_oeuvre_sans_resume_garde_ses_sujets() {
        val work = parseWork("""{"subjects":["Science fiction"]}""")
        assertNull(work.description)
        assertEquals(listOf("Science fiction"), work.subjects)
    }

    @Test
    fun le_resume_perd_ses_renvois_de_fin() {
        assertEquals("Texte.", cleanDescription("Texte.\n\n----------\nAlso contained in:\n- Recueil"))
    }
}
