package com.inktone.infrastructure.parser

import com.inktone.domain.model.BlockAlignment
import com.inktone.domain.model.BlockDirection
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.BookLength
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.EmbeddedFont
import com.inktone.domain.model.ListMarker
import com.inktone.domain.model.ListMarkerStyle
import com.inktone.domain.model.InlineImage
import com.inktone.domain.model.SpaceBefore
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.TableCell
import com.inktone.domain.model.plainText
import com.inktone.domain.valueobject.ContentLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

/**
 * Tests JVM purs du [JsoupChapterParser] — aucun Android, aucun Readium.
 *
 * Jsoup n'a pas besoin d'Android, donc ces tests sont exécutables sur
 * n'importe quelle JVM. Critère de conception : chaque test vérifie une
 * transformation HTML → BookBlock spécifique, avec une assertion précise
 * sur la structure produite.
 */
class JsoupChapterParserTest {

    private lateinit var parser: JsoupChapterParser

    @Before
    fun setUp() {
        parser = JsoupChapterParser()
    }

    // ---- Tests de normalisation des spans ----

    // ---- Audit UX B5 : ancres des chapitres ----

    @Test
    fun `l'id d'un bloc donne l'offset du debut de ce bloc`() {
        val chapter = parse("<html><body><p>Premier.</p><p id=\"deux\">Deuxieme.</p><h2 id=\"trois\">Trois</h2></body></html>")
        val blocks = richBlocks(chapter).filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(blocks[1].globalOffsetRange.first, chapter.anchors["deux"])
        assertTrue("le premier bloc précède", chapter.anchors.getValue("deux") > 0)
        assertTrue(chapter.anchors.getValue("trois") > chapter.anchors.getValue("deux"))
    }

    @Test
    fun `une ancre en ligne dans un paragraphe prend le debut du paragraphe`() {
        val chapter = parse("<html><body><p>Avant.</p><p>Un <a name=\"ici\"></a>mot.</p></body></html>")
        val blocks = richBlocks(chapter).filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(blocks[1].globalOffsetRange.first, chapter.anchors["ici"])
    }

    @Test
    fun `les ancres dans un conteneur gardent l'offset de leur bloc et non celui du conteneur`() {
        val chapter = parse("<html><body><div id=\"c\"><p>Un.</p><p id=\"a\">Deux.</p><p id=\"b\">Trois.</p></div></body></html>")
        val blocks = richBlocks(chapter).filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(0, chapter.anchors["c"])
        assertEquals(blocks[1].globalOffsetRange.first, chapter.anchors["a"])
        assertEquals(blocks[2].globalOffsetRange.first, chapter.anchors["b"])
    }

    @Test
    fun `un id en double garde la premiere position`() {
        val chapter = parse("<html><body><p id=\"x\">Un.</p><p id=\"x\">Deux.</p></body></html>")
        assertEquals(0, chapter.anchors["x"])
    }

    @Test
    fun `un chapitre extrait par fragment ne porte pas d'ancres`() {
        val chapter = parse("<html><body><p>Avant.</p><p id=\"f\">Cible.</p></body></html>", fragment = "f")
        assertTrue(chapter.anchors.isEmpty())
    }

    // ---- Audit UX D16 : italique, gras et contenu masqué posés par le CSS ----

    private fun parseWithCss(html: String, css: String? = null): Chapter =
        parser.parse(
            inputStream = ByteArrayInputStream(html.toByteArray()),
            baseUrl = "OEBPS/ch1.xhtml",
            chapterIndex = 0,
            chapterHref = "OEBPS/ch1.xhtml",
            loadStyleSheet = css?.let { sheet -> { path -> if (path == "OEBPS/style.css") sheet else null } },
        )

    @Test
    fun `une classe d'un bloc style met le texte en italique`() {
        val html = "<html><head><style>.it { font-style: italic }</style></head><body><p>Le <span class=\"it\">Petit</span> Prince.</p></body></html>"
        val block = richBlocks(parseWithCss(html)).single() as BookBlock.ParagraphBlock
        assertEquals("Le Petit Prince.", block.richText.plainText)
        assertTrue(block.richText.spans.any { SpanStyles.EMPHASIS in it.styles && block.richText.plainText.substring(it.start, it.end) == "Petit" })
    }

    @Test
    fun `un conteneur en italique garde un bloc par paragraphe`() {
        val html = "<html><head><style>.it { font-style: italic }</style></head><body><div class=\"it\"><p>Un.</p><p>Deux.</p></div></body></html>"
        val blocks = paragraphs(parseWithCss(html))
        assertEquals(listOf("Un.", "Deux."), blocks.map { it.richText.plainText })
        assertEquals(listOf(Span(SpanStyles.EMPHASIS, 0, 3)), blocks[0].richText.spans)
    }

    @Test
    fun `le css retire l'italique d'un passage d'un bloc en italique`() {
        val html = "<html><head><style>.it { font-style: italic } .n { font-style: normal }</style></head>" +
            "<body><p class=\"it\">Un <span class=\"n\">titre</span> net</p></body></html>"
        val block = paragraphs(parseWithCss(html)).single()
        assertEquals(listOf(Span(SpanStyles.EMPHASIS, 0, 3), Span(SpanStyles.EMPHASIS, 8, 12)), block.richText.spans)
    }

    @Test
    fun `petites capitales et casse du css deviennent des styles, le texte reste celui du livre`() {
        val html = "<html><head><style>.sc { font-variant: small-caps } h2 { text-transform: uppercase } .n { text-transform: none }</style></head>" +
            "<body><h2>Titre <span class=\"n\">net</span></h2><p><span class=\"sc\">Il était</span> une fois</p></body></html>"
        val blocks = richBlocks(parseWithCss(html))
        val heading = blocks[0] as BookBlock.HeadingBlock
        assertEquals("Titre net", heading.richText.plainText)
        assertEquals(listOf(Span(SpanStyles.UPPERCASE, 0, 6)), heading.richText.spans)
        val paragraph = blocks[1] as BookBlock.ParagraphBlock
        assertEquals(listOf(Span(SpanStyles.SMALL_CAPS, 0, 8)), paragraph.richText.spans)
    }

    @Test
    fun `vertical-align met un appel de note en exposant`() {
        fun stylesOf(css: String, tag: String = "span"): SpanStyles? =
            paragraphs(parseWithCss("<html><head><style>.n { $css }</style></head><body><p>Mot<$tag class=\"n\">1</$tag></p></body></html>"))
                .single().richText.spans.singleOrNull()?.styles

        assertEquals(SpanStyles.SUPERSCRIPT, stylesOf("vertical-align: super"))
        assertEquals(SpanStyles.SUPERSCRIPT, stylesOf("vertical-align: 0.4em"))
        assertEquals(SpanStyles.SUBSCRIPT, stylesOf("vertical-align: -25%"))
        assertEquals(null, stylesOf("vertical-align: baseline"))
        assertEquals("remonté autrement par la feuille", SpanStyles.SUPERSCRIPT, stylesOf("vertical-align: baseline; top: -0.5em", tag = "sup"))
    }

    @Test
    fun `le code et le texte preformate sont en chasse fixe`() {
        val html = "<html><head><style>.mono { font-family: \"Fira Code\", monospace }</style></head>" +
            "<body><p>Tapez <code>ls</code> ou <span class=\"mono\">pwd</span></p><pre>a  b</pre></body></html>"
        val blocks = paragraphs(parseWithCss(html))
        assertEquals(listOf(Span(SpanStyles.MONOSPACE, 6, 8), Span(SpanStyles.MONOSPACE, 12, 15)), blocks[0].richText.spans)
        assertEquals("a  b", blocks[1].richText.plainText)
        assertEquals(listOf(Span(SpanStyles.MONOSPACE, 0, 4)), blocks[1].richText.spans)
    }

    @Test
    fun `la taille d'un paragraphe est rapportee au texte courant du chapitre`() {
        val html = "<html><head><style>body { font-size: 0.9em } .note { font-size: 0.8em } .titre { font-size: 24px }</style></head><body>" +
            "<p class=\"titre\">Titre</p><p>Un long paragraphe de texte courant.</p><p>Un autre paragraphe courant.</p><p class=\"note\">Note</p></body></html>"
        val scales = paragraphs(parseWithCss(html)).associate { it.richText.plainText to it.fontScale }
        assertEquals(1f, scales.getValue("Un long paragraphe de texte courant."))
        assertEquals(0.8f, scales.getValue("Note"))
        assertEquals("24 px sur un texte courant de 16 px", 1.5f, scales.getValue("Titre"))
    }

    @Test
    fun `un chapitre entierement plus petit garde la taille du lecteur`() {
        val html = "<html><head><style>p { font-size: 0.85em } div { font-size: 1.0458em }</style></head><body><div><p>Un.</p><p>Deux.</p></div></body></html>"
        assertEquals(listOf(1f, 1f), paragraphs(parseWithCss(html)).map { it.fontScale })
    }

    @Test
    fun `la taille d'un passage est rapportee a son paragraphe et bornee a la sienne`() {
        val html = "<html><head><style>.k { font-size: 0.7em } .g { font-size: 2em }</style></head><body>" +
            "<p>Texte <small>petit</small> <span class=\"k\">menu</span> <span class=\"g\">grand</span></p></body></html>"
        val spans = paragraphs(parseWithCss(html)).single().richText.spans
        assertEquals(listOf(Span(SpanStyles.NONE, 6, 11, sizeEm = 0.83f), Span(SpanStyles.NONE, 12, 16, sizeEm = 0.7f)), spans)
    }

