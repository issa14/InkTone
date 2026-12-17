package com.inktone.data.preanalysis

import org.junit.Assert.assertNotNull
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
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.SpaceBefore
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.TableCell
import com.inktone.domain.model.TableRow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Lot 22, Palier A — la pré-analyse persistée est la pierre angulaire du
 * lot : un round-trip exact (blocs + phrases + styles), et une
 * invalidation stricte (hash divergent → `null`, jamais une source servie
 * pour un autre fichier).
 */
class FilePreAnalysisStoreTest {

    private fun chapter(index: Int, href: String, text: String): Chapter = Chapter(
        index = index,
        href = href,
        title = "Chapitre $index",
        content = ChapterContent.Rich(
            blocks = listOf(
                BookBlock.ParagraphBlock(
                    richText = StyledText(
                        plainText = text,
                        spans = listOf(Span(SpanStyles.STRONG, 0, 3, null)),
                    ),
                    globalOffsetRange = 0 until text.length,
                ),
            ),
        ),
        sentences = listOf(
            Sentence(index = 0, text = text, startOffset = 0, endOffset = text.length, blockIndex = 0),
        ),
    )

    private fun tempStore(): FilePreAnalysisStore {
        val dir = File.createTempFile("preanalysis", "test").apply { delete() }
        dir.mkdirs()
        return FilePreAnalysisStore(dir)
    }

