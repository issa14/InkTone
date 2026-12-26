package com.inktone.infrastructure.parser.convert

import com.inktone.domain.service.ConvertibleDocument
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class DocumentConversionTest {

    @Test
    fun `un FB2 garde ses chapitres, ses notes, sa couverture et sa serie`() {
        val epub = convert(FB2.toByteArray(), ConvertibleDocument.FB2)

        val opf = epub.xml("OEBPS/content.opf")
        assertEquals("Le Phare", opf.getElementsByTag("dc:title").text())
        assertEquals("Jeanne Marie Roche", opf.getElementsByTag("dc:creator").text())
        assertEquals("fr", opf.getElementsByTag("dc:language").text())
        assertEquals("Les Îles", opf.select("meta[name=calibre:series]").attr("content"))
        assertEquals("2.0", opf.select("meta[name=calibre:series_index]").attr("content"))
        assertEquals("images/image-1.png", opf.select("item[properties=cover-image]").attr("href"))
        assertArrayEquals(byteArrayOf(1, 2, 3), epub.getValue("OEBPS/images/image-1.png"))

        val first = epub.xml("OEBPS/chapitre-1.xhtml")
        assertEquals("Première partie", first.select("h1").text())
        assertEquals("Départ", first.select("h2").text())
        assertEquals("notes.xhtml#n1", first.select("a").attr("href"))
        assertEquals("Le vent se lève.", first.select("em").text())
        assertEquals("Retour", epub.xml("OEBPS/chapitre-2.xhtml").select("h2").text())
        assertEquals("1 Une note. Sa suite.", epub.xml("OEBPS/notes.xhtml").getElementById("n1")!!.text())
        assertEquals("no", opf.select("itemref[idref=notes]").attr("linear"))
        assertEquals(listOf("Première partie", "Départ", "Retour"), epub.xml("OEBPS/nav.xhtml").select("nav a").eachText())
        assertEquals(1, epub.xml("OEBPS/nav.xhtml").select("nav > ol > li").size)
    }

    @Test
    fun `un FB2 compresse se lit comme un FB2`() {
        val epub = convert(zip("livre.fb2" to FB2), ConvertibleDocument.FB2)

        assertEquals("Le Phare", epub.xml("OEBPS/content.opf").getElementsByTag("dc:title").text())
    }

    @Test
    fun `un document Word garde titres, styles, listes, tableaux et notes`() {
        val epub = convert(docx(), ConvertibleDocument.DOCX)
        val page = epub.xml("OEBPS/chapitre-1.xhtml")

        assertEquals("Rapport d'été", epub.xml("OEBPS/content.opf").getElementsByTag("dc:title").text())
        assertEquals("Introduction", page.select("h1").text())
        assertEquals("gras", page.select("strong").text())
        assertEquals(listOf("Un", "Deux"), page.select("body > ul > li").map { it.ownText() })
        assertEquals("Sous-point", page.select("ul ol > li").text())
        assertEquals(listOf("A", "B"), page.select("td").eachText())
        assertEquals("https://example.org/", page.select("a[href^=http]").attr("href"))
        assertEquals("notes.xhtml#footnote-2", page.select("sup a").attr("href"))
        assertEquals("1. Voir l'annexe.", epub.xml("OEBPS/notes.xhtml").select("p").text())
        assertFalse("le texte supprimé en suivi des modifications disparaît", page.text().contains("effacé"))
    }

    @Test
    fun `un document OpenDocument garde titres, styles, listes, tableaux et notes`() {
        val content = "<office:document-content $ODF><office:automatic-styles>" +
            "<style:style style:name=\"T1\" style:family=\"text\"><style:text-properties fo:font-weight=\"bold\"/></style:style>" +
            "<style:style style:name=\"T2\" style:family=\"text\"><style:text-properties style:text-position=\"super 58%\"/></style:style>" +
            "<style:style style:name=\"P1\" style:family=\"paragraph\" style:parent-style-name=\"Title\"/>" +
            "<text:list-style style:name=\"L1\"><text:list-level-style-bullet text:level=\"1\"/><text:list-level-style-number text:level=\"2\" style:num-format=\"1\"/></text:list-style>" +
            "</office:automatic-styles><office:body><office:text>" +
            "<text:tracked-changes><text:p>effacé</text:p></text:tracked-changes>" +
            "<text:p text:style-name=\"P1\">Le Phare</text:p><text:h text:outline-level=\"1\">Départ</text:h>" +
            "<text:p>Du <text:span text:style-name=\"T1\">gras</text:span>, le 1<text:span text:style-name=\"T2\">er</text:span> mai" +
            "<text:note><text:note-citation>1</text:note-citation><text:note-body><text:p>Une note.</text:p></text:note-body></text:note>.</text:p>" +
            "<text:list text:style-name=\"L1\"><text:list-item><text:p>Un</text:p><text:list><text:list-item><text:p>Sous-point</text:p></text:list-item></text:list></text:list-item>" +
            "<text:list-item><text:p>Deux</text:p></text:list-item></text:list>" +
            "<table:table><table:table-row><table:table-cell table:number-columns-spanned=\"2\"><text:p>A</text:p></table:table-cell><table:covered-table-cell/></table:table-row>" +
            "<table:table-row><table:table-cell><text:p>B</text:p></table:table-cell><table:table-cell><text:p>C</text:p></table:table-cell></table:table-row></table:table>" +
            "<text:p><draw:frame><draw:image xlink:href=\"Pictures/tour.png\"/><svg:desc>La tour</svg:desc></draw:frame></text:p>" +
            "</office:text></office:body></office:document-content>"
        val epub = convert(zip("content.xml" to content, "Pictures/tour.png" to "png"), ConvertibleDocument.ODT)
        val page = epub.xml("OEBPS/chapitre-1.xhtml")

        assertEquals("Le Phare", epub.xml("OEBPS/content.opf").getElementsByTag("dc:title").text())
        assertEquals(listOf("Le Phare", "Départ"), page.select("h1").eachText())
        assertEquals("gras", page.select("strong").text())
        assertEquals("er", page.select("sup").first()!!.text())
        assertEquals("notes.xhtml#odt-note-1", page.select("sup a").attr("href"))
        assertEquals("1. Une note.", epub.xml("OEBPS/notes.xhtml").select("p").text())
        assertEquals(listOf("Un", "Deux"), page.select("body > ul > li").map { it.ownText() })
        assertEquals("Sous-point", page.select("ul ol > li").text())
        assertEquals("2", page.select("td").first()!!.attr("colspan"))
        assertEquals(listOf("A", "B", "C"), page.select("td").eachText())
        assertEquals("La tour", page.select("img").attr("alt"))
        assertFalse(page.text().contains("effacé"))
    }

    @Test
    fun `un RTF garde titres, styles, listes, tableaux, liens et notes`() {
        val rtf = """{\rtf1\ansi\ansicpg1252\deff0\uc1{\fonttbl{\f0\froman\fcharset0 Times;}{\f1\fcharset204 Times Cyr;}}{\colortbl;\red0\green0\blue0;}
{\stylesheet{\s0 Normal;}{\s1\b\fs32 heading 1;}{\*\cs10 Default;}{\s2 Title;}}
{\*\listtable{\list{\listlevel\levelnfc23{\leveltext\'01\u8226 ?;}}{\listlevel\levelnfc0{\leveltext\'02\'01.;}}\listid7}}{\*\listoverridetable{\listoverride\listid7\listoverridecount0\ls1}}
{\info{\title Le Phare d'\'e9t\'e9}{\author Jeanne Roche}{\creatim\yr2026}}{\*\generator Msftedit 5.41;}{\header En-t\'eate}
\pard\s1 {\b D\'e9part}\par
\pard\plain Du {\b gras} et de l\rquote {\i italique}, 1{\super er} mai \u8212\'97 fin{\super\chftn{\footnote\pard\plain\chftn\~Une {\i note}.\par Sa suite.}}. {\f1\'cc\'e8\'f0} {\v cach\'e9}\par
Voir {\field{\*\fldinst{HYPERLINK "https://example.org/"}}{\fldrslt{\ul ce lien}}}.\par
{\listtext\'b7\tab}\pard\ls1 Un\par{\listtext 1.\tab}\ls1\ilvl1 Sous-point\par\ilvl0 Deux\par
\trowd\cellx1000\clmrg\cellx2000\pard\intbl A\cell\cell\row\trowd\cellx1000\cellx2000 B\cell C\cell\row
\pard{\*\shppict{\pict\pngblip\picw1 01 02
0304}}{\nonshppict{\pict\wmetafile8 0506}}\par\pard\qc Accolades \{ \}\par}"""
        val epub = convert(rtf.toByteArray(Charsets.ISO_8859_1), ConvertibleDocument.RTF)
        val page = epub.xml("OEBPS/chapitre-1.xhtml")

        assertEquals("Le Phare d'été", epub.xml("OEBPS/content.opf").getElementsByTag("dc:title").text())
        assertEquals("Jeanne Roche", epub.xml("OEBPS/content.opf").getElementsByTag("dc:creator").text())
        assertEquals("Départ", page.select("h1").text())
        assertEquals("Du gras et de l’italique, 1er mai — fin1. Мир", page.select("p").first()!!.text())
        assertEquals("italique", page.select("em").text())
        assertEquals("notes.xhtml#rtf-note-1", page.select("sup a").attr("href"))
        assertEquals("1. Une note. Sa suite.", epub.xml("OEBPS/notes.xhtml").select("p").text().replace('\u00A0', ' ').replace("  ", " "))
        assertEquals("https://example.org/", page.select("a[href^=http]").attr("href"))
        assertEquals(listOf("Un", "Deux"), page.select("body > ul > li").map { it.ownText() })
        assertEquals("Sous-point", page.select("ul ol > li").text())
        assertEquals("2", page.select("td").first()!!.attr("colspan"))
        assertEquals(listOf("A", "B", "C"), page.select("td").eachText())
        assertEquals(listOf<Byte>(1, 2, 3, 4), epub.getValue("OEBPS/" + page.select("img").attr("src")).toList())
        assertEquals("Accolades { }", page.select("p[style]").text())
        assertFalse(page.text().contains("caché") || page.text().contains("En-tête"))
    }

    @Test
    fun `un RTF garde son titre Unicode et une liste qui commence au deuxieme niveau`() {
        val list = "{\\listtext 1.\\tab}\\pard\\ls1\\ilvl1 a\\par{\\listtext 2.\\tab}b\\par{\\listtext 1.\\tab}\\ilvl0 c\\par"
        val rtf = "{\\rtf1\\ansi{\\info{\\upr{\\title ??}{\\*\\ud{\\title \\u12478 ?\\u12523 ?}}}}{\\*\\listtable{\\list{\\listlevel\\levelnfc0}{\\listlevel\\levelnfc0}\\listid7}}{\\*\\listoverridetable{\\listoverride\\listid7\\ls1}}$list}"
        val draft = readDraft(rtf.toByteArray().inputStream(), ConvertibleDocument.RTF)!!

        assertEquals("ゾル", draft.title)
        assertEquals("aucun élément vide", listOf("a", "b", "c"), draft.body.select("li").map { it.ownText().trim() })
        assertEquals(listOf("a", "b"), draft.body.select("ol").first()!!.children().map { it.text().trim() })
    }

    @Test
    fun `un long passage RTF tient en peu de noeuds`() {
        val rtf = "{\\rtf1\\ansi " + "La mer montait sans bruit. ".repeat(200) + "\\par}"
        val paragraph = readDraft(rtf.toByteArray().inputStream(), ConvertibleDocument.RTF)!!.body.selectFirst("p")!!

        assertEquals("La mer montait sans bruit. ".repeat(200).trim(), paragraph.text())
        assertEquals(1, paragraph.childNodeSize())
    }

    @Test
    fun `un caractere de controle dans un titre ne casse pas le livre`() {
        val epub = convert("<html><head><title>Le\u0001 Phare\u000B</title></head><body><h1>Un\u0002 deux</h1><p>Bonjour.</p></body></html>".toByteArray(), ConvertibleDocument.HTML)

        listOf("OEBPS/content.opf", "OEBPS/nav.xhtml", "OEBPS/chapitre-1.xhtml").forEach { path ->
            javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(epub.getValue(path).inputStream())
        }
        assertEquals("Le Phare", epub.xml("OEBPS/content.opf").getElementsByTag("dc:title").text())
    }

    @Test
    fun `un document Word garde zones de texte et passages deplaces, sans son sommaire`() {
        val content = "<w:document $NS xmlns:mc=\"m\" xmlns:wps=\"s\"><w:body>" +
            "<w:sdt><w:sdtPr><w:docPartObj><w:docPartGallery w:val=\"Table of Contents\"/></w:docPartObj></w:sdtPr>" +
            "<w:sdtContent><w:p><w:r><w:t>Introduction 3</w:t></w:r></w:p></w:sdtContent></w:sdt>" +
            "<w:p><w:r><w:t>Avant.</w:t></w:r><w:moveFrom><w:r><w:t>Ancienne place.</w:t></w:r></w:moveFrom></w:p>" +
            "<w:p><w:moveTo><w:r><w:t>Nouvelle place.</w:t></w:r></w:moveTo></w:p>" +
            "<w:p><w:r><mc:AlternateContent><mc:Choice><w:drawing><wps:txbx><w:txbxContent><w:p><w:r><w:t>Encadré.</w:t></w:r></w:p>" +
            "<w:p><w:r><w:t>Sa suite.</w:t></w:r></w:p></w:txbxContent></wps:txbx></w:drawing></mc:Choice>" +
            "<mc:Fallback><w:pict><w:txbxContent><w:p><w:r><w:t>Encadré.</w:t></w:r></w:p></w:txbxContent></w:pict></mc:Fallback></mc:AlternateContent></w:r></w:p>" +
            "</w:body></w:document>"
        val page = convert(zip("word/document.xml" to content), ConvertibleDocument.DOCX).xml("OEBPS/chapitre-1.xhtml")

        assertEquals("Avant. Nouvelle place. Encadré. Sa suite.", page.body().text())
    }

    private fun word(body: String): String =
        convert(zip("word/document.xml" to "<w:document $NS xmlns:m=\"m\" xmlns:wps=\"s\"><w:body>$body</w:body></w:document>"), ConvertibleDocument.DOCX)
            .xml("OEBPS/chapitre-1.xhtml").body().text()

    @Test
    fun `un document Word garde ses equations`() {
        fun run(text: String) = "<m:r><m:t>$text</m:t></m:r>"
        val formula = "<m:oMath>${run("x=")}<m:f><m:num>${run("a+b")}</m:num><m:den>${run("2")}</m:den></m:f>${run("+")}" +
            "<m:sSup><m:e>${run("c")}</m:e><m:sup>${run("2")}</m:sup></m:sSup>${run("+")}<m:rad><m:deg/><m:e>${run("d")}</m:e></m:rad></m:oMath>"

        assertEquals("Soit x=(a+b)/2+c2+√d.", word("<w:p><w:r><w:t xml:space=\"preserve\">Soit </w:t></w:r>$formula<w:r><w:t>.</w:t></w:r></w:p>"))
        assertEquals("x=(a+b)/2+c2+√d", word("<w:p><m:oMathPara>$formula</m:oMathPara></w:p>"))
    }

    @Test
    fun `un document Word garde les lignes sous controle de contenu et chaque zone de texte d'un groupe`() {
        fun paragraph(text: String) = "<w:p><w:r><w:t>$text</w:t></w:r></w:p>"
        val row = "<w:tr><w:sdt><w:sdtContent><w:tc>${paragraph("A")}</w:tc></w:sdtContent></w:sdt><w:tc>${paragraph("B")}</w:tc></w:tr>"
        fun box(content: String) = "<wps:txbx><w:txbxContent>$content</w:txbxContent></wps:txbx>"

        assertEquals("A B", word("<w:tbl><w:sdt><w:sdtContent>$row</w:sdtContent></w:sdt></w:tbl>"))
        assertEquals(
            "Un Deux Trois",
            word("<w:p><w:r><w:drawing>${box(paragraph("Un"))}${box(paragraph("Deux") + "<w:tbl><w:tr><w:tc>${paragraph("Trois")}</w:tc></w:tr></w:tbl>")}</w:drawing></w:r></w:p>"),
        )
    }

    @Test
    fun `un document OpenDocument garde le texte de ses dessins`() {
        val content = "<office:document-content $ODF><office:body><office:text><text:p>Avant." +
            "<draw:g><draw:custom-shape><text:p>Bulle.</text:p></draw:custom-shape><draw:frame><draw:text-box><text:p>Cadre.</text:p></draw:text-box></draw:frame></draw:g>" +
            "</text:p></office:text></office:body></office:document-content>"

        // Ancré à la page, un cadre n'est dans aucun paragraphe.
        val onPage = content.replace("<text:p>Avant.", "").replace("</draw:g></text:p>", "</draw:g>")
        assertEquals("Bulle. Cadre.", convert(zip("content.xml" to onPage), ConvertibleDocument.ODT).xml("OEBPS/chapitre-1.xhtml").body().text())
        assertEquals("Avant. Bulle. Cadre.", convert(zip("content.xml" to content), ConvertibleDocument.ODT).xml("OEBPS/chapitre-1.xhtml").body().text())
    }

    @Test
    fun `un FB2 garde une annexe dont les sections n'ont pas d'ancre`() {
        val book = "<FictionBook><body><section><p>Le récit.</p></section></body><body name=\"annexe\"><section><title><p>Annexe</p></title><p>La carte.</p></section></body></FictionBook>"
        val epub = convert(book.toByteArray(), ConvertibleDocument.FB2)

        assertTrue(epub.filterKeys { it.endsWith(".xhtml") }.values.any { it.decodeToString().contains("La carte.") })
    }

    @Test
    fun `un RTF garde un caractere hors du plan de base`() {
        val epub = convert("{\\rtf1\\ansi Voir \\u-10179?\\u-8704? ici.\\par}".toByteArray(), ConvertibleDocument.RTF)

        assertEquals("Voir \uD83D\uDE00 ici.", epub.xml("OEBPS/chapitre-1.xhtml").body().text())
    }

    @Test
    fun `un RTF coupe en route ne fait pas echouer la conversion`() {
        val rtf = "{\\rtf1\\ansi Bonjour {\\b tout le monde\\par}{\\pict\\pngblip\\bin500 abc".toByteArray()
        for (length in rtf.indices) readDraft(rtf.copyOf(length).inputStream(), ConvertibleDocument.RTF)
        assertEquals("Bonjour tout le monde", readDraft(rtf.inputStream(), ConvertibleDocument.RTF)!!.body.text())
    }

    @Test
    fun `un Markdown garde son en-tete, ses tableaux et ses notes`() {
        val epub = convert(
            "---\ntitle: \"Carnet\"\nauthor: Ana\nlang: fr\n---\n# Un\n\nTexte **fort**[^1].\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n[^1]: La note.\n".toByteArray(),
            ConvertibleDocument.MARKDOWN,
        )
        val page = epub.xml("OEBPS/chapitre-1.xhtml")

        assertEquals("Carnet", epub.xml("OEBPS/content.opf").getElementsByTag("dc:title").text())
        assertEquals("Ana", epub.xml("OEBPS/content.opf").getElementsByTag("dc:creator").text())
        assertEquals("fort", page.select("strong").text())
        assertEquals(listOf("1", "2"), page.select("td").eachText())
        assertTrue(page.select("sup a").attr("href").startsWith("notes.xhtml#"))
        assertEquals("La note.", epub.xml("OEBPS/notes.xhtml").select("p").text())
    }

    @Test
    fun `une page web perd ses scripts et garde ses images integrees`() {
        val epub = convert(
            """<html lang="fr"><head><title>Article</title><script>alert(1)</script></head><body><nav>Menu</nav>
            <article><h1 id="debut" onclick="x()">Titre</h1><p>Café &amp; thé <a href="#debut">haut</a></p>
            <img src="data:image/png;base64,AQID"><img src="https://example.org/pub.png" alt="Un plan"></article></body></html>""".toByteArray(),
            ConvertibleDocument.HTML,
        )
        val page = epub.xml("OEBPS/chapitre-1.xhtml")

        assertEquals("Titre Café & thé haut Un plan", page.body().text())
        assertEquals("chapitre-1.xhtml#debut", page.select("a").attr("href"))
        assertEquals(listOf("images/image-1.png"), page.select("img").eachAttr("src"))
        assertArrayEquals(byteArrayOf(1, 2, 3), epub.getValue("OEBPS/images/image-1.png"))
        assertFalse(epub.getValue("OEBPS/chapitre-1.xhtml").decodeToString().contains("onclick"))
    }

    @Test
    fun `les conteneurs d'une page web disparaissent sans coller les blocs`() {
        val epub = convert(
            ("<main><header><h1>Titre</h1><p>Ana</p></header><section id=\"a\"><h2>Un</h2><div>Seul</div></section>" +
                "<section id=\"b\"><h2 id=\"c\">Deux</h2><p><a href=\"#b\">ici</a></p></section></main>").toByteArray(),
            ConvertibleDocument.HTML,
        )
        val body = epub.xml("OEBPS/chapitre-1.xhtml").body()

        assertEquals(listOf("h1", "p", "h2", "p", "h2", "p"), body.children().map { it.normalName() })
        assertEquals("Un", body.getElementById("a")!!.text())
        assertEquals("chapitre-1.xhtml#b", body.select("a").attr("href"))
        assertTrue(body.getElementById("b") != null)
    }

    @Test
    fun `une page ancienne sans encodage declare garde ses accents`() {
        val epub = convert("<p>Déjà vu</p>".toByteArray(charset("windows-1252")), ConvertibleDocument.HTML)

        assertEquals("Déjà vu", epub.xml("OEBPS/chapitre-1.xhtml").body().text())
        assertEquals("Sans titre", epub.xml("OEBPS/content.opf").getElementsByTag("dc:title").text())
    }

    @Test
    fun `un long document se decoupe a ses titres, un court reste d'un seul tenant`() {
        val filler = "Une phrase de remplissage. ".repeat(1_500)
        val long = convert("# Un\n\n$filler\n\n## Deux\n\nFin.\n".toByteArray(), ConvertibleDocument.MARKDOWN)
        val short = convert("# Un\n\nTexte.\n\n## Deux\n\nFin.\n".toByteArray(), ConvertibleDocument.MARKDOWN)

        assertTrue("OEBPS/chapitre-2.xhtml" in long)
        assertEquals(listOf("chapitre-1.xhtml#titre-0-0", "chapitre-2.xhtml#titre-1-0"), long.xml("OEBPS/nav.xhtml").select("nav a").eachAttr("href"))
        assertFalse("OEBPS/chapitre-2.xhtml" in short)
    }

    @Test
    fun `un document vide ne donne pas de livre`() {
        val out = ByteArrayOutputStream()

        assertFalse(writeEpub(readDraft("  \n".toByteArray().inputStream(), ConvertibleDocument.MARKDOWN)!!, "Vide", out))
    }

    private fun convert(bytes: ByteArray, kind: ConvertibleDocument): Map<String, ByteArray> {
        val out = ByteArrayOutputStream()
        assertTrue(writeEpub(readDraft(bytes.inputStream(), kind)!!, "Sans titre", out))
        return ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() }
        }.also { assertEquals("mimetype", it.keys.first()) }
    }

    /** Relu par un analyseur XML strict : un EPUB mal formé échouerait ailleurs que dans jsoup. */
    private fun Map<String, ByteArray>.xml(path: String): Document {
        val bytes = getValue(path)
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(bytes.inputStream())
        return Jsoup.parse(bytes.inputStream(), "UTF-8", "", if (path.endsWith(".opf")) Parser.xmlParser() else Parser.htmlParser())
    }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun docx(): ByteArray {
        fun item(level: Int, text: String) =
            "<w:p><w:pPr><w:numPr><w:ilvl w:val=\"$level\"/><w:numId w:val=\"1\"/></w:numPr></w:pPr><w:r><w:t>$text</w:t></w:r></w:p>"
        return zip(
            "word/document.xml" to "<w:document $NS><w:body>" +
                "<w:p><w:pPr><w:pStyle w:val=\"Auteur\"/></w:pPr><w:r><w:t>Ana</w:t></w:r></w:p>" +
                "<w:p><w:pPr><w:pStyle w:val=\"Titre1\"/></w:pPr><w:r><w:t>Introduction</w:t></w:r></w:p>" +
                "<w:p><w:r><w:t xml:space=\"preserve\">Du </w:t></w:r><w:r><w:rPr><w:b/></w:rPr><w:t>gras</w:t></w:r>" +
                "<w:r><w:rPr><w:b w:val=\"0\"/></w:rPr><w:t xml:space=\"preserve\"> puis </w:t></w:r>" +
                "<w:del><w:r><w:delText>effacé</w:delText></w:r></w:del>" +
                "<w:hyperlink r:id=\"rId1\"><w:r><w:t>un lien</w:t></w:r></w:hyperlink><w:r><w:footnoteReference w:id=\"2\"/></w:r></w:p>" +
                item(0, "Un") + item(1, "Sous-point") + item(0, "Deux") +
                "<w:tbl><w:tr><w:tc><w:p><w:r><w:t>A</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>B</w:t></w:r></w:p></w:tc></w:tr></w:tbl>" +
                "</w:body></w:document>",
            "word/_rels/document.xml.rels" to "<Relationships><Relationship Id=\"rId1\" Target=\"https://example.org/\"/></Relationships>",
            "word/styles.xml" to "<w:styles $NS><w:style w:styleId=\"Titre1\"><w:name w:val=\"heading 1\"/></w:style>" +
                "<w:style w:styleId=\"Titre\"><w:name w:val=\"Title\"/></w:style><w:style w:styleId=\"Auteur\"><w:name w:val=\"Author\"/><w:basedOn w:val=\"Titre\"/></w:style></w:styles>",
            "word/numbering.xml" to "<w:numbering $NS><w:abstractNum w:abstractNumId=\"5\"><w:lvl w:ilvl=\"0\"><w:numFmt w:val=\"bullet\"/></w:lvl>" +
                "<w:lvl w:ilvl=\"1\"><w:numFmt w:val=\"decimal\"/></w:lvl></w:abstractNum><w:num w:numId=\"1\"><w:abstractNumId w:val=\"5\"/></w:num></w:numbering>",
            "word/footnotes.xml" to "<w:footnotes $NS><w:footnote w:type=\"separator\" w:id=\"0\"/><w:footnote w:id=\"2\"><w:p><w:r><w:t>Voir l'annexe.</w:t></w:r></w:p></w:footnote></w:footnotes>",
            "docProps/core.xml" to "<cp:coreProperties xmlns:cp=\"c\" xmlns:dc=\"d\"><dc:title>Rapport d'été</dc:title></cp:coreProperties>",
        )
    }

    private companion object {
        const val ODF = "xmlns:office=\"o\" xmlns:style=\"s\" xmlns:text=\"t\" xmlns:table=\"b\" xmlns:draw=\"d\" xmlns:fo=\"f\" xmlns:xlink=\"x\" xmlns:svg=\"v\""
        const val NS = "xmlns:w=\"w\" xmlns:r=\"r\""
        val FB2 = """<?xml version="1.0" encoding="UTF-8"?>
<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
<description><title-info><author><first-name>Jeanne</first-name><middle-name>Marie</middle-name><last-name>Roche</last-name></author>
<book-title>Le Phare</book-title><coverpage><image l:href="#c.png"/></coverpage><lang>fr</lang><sequence name="Les Îles" number="2"/></title-info></description>
<body><section><title><p>Première partie</p></title>
<section><title><p>Départ</p></title><p>Bonjour<a l:href="#n1" type="note">1</a>. <emphasis>Le vent se lève.</emphasis></p></section>
<section><title><p>Retour</p></title><p>Au revoir.</p><poem><stanza><v>Un vers</v><v>Un autre</v></stanza></poem></section></section></body>
<body name="notes"><title><p>Notes</p></title><section id="n1"><title><p>1</p></title><p>Une note.</p><p>Sa suite.</p></section></body>
<binary id="c.png" content-type="image/png">AQID</binary></FictionBook>"""
    }
}