    @Test
    fun `une feuille liee met le texte en gras`() {
        val html = "<html><head><link rel=\"stylesheet\" href=\"style.css\"/></head><body><p class=\"b\">Titre</p></body></html>"
        val block = richBlocks(parseWithCss(html, css = ".b { font-weight: bold }")).single() as BookBlock.ParagraphBlock
        assertTrue(block.richText.spans.any { SpanStyles.STRONG in it.styles })
    }

    @Test
    fun `l'attribut style est lu et le contenu masque est retire`() {
        val html = "<html><body><p style=\"font-style: italic\">Penche.</p><p style=\"display:none\">Cache.</p><p>Visible.</p></body></html>"
        val blocks = richBlocks(parseWithCss(html)).filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(listOf("Penche.", "Visible."), blocks.map { it.richText.plainText })
        assertTrue(blocks[0].richText.spans.any { SpanStyles.EMPHASIS in it.styles })
    }

    @Test
    fun `un bloc centre par une classe, une balise ou un conteneur est marque`() {
        val html = "<html><head><style>.c { text-align: center } h1 { text-align: center }</style></head><body>" +
            "<h1>Titre</h1><p class=\"c\">Vers</p><center><p>Deux</p></center>" +
            "<div class=\"c\"><p>Trois</p><p style=\"text-align: left\">Quatre</p></div><p>Cinq</p></body></html>"
        val blocks = richBlocks(parseWithCss(html))
        fun alignmentOf(text: String) = blocks.first { (it as? BookBlock.ParagraphBlock)?.richText?.plainText == text }.alignment
        assertEquals(BlockAlignment.CENTER, blocks.first { it is BookBlock.HeadingBlock }.alignment)
        assertEquals(BlockAlignment.CENTER, alignmentOf("Vers"))
        assertEquals(BlockAlignment.CENTER, alignmentOf("Deux"))
        assertEquals(BlockAlignment.CENTER, alignmentOf("Trois"))
        assertEquals("un enfant qui précise un autre alignement le reprend", BlockAlignment.START, alignmentOf("Quatre"))
        assertEquals(BlockAlignment.START, alignmentOf("Cinq"))
    }

    @Test
    fun `l'alignement a droite et le retrait de premiere ligne sont conserves`() {
        val html = "<html><head><style>p { text-indent: 1.5em } p.sans { text-indent: 0 } .droite { text-align: right }</style></head><body>" +
            "<p>Un</p><p class=\"sans\">Deux</p><p class=\"droite\">Trois</p><p style=\"text-align: justify\">Quatre</p></body></html>"
        val blocks = richBlocks(parseWithCss(html)).filterIsInstance<BookBlock.ParagraphBlock>().associateBy { it.richText.plainText }
        assertEquals(1.5f, blocks.getValue("Un").firstLineIndentEm)
        assertEquals(0f, blocks.getValue("Deux").firstLineIndentEm)
        assertEquals(BlockAlignment.END, blocks.getValue("Trois").alignment)
        assertEquals("le justifié du livre suit le réglage du lecteur", BlockAlignment.START, blocks.getValue("Quatre").alignment)
    }

    // ---- Audit UX D13 : listes, tableaux et citations n'étaient plus fondus en un paragraphe ----

    @Test
    fun `chaque element de liste est un bloc`() {
        val blocks = richBlocks(parse("<html><body><ul><li>Un</li><li>Deux</li></ul><ol><li>Trois</li></ol></body></html>"))
            .filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(listOf("Un", "Deux", "Trois"), blocks.map { it.richText.plainText })
    }

    @Test
    fun `une liste a puces marque chaque element d'un disque, en retrait, sans changer le texte`() {
        val blocks = paragraphs(parse("<html><body><p>Texte courant avant</p><ul><li>Un</li><li>Deux</li></ul></body></html>"))
        assertEquals(listOf(null, ListMarker(ListMarkerStyle.DISC), ListMarker(ListMarkerStyle.DISC)), blocks.map { it.listMarker })
        assertEquals(listOf(0f, 2f, 2f), blocks.map { it.startIndentEm })
        assertEquals(listOf("Texte courant avant", "Un", "Deux"), blocks.map { it.richText.plainText })
        assertEquals(20, blocks[1].globalOffsetRange.first)
    }

    @Test
    fun `une liste numerotee suit start, value et reversed`() {
        val html = "<html><body><ol start=\"3\"><li>a</li><li value=\"10\">b</li><li>c</li></ol>" +
            "<ol reversed><li>x</li><li>y</li></ol></body></html>"
        val ordinals = paragraphs(parse(html)).map { it.listMarker?.ordinal }
        assertEquals(listOf(3, 10, 11, 2, 1), ordinals)
    }

    @Test
    fun `le style vient du css, puis de l'attribut type, puis de la liste`() {
        val html = "<html><head><style>.toc { list-style: none } .r { list-style-type: upper-roman }</style></head><body>" +
            "<ol class=\"toc\"><li>sans</li></ol><ol><li class=\"r\">romain</li></ol>" +
            "<ol type=\"a\"><li>lettre</li><li type=\"I\">type propre</li></ol><ul style=\"list-style: square inside\"><li>carre</li></ul></body></html>"
        val markers = paragraphs(parseWithCss(html)).associate { it.richText.plainText to it.listMarker?.style }
        assertEquals(null, markers["sans"])
        assertEquals(ListMarkerStyle.UPPER_ROMAN, markers["romain"])
        assertEquals(ListMarkerStyle.LOWER_ALPHA, markers["lettre"])
        assertEquals(ListMarkerStyle.UPPER_ROMAN, markers["type propre"])
        assertEquals(ListMarkerStyle.SQUARE, markers["carre"])
    }

    @Test
    fun `le css d'un conteneur ne retire pas la marque d'une liste`() {
        val html = "<html><head><style>div { list-style: none }</style></head><body><div><ul><li>Un</li></ul></div></body></html>"
        assertEquals(ListMarker(ListMarkerStyle.DISC), paragraphs(parseWithCss(html)).single().listMarker)
    }

    @Test
    fun `une liste imbriquee change de puce et de retrait, ses elements gardent les leurs`() {
        val html = "<html><body><p>Un texte courant plus long que la liste.</p><ul><li><p>Haut</p><ol><li>Bas</li></ol><p>Suite</p></li></ul></body></html>"
        val blocks = paragraphs(parse(html)).associateBy { it.richText.plainText }
        assertEquals(ListMarker(ListMarkerStyle.DISC), blocks.getValue("Haut").listMarker)
        assertEquals(ListMarker(ListMarkerStyle.DECIMAL, 1), blocks.getValue("Bas").listMarker)
        assertEquals(null, blocks.getValue("Suite").listMarker)
        assertEquals(listOf(2f, 4f, 2f), listOf("Haut", "Bas", "Suite").map { blocks.getValue(it).startIndentEm })
    }

    @Test
    fun `une puce imbriquee devient cercle puis carre`() {
        val html = "<html><body><ul><li>A<ul><li>B<ul><li>C</li></ul></li></ul></li></ul></body></html>"
        val styles = paragraphs(parse(html)).associate { it.richText.plainText to it.listMarker?.style }
        assertEquals(mapOf("A" to ListMarkerStyle.DISC, "B" to ListMarkerStyle.CIRCLE, "C" to ListMarkerStyle.SQUARE), styles)
    }

    @Test
    fun `une definition est en retrait, sans marque`() {
        val blocks = paragraphs(parse("<html><body><dl><dt>Un terme assez long</dt><dd>Sens</dd></dl></body></html>"))
        assertEquals(listOf(0f, 2f), blocks.map { it.startIndentEm })
        assertEquals(listOf(null, null), blocks.map { it.listMarker })
    }

    @Test
    fun `marges et marges interieures du css s'ajoutent en retrait, citation comprise`() {
        val html = "<html><head><style>.poeme { margin-left: 1em } .vers { padding: 0 0 0 16px; text-indent: -1em } ul.plat { padding: 0 }</style></head><body>" +
            "<p>Un texte courant, le plus long du chapitre, sans aucun retrait.</p><blockquote><p>Citation</p></blockquote>" +
            "<div class=\"poeme\"><p class=\"vers\">Un vers</p></div><ul class=\"plat\"><li>Point</li></ul></body></html>"
        val blocks = paragraphs(parseWithCss(html)).associateBy { it.richText.plainText }
        assertEquals(2f, blocks.getValue("Citation").startIndentEm)
        assertEquals(2f, blocks.getValue("Un vers").startIndentEm)
        assertEquals("retrait suspendu", -1f, blocks.getValue("Un vers").firstLineIndentEm)
        assertEquals("la marque garde la place de se dessiner", 1.5f, blocks.getValue("Point").startIndentEm)
    }

    @Test
    fun `une marge commune a tout le texte courant releve de la page`() {
        val html = "<html><head><style>.page { margin-left: 3em }</style></head><body><div class=\"page\">" +
            "<p>Un long paragraphe de texte courant.</p><blockquote><p>Citation</p></blockquote></div></body></html>"
        val blocks = paragraphs(parseWithCss(html))
        assertEquals(listOf(0f, 2f), blocks.map { it.startIndentEm })
    }

