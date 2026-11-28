package com.inktone.infrastructure.parser

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.service.ParseResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Auteurs d'un EPUB 3 dont les `dc:creator` mêlent l'auteur, un traducteur (`trl`) et un
 * préfacier (`wpr`), rôles déclarés par raffinement — forme réelle d'une intégrale de
 * fantasy (Univers Poche) où la Bibliothèque montrait le traducteur et le préfacier.
 */
@RunWith(AndroidJUnit4::class)
class ReadiumPublicationParserAuthorsTest {

    @Test
    fun seuls_les_createurs_auteurs_sont_retenus_comme_auteurs() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="ean" version="3.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
    <dc:title id="t1">Intégrale de test</dc:title>
    <dc:creator id="creator02">Jacques Traducteur</dc:creator>
    <dc:creator id="creator03">Emma Préfacière</dc:creator>
    <dc:creator id="id">Auteur Véritable</dc:creator>
    <dc:identifier id="ean">urn:uuid:test-auteurs</dc:identifier>
    <dc:language>fr</dc:language>
    <opf:meta refines="#t1" property="title-type">main</opf:meta>
    <meta property="role" refines="#creator02" scheme="marc:relators">trl</meta>
    <meta property="display-seq" refines="#creator02">2</meta>
    <meta property="role" refines="#creator03" scheme="marc:relators">wpr</meta>
    <meta property="display-seq" refines="#creator03">3</meta>
    <meta property="dcterms:modified">2023-11-30T14:26:34Z</meta>
  </metadata>
  <manifest>
    <item id="chapter1" href="chapter1.xhtml" media-type="application/xhtml+xml"/>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
  </manifest>
  <spine>
    <itemref idref="chapter1"/>
  </spine>
</package>"""
        val chapter = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml"><body><p>Premier chapitre.</p></body></html>"""
        val nav = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
<nav epub:type="toc"><ol><li><a href="chapter1.xhtml">Chapitre 1</a></li></ol></nav></body></html>"""
        val epubFile = TestEpubBuilder.writeToCache(
            context,
            "fixture-auteurs-roles.epub",
            mapOf(
                "mimetype" to TestEpubBuilder.text(TestEpubBuilder.MIMETYPE),
                "META-INF/container.xml" to TestEpubBuilder.text(TestEpubBuilder.CONTAINER_XML),
                "OEBPS/content.opf" to TestEpubBuilder.text(opf),
                "OEBPS/chapter1.xhtml" to TestEpubBuilder.text(chapter),
                "OEBPS/nav.xhtml" to TestEpubBuilder.text(nav),
            ),
        )

        val result = ReadiumPublicationParser(context, CoverStorage(context)).parse(epubFile.absolutePath)

        val authors = (result as ParseResult.Success).metadata.authors
        assertEquals(listOf("Auteur Véritable"), authors)
    }
}
