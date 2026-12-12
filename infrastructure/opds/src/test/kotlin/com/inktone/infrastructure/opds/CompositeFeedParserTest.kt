package com.inktone.infrastructure.opds

import com.inktone.domain.service.OpdsParseResult
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Choix de l'analyseur d'après le contenu du flux (plan Catalogues web, tâche 2.1). */
@RunWith(RobolectricTestRunner::class)
class CompositeFeedParserTest {

    private val parser = CompositeFeedParser(XmlOpdsFeedParser(), Opds2JsonFeedParser())

    private fun title(body: String) = (parser.parse(body, "https://ex.com/feed") as OpdsParseResult.Success).feed.title

    @Test
    fun un_flux_json_va_au_parseur_opds_2() {
        assertEquals("Flux JSON", title("  \n{ \"metadata\": { \"title\": \"Flux JSON\" } }"))
    }

    @Test
    fun un_flux_json_precede_d_un_bom_va_au_parseur_opds_2() {
        assertEquals("Flux JSON", title("\uFEFF{ \"metadata\": { \"title\": \"Flux JSON\" } }"))
    }

    @Test
    fun un_flux_atom_va_au_parseur_xml() {
        assertEquals("Flux Atom", title("<?xml version=\"1.0\"?><feed xmlns=\"http://www.w3.org/2005/Atom\"><title>Flux Atom</title></feed>"))
    }
}