    @Test
    fun `chaque rangee d'un tableau est un bloc, cellules en colonnes`() {
        val html = "<html><body><table><thead><tr><th>Nom</th><th>Age</th></tr></thead>" +
            "<tbody><tr><td>Anne</td><td> </td><td>12</td></tr></tbody></table></body></html>"
        val blocks = richBlocks(parse(html)).filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(listOf("Nom\u2003Age", "Anne\u200312"), blocks.map { it.richText.plainText })
        assertEquals(blocks[0].globalOffsetRange!!.last + 2, blocks[1].globalOffsetRange!!.first)
        val rows = blocks.map { it.tableRow!! }
        assertEquals(listOf(3, 3), rows.map { it.columnCount })
        assertEquals(1, rows.map { it.tableId }.distinct().size)
        assertEquals(listOf(TableCell(0, 4, 0), TableCell(4, 4, 1), TableCell(5, 7, 2)), rows[1].cells)
        assertEquals("un en-tete est en gras", listOf(Span(SpanStyles.STRONG, 0, 3), Span(SpanStyles.STRONG, 4, 7)), blocks[0].richText.spans)
    }

    @Test
    fun `les styles d'une cellule suivent sa place dans la rangee`() {
        val html = "<html><body><table><tr><td>x</td><td><i>captures</i></td></tr></table></body></html>"
        val row = richBlocks(parse(html)).single() as BookBlock.ParagraphBlock
        assertEquals(listOf(Span(SpanStyles.EMPHASIS, 2, 10)), row.richText.spans)
    }

    @Test
    fun `une cellule a plusieurs paragraphes les garde sur des lignes distinctes`() {
        val html = "<html><body><table><caption>Bilan</caption><tr><td colspan=\"2\" align=\"right\"><p>Un.</p><p><b>Deux.</b></p></td><td>Trois</td></tr></table></body></html>"
        val blocks = richBlocks(parse(html)).filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(listOf("Bilan", "Un.\nDeux.\u2003Trois"), blocks.map { it.richText.plainText })
        assertEquals(BlockAlignment.CENTER, blocks[0].alignment)
        val row = blocks[1].tableRow!!
        assertEquals(3, row.columnCount)
        assertEquals(listOf(TableCell(0, 9, 0, 2, BlockAlignment.END), TableCell(10, 15, 2)), row.cells)
        assertEquals(listOf(Span(SpanStyles.STRONG, 4, 9)), blocks[1].richText.spans)
    }

    @Test
    fun `la police integree du corps couvre le texte, une famille du lecteur la retire`() {
        val css = """
            @font-face { font-family: "Garamond Livre"; font-style: italic; src: url(../Fonts/garamond-it.woff2) format("woff2"), url("../Fonts/garamond-it.ttf") format("truetype") }
            @font-face { font-family: 'Garamond Livre'; src: url(../Fonts/garamond.otf) }
            @font-face { font-family: Web; src: url(../Fonts/web.eot) format("embedded-opentype") }
            @font-face { font-family: Ancienne; font-weight: bold; src: url(../Fonts/ancienne.woff) format("woff") }
            body { font-family: "Garamond Livre", serif }
            .sans { font-family: Web, sans-serif }
        """.trimIndent()
        val html = "<html><head><link rel=\"stylesheet\" href=\"style.css\"/></head><body>" +
            "<p>Le <span class=\"sans\">Petit</span> Prince.</p></body></html>"
        val chapter = parseWithCss(html, css)
        assertEquals(
            listOf(
                EmbeddedFont("garamond livre", "Fonts/garamond-it.woff2", 400, italic = true),
                EmbeddedFont("garamond livre", "Fonts/garamond.otf"),
                EmbeddedFont("ancienne", "Fonts/ancienne.woff", weight = 700),
            ),
            chapter.fonts,
        )
        val spans = paragraphs(chapter).single().richText.spans
        assertEquals(listOf("garamond livre" to "Le ", "garamond livre" to " Prince."), spans.map { it.fontFamily to "Le Petit Prince.".substring(it.start, it.end) })
    }

    @Test
    fun `une famille sans police integree ne pose rien`() {
        val html = "<html><head><style>body { font-family: Georgia, serif }</style></head><body><p>Texte.</p></body></html>"
        val chapter = parseWithCss(html)
        assertTrue(chapter.fonts.isEmpty())
        assertTrue(paragraphs(chapter).single().richText.spans.isEmpty())
    }

    @Test
    fun `un retrait en pourcentage reste une fraction de la largeur du texte`() {
        val html = "<html><head><style>.courant { text-indent: 5% } .dedi { margin-left: 20% } .centre { margin: 0% 5% 0% 5% }</style></head><body>" +
            "<p class=\"courant\">Un long paragraphe de texte courant, le plus long du chapitre.</p>" +
            "<p class=\"dedi\">Dédicace.</p><div class=\"centre\"><p class=\"dedi\">Imbriquée.</p></div></body></html>"
        val blocks = paragraphs(parseWithCss(html)).associateBy { it.richText.plainText.take(9) }
        val courant = blocks.getValue("Un long p")
        assertEquals(0.05f, courant.firstLineIndentFraction)
        assertEquals(0f, courant.firstLineIndentEm)
        assertEquals(0.2f, blocks.getValue("Dédicace.").startIndentFraction)
        // 5 % de la page, puis 20 % des 90 % qui restent.
        assertEquals(0.23f, blocks.getValue("Imbriquée").startIndentFraction, 0.0005f)
    }

    @Test
    fun `une marge commune en pourcentage releve de la page`() {
        val html = "<html><head><style>.page { margin: 0 5% }</style></head><body><div class=\"page\">" +
            "<p>Un long paragraphe de texte courant.</p><blockquote><p>Citation</p></blockquote></div></body></html>"
        val blocks = paragraphs(parseWithCss(html))
        assertEquals(listOf(0f, 0f), blocks.map { it.startIndentFraction })
        assertEquals(listOf(0f, 2f), blocks.map { it.startIndentEm })
    }

    @Test
    fun `un retrait de fin se lit en em et en pourcentage, une citation en a un par defaut`() {
        val html = "<html><head><style>.sig { margin-right: 3em } .etroit { margin-right: 10% }</style></head><body>" +
            "<p>Un long paragraphe de texte courant, le plus long du chapitre.</p><p class=\"sig\">Signature.</p>" +
            "<p class=\"etroit\">Etroit.</p><blockquote><p>Citation.</p></blockquote></body></html>"
        val blocks = paragraphs(parseWithCss(html))
        assertEquals(listOf(0f, 3f, 0f, 2f), blocks.map { it.endIndentEm })
        assertEquals(listOf(0f, 0f, 0.1f, 0f), blocks.map { it.endIndentFraction })
    }

    @Test
    fun `une marge de fin commune releve de la page`() {
        val html = "<html><head><style>.page { margin: 0 5% } p { margin-right: 1em }</style></head><body><div class=\"page\">" +
            "<p>Un long paragraphe de texte courant.</p><blockquote><p>Citation</p></blockquote></div></body></html>"
        val blocks = paragraphs(parseWithCss(html))
        assertEquals(listOf(0f, 0f), blocks.map { it.endIndentFraction })
        assertEquals(listOf(0f, 2f), blocks.map { it.endIndentEm })
    }

    @Test
    fun `un titre descendu en tete de chapitre garde son espace`() {
        val html = "<html><head><style>p { margin: 0 } .chap { margin-top: 30% }</style></head><body>" +
            "<div class=\"chap\"><h1>Chapitre un</h1></div><p>Un long paragraphe de texte courant.</p><p>Suite.</p></body></html>"
        val heading = richBlocks(parseWithCss(html)).first() as BookBlock.HeadingBlock
        val space = heading.spaceBefore!!
        assertTrue(space.atChapterStart)
        assertEquals("30 % de 20 em, moins la marge d'un h1", 4.7f, space.inEm(PHONE_WIDTH_EM), 0.05f)
    }

    @Test
    fun `un premier paragraphe aux marges courantes ne descend pas le chapitre`() {
        val html = "<html><body><p>Un long paragraphe de texte courant.</p><p>Suite du texte.</p></body></html>"
        assertNull(richBlocks(parseWithCss(html)).first().spaceBefore)
    }

    @Test
    fun `une marge interieure s'ajoute aux marges, qui ne fusionnent plus a travers elle`() {
        val html = "<html><head><style>p { margin: 0 } .dedi { margin-top: 2em; padding-top: 1em } .dedi p { margin-top: 1em }" +
            " .haut { padding-top: 40% }</style></head><body>" +
            "<p>Un long paragraphe de texte courant, le plus long du chapitre.</p><div class=\"dedi\"><p>Dedicace.</p></div>" +
            "<p>Un autre long paragraphe de texte courant.</p><div class=\"haut\"><p>Epigraphe.</p></div></body></html>"
        val spaces = paragraphs(parseWithCss(html)).map { it.spaceBefore?.inEm(PHONE_WIDTH_EM) ?: 0f }
        assertEquals(listOf(0f, 4f, 0f, 4f), spaces)
        assertEquals("40 % de 20 em, borne a 4 em", 8f, paragraphs(parseWithCss(html))[3].spaceBefore!!.gap.maxOf { it.inEm(PHONE_WIDTH_EM) }, 0.01f)
    }

    @Test
    fun `un titre garde l'espace que son css ajoute a celui d'un navigateur`() {
        val html = "<html><head><style>p { margin: 0 } h2.section { margin-top: 3em }</style></head><body>" +
            "<p>Un long paragraphe de texte courant, le plus long du chapitre.</p><h2>Sans style</h2><p>Texte.</p>" +
            "<h2 class=\"section\">Section</h2><p>Texte encore.</p></body></html>"
        val headings = richBlocks(parseWithCss(html)).filterIsInstance<BookBlock.HeadingBlock>()
        assertNull("un titre sans css garde l'espace du lecteur", headings[0].spaceBefore)
        // 3 em du titre (1,5 em du texte) = 4,5 em, moins les 1,2 em d'un navigateur.
        assertEquals(3.3f, headings[1].spaceBefore!!.inEm(PHONE_WIDTH_EM), 0.05f)
    }

