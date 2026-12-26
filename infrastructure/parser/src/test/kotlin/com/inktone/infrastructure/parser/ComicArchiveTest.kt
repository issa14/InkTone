package com.inktone.infrastructure.parser

import com.inktone.domain.model.FixedPageRegion
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ComicArchiveTest {

    private fun archive(vararg entries: Pair<String, String>): ComicArchive {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return ComicArchive.open(SeekableInMemoryByteChannel(out.toByteArray()))
    }

    @Test
    fun `les pages suivent l'ordre des nombres, sans les fichiers qui n'en sont pas`() {
        val comic = archive(
            "Album/page10.jpg" to "dix", "Album/page2.JPG" to "deux", "Album/page1.png" to "un",
            "__MACOSX/Album/._page1.png" to "x", "Album/.cache.jpg" to "x", "Album/ComicInfo.xml" to "<ComicInfo/>", "Thumbs.db" to "x",
        )
        assertEquals(listOf("Album/page1.png", "Album/page2.JPG", "Album/page10.jpg"), comic.pageNames)
        assertArrayEquals("deux".toByteArray(), comic.pageBytes(1))
        assertNull(comic.pageBytes(3))
        assertArrayEquals("<ComicInfo/>".toByteArray(), comic.comicInfoXml())
        assertFalse(comic.isEncrypted)
    }

    @Test
    fun `une archive qui n'est pas un ZIP est refusée`() {
        assertThrows(Exception::class.java) { ComicArchive.open(SeekableInMemoryByteChannel("Rar!....".toByteArray())) }
    }

    @Test
    fun `l'ordre naturel est cohérent quand les zéros de tête diffèrent`() {
        assertTrue(compareNaturally("p007", "p10") < 0)
        assertTrue(compareNaturally("p2a", "p2B") < 0)
        assertTrue(compareNaturally("p1", "p1b") < 0)
        assertTrue(compareNaturally("p07", "p7") != 0)
        assertEquals(0, compareNaturally("p7", "p7"))
    }

    @Test
    fun `la fiche donne titre, série, auteurs, sens de lecture et sommaire`() {
        val info = parseComicInfo(
            """<?xml version="1.0"?><ComicInfo><Title>Le Départ</Title><Series>Errance</Series><Number>2</Number>
            <Writer>A. Un, B. Deux</Writer><Penciller>B. Deux</Penciller><Genre>Aventure, Drame</Genre>
            <LanguageISO>fr</LanguageISO><Manga>YesAndRightToLeft</Manga>
            <Pages><Page Image="4" Bookmark="Chapitre 2"/><Page Image="0" Bookmark="Chapitre 1"/><Page Image="1"/></Pages></ComicInfo>""".toByteArray(),
        )
        assertEquals("Le Départ", info.title)
        assertEquals("Errance", info.series)
        assertEquals(2f, info.number)
        assertEquals(listOf("A. Un", "B. Deux"), info.authors)
        assertEquals(listOf("Aventure", "Drame"), info.genres)
        assertTrue(info.readsRightToLeft)
        assertEquals(listOf(0 to "Chapitre 1", 4 to "Chapitre 2"), info.bookmarks)
    }

    @Test
    fun `une fiche illisible ou un manga occidental ne changent rien`() {
        assertEquals(ComicInfo(), parseComicInfo("pas du xml".toByteArray()))
        assertFalse(parseComicInfo("<ComicInfo><Manga>Yes</Manga></ComicInfo>".toByteArray()).readsRightToLeft)
    }

    @Test
    fun `le sommaire vient des pages marquées, sinon des dossiers`() {
        val pages = listOf("Tome/Ch_1/1.jpg", "Tome/Ch_1/2.jpg", "Tome/Ch_2/1.jpg")
        assertEquals(listOf("Ch 1" to 0, "Ch 2" to 2), comicTableOfContents(pages, ComicInfo()).map { it.title to it.chapterIndex })
        val marked = ComicInfo(bookmarks = listOf(1 to "Milieu", 9 to "Hors du livre"))
        assertEquals(listOf("Milieu" to 1), comicTableOfContents(pages, marked).map { it.title to it.chapterIndex })
        assertTrue(comicTableOfContents(listOf("A/1.jpg", "A/2.jpg"), ComicInfo()).isEmpty())
    }

    @Test
    fun `le plan de décodage couvre la région sans décoder moins de pixels qu'affichés`() {
        assertEquals(ComicDecodePlan(0, 0, 3000, 4500, 4), comicDecodePlan(FixedPageRegion.wholePage(720, 1080), 3000, 4500))
        assertEquals(1, comicDecodePlan(FixedPageRegion.wholePage(720, 1080), 600, 900).sampleSize)
        val zoomed = comicDecodePlan(FixedPageRegion(1440, 2160, 101, 201, 720, 1080), 3000, 4500)
        assertEquals(ComicDecodePlan(210, 418, 1711, 2669, 2), zoomed)
        val edge = comicDecodePlan(FixedPageRegion(1000, 1000, 999, 999, 1, 1), 10, 10)
        assertEquals(ComicDecodePlan(9, 9, 10, 10, 1), edge)
    }
}
