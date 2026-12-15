package com.inktone.infrastructure.parser

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Le sens des pages est celui que déclare le spine (`page-progression-direction`). */
@RunWith(AndroidJUnit4::class)
class ReadiumResourceResolverProgressionTest {

    private suspend fun rightToLeft(spineAttribute: String, fileName: String): Boolean {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="id" version="3.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:title>Sens des pages</dc:title>
    <dc:identifier id="id">urn:uuid:$fileName</dc:identifier>
    <dc:language>ar</dc:language>
    <meta property="dcterms:modified">2026-12-15T10:00:00Z</meta>
  </metadata>
  <manifest>
    <item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
  </manifest>
  <spine $spineAttribute><itemref idref="c1"/></spine>
</package>"""
        val chapter = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml"><body><p>نص.</p></body></html>"""
        val nav = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
<nav epub:type="toc"><ol><li><a href="c1.xhtml">1</a></li></ol></nav></body></html>"""
        val epubFile = TestEpubBuilder.writeToCache(
            context,
            fileName,
            mapOf(
                "mimetype" to TestEpubBuilder.text(TestEpubBuilder.MIMETYPE),
                "META-INF/container.xml" to TestEpubBuilder.text(TestEpubBuilder.CONTAINER_XML),
                "OEBPS/content.opf" to TestEpubBuilder.text(opf),
                "OEBPS/c1.xhtml" to TestEpubBuilder.text(chapter),
                "OEBPS/nav.xhtml" to TestEpubBuilder.text(nav),
            ),
        )
        val resolver = ReadiumResourceResolver(ReadiumPublicationRegistry(context))
        resolver.open(fileName, epubFile.absolutePath)
        return try {
            resolver.pagesProgressRightToLeft(fileName)
        } finally {
            resolver.close()
        }
    }

    @Test
    fun un_spine_de_droite_a_gauche_est_reconnu() = runTest {
        assertEquals(true, rightToLeft("""page-progression-direction="rtl"""", "fixture-rtl.epub"))
    }

    @Test
    fun sans_sens_declare_les_pages_vont_de_gauche_a_droite() = runTest {
        assertEquals(false, rightToLeft("", "fixture-ltr.epub"))
    }
}