    @Test
    fun `une image recoit l'espace que son conteneur pose au-dessus d'elle`() {
        val html = "<html><head><style>p { margin: 0 } .illus { margin-top: 2em }</style></head><body>" +
            "<p>Un long paragraphe de texte courant.</p><div class=\"illus\"><img src=\"a.png\"/></div><p>Suite.</p></body></html>"
        val image = richBlocks(parseWithCss(html)).filterIsInstance<BookBlock.ImageBlock>().single()
        assertEquals(2f, image.spaceBefore!!.inEm(PHONE_WIDTH_EM), 0.01f)
    }

    @Test
    fun `le texte garde les couleurs du livre qui ont une teinte`() {
        val html = "<html><head><style>body { color: #222 } h2 { color: darkred } .gris { color: #555 }</style></head><body>" +
            "<h2>Rouge <span class=\"gris\">neutre</span></h2><p>Un <font color=\"#0000ff\">bleu</font> et <span style=\"color: rgb(0,100,0)\">vert</span>.</p></body></html>"
        val blocks = richBlocks(parseWithCss(html))
        val heading = blocks.filterIsInstance<BookBlock.HeadingBlock>().single().richText
        assertEquals(listOf(0x8B0000), heading.spans.map { it.color })
        assertEquals("Rouge ", heading.plainText.substring(heading.spans[0].start, heading.spans[0].end))
        val paragraph = blocks.filterIsInstance<BookBlock.ParagraphBlock>().single().richText
        assertEquals(
            listOf("bleu" to 0x0000FF, "vert" to 0x006400),
            paragraph.spans.map { paragraph.plainText.substring(it.start, it.end) to it.color },
        )
    }

    @Test
    fun `la couleur de tout le texte courant laisse place a celle du theme`() {
        val html = "<html><head><style>body { color: #17365d } .rouge { color: #c00000 }</style></head><body>" +
            "<p>Tout le texte du livre est en bleu nuit.</p><p>Sauf <span class=\"rouge\">ce passage</span>.</p></body></html>"
        val paragraphs = richBlocks(parseWithCss(html)).filterIsInstance<BookBlock.ParagraphBlock>()
        assertEquals(emptyList<Int?>(), paragraphs[0].richText.spans.map { it.color })
        assertEquals(listOf<Int?>(0xC00000), paragraphs[1].richText.spans.map { it.color })
    }

    @Test
    fun `un titre garde ses retraits des deux cotes, en em de sa taille`() {
        val html = "<html><head><style>.page { margin: 0 5% } h2 { margin: 0 20% } h1 { margin-left: 1em }</style></head><body>" +
            "<div class=\"page\"><h1>Titre</h1><h2>Section centree</h2><p>Un long paragraphe de texte courant.</p></div></body></html>"
        val (h1, h2) = richBlocks(parseWithCss(html)).filterIsInstance<BookBlock.HeadingBlock>()
        assertEquals("1 em d'un h1 de 2 em", 2f, h1.startIndentEm)
        assertEquals(0f, h1.endIndentEm)
        // 20 % des 90 % que laisse la page, dont la marge commune s'efface.
        assertEquals(0.18f, h2.startIndentFraction, 0.0005f)
        assertEquals(0.18f, h2.endIndentFraction, 0.0005f)
    }

    @Test
    fun `dans un texte de droite a gauche, la marge de gauche est celle de fin`() {
        val html = "<html dir=\"rtl\"><head><style>.cite { margin-left: 4em }</style></head><body>" +
            "<p>Premier paragraphe assez long du chapitre.</p><p class=\"cite\">Citation.</p></body></html>"
        val blocks = paragraphs(parseWithCss(html))
        assertEquals(listOf(0f, 4f), blocks.map { it.endIndentEm })
        assertEquals(listOf(0f, 0f), blocks.map { it.startIndentEm })
    }

    @Test
    fun `dans un texte de droite a gauche, la marge de droite est celle du debut`() {
        val html = "<html><head><style>.cite { margin-right: 2em; margin-left: 5em }</style></head><body dir=\"rtl\">" +
            "<p>Premier paragraphe assez long du chapitre.</p><p>Deuxieme paragraphe assez long du chapitre.</p>" +
            "<p class=\"cite\">Citation.</p><p dir=\"ltr\" class=\"cite\">Quote.</p></body></html>"
        assertEquals(listOf(0f, 0f, 2f, 5f), paragraphs(parseWithCss(html)).map { it.startIndentEm })
    }

    @Test
    fun `la citation d'un livre de droite a gauche se retire de sa marge de droite`() {
        val html = "<html dir=\"rtl\"><head><style>blockquote { margin-right: 3em; margin-left: 0; }</style></head><body>" +
            "<p>Premier paragraphe assez long du chapitre.</p><blockquote><p>Citation.</p></blockquote>" +
            "<p>Deuxieme paragraphe assez long du chapitre.</p></body></html>"
        assertEquals(listOf(0f, 3f, 0f), paragraphs(parseWithCss(html)).map { it.startIndentEm })
    }

    @Test
    fun `un saut de scene ecrit en marge garde son espace, au-dela de l'ecart courant`() {
        val html = "<html><head><style>p { margin: 0 } .scene { margin-top: 2em } .fin { margin-bottom: 3em }</style></head><body>" +
            "<p>Un long premier paragraphe.</p><p>Un deuxieme paragraphe courant.</p><p class=\"scene\">Ailleurs.</p>" +
            "<p class=\"fin\">Dernier mot.</p><p>Encore un paragraphe courant.</p></body></html>"
        assertEquals(listOf(0f, 0f, 2f, 0f, 3f), paragraphs(parseWithCss(html)).map { it.spaceBefore?.inEm(PHONE_WIDTH_EM) ?: 0f })
    }

    @Test
    fun `la marge d'une section fusionne avec celle de son premier paragraphe`() {
        val html = "<html><head><style>p { margin: 0 } .section { margin-top: 3em } .bas { margin-bottom: 2em }</style></head><body>" +
            "<p>Un long premier paragraphe.</p><div class=\"bas\"><p>Un deuxieme paragraphe.</p></div>" +
            "<div class=\"section\"><p>Nouvelle section.</p><p>Suite de la section.</p></div></body></html>"
        assertEquals(listOf(0f, 0f, 3f, 0f), paragraphs(parseWithCss(html)).map { it.spaceBefore?.inEm(PHONE_WIDTH_EM) ?: 0f })
    }

    @Test
    fun `l'ecart d'un livre sans css releve du lecteur`() {
        val html = "<html><body><p>Un.</p><p>Deux.</p><p>Trois.</p></body></html>"
        assertTrue(paragraphs(parse(html)).all { it.spaceBefore == null })
    }

    @Test
    fun `une marge verticale en pourcentage se rapporte a la largeur du texte`() {
        val html = "<html><head><style>p { margin: 0 } .scene { margin-top: 10% } .cadre { margin: 0 25% }</style></head><body>" +
            "<p>Un long premier paragraphe.</p><p>Un deuxieme paragraphe courant.</p><p class=\"scene\">Ailleurs.</p>" +
            "<div class=\"cadre\"><p>Encore un paragraphe.</p><p class=\"scene\">Plus loin.</p></div></body></html>"
        val spaces = paragraphs(parseWithCss(html)).map { it.spaceBefore }
        assertEquals(listOf(null, null, SpaceBefore(listOf(BookLength(0f, 0.1f)), listOf(BookLength(0f))), null), spaces.take(4))
        // Dans un bloc large de la moitié du texte, 10 % de sa largeur : 5 % de celle du texte.
        assertEquals(SpaceBefore(listOf(BookLength(0f, 0.05f)), listOf(BookLength(0f))), spaces[4])
        assertEquals(2f, spaces[2]!!.inEm(20f))
        assertEquals(0f, spaces[4]!!.inEm(8f))
    }

    @Test
    fun `une marge en em et une en pourcentage qui se touchent se departagent a la largeur`() {
        val html = "<html><head><style>p { margin: 0 } .haut { margin-bottom: 1em } .bas { margin-top: 10% }</style></head><body>" +
            "<p>Un long premier paragraphe.</p><p>Un deuxieme paragraphe courant.</p><p class=\"haut\">Avant.</p>" +
            "<p class=\"bas\">Apres.</p></body></html>"
        val space = paragraphs(parseWithCss(html))[3].spaceBefore!!
        assertEquals(listOf(BookLength(0f, 0.1f), BookLength(1f)), space.gap)
        assertEquals("colonne de 30 em : 10 % l'emporte", 3f, space.inEm(30f))
        assertEquals("colonne de 8 em : 1 em l'emporte", 1f, space.inEm(8f))
    }

    @Test
    fun `une formule mathml s'ecrit en ligne, exposants en style`() {
        val html = "<html><body><p>Soit <math><msup><mi>x</mi><mn>2</mn></msup><mo>+</mo>" +
            "<mfrac><mrow><mi>a</mi><mo>+</mo><mi>b</mi></mrow><mn>2</mn></mfrac></math>.</p></body></html>"
        val paragraph = paragraphs(parse(html)).single()
        assertEquals("Soit x2 + (a + b)/2.", paragraph.richText.plainText)
        assertEquals(listOf(Span(SpanStyles.SUPERSCRIPT, 6, 7)), paragraph.richText.spans)
    }

