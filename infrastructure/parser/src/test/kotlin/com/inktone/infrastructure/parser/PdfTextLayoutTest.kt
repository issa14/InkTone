package com.inktone.infrastructure.parser

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.plainText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pages de 400 points de marge à marge (80 à 480), interligne 17, texte inventé. */
class PdfTextLayoutTest {

    private val hyphen = "￾"
    private var y = 700f

    private fun line(text: String, left: Float = 80f, right: Float = 480f, size: Float = 20f, skip: Float = 17f): PdfTextLine {
        y -= skip
        return PdfTextLine(text, left, right, y, size)
    }

    private fun texts(vararg lines: PdfTextLine) = layOutPdfText(lines.toList()).map { it.text }

    @Test
    fun `les lignes d'un paragraphe sont recollees, le retrait en ouvre un autre`() {
        assertEquals(
            listOf("suite de la page qui finit ici.", "Un nouveau paragraphe, sur deux lignes."),
            texts(
                line("suite de la page"), line("qui finit ici.", right = 470f),
                line("Un nouveau paragraphe,", left = 92f), line("sur deux lignes.", right = 200f),
            ),
        )
    }

    @Test
    fun `des alineas d'une ligne se suivent sans se confondre`() {
        assertEquals(
            listOf("Elle se leva.", "Il la suivit.", "La porte claqua derrière eux, très fort."),
            texts(
                line("Elle se leva.", left = 92f, right = 200f), line("Il la suivit.", left = 92f, right = 190f),
                line("La porte claqua derrière", left = 92f), line("eux, très fort.", right = 180f),
            ),
        )
    }

    @Test
    fun `une citation en retrait reste un seul paragraphe`() {
        assertEquals(
            listOf("Il écrivait alors :", "une citation en retrait qui tient sur trois lignes.", "Et le texte reprend ici sur deux lignes."),
            texts(
                line("Il écrivait alors :", right = 200f),
                line("une citation en retrait", left = 110f, right = 450f),
                line("qui tient", left = 110f, right = 450f),
                line("sur trois lignes.", left = 110f, right = 300f),
                line("Et le texte reprend ici", skip = 34f), line("sur deux lignes.", right = 300f),
            ),
        )
    }

    @Test
    fun `chaque replique d'un dialogue est un paragraphe`() {
        assertEquals(
            listOf("Il hésita.", "— Tu viens ?", "— Oui."),
            texts(
                line("Il hésita.", right = 200f), line("— Tu viens ?", right = 200f), line("— Oui.", right = 150f),
            ),
        )
    }

    @Test
    fun `un mot coupe en fin de ligne est recolle`() {
        assertEquals("une philosophie entière", cleanPdfText("une philoso${hyphen}phie  entière"))
        assertEquals("invisible", cleanPdfText("invi­sible"))
    }

    @Test
    fun `le tiret d'un mot compose est garde`() {
        assertEquals("elle-même", cleanPdfText("elle${hyphen}même"))
        assertEquals("c'est-à-dire", cleanPdfText("c'est-à${hyphen}dire"))
        assertEquals("Exigerait-elle", cleanPdfText("Exigerait${hyphen}elle"))
        assertEquals("Tel-Aviv", cleanPdfText("Tel${hyphen}Aviv"))
        assertEquals("nouvelle", cleanPdfText("nouv${hyphen}elle"))
    }

    @Test
    fun `le tiret devant un pronom d'imperatif ou d'interrogation est garde`() {
        assertEquals("pensez-vous", cleanPdfText("pensez${hyphen}vous"))
        assertEquals("allons-nous", cleanPdfText("allons${hyphen}nous"))
        assertEquals("puis-je", cleanPdfText("puis${hyphen}je"))
        assertEquals("veux-tu", cleanPdfText("veux${hyphen}tu"))
        assertEquals("laisse-moi", cleanPdfText("laisse${hyphen}moi"))
        assertEquals("celle-ci", cleanPdfText("celle${hyphen}ci"))
    }

    @Test
    fun `une syllabe qui ressemble a un pronom reste collee`() {
        assertEquals("vertu", cleanPdfText("ver${hyphen}tu"))
        assertEquals("émoi", cleanPdfText("é${hyphen}moi"))
        assertEquals("merci", cleanPdfText("mer${hyphen}ci"))
    }

