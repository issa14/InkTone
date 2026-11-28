package com.inktone.infrastructure.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class EpubCreatorRolesTest {

    private fun opf(metadata: String) = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
$metadata
  </metadata>
</package>"""

    @Test
    fun `les roles raffines EPUB 3 ecartent traducteur et prefacier`() {
        val text = opf(
            """
    <dc:creator id="c2">Jacques Collin</dc:creator>
    <dc:creator id="c3">Emmanuel Chastellière</dc:creator>
    <dc:creator id="c1">Tad Williams</dc:creator>
    <meta property="role" refines="#c2" scheme="marc:relators">trl</meta>
    <meta property="role" refines="#c3" scheme="marc:relators">wpr</meta>
    <meta property="role" refines="#c1" scheme="marc:relators">aut</meta>
            """,
        )
        assertEquals(listOf("Tad Williams"), EpubCreatorRoles.authorsIn(text))
    }

    @Test
    fun `l attribut opf role EPUB 2 est pris en compte`() {
        val text = opf(
            """
    <dc:creator opf:role="aut">Robin Hobb</dc:creator>
    <dc:creator opf:role="trl">Arnaud Mousnier-Lompré</dc:creator>
            """,
        )
        assertEquals(listOf("Robin Hobb"), EpubCreatorRoles.authorsIn(text))
    }

    @Test
    fun `un createur sans role est un auteur`() {
        val text = opf(
            """
    <dc:creator>Terry Pratchett</dc:creator>
    <dc:creator>Neil Gaiman</dc:creator>
            """,
        )
        assertEquals(listOf("Terry Pratchett", "Neil Gaiman"), EpubCreatorRoles.authorsIn(text))
    }

    @Test
    fun `sans aucun auteur la liste est vide et Readium garde la main`() {
        val text = opf("""    <dc:creator opf:role="edt">Collectif</dc:creator>""")
        assertEquals(emptyList<String>(), EpubCreatorRoles.authorsIn(text))
    }
}
