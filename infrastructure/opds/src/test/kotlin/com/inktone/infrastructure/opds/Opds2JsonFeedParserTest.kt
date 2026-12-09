package com.inktone.infrastructure.opds

import com.inktone.domain.model.OpdsFeed
import com.inktone.domain.model.OpdsItem
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsParseResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/** Flux OPDS 2.0 (plan Catalogues web, tâche 2.3) — fixtures d'après `test.opds.io`. */
class Opds2JsonFeedParserTest {

    private val parser = Opds2JsonFeedParser()
    private val defaultLocale = Locale.getDefault()

    @Before fun setUp() { Locale.setDefault(Locale.FRENCH) }

    @After fun tearDown() { Locale.setDefault(defaultLocale) }

    private fun fixture(name: String) = javaClass.getResource("/opds2/$name")!!.readText()

    private fun parse(name: String, baseUrl: String): OpdsFeed =
        (parser.parse(fixture(name), baseUrl) as OpdsParseResult.Success).feed

    private val publications by lazy { parse("publications.json", "https://test.opds.io/2.0/publications.json") }
    private val home by lazy { parse("home.json", "https://test.opds.io/2.0/home.json") }

    private fun book(title: String) = publications.items.filterIsInstance<OpdsItem.Book>().single { it.title == title }

    @Test
    fun une_publication_donne_un_livre_complet_aux_adresses_resolues() {
        assertEquals(
            OpdsItem.Book(
                title = "Voyage au centre de la Terre",
                authors = listOf("Jules Verne"),
                coverUrl = "https://test.opds.io/assets/centredelaterre/small.jpg",
                acquisitionHref = "https://test.opds.io/assets/centredelaterre/file.epub",
                mimeType = "application/epub+zip",
                summary = "Le professeur Lidenbrock trouve un document.\nIl part pour l'Islande.",
            ),
            book("Voyage au centre de la Terre"),
        )
    }

    @Test
    fun l_epub_est_prefere_au_pdf() {
        val moby = book("Moby-Dick")

        assertEquals("https://test.opds.io/assets/moby/file.epub", moby.acquisitionHref)
        assertEquals(listOf("Herman Melville"), moby.authors)
    }

    @Test
    fun un_auteur_se_lit_en_chaine_en_objet_ou_en_tableau() {
        assertEquals(listOf("Marie Dupont", "Jean Martin", "Lise Moreau"), book("Contes à trois voix").authors)
    }

    @Test
    fun un_livre_sous_drm_garde_son_type_pour_etre_refuse_au_telechargement() {
        assertEquals("application/vnd.readium.lcp.license.v1.0+json", book("Livre sous LCP").mimeType)
    }

    @Test
    fun une_publication_sans_lien_d_acquisition_est_ignoree() {
        assertTrue(publications.items.none { (it as? OpdsItem.Book)?.title == "Fiche sans téléchargement" })
        assertEquals(4, publications.items.size)
    }

    @Test
    fun la_page_suivante_est_resolue_contre_le_flux() {
        assertEquals("https://test.opds.io/2.0/publications.json?page=2", publications.nextPageUrl)
    }

    @Test
    fun la_recherche_rfc_6570_devient_un_gabarit_opensearch() {
        assertEquals("https://test.opds.io/2.0/search?query={searchTerms}", publications.searchTemplateUrl)
    }

    @Test
    fun une_recherche_par_document_opensearch_n_est_pas_retenue() {
        assertNull(home.searchTemplateUrl)
    }

    @Test
    fun la_navigation_donne_des_dossiers_titres_ou_a_defaut_nommes_par_leur_adresse() {
        val folders = home.items.filterIsInstance<OpdsItem.Navigation>()

        assertEquals(OpdsItem.Navigation("Explorer", "https://test.opds.io/2.0/navigation.json"), folders[0])
        assertEquals(
            OpdsItem.Navigation("https://test.opds.io/2.0/publications.json", "https://test.opds.io/2.0/publications.json"),
            folders[1],
        )
    }

    @Test
    fun un_groupe_avec_sa_page_devient_un_dossier_sinon_son_contenu_est_repris() {
        val titles = home.items.map {
            when (it) {
                is OpdsItem.Navigation -> "dossier:${it.title}"
                is OpdsItem.Book -> "livre:${it.title}"
            }
        }

        assertEquals(
            listOf("dossier:Explorer", "dossier:https://test.opds.io/2.0/publications.json", "dossier:Classiques français", "dossier:Auteurs", "livre:Zadig"),
            titles,
        )
        assertEquals("https://test.opds.io/2.0/classiques.json", (home.items[2] as OpdsItem.Navigation).href)
    }

    @Test
    fun un_titre_traduit_se_lit_dans_la_langue_de_l_appareil() {
        assertEquals("Catalogue de test OPDS 2.0", home.title)
    }

    @Test
    fun un_json_illisible_ou_qui_n_est_pas_un_objet_est_un_flux_malforme() {
        listOf("{ \"metadata\": ", "[1, 2]").forEach { body ->
            val result = parser.parse(body, "https://ex.com/feed.json")
            assertEquals(OpdsFailureReason.MALFORMED_FEED, (result as OpdsParseResult.Failure).reason)
        }
    }
}