    @Test
    fun `numero de page et petit titre courant ne sont pas lus`() {
        val body = arrayOf(line("première ligne"), line("deuxième ligne"), line("troisième ligne"), line("fin."))
        val header = PdfTextLine("Titre du livre", 150f, 400f, 760f, 11f)
        val footer = PdfTextLine("* 101", 80f, 120f, 40f, 11f)
        assertEquals(listOf("première ligne deuxième ligne troisième ligne fin."), texts(*body, header, footer))
    }

    @Test
    fun `un numero colle au mot coupe en bas de page disparait`() {
        assertEquals(
            listOf("première deuxième troisième la littéra"),
            texts(line("première"), line("deuxième"), line("troisième"), line("la littéra${hyphen}65")),
        )
    }

    @Test
    fun `un chapitre qui n'est qu'un nombre en haut de page est garde`() {
        assertEquals("12", texts(line("12", left = 270f, right = 290f), line("texte"), line("texte"), line("fin.")).first())
    }

    @Test
    fun `une ligne plus grande et courte est un titre`() {
        val blocks = layOutPdfText(
            listOf(
                line("Paris", left = 282f, right = 329f, size = 28f), line("J'avais dix-huit ans", left = 107f, skip = 80f),
                line("quand je suis arrivé", size = 20f), line("en ville.", right = 150f),
            ),
        )
        assertEquals(PdfTextBlock("Paris", isHeading = true), blocks.first())
        assertEquals("J'avais dix-huit ans quand je suis arrivé en ville.", blocks[1].text)
    }

    @Test
    fun `sans geometrie le texte reste entier`() {
        assertEquals(listOf("une ligne une autre"), texts(PdfTextLine("une ligne", 0f, 0f, 0f, 0f), PdfTextLine("une autre", 0f, 0f, 0f, 0f)))
    }

    @Test
    fun `les offsets des phrases et des blocs sont ceux du texte du chapitre`() {
        val chapter = pdfChapter(3, listOf(PdfTextBlock("Titre", isHeading = true), PdfTextBlock("Une phrase. Une autre !")), ContentLanguage.FRENCH)
        val text = chapter.plainText()
        assertEquals("Titre\nUne phrase. Une autre !", text)
        chapter.sentences.forEach { assertEquals(it.text, text.substring(it.startOffset, it.endOffset)) }
        assertEquals(listOf(0, 1, 1), chapter.sentences.map { it.blockIndex })
        val blocks = (chapter.content as ChapterContent.Rich).blocks
        assertTrue(blocks[0] is BookBlock.HeadingBlock)
        assertEquals("page-3", chapter.href)
    }

    @Test
    fun `une page sans texte n'a ni bloc ni phrase`() {
        val chapter = pdfChapter(0, layOutPdfText(emptyList()), ContentLanguage.FRENCH)
        assertTrue((chapter.content as ChapterContent.Rich).blocks.isEmpty())
        assertTrue(chapter.sentences.isEmpty())
    }

    @Test
    fun `chaque caractere du texte garde l'index PDFium dont il vient`() {
        // Texte brut de la page : « philoso\uFFFEphie est\r\ntout » ; deux lignes.
        val raw = "philoso${hyphen}phie est\r\ntout"
        val lines = listOf(
            PdfTextLine("philoso${hyphen}phie est", 80f, 480f, 683f, 20f, rawStart = 0),
            PdfTextLine("tout", 80f, 150f, 666f, 20f, rawStart = raw.indexOf("tout")),
        )
        val mapped = layOutPdfTextMapped(lines).single()
        assertEquals("philosophie est tout", mapped.block.text)
        mapped.block.text.forEachIndexed { index, char ->
            val from = mapped.rawIndices[index]
            if (from >= 0) assertEquals("caractère $index", char, raw[from])
        }
        // L'espace insérée entre les deux lignes ne vient d'aucun caractère.
        assertEquals(-1, mapped.rawIndices[mapped.block.text.lastIndexOf(' ')])
        assertEquals(layOutPdfText(lines), layOutPdfTextMapped(lines).map { it.block })
    }

    @Test
    fun `le texte de la page et sa correspondance ont la meme longueur`() {
        val blocks = layOutPdfTextMapped(
            listOf(
                PdfTextLine("Titre", 250f, 330f, 700f, 28f, rawStart = 0),
                PdfTextLine("Un paragraphe.", 107f, 480f, 620f, 20f, rawStart = 7),
                PdfTextLine("qui continue.", 80f, 300f, 603f, 20f, rawStart = 23),
            ),
        )
        val chapter = pdfChapter(0, blocks.map { it.block }, ContentLanguage.FRENCH)
        assertEquals(chapter.plainText().length, pdfTextRawIndices(blocks).size)
    }
}