    @Test
    fun `une racine, une annotation et un espace vide de formule`() {
        val html = "<html><body><p><math><semantics><mrow><msqrt><mi>y</mi></msqrt><mspace/><msub><mi>a</mi><mi>n</mi></msub></mrow>" +
            "<annotation encoding=\"application/x-tex\">\\sqrt{y}\\, a_n</annotation></semantics></math> fin</p></body></html>"
        val paragraph = paragraphs(parse(html)).single()
        assertEquals("\u221Ay an fin", paragraph.richText.plainText)
        assertEquals(listOf(Span(SpanStyles.SUBSCRIPT, 4, 5)), paragraph.richText.spans)
    }

    @Test
    fun `une formule sans contenu rend son texte alternatif`() {
        val html = "<html><body><p>Voir <math alttext=\"E = mc2\"></math>.</p></body></html>"
        assertEquals("Voir E = mc2.", paragraphs(parse(html)).single().richText.plainText)
    }

    @Test
    fun `le sens d'ecriture vient de dir ou du css, au plus proche`() {
        val html = "<html dir=\"rtl\"><head><style>.latin { direction: ltr }</style></head><body>" +
            "<h1>عنوان</h1><p>نص</p><div class=\"latin\"><p>Texte</p><p dir=\"auto\">123 abc</p></div></body></html>"
        val blocks = richBlocks(parseWithCss(html))
        assertEquals(
            listOf(BlockDirection.RTL, BlockDirection.RTL, BlockDirection.LTR, BlockDirection.AUTO),
            blocks.map { it.direction },
        )
        assertEquals("sans attribut, le texte décide", BlockDirection.AUTO, paragraphs(parse("<html><body><p>Un.</p></body></html>")).single().direction)
    }

    @Test
    fun `une cellule fusionnee sur plusieurs rangees est posee dans la premiere, ses colonnes laissees libres`() {
        val html = "<html><body><table>" +
            "<tr><td rowspan=\"3\">A</td><td>B</td><td>C</td></tr>" +
            "<tr><td>D</td><td rowspan=\"0\">E</td></tr>" +
            "<tr><td>F</td></tr>" +
            "</table></body></html>"
        val rows = paragraphs(parse(html)).map { it.tableRow!! }
        assertEquals(listOf(3, 3, 3), rows.map { it.columnCount })
        assertEquals(listOf(listOf(0, 1, 2), listOf(1, 2), listOf(1)), rows.map { row -> row.cells.map { it.column } })
        assertEquals(listOf(listOf(0..0), listOf(0..0, 2..2), emptyList()), rows.map { it.continuedColumns })
    }

    @Test
    fun `un tableau que la grille rendrait mal garde ses rangees en paragraphes`() {
        val oneColumn = "<html><body><table><tr><td>Seul</td></tr><tr><td>Encore</td></tr></table></body></html>"
        assertTrue(paragraphs(parse(oneColumn)).all { it.tableRow == null })
        val nested = "<html><body><table><tr><td><ul><li>Un</li></ul></td><td>B</td></tr></table></body></html>"
        assertTrue(paragraphs(parse(nested)).all { it.tableRow == null })
    }

    @Test
    fun `une citation a plusieurs paragraphes garde un bloc par paragraphe, sans italique imposee`() {
        val html = "<html><body><p>Un long paragraphe de texte courant.</p><blockquote><p>Premier.</p><p>Second.</p></blockquote></body></html>"
        val blocks = richBlocks(parse(html)).filterIsInstance<BookBlock.ParagraphBlock>().drop(1)
        assertEquals(listOf("Premier.", "Second."), blocks.map { it.richText.plainText })
        assertTrue(blocks.all { it.richText.spans.isEmpty() })
    }

    @Test
    fun `une citation en italique par le css du livre le reste`() {
        val html = "<html><head><style>blockquote { font-style: italic }</style></head><body><blockquote><p>Cite.</p></blockquote></body></html>"
        val block = paragraphs(parseWithCss(html)).single()
        assertTrue(block.richText.spans.any { SpanStyles.EMPHASIS in it.styles && it.start == 0 && it.end == 5 })
    }

    @Test
    fun `les plages de caracteres des blocs de liste ne se chevauchent pas`() {
        val blocks = richBlocks(parse("<html><body><p>Avant.</p><ul><li>Un</li><li>Deux</li></ul></body></html>"))
            .filterIsInstance<BookBlock.ParagraphBlock>()
        val ranges = blocks.map { it.globalOffsetRange }
        ranges.zipWithNext().forEach { (a, b) -> assertTrue("$a puis $b", a.last < b.first) }
    }