    @Test
    fun `les ancres d'un chapitre survivent au round-trip`() = runTest {
        val store = tempStore()
        val withAnchors = chapter(0, "chap1.xhtml", "Bonjour monde.").copy(anchors = mapOf("note1" to 0, "partie2" to 8))

        store.save("pub-1", "hash-abc", listOf(withAnchors))

        assertEquals(mapOf("note1" to 0, "partie2" to 8), store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")?.anchors)
    }

    @Test
    fun `les polices integrees et leurs passages survivent au round-trip`() = runTest {
        val store = tempStore()
        val base = chapter(0, "chap1.xhtml", "Bonjour monde.")
        val block = (base.content as ChapterContent.Rich).blocks.single() as BookBlock.ParagraphBlock
        val styled = block.copy(richText = StyledText(block.richText.plainText, listOf(Span(SpanStyles.NONE, 0, 7, fontFamily = "garamond"))))
        val fonts = listOf(EmbeddedFont("garamond", "Fonts/g.ttf"), EmbeddedFont("garamond", "Fonts/g-b.ttf", weight = 700, italic = true))
        store.save("pub-1", "hash-abc", listOf(base.copy(content = ChapterContent.Rich(listOf(styled)), fonts = fonts)))

        val reloaded = store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")!!
        assertEquals(fonts, reloaded.fonts)
        assertEquals(styled, (reloaded.content as ChapterContent.Rich).blocks.single())
    }

    @Test
    fun `la couleur d'un passage survit au round-trip`() = runTest {
        val store = tempStore()
        val base = chapter(0, "chap1.xhtml", "Bonjour monde.")
        val block = (base.content as ChapterContent.Rich).blocks.single() as BookBlock.ParagraphBlock
        val styled = block.copy(richText = StyledText(block.richText.plainText, listOf(Span(SpanStyles.NONE, 0, 7, color = 0x8B0000))))
        store.save("pub-1", "hash-abc", listOf(base.copy(content = ChapterContent.Rich(listOf(styled)))))

        assertEquals(styled, (store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")!!.content as ChapterContent.Rich).blocks.single())
    }

    @Test
    fun `l'alignement et le retrait d'un bloc survivent au round-trip`() = runTest {
        val store = tempStore()
        val base = chapter(0, "chap1.xhtml", "Bonjour monde.")
        val block = (base.content as ChapterContent.Rich).blocks.single() as BookBlock.ParagraphBlock
        val centered = base.copy(content = ChapterContent.Rich(listOf(block.copy(alignment = BlockAlignment.CENTER, firstLineIndentEm = 1.5f))))

        store.save("pub-1", "hash-abc", listOf(centered))

        val reloaded = store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")?.content as ChapterContent.Rich
        assertEquals(BlockAlignment.CENTER, reloaded.blocks.single().alignment)
        assertEquals(1.5f, reloaded.blocks.single().firstLineIndentEm)
    }

    @Test
    fun `retrait, marque, taille et taille d'un passage survivent au round-trip`() = runTest {
        val store = tempStore()
        val base = chapter(0, "chap1.xhtml", "Bonjour monde.")
        val block = (base.content as ChapterContent.Rich).blocks.single() as BookBlock.ParagraphBlock
        val item = block.copy(
            startIndentEm = 4f,
            listMarker = ListMarker(ListMarkerStyle.LOWER_ROMAN, ordinal = 7),
            fontScale = 0.8f,
            richText = StyledText(block.richText.plainText, listOf(Span(SpanStyles.EMPHASIS, 0, 3, sizeEm = 0.7f))),
        )
        store.save("pub-1", "hash-abc", listOf(base.copy(content = ChapterContent.Rich(listOf(item)))))

        val reloaded = (store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")?.content as ChapterContent.Rich).blocks.single()
        assertEquals(item, reloaded)
    }

    @Test
    fun `une rangee de tableau survit au round-trip`() = runTest {
        val store = tempStore()
        val base = chapter(0, "chap1.xhtml", "Bonjour monde.")
        val block = (base.content as ChapterContent.Rich).blocks.single() as BookBlock.ParagraphBlock
        val row = block.copy(
            tableRow = TableRow(
                tableId = 3,
                columnCount = 3,
                cells = listOf(TableCell(0, 7, column = 0), TableCell(9, 9, column = 1), TableCell(9, 14, column = 1 + 1, alignment = BlockAlignment.END)),
                continuedColumns = listOf(0..1),
            ),
            direction = BlockDirection.RTL,
            spaceBefore = SpaceBefore(listOf(BookLength(1f), BookLength(0f, 0.05f)), listOf(BookLength(0.5f))),
            startIndentFraction = 0.1f,
            firstLineIndentFraction = 0.05f,
            endIndentEm = 2f,
            endIndentFraction = 0.08f,
        )
        store.save("pub-1", "hash-abc", listOf(base.copy(content = ChapterContent.Rich(listOf(row)))))

        val reloaded = (store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")?.content as ChapterContent.Rich).blocks.single()
        assertEquals(row, reloaded)
    }

    @Test
    fun `les espaces et les retraits d'un titre, l'espace d'une image survivent au round-trip`() = runTest {
        val store = tempStore()
        val heading = BookBlock.HeadingBlock(
            1, StyledText.plain("Titre"), 0 until 5,
            spaceBefore = SpaceBefore(listOf(BookLength(0f, 0.3f)), listOf(BookLength(1.3f)), atChapterStart = true),
            startIndentEm = 1f,
            startIndentFraction = 0.1f,
            endIndentEm = 2f,
            endIndentFraction = 0.2f,
        )
        val image = BookBlock.ImageBlock("OEBPS/a.png", spaceBefore = SpaceBefore(listOf(BookLength(2f))))
        val blocks = listOf(heading, image)
        store.save("pub-1", "hash-abc", listOf(chapter(0, "chap1.xhtml", "Titre").copy(content = ChapterContent.Rich(blocks))))

        val reloaded = store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")?.content as ChapterContent.Rich
        assertEquals(blocks, reloaded.blocks)
    }

    @Test
    fun `le statut de legende figure survit au round-trip`() = runTest {
        val store = tempStore()
        val base = chapter(0, "chap1.xhtml", "Carte du monde.")
        val caption = (base.content as ChapterContent.Rich).blocks.single() as BookBlock.ParagraphBlock
        val withCaption = base.copy(
            content = ChapterContent.Rich(listOf(caption.copy(isFigureCaption = true))),
        )

        store.save("pub-1", "hash-abc", listOf(withCaption))

        val reloaded = store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")
        val block = ((reloaded?.content as ChapterContent.Rich).blocks.single() as BookBlock.ParagraphBlock)
        assertTrue(block.isFigureCaption)
    }

    @Test
    fun `les images en ligne d'un paragraphe survivent au round-trip`() = runTest {
        val store = tempStore()
        val text = "2 ${StyledText.IMAGE_PLACEHOLDER} f3!"
        val images = listOf(InlineImage(2, "OEBPS/Image00003.jpg", alt = "cavalier"))
        val block = BookBlock.ParagraphBlock(StyledText(text, inlineImages = images), 0 until text.length)
        val withImage = chapter(0, "chap1.xhtml", text).copy(content = ChapterContent.Rich(listOf(block)))

        store.save("pub-1", "hash-abc", listOf(withImage))

        val reloaded = store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")?.content as ChapterContent.Rich
        assertEquals(images, (reloaded.blocks.single() as BookBlock.ParagraphBlock).richText.inlineImages)
    }

    @Test
    fun `un chapitre sans ancres se relit avec une table vide`() = runTest {
        val store = tempStore()
        store.save("pub-1", "hash-abc", listOf(chapter(0, "chap1.xhtml", "Bonjour monde.")))

        assertEquals(emptyMap<String, Int>(), store.loadChapter("pub-1", "hash-abc", "chap1.xhtml")?.anchors)
    }

    @Test
    fun `un round-trip sauvegarde puis relit les chapitres a l'identique`() = runTest {
        val store = tempStore()
        val chapters = listOf(
            chapter(0, "chap1.xhtml", "Bonjour monde."),
            chapter(1, "chap2.xhtml", "Deuxieme chapitre."),
        )

        store.save("pub-1", "hash-abc", chapters)
        val first = requireNotNull(store.loadChapter("pub-1", "hash-abc", "chap1.xhtml"))
        val second = requireNotNull(store.loadChapter("pub-1", "hash-abc", "chap2.xhtml"))

        assertEquals("chap1.xhtml", first.href)
        assertEquals("chap2.xhtml", second.href)
        // Le contenu riche et les phrases survivent au round-trip.
        val blocks = (first.content as ChapterContent.Rich).blocks
        assertEquals("Bonjour monde.", (blocks[0] as BookBlock.ParagraphBlock).richText.plainText)
        assertEquals(SpanStyles.STRONG, (blocks[0] as BookBlock.ParagraphBlock).richText.spans[0].styles)
        assertEquals(1, first.sentences.size)
        assertEquals("Bonjour monde.", first.sentences[0].text)
        assertEquals("Deuxieme chapitre.", second.sentences[0].text)
        // Un href absent d'une pré-analyse valide : null, jamais une erreur.
        assertNull(store.loadChapter("pub-1", "hash-abc", "absent.xhtml"))
    }

    @Test
    fun `un hash divergent invalide le cache - jamais servi pour une autre source`() = runTest {
        val store = tempStore()
        store.save("pub-1", "hash-original", listOf(chapter(0, "chap1.xhtml", "Texte")))

        assertNull(store.loadChapter("pub-1", "hash-different", "chap1.xhtml"))
    }

    @Test
    fun `un fichier absent ou corrompu retourne null`() = runTest {
        val store = tempStore()
        assertNull(store.loadChapter("pub-absent", "hash", "chap1.xhtml"))

        // En-tête corrompu : null, jamais une exception.
        val dir = File.createTempFile("preanalysis", "test").apply { delete() }
        dir.mkdirs()
        val pubDir = File(dir, "preanalysis/pub-1").apply { mkdirs() }
        File(pubDir, "header.json").writeText("{ pas du json valide")
        assertNull(FilePreAnalysisStore(dir).loadChapter("pub-1", "hash", "chap1.xhtml"))
        assertFalse(FilePreAnalysisStore(dir).isFresh("pub-1", "hash"))
    }

    @Test
    fun `isFresh suit les memes criteres que load sans relire les chapitres`() = runTest {
        val store = tempStore()
        assertFalse("absent", store.isFresh("pub-1", "hash-abc"))

        store.save("pub-1", "hash-abc", listOf(chapter(0, "chap1.xhtml", "Texte")))

        assertTrue(store.isFresh("pub-1", "hash-abc"))
        assertFalse("hash divergent", store.isFresh("pub-1", "hash-autre"))
    }

    /**
     * Cas réel trouvé sur appareil : les fichiers plats des anciens formats
     * (`<id>.prea`) doivent être jugés périmés — donc régénérés —, jamais
     * servis ni levés en exception, puis supprimés à la réécriture.
     */
    @Test
    fun `un fichier d'ancien format est perime puis remplace`() = runTest {
        val dir = File.createTempFile("preanalysis", "test").apply { delete() }
        dir.mkdirs()
        val base = File(dir, "preanalysis").apply { mkdirs() }
        File(base, "pub-1.prea").writeText(
            """{"header":{"formatVersion":1,"parserVersion":2,"fileHash":"hash-abc"},"chapters":[]}""",
        )
        val store = FilePreAnalysisStore(dir)

        assertFalse(store.isFresh("pub-1", "hash-abc"))
        assertNull(store.loadChapter("pub-1", "hash-abc", "chap1.xhtml"))

        store.save("pub-1", "hash-abc", listOf(chapter(0, "chap1.xhtml", "Texte")))
        assertTrue(store.isFresh("pub-1", "hash-abc"))
        assertFalse("l'ancien fichier plat doit être supprimé", File(base, "pub-1.prea").exists())
    }

    @Test
    fun `la purge supprime le fichier de pre-analyse`() = runTest {
        val store = tempStore()
        store.save("pub-1", "hash-abc", listOf(chapter(0, "chap1.xhtml", "Texte")))

        store.delete("pub-1")

        assertNull(store.loadChapter("pub-1", "hash-abc", "chap1.xhtml"))
        assertFalse(store.isFresh("pub-1", "hash-abc"))
    }

    @Test
    fun `le cache plafonne garde les livres lus le plus recemment`() = runTest {
        val dir = File.createTempFile("preanalysis", "test").apply { delete() }
        dir.mkdirs()
        val store = FilePreAnalysisStore(dir)
        val text = "x".repeat(2_000)
        store.save("ancien", "h1", listOf(chapter(0, "c.xhtml", text)))
        store.save("moyen", "h2", listOf(chapter(0, "c.xhtml", text)))
        store.save("recent", "h3", listOf(chapter(0, "c.xhtml", text)))
        val base = File(dir, "preanalysis")
        File(base, "ancien").setLastModified(1_000L)
        File(base, "moyen").setLastModified(2_000L)
        File(base, "recent").setLastModified(3_000L)
        // Relire un chapitre en fait le livre lu le plus récemment.
        assertNotNull(store.loadChapter("ancien", "h1", "c.xhtml"))
        val oneBook = File(base, "moyen").walkBottomUp().filter { it.isFile }.sumOf { it.length() }

        store.trim(budget = oneBook * 2 + 10)

        assertTrue("relu à l'instant : gardé", store.exists("ancien"))
        assertTrue(store.exists("recent"))
        assertFalse("lu le moins récemment : retiré", store.exists("moyen"))
    }

    @Test
    fun `exists signale aussi une pre-analyse perimee`() = runTest {
        val store = tempStore()
        store.save("pub-1", "hash-abc", listOf(chapter(0, "c.xhtml", "Bonjour.")))

        assertTrue(store.exists("pub-1"))
        assertFalse("hash différent : périmée", store.isFresh("pub-1", "autre-hash"))
        assertFalse(store.exists("pub-2"))
    }
}
