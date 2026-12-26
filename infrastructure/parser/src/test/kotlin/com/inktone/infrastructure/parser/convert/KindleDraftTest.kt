package com.inktone.infrastructure.parser.convert

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Sur deux livres écrits par Calibre (`kindle/`), l'un par format : un lecteur ne se vérifie pas sur ses propres fichiers. */
class KindleDraftTest {

    @Test
    fun `un mobi ancien garde texte, sommaire, renvois et images`() {
        val epub = epubOf("phare6.mobi")

        checkLighthouse(epub)
        val heading = Jsoup.parse(epub.getValue("OEBPS/chapitre-1.xhtml").decodeToString()).select("h1").first { it.text() == "Le départ" }
        assertTrue(heading.attr("style"), "font-size: 1.7em" in heading.attr("style"))
    }

    @Test
    fun `un azw3 garde texte, sommaire, renvois, images et styles`() {
        val epub = epubOf("phare8.azw3")

        checkLighthouse(epub)
        val sheets = Jsoup.parse(epub.getValue("OEBPS/chapitre-1.xhtml").decodeToString()).select("link").eachAttr("href")
        assertEquals("la feuille propre au sommaire de Kindle, qui ôte les puces, n'est pas celle du texte", listOf("style-1.css", "style-2.css"), sheets)
        assertTrue(sheets.all { "OEBPS/$it" in epub })
    }

    @Test(expected = ProtectedDocumentException::class)
    fun `un livre protege n'est pas lu`() {
        val bytes = resource("phare6.mobi")
        val header = (bytes[78].toInt() and 0xFF shl 24) or (bytes[79].toInt() and 0xFF shl 16) or (bytes[80].toInt() and 0xFF shl 8) or (bytes[81].toInt() and 0xFF)
        bytes[header + 13] = 2

        kindleDraft(bytes)
    }

    /** Sans borne, la place des entrées annoncées serait réservée d'emblée : plusieurs gigaoctets. */
    @Test
    fun `un index abime qui annonce des milliards d'entrees est refuse`() {
        val bytes = resource("phare6.mobi")
        val indexes = bytes.toString(Charsets.ISO_8859_1).let { text -> Regex("INDX").findAll(text).map { it.range.first }.toList() }
        // Le premier enregistrement compte les suivants ; le deuxième compte ses entrées.
        byteArrayOf(0x7F, -1, -1, 0).copyInto(bytes, indexes[1] + 24)

        assertThrows(IllegalStateException::class.java) { kindleDraft(bytes) }
    }

    @Test
    fun `un enregistrement qui commence hors du fichier est refuse`() {
        val bytes = resource("phare6.mobi")
        bytes[78] = 0x80.toByte()

        assertThrows(IllegalStateException::class.java) { kindleDraft(bytes) }
    }