    @Test
    fun `texte simple sans balise produit un ParagraphBlock sans spans`() {
        val html = "<html><body><p>Bonjour le monde.</p></body></html>"
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)
        val block = blocks[0] as BookBlock.ParagraphBlock
        assertEquals("Bonjour le monde.", block.richText.plainText)
        assertTrue(block.richText.spans.isEmpty())
    }

    @Test
    fun `balise b produit un Span STRONG`() {
        val html = "<html><body><p>Le <b>Petit</b> Prince.</p></body></html>"
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        assertEquals("Le Petit Prince.", block.richText.plainText)
        assertEquals(1, block.richText.spans.size)

        val span = block.richText.spans[0]
        assertEquals(SpanStyles.STRONG, span.styles)
        assertEquals(3, span.start) // "Le " = 3 chars
        assertEquals(8, span.end)   // "Petit" = 5 chars
    }

    @Test
    fun `balise i produit un Span EMPHASIS`() {
        val html = "<html><body><p>Un mot <i>important</i> ici.</p></body></html>"
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        assertEquals("Un mot important ici.", block.richText.plainText)

        val span = block.richText.spans[0]
        assertEquals(SpanStyles.EMPHASIS, span.styles)
    }

    @Test
    fun `balises imbriquees b et i produisent un span STRONG pipe EMPHASIS`() {
        // Test CRITIQUE de normalisation — <b>bold <i>bold-italic</i></b>
        val html = "<html><body><p><b>bold <i>bold-italic</i></b></p></body></html>"
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        assertEquals("bold bold-italic", block.richText.plainText)
        assertEquals(2, block.richText.spans.size)

        // Premier span : "bold " → STRONG uniquement
        val span1 = block.richText.spans[0]
        assertEquals(SpanStyles.STRONG, span1.styles)
        assertEquals(0, span1.start)
        assertEquals(5, span1.end) // "bold "

        // Deuxième span : "bold-italic" → STRONG | EMPHASIS
        val span2 = block.richText.spans[1]
        assertTrue(SpanStyles.STRONG in span2.styles)
        assertTrue(SpanStyles.EMPHASIS in span2.styles)
        assertEquals(5, span2.start)
        assertEquals(16, span2.end)
    }

    @Test
    fun `balises adjacentes b, i, u produisent 3 spans sans chevauchement`() {
        val html = "<html><body><p><b>A</b><i>B</i><u>C</u></p></body></html>"
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        assertEquals("ABC", block.richText.plainText)
        assertEquals(3, block.richText.spans.size)

        assertEquals(SpanStyles.STRONG, block.richText.spans[0].styles)
        assertEquals(SpanStyles.EMPHASIS, block.richText.spans[1].styles)
        assertEquals(SpanStyles.INSERTED, block.richText.spans[2].styles)

        // Vérifier l'adjacence sans chevauchement
        assertEquals(block.richText.spans[0].end, block.richText.spans[1].start)
        assertEquals(block.richText.spans[1].end, block.richText.spans[2].start)
    }

    // ---- Tests des blocs ----

    @Test
    fun `h1 produit un HeadingBlock de niveau 1`() {
        val html = "<html><body><h1>Titre principal</h1><p>Texte.</p></body></html>"
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(2, blocks.size)

        val heading = blocks[0] as BookBlock.HeadingBlock
        assertEquals(1, heading.level)
        assertEquals("Titre principal", heading.richText.plainText)
        assertNotNull(heading.globalOffsetRange)

        val paragraph = blocks[1] as BookBlock.ParagraphBlock
        assertEquals("Texte.", paragraph.richText.plainText)
    }

    @Test
    fun `h2 h3 produisent les bons niveaux`() {
        val html = "<html><body><h2>Sous-titre</h2><h3>Sous-sous-titre</h3></body></html>"
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(2, blocks.size)
        assertEquals(2, (blocks[0] as BookBlock.HeadingBlock).level)
        assertEquals(3, (blocks[1] as BookBlock.HeadingBlock).level)
    }

    @Test
    fun `img avec attributs width height produit ImageBlock`() {
        val html = """<html><body><img src="cover.png" alt="Couverture" width="200" height="100"/></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)

        val img = blocks[0] as BookBlock.ImageBlock
        assertEquals("cover.png", img.href)
        assertEquals("Couverture", img.alt)
        assertEquals(200, img.intrinsicWidth)
        assertEquals(100, img.intrinsicHeight)
    }

    @Test
    fun `img sans alt ni dimensions est accepte`() {
        val html = """<html><body><img src="figure.png"/></body></html>"""
        val chapter = parse(html)

        val img = richBlocks(chapter)[0] as BookBlock.ImageBlock
        assertEquals("figure.png", img.href)
        assertNull(img.alt)
        assertNull(img.intrinsicWidth)
        assertNull(img.intrinsicHeight)
    }

    @Test
    fun `svg image xlink href produit ImageBlock (couverture Calibre Sigil)`() {
        // Bug réel trouvé sur appareil : motif standard EPUB3 pour les
        // pages de couverture, entièrement ignoré avant ce correctif (le
        // <div> sans texte était abandonné, aucun ImageBlock produit).
        val html = """
            <html><body>
                <div>
                    <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" viewBox="0 0 479 706">
                        <image width="479" height="706" xlink:href="cover.jpeg"/>
                    </svg>
                </div>
            </body></html>
        """.trimIndent()
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)
        val img = blocks[0] as BookBlock.ImageBlock
        assertEquals("cover.jpeg", img.href)
        assertEquals(479, img.intrinsicWidth)
        assertEquals(706, img.intrinsicHeight)
    }

    @Test
    fun `svg direct enfant du body produit aussi ImageBlock`() {
        val html = """
            <html><body>
                <svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink">
                    <image xlink:href="illustration.png"/>
                </svg>
            </body></html>
        """.trimIndent()
        val chapter = parse(html)

        val img = richBlocks(chapter)[0] as BookBlock.ImageBlock
        assertEquals("illustration.png", img.href)
    }

    @Test
    fun `img imbrique dans un div sans texte produit ImageBlock`() {
        // Bug réel « L'arcane des épées » : une carte enveloppée dans un
        // <div> (sans texte) était silencieusement abandonnée — le repli
        // ne cherchait que <svg><image>, jamais un <img> descendant.
        val html = """<html><body><div class="illustration"><img src="../Images/carte.jpg" alt="Carte"/></div></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)
        val img = blocks[0] as BookBlock.ImageBlock
        assertEquals("Images/carte.jpg", img.href)
        assertEquals("Carte", img.alt)
    }

    @Test
    fun `img dans un figure sans legende produit ImageBlock`() {
        val html = """<html><body><figure><img src="carte.png" alt="Carte"/></figure></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)
        assertTrue(blocks[0] is BookBlock.ImageBlock)
        assertEquals("Carte", (blocks[0] as BookBlock.ImageBlock).alt)
    }

    @Test
    fun `img inline dans un paragraphe scinde en texte image texte`() {
        val html = """<html><body><p>Voici la carte <img src="../Images/carte.jpg" alt="Carte"/> ci-dessous.</p><p>Suite.</p></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(4, blocks.size)

        val avant = blocks[0] as BookBlock.ParagraphBlock
        // Blancs de bord retirés (audit UX D14).
        assertEquals("Voici la carte", avant.richText.plainText)

        val img = blocks[1] as BookBlock.ImageBlock
        assertEquals("Images/carte.jpg", img.href)
        assertEquals("Carte", img.alt)

        val apres = blocks[2] as BookBlock.ParagraphBlock
        assertEquals("ci-dessous.", apres.richText.plainText)

        // Continuité des offsets (pont TTS) : le séparateur '\n' (1 char)
        // est réservé entre le texte avant et le texte après.
        assertEquals(avant.globalOffsetRange!!.last + 2, apres.globalOffsetRange!!.first)

        // Le paragraphe suivant continue l'espace d'offsets.
        val suite = blocks[3] as BookBlock.ParagraphBlock
        assertEquals("Suite.", suite.richText.plainText)
        assertEquals(apres.globalOffsetRange!!.last + 2, suite.globalOffsetRange!!.first)
    }

    @Test
    fun `une figurine de la taille d'une lettre reste dans la phrase`() {
        val html = """<html><body><p><b>2 <img src="../Images/n.jpg" alt="N"/>
 f3!</b> Le cavalier sort.</p><p>Suite.</p></body></html>"""
        val blocks = richBlocks(parse(html, imageSizes = mapOf("Images/n.jpg" to ImageSize(18, 22))))

        assertEquals(2, blocks.size)
        val paragraph = blocks[0] as BookBlock.ParagraphBlock
        assertEquals("2 ${StyledText.IMAGE_PLACEHOLDER} f3! Le cavalier sort.", paragraph.richText.plainText)
        assertEquals(listOf(InlineImage(2, "Images/n.jpg", "N")), paragraph.richText.inlineImages)
        assertEquals(paragraph.globalOffsetRange!!.last + 2, blocks[1].globalOffsetRange!!.first)
    }

    @Test
    fun `une figurine en tete de phrase reste dans la phrase`() {
        val html = """<html><body><p><img src="n.jpg"/> for knight.</p></body></html>"""
        val paragraph = richBlocks(parse(html, imageSizes = mapOf("n.jpg" to ImageSize(18, 22)))).single() as BookBlock.ParagraphBlock

        assertEquals("${StyledText.IMAGE_PLACEHOLDER} for knight.", paragraph.richText.plainText)
        assertEquals(0, paragraph.richText.inlineImages.single().offset)
    }

    @Test
    fun `une taille declaree de lettre suffit sans lire l'image`() {
        val html = """<html><body><p>Le roi <img src="k.png" width="16" height="16"/> avance.</p></body></html>"""
        val paragraph = richBlocks(parse(html)).single() as BookBlock.ParagraphBlock

        assertEquals("k.png", paragraph.richText.inlineImages.single().href)
    }

    @Test
    fun `une illustration glissee dans une phrase reste un bloc`() {
        val html = """<html><body><p>Voici la carte <img src="carte.jpg"/> ci-dessous.</p></body></html>"""
        val blocks = richBlocks(parse(html, imageSizes = mapOf("carte.jpg" to ImageSize(600, 400))))

        assertEquals(3, blocks.size)
        assertTrue(blocks[1] is BookBlock.ImageBlock)
    }

    @Test
    fun `une petite image seule sur sa ligne reste un bloc`() {
        val html = """<html><body><p>Diagramme :<br/><img src="n.jpg"/><br/>Suite.</p></body></html>"""
        val blocks = richBlocks(parse(html, imageSizes = mapOf("n.jpg" to ImageSize(18, 22))))

        assertTrue(blocks.any { it is BookBlock.ImageBlock })
        assertTrue(blocks.filterIsInstance<BookBlock.ParagraphBlock>().all { it.richText.inlineImages.isEmpty() })
    }

    @Test
    fun `figure avec image et legende scinde en texte et image`() {
        val html = """<html><body><figure><img src="carte.png" alt="Carte"/><figcaption>Carte du monde.</figcaption></figure></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(2, blocks.size)
        assertTrue(blocks[0] is BookBlock.ImageBlock)
        val legende = blocks[1] as BookBlock.ParagraphBlock
        assertEquals("Carte du monde.", legende.richText.plainText)
        assertTrue(legende.isFigureCaption)
    }

    @Test
    fun `image sans dimensions HTML recupere ses dimensions intrinseques`() {
        val html = """<html><body><img src="carte.png"/></body></html>"""
        val image = richBlocks(parse(html, imageSizes = mapOf("carte.png" to ImageSize(1200, 800))))
            .single() as BookBlock.ImageBlock

        assertEquals(1200, image.intrinsicWidth)
        assertEquals(800, image.intrinsicHeight)
    }

    @Test
    fun `section couverture avec img sans texte produit ImageBlock`() {
        // Motif réel de « L'arcane des épées » : les cartes sont des
        // <section class="couverture"><img alt="" src="images/T1carteN.jpg"/></section>
        // sans aucun texte — silencieusement abandonnées avant le correctif.
        val html = """<html><body><section class="couverture"><img alt="" class="img" src="images/T1carte1.jpg"/></section></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)
        val img = blocks[0] as BookBlock.ImageBlock
        assertEquals("images/T1carte1.jpg", img.href)
        assertNull(img.alt) // alt="" → null, pas de description d'accessibilité
        assertNull(img.intrinsicWidth)
    }

    @Test
    fun `hr produit un SeparatorBlock`() {
        val html = "<html><body><p>Avant.</p><hr/><p>Après.</p></body></html>"
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is BookBlock.ParagraphBlock)
        assertTrue(blocks[1] is BookBlock.SeparatorBlock)
        assertTrue(blocks[2] is BookBlock.ParagraphBlock)
    }

    @Test
    fun `blockquote produit un ParagraphBlock`() {
        val html = "<html><body><blockquote>Citation célèbre.</blockquote></body></html>"
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)
        val block = blocks[0] as BookBlock.ParagraphBlock
        assertEquals("Citation célèbre.", block.richText.plainText)
        assertNotNull(block.globalOffsetRange)
    }

    @Test
    fun `div contenant plusieurs p produit un bloc par paragraphe`() {
        // Motif courant des EPUB du commerce : tout le chapitre est enveloppé
        // dans un <div>, les paragraphes étant ses enfants directs. Avant la
        // récursion des conteneurs, ce chapitre était aplati en UN SEUL
        // ParagraphBlock — gelant le compteur de page du mode SCROLL.
        val html = """
            <html><body>
                <div class="div-chap">
                    <p>Premier paragraphe.</p>
                    <p>Deuxième paragraphe.</p>
                    <p>Troisième paragraphe.</p>
                </div>
            </body></html>
        """.trimIndent()
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(3, blocks.size)
        assertEquals("Premier paragraphe.", (blocks[0] as BookBlock.ParagraphBlock).richText.plainText)
        assertEquals("Deuxième paragraphe.", (blocks[1] as BookBlock.ParagraphBlock).richText.plainText)
        assertEquals("Troisième paragraphe.", (blocks[2] as BookBlock.ParagraphBlock).richText.plainText)

        // Les offsets restent consécutifs (1 caractère de séparateur entre blocs).
        assertEquals(blocks[0].globalOffsetRange!!.last + 2, blocks[1].globalOffsetRange!!.first)
        assertEquals(blocks[1].globalOffsetRange!!.last + 2, blocks[2].globalOffsetRange!!.first)

        // Chaque phrase pointe vers le bloc qui la contient.
        val sentences = chapter.sentences
        assertEquals(3, sentences.size)
        assertEquals(0, sentences[0].blockIndex)
        assertEquals(1, sentences[1].blockIndex)
        assertEquals(2, sentences[2].blockIndex)
    }

    @Test
    fun `div imbrique produit des blocs a tous les niveaux`() {
        // Structure profonde : body > div > div > p (comme les EPUB
        // « Le Trône de Fer » : <div class="div-chap"><div class="div-dev"><p>).
        val html = """
            <html><body>
                <div class="div-chap">
                    <h1>Chapitre</h1>
                    <div class="div-dev">
                        <p>Paragraphe un.</p>
                        <p>Paragraphe deux.</p>
                    </div>
                </div>
            </body></html>
        """.trimIndent()
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(3, blocks.size)
        assertTrue(blocks[0] is BookBlock.HeadingBlock)
        assertEquals("Paragraphe un.", (blocks[1] as BookBlock.ParagraphBlock).richText.plainText)
        assertEquals("Paragraphe deux.", (blocks[2] as BookBlock.ParagraphBlock).richText.plainText)
    }

    @Test
    fun `div de texte inline sans bloc enfant reste un seul paragraphe`() {
        // Un <div> qui n'enveloppe que du contenu inline (aucun <p>/<h1>/…)
        // ne doit PAS être découpé : il reste un paragraphe aplati.
        val html = """<html><body><div class="note">Une simple note <b>en gras</b>.</div></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(1, blocks.size)
        val block = blocks[0] as BookBlock.ParagraphBlock
        assertEquals("Une simple note en gras.", block.richText.plainText)
        assertTrue(block.richText.spans.any { SpanStyles.STRONG in it.styles })
    }

    @Test
    fun `div melangeant texte inline et p regroupe le texte inline en un seul paragraphe`() {
        // Bug réel trouvé à l'audit de la branche : avant ce correctif,
        // hasBlockLevelChild(div) déclenchait extractContainerBlocks, qui
        // traitait alors CHAQUE nœud enfant individuellement — le texte nu
        // et le <b> se retrouvaient chacun scindés en leur propre
        // ParagraphBlock isolé au lieu de rester un seul paragraphe fluide.
        val html = """<html><body><div>Some <b>bold</b> text<p>Next paragraph.</p></div></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(2, blocks.size)

        val first = blocks[0] as BookBlock.ParagraphBlock
        assertEquals("Some bold text", first.richText.plainText)
        assertTrue(first.richText.spans.any { SpanStyles.STRONG in it.styles })

        val second = blocks[1] as BookBlock.ParagraphBlock
        assertEquals("Next paragraph.", second.richText.plainText)
    }

    @Test
    fun `div melangeant texte inline et img preserve l image et regroupe le texte`() {
        // Même bug que ci-dessus, variante image : <img>/<svg> sont hors de
        // BLOCK_LEVEL_TAGS (volontairement, voir sa KDoc) mais ne doivent
        // jamais être fondues dans le texte inline environnant — sinon
        // l'image est silencieusement perdue (extractRichTextFromNodes
        // ignore les images).
        val html = """<html><body><div>Avant <img src="x.png" alt="X"/><p>Après.</p></div></body></html>"""
        val chapter = parse(html)

        val blocks = richBlocks(chapter)
        assertEquals(3, blocks.size)
        assertEquals("Avant", (blocks[0] as BookBlock.ParagraphBlock).richText.plainText.trim())
        assertEquals("x.png", (blocks[1] as BookBlock.ImageBlock).href)
        assertEquals("Après.", (blocks[2] as BookBlock.ParagraphBlock).richText.plainText)
    }

    // ---- Tests de fragment ----

    @Test
    fun `fragment prologue extrait a partir de l ancre et exclut le header`() {
        // Scénario exact du plan : <div id="header"> AVANT l'ancre #prologue.
        // Le header ne doit PAS apparaître dans les BookBlock extraits.
        val html = """
            <html><body>
                <div id="header">En-tête du document.</div>
                <div id="prologue">
                    <h2>Prologue</h2>
                    <p>Ceci est le prologue.</p>
                </div>
                <div id="chapter1">
                    <h2>Chapitre 1</h2>
                    <p>Ceci est le chapitre 1.</p>
                </div>
            </body></html>
        """.trimIndent()

        val chapter = parse(html, fragment = "#prologue")

        val blocks = richBlocks(chapter)
        val allText = blocks.filterIsInstance<BookBlock.ParagraphBlock>()
            .joinToString(" ") { it.richText.plainText } +
            blocks.filterIsInstance<BookBlock.HeadingBlock>()
                .joinToString(" ") { it.richText.plainText }

        // Le prologue doit être présent
        assertTrue("Le prologue doit être présent", allText.contains("Prologue"))
        assertTrue("Le texte du prologue doit être présent", allText.contains("Ceci est le prologue"))
        // L'en-tête AVANT l'ancre ne doit PAS apparaître
        org.junit.Assert.assertFalse(
            "Le <div id='header'> avant l'ancre ne doit pas apparaître dans les BookBlock extraits",
            allText.contains("En-tête du document"),
        )
        assertTrue("Le bloc suivant n'appartient pas au passage", !allText.contains("Chapitre 1"))
    }

    private fun passage(html: String, fragment: String): List<String> =
        paragraphs(parse("<html><body>$html</body></html>", fragment)).map { it.richText.plainText }

    @Test
    fun `une note se lit en entier et sans la suivante`() {
        val expected = listOf("1. Première.", "Suite.")
        val next = "Deuxième."
        assertEquals(expected, passage("<aside id=\"n1\"><p>1. Première.</p><p>Suite.</p></aside><aside id=\"n2\"><p>$next</p></aside>", "n1"))
        assertEquals(expected, passage("<ol><li><p><a id=\"n1\"></a>1. Première.</p><p>Suite.</p></li><li id=\"n2\"><p>$next</p></li></ol>", "n1"))
        assertEquals(listOf("1. Première."), passage("<p><a id=\"n1\">1.</a> Première.</p><p><a id=\"n2\">2.</a> $next</p>", "n1"))
        assertEquals("exposant dans un bloc", listOf("1 Première."), passage("<div><sup><a id=\"n1\">1</a></sup> Première.</div><div>$next</div>", "n1"))
        assertEquals("notes en ligne", listOf("1 Première."), passage("<div><a id=\"n1\">1</a> Première.<br/><a id=\"n2\">2</a> $next</div>", "n1"))
        assertEquals("numéro seul dans son bloc", listOf("1", "Première."), passage("<p id=\"n1\">1</p><p>Première.</p><p>$next</p>", "n1"))
        assertEquals("ancre vide avant le bloc", listOf("Première."), passage("<a id=\"n1\"></a><p>Première.</p><p>$next</p>", "n1"))
    }

    @Test
    fun `une note masquee dans la page se lit quand son appel la demande`() {
        val html = "<p>Texte<a href=\"#n1\">1</a>.</p><aside id=\"n1\" style=\"display:none\"><p>Première.</p></aside><aside hidden id=\"n2\"><p>Deuxième.</p></aside>"

        assertEquals(listOf("Texte1."), paragraphs(parse("<html><body>$html</body></html>")).map { it.richText.plainText })
        assertEquals(listOf("Première."), passage(html, "n1"))
        assertEquals(listOf("Deuxième."), passage(html, "n2"))
    }

    @Test
    fun `les listes de reperes pour machines ne s'affichent pas`() {
        val nav = { type: String, text: String -> "<nav epub:type=\"$type\"><ol><li><a href=\"a\">$text</a></li></ol></nav>" }
        val html = "<html><body>${nav("toc", "Chapitre")}${nav("page-list", "12")}${nav("landmarks", "Début")}</body></html>"

        assertEquals(listOf("Chapitre"), paragraphs(parse(html)).map { it.richText.plainText })
    }

    // ---- Paragraphes sous une balise en ligne ou un conteneur secondaire ----

    @Test
    fun `une balise en ligne autour de paragraphes ne les colle pas`() {
        for (tag in listOf("font", "span", "b", "a")) {
            val blocks = paragraphs(parse("<html><body><$tag><p>Un.</p><p>Deux.</p></$tag><p>Trois.</p></body></html>"))
            assertEquals(tag, listOf("Un.", "Deux.", "Trois."), blocks.map { it.richText.plainText })
        }
    }

    @Test
    fun `des paragraphes gardent le style et le lien de la balise qui les entoure`() {
        val blocks = paragraphs(parse("<html><body><a href=\"ch2.xhtml\"><i><p>Un.</p></i></a><p>Deux.</p></body></html>"))

        val span = blocks[0].richText.spans.single()
        assertEquals("ch2.xhtml", span.href)
        assertTrue(SpanStyles.EMPHASIS in span.styles && SpanStyles.REFERENCE in span.styles)
        assertTrue(blocks[1].richText.spans.isEmpty())
    }

    @Test
    fun `un conteneur secondaire garde un bloc par paragraphe`() {
        for (tag in listOf("aside", "header", "footer", "address", "dd", "details", "form")) {
            val blocks = paragraphs(parse("<html><body><$tag><p>Un.</p><p>Deux.</p></$tag></body></html>"))
            assertEquals(tag, listOf("Un.", "Deux."), blocks.map { it.richText.plainText })
        }
    }

    // ---- Tests de globalOffsetRange ----

    @Test
    fun `les globalOffsetRange sont separes d'un caractere entre blocs`() {
        val html = "<html><body><h1>Titre</h1><p>Premier paragraphe.</p><p>Second paragraphe.</p></body></html>"
        val chapter = parse(html)

        val blocks = richBlocks(chapter).filter { it.globalOffsetRange != null }
        assertTrue("Doit avoir au moins 2 blocs de texte", blocks.size >= 2)

        // Premier bloc commence à 0
        assertEquals(0, blocks[0].globalOffsetRange!!.first)

        // Les blocs suivants doivent réserver exactement 1 caractère entre
        // la fin du bloc N-1 et le début du bloc N (le séparateur inséré
        // par tokenizeSentences — sans ce décalage, deux paragraphes
        // consécutifs fusionneraient sans espace dans le texte concaténé).
        for (i in 1 until blocks.size) {
            val prevRange = blocks[i - 1].globalOffsetRange!!
            val currRange = blocks[i].globalOffsetRange!!
            assertEquals(
                "L'offset de début du bloc $i doit laisser 1 caractère de séparateur après la fin du bloc ${i - 1}",
                prevRange.last + 2,
                currRange.first,
            )
        }

        // Vérifier que tout le texte est couvert
        val allText = blocks.joinToString("") { block ->
            when (block) {
                is BookBlock.ParagraphBlock -> block.richText.plainText
                is BookBlock.HeadingBlock -> block.richText.plainText
                else -> ""
            }
        }
        assertTrue(allText.contains("Titre"))
        assertTrue(allText.contains("Premier"))
        assertTrue(allText.contains("Second"))
    }

    // ---- Tests de tokenisation des phrases ----

    @Test
    fun `chapitre multi-blocs produit des sentences avec blockIndex pointant vers le bon bloc`() {
        // 3 blocs avec séparateurs naturels (sauts de ligne) pour garantir
        // des phrases distinctes dans chaque bloc.
        val html = """
            <html><body>
                <h1>Titre.</h1>
                <p>Première phrase.</p>
                <p>Deuxième phrase.</p>
            </body></html>
        """.trimIndent()

        val chapter = parse(html)
        val blocks = richBlocks(chapter)
        val sentences = chapter.sentences

        // Doit avoir des sentences
        assertTrue("Les sentences ne doivent pas être vides", sentences.isNotEmpty())
        assertTrue("Doit avoir au moins 3 blocs", blocks.size >= 3)

        // Vérifier que chaque sentence a un blockIndex valide (>= 0)
        sentences.forEach { sentence ->
            assertTrue(
                "blockIndex doit être >= 0, reçu: ${sentence.blockIndex}",
                sentence.blockIndex >= 0,
            )
            assertTrue(
                "blockIndex doit être < ${blocks.size}, reçu: ${sentence.blockIndex}",
                sentence.blockIndex < blocks.size,
            )
        }

        // Vérifier que les globalOffsetRange ne se chevauchent pas
        val textBlocks = blocks.filter { it.globalOffsetRange != null }
        for (i in 0 until textBlocks.size - 1) {
            val curr = textBlocks[i].globalOffsetRange!!
            val next = textBlocks[i + 1].globalOffsetRange!!
            assertTrue(
                "Bloc $i [${curr.first},${curr.last}] chevauche bloc ${i + 1} [${next.first},${next.last}]",
                curr.last < next.first,
            )
        }
    }

    // ---- Tests de liens ----

    @Test
    fun `balise a avec href produit Span REFERENCE`() {
        val html = """<html><body><p>Visitez <a href="http://example.com">notre site</a>.</p></body></html>"""
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        val refSpans = block.richText.spans.filter { SpanStyles.REFERENCE in it.styles }
        assertEquals(1, refSpans.size)
        assertEquals("http://example.com", refSpans[0].href)
    }

    // ---- Tests sup/sub ----

    @Test
    fun `sup produit Span SUPERSCRIPT et sub produit Span SUBSCRIPT`() {
        val html = "<html><body><p>E=mc<sup>2</sup> et H<sub>2</sub>O</p></body></html>"
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        val supSpans = block.richText.spans.filter { SpanStyles.SUPERSCRIPT in it.styles }
        val subSpans = block.richText.spans.filter { SpanStyles.SUBSCRIPT in it.styles }
        assertEquals(1, supSpans.size)
        assertEquals(1, subSpans.size)
    }

    // ---- Helpers ----

    // ---- Retours à la ligne du source HTML (coupures audibles en lecture) ----

    @Test
    fun `un retour a la ligne du source dans un paragraphe ne reste pas dans le texte`() {
        // Source « hard-wrappé » : ICU (Android) coupe les phrases après un \n,
        // et Compose l'affiche en saut de ligne dur — d'où une phrase lue en
        // plusieurs morceaux, à chaque retour à la ligne visible.
        val html = "<html><body><p>Il marchait dans\nla rue sombre,\r\n  sans un mot.</p></body></html>"
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        assertTrue("aucun saut de ligne dur dans le texte", block.richText.plainText.none { it == '\n' || it == '\r' })
        // Espaces regroupées (audit UX D14) : le source indenté ne laisse pas de suites d'espaces.
        assertEquals("Il marchait dans la rue sombre, sans un mot.", block.richText.plainText)
        assertEquals(1, chapter.sentences.size)
    }

    @Test
    fun `un retour a la ligne dans un pre est conserve`() {
        val html = "<html><body><pre>vers un\nvers deux</pre></body></html>"
        val chapter = parse(html)

        val text = (richBlocks(chapter)[0] as BookBlock.ParagraphBlock).richText.plainText
        assertTrue(text.contains('\n'))
    }

    // ---- Audit UX D14 : espaces ----

    @Test
    fun `un xhtml indente ne laisse ni suite d'espaces ni blanc de bord`() {
        val html = """
            <html><body>
              <p>
                 Texte   avec
                 <em>  italique  </em>   et   fin.
              </p>
            </body></html>
        """.trimIndent()
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        assertEquals("Texte avec italique et fin.", block.richText.plainText)
        // Les spans suivent le texte raccourci.
        val span = block.richText.spans.single()
        assertEquals("italique", block.richText.plainText.substring(span.start, span.end).trim())
    }

    @Test
    fun `un pre garde ses espaces`() {
        val html = "<html><body><pre>a   b\n  c</pre></body></html>"
        val text = (richBlocks(parse(html))[0] as BookBlock.ParagraphBlock).richText.plainText
        assertTrue(text.contains("a   b"))
    }

    // ---- Audit UX D12 : `<br>` ----

    @Test
    fun `un br donne un saut de ligne, sans decaler un seul offset`() {
        val html = "<html><body><p>Premier vers,<br/>deuxieme vers.<br>Troisieme.</p></body></html>"
        val chapter = parse(html)

        val block = richBlocks(chapter)[0] as BookBlock.ParagraphBlock
        assertEquals("Premier vers,\ndeuxieme vers.\nTroisieme.", block.richText.plainText)
        // Même longueur que lorsque le br était une espace.
        assertEquals("Premier vers, deuxieme vers. Troisieme.".length, block.richText.plainText.length)
    }

    // ---- Lot Lecture anglaise : la langue déplace les phrases, jamais les positions (K3) ----

    @Test
    fun `la langue change les phrases mais pas le texte ni les blocs du chapitre`() {
        val html = "<html><body><p>See No. 5 on p. 12. Prof. Moriarty agreed.</p><p>It was late.</p></body></html>"
        fun parseIn(language: ContentLanguage) = parser.parse(
            ByteArrayInputStream(html.toByteArray(Charsets.UTF_8)), "http://example.com/chapter.xhtml", 0, "chapter.xhtml",
            language = language,
        )
        val french = parseIn(ContentLanguage.FRENCH)
        val english = parseIn(ContentLanguage.ENGLISH)

        // Une position enregistrée (Locator.charOffset) reste donc valable après le changement de langue.
        assertEquals(french.plainText(), english.plainText())
        assertEquals(richBlocks(french).map { it.globalOffsetRange }, richBlocks(english).map { it.globalOffsetRange })
        assertEquals(
            listOf("See No. 5 on p. 12.", "Prof. Moriarty agreed.", "It was late."),
            english.sentences.map { it.text },
        )
        // « Prof. » n'est une abréviation qu'en anglais : le découpage français coupe après.
        assertEquals(4, french.sentences.size)
        english.sentences.forEach { assertEquals(it.text, english.plainText().substring(it.startOffset, it.endOffset)) }
    }

    private fun parse(html: String, fragment: String? = null, imageSizes: Map<String, ImageSize> = emptyMap()): Chapter {
        val stream = ByteArrayInputStream(html.toByteArray(Charsets.UTF_8))
        return parser.parse(stream, "http://example.com/chapter.xhtml", 0, "chapter.xhtml", fragment, loadImageSize = imageSizes::get)
    }

    private fun paragraphs(chapter: Chapter): List<BookBlock.ParagraphBlock> =
        richBlocks(chapter).filterIsInstance<BookBlock.ParagraphBlock>()

    private fun richBlocks(chapter: Chapter): List<BookBlock> {
        return (chapter.content as ChapterContent.Rich).blocks
    }
}

/** Largeur de texte d'un téléphone, en em : sans pourcentage, l'espace n'en dépend pas. */
private const val PHONE_WIDTH_EM = 20f
