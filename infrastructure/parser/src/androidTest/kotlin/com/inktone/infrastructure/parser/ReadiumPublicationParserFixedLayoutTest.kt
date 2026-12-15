package com.inktone.infrastructure.parser

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.service.ParseResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Un EPUB `pre-paginated` est reconnu à l'import ; un livre recomposable ne l'est pas. */
@RunWith(AndroidJUnit4::class)
class ReadiumPublicationParserFixedLayoutTest {

    private suspend fun parse(layoutMeta: String, fileName: String): ParseResult.Success {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val opf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="id" version="3.0" prefix="rendition: http://www.idpf.org/vocab/rendition/#">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:title>Pages fixes</dc:title>
    <dc:identifier id="id">urn:uuid:$fileName</dc:identifier>
    <dc:language>fr</dc:language>
    $layoutMeta
    <meta property="dcterms:modified">2026-12-15T10:00:00Z</meta>
  </metadata>
  <manifest>
    <item id="p1" href="p1.xhtml" media-type="application/xhtml+xml"/>
    <item id="p2" href="p2.xhtml" media-type="application/xhtml+xml"/>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
  </manifest>
  <spine><itemref idref="p1"/><itemref idref="p2"/></spine>
</package>"""
        val page = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml"><head><meta name="viewport" content="width=600, height=800"/></head><body><p>Page.</p></body></html>"""
        val nav = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body>
<nav epub:type="toc"><ol><li><a href="p1.xhtml">Page 1</a></li></ol></nav></body></html>"""
        val epubFile = TestEpubBuilder.writeToCache(
            context,
            fileName,
            mapOf(
                "mimetype" to TestEpubBuilder.text(TestEpubBuilder.MIMETYPE),
                "META-INF/container.xml" to TestEpubBuilder.text(TestEpubBuilder.CONTAINER_XML),
                "OEBPS/content.opf" to TestEpubBuilder.text(opf),
                "OEBPS/p1.xhtml" to TestEpubBuilder.text(page),
                "OEBPS/p2.xhtml" to TestEpubBuilder.text(page),
                "OEBPS/nav.xhtml" to TestEpubBuilder.text(nav),
            ),
        )
        return ReadiumPublicationParser(context, CoverStorage(context)).parse(epubFile.absolutePath) as ParseResult.Success
    }

    @Test
    fun un_epub_pre_pagine_est_reconnu() = runTest {
        val result = parse("""<meta property="rendition:layout">pre-paginated</meta>""", "fixture-fixed.epub")
        assertEquals(true, result.metadata.isFixedLayout)
    }

    @Test
    fun un_epub_recomposable_ne_l_est_pas() = runTest {
        val result = parse("", "fixture-reflowable.epub")
        assertEquals(false, result.metadata.isFixedLayout)
    }
}