    @Test
    fun `la compression PalmDoc se defait`() {
        // Trois octets tels quels, une espace jointe à sa lettre, puis un renvoi de 4 octets 4 en arrière.
        val packed = byteArrayOf(3, 'a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte(), 0xE4.toByte(), 0x80.toByte(), (5 shl 3 or 1).toByte())

        assertEquals("abc dabc ", unpackPalmDoc(packed).decodeToString())
    }

    @Test
    fun `la compression a dictionnaire se defait, phrases imbriquees comprises`() {
        // Codes de deux bits : 11 « ab », 10 « c », 01 la phrase « abcabc », elle-même codée.
        val codes = ByteArrayOutputStream()
        fun u32(value: Int) = repeat(4) { codes.write(value ushr (24 - 8 * it)) }
        codes.write("HUFF".toByteArray()); u32(24); u32(24); u32(24 + 1024)
        repeat(8) { codes.write(0) }
        repeat(256) { u32((3 shl 8) or 0x80 or 2) }
        repeat(64) { u32(0) }
        val phrases = ByteArrayOutputStream()
        fun u16(value: Int) { phrases.write(value ushr 8); phrases.write(value) }
        phrases.write("CDIC".toByteArray())
        listOf(16, 3, 2).forEach { value -> repeat(4) { phrases.write(value ushr (24 - 8 * it)) } }
        u16(6); u16(10); u16(13)
        u16(0x8002); phrases.write("ab".toByteArray())
        u16(0x8001); phrases.write("c".toByteArray())
        u16(1); phrases.write(0b11101110)

        val text = HuffCdic(codes.toByteArray(), listOf(phrases.toByteArray())).unpack(byteArrayOf(0b01111001.toByte()))

        assertEquals("abcabc" + "ab" + "c" + "abcabc", text.decodeToString())
    }

    /** Un livre annoté compte des milliers de renvois : chacun ne doit pas coûter une copie du texte. */
    @Test(timeout = 20_000)
    fun `des milliers de renvois aboutissent sans ralentir`() {
        val filler = "mot ".repeat(200)
        val text = StringBuilder("<html><body>")
        val notes = 8_000
        val linkLength = "<p><a filepos=0000000000>x</a>$filler</p>".length
        val notesStart = text.length + notes * linkLength
        repeat(notes) { text.append("<p><a filepos=%010d>x</a>$filler</p>".format(notesStart + it * "<p>note 00000</p>".length)) }
        repeat(notes) { text.append("<p>note %05d</p>".format(it)) }

        val page = kindleDraft(uncompressedMobi(text.append("</body></html>").toString())).chapters!!.chapters.single()
        val body = org.jsoup.nodes.Element("body").appendChildren(page)

        val links = body.select("a[href]")
        assertEquals(notes, links.size)
        val target = body.getElementById(links[4_321].attr("href").removePrefix("#"))!!
        assertEquals("note 04321", target.nextElementSibling()!!.text())
    }

    /** Livre Kindle minimal : l'en-tête, puis le texte non compressé en enregistrements de 4 096 octets. */
    private fun uncompressedMobi(text: String): ByteArray {
        val records = text.toByteArray().toList().chunked(4096) { it.toByteArray() }
        val header = java.nio.ByteBuffer.allocate(264).apply {
            putShort(0, 1).putShort(8, records.size.toShort()).putInt(20, 232).putInt(28, 65001).putInt(36, 6)
            putInt(84, 256).putInt(88, 4).putInt(244, -1)
            position(256)
            put("Test".toByteArray())
        }.array()
        val all = listOf(header) + records
        val out = java.nio.ByteBuffer.allocate(78 + 8 * all.size + all.sumOf { it.size })
        out.position(60)
        out.put("BOOKMOBI".toByteArray()).putShort(76, all.size.toShort())
        var offset = 78 + 8 * all.size
        all.forEachIndexed { index, record ->
            out.putInt(78 + 8 * index, offset)
            offset += record.size
        }
        out.position(78 + 8 * all.size)
        all.forEach(out::put)
        return out.array()
    }

    private fun checkLighthouse(epub: Map<String, ByteArray>) {
        val opf = Jsoup.parse(epub.getValue("OEBPS/content.opf").decodeToString(), "", org.jsoup.parser.Parser.xmlParser())
        assertEquals("Le Phare d’essai", opf.getElementsByTag("dc:title").text().replace('\'', '’'))
        assertEquals("Jeanne Roche", opf.getElementsByTag("dc:creator").text())
        assertTrue(opf.select("item[properties=cover-image]").attr("href").startsWith("images/image-"))

        val pages = epub.filterKeys { it.startsWith("OEBPS/chapitre-") }.mapValues { Jsoup.parse(it.value.decodeToString()) }
        val text = pages.values.joinToString(" ") { it.body().text() }
        assertTrue(text, "Il faisait nuit et le vent se levait" in text)
        assertTrue("La mer n’attend personne." in text)
        assertFalse('\uFFFD' in text)
        assertEquals("un seul exemplaire du texte", 1, Regex("Il faisait nuit").findAll(text).count())
        assertTrue(pages.values.any { it.select("td").eachText().contains("Lundi") })

        val toc = Jsoup.parse(epub.getValue("OEBPS/nav.xhtml").decodeToString()).select("nav a")
        assertTrue(toc.eachText().toString(), toc.eachText().containsAll(listOf("Le départ", "Le retour")))
        // Chaque entrée du sommaire mène juste avant son titre.
        for (entry in toc.filter { it.text() == "Le départ" || it.text() == "Le retour" }) {
            val (file, anchor) = entry.attr("href").split('#')
            val html = epub.getValue("OEBPS/$file").decodeToString()
            val after = Jsoup.parse(html.substring(html.indexOf("id=\"$anchor\"")).substringAfter('>')).text()
            assertTrue("${entry.text()} -> ${after.take(60)}", after.startsWith(entry.text()))
        }
        val links = pages.values.flatMap { it.select("a[href*=#]") }
        assertTrue("les renvois du texte aboutissent", links.isNotEmpty() && links.all { link ->
            val (file, anchor) = link.attr("href").split('#')
            pages["OEBPS/$file"]?.getElementById(anchor) != null
        })
        val images = pages.values.flatMap { it.select("img").eachAttr("src") }
        assertTrue("$images ${epub.keys}", images.isNotEmpty() && images.all { "OEBPS/$it" in epub })
    }

    private fun epubOf(name: String): Map<String, ByteArray> {
        val out = ByteArrayOutputStream()
        assertTrue(writeEpub(kindleDraft(resource(name)), "Sans titre", out))
        return ZipInputStream(out.toByteArray().inputStream()).use { zip -> generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() } }
            .onEach { (path, bytes) -> if (path.endsWith("html")) javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(bytes.inputStream()) }
    }

    private fun resource(name: String): ByteArray = javaClass.getResourceAsStream("/kindle/$name")!!.readBytes()
}
