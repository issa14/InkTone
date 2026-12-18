package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AnnotationsExportFormat
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.ChapterHeading
import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.annotationsExportFileName
import com.inktone.domain.model.toHtml
import com.inktone.domain.model.toMarkdown
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportAnnotationsUseCaseTest {

    private val publication = Publication(
        id = "pub", title = "Le Rivage des Syrtes", authors = listOf("Julien Gracq"),
        format = PublicationFormat.EPUB, fileUri = "content://fake/pub", fileHash = "h", fileSize = 1L, chapterCount = 3, importDate = 0L,
        chapterHeadings = ChapterHeadings(
            listOf(ChapterHeading(1, 0, "La Chambre des cartes"), ChapterHeading(2, 0, "Une croisière")),
        ),
    )

    private fun chapter(index: Int, href: String, vararg texts: String): Chapter {
        var offset = 0
        val sentences = texts.mapIndexed { i, text ->
            Sentence(i, text, startOffset = offset, endOffset = offset + text.length, blockIndex = i).also { offset += text.length + 1 }
        }
        return Chapter(index = index, href = href, title = null, content = ChapterContent.Rich(emptyList()), sentences = sentences)
    }

    private val chapters = mapOf(
        "ch0.xhtml" to chapter(0, "ch0.xhtml", "Avant-propos."),
        "ch1.xhtml" to chapter(1, "ch1.xhtml", "Premier passage.", "Second passage."),
        "ch2.xhtml" to chapter(2, "ch2.xhtml", "Dans la croisière."),
    )

    private fun annotation(
        id: String,
        chapterIndex: Int,
        start: Int,
        end: Int,
        note: String? = null,
        excerpt: String? = null,
        createdAt: Long = 0L,
    ) = Annotation(
        id = id, publicationId = "pub",
        startLocator = Locator("ch$chapterIndex.xhtml", chapterIndex, charOffset = start),
        endLocator = Locator("ch$chapterIndex.xhtml", chapterIndex, charOffset = end),
        color = AnnotationColor.YELLOW, content = note, excerpt = excerpt, createdAt = createdAt, updatedAt = createdAt,
    )

    private class CountingParser(private val delegate: ChapterParser) : ChapterParser by delegate {
        val parsed = mutableListOf<String>()
        override suspend fun parseChapter(publicationId: String, chapterHref: String, fragment: String?): Chapter {
            parsed += chapterHref
            return delegate.parseChapter(publicationId, chapterHref, fragment)
        }
    }

    private suspend fun useCase(
        annotations: List<Annotation>,
        parser: ChapterParser = FakeChapterParser(chaptersByHref = chapters),
    ): ExportAnnotationsUseCase {
        val repository = FakeAnnotationRepository().apply { annotations.forEach { insert(it) } }
        return ExportAnnotationsUseCase(repository, FakePublicationRepository().apply { insert(publication) }, parser)
    }

    @Test
    fun range_par_position_et_groupe_sous_le_titre_du_chapitre() = runTest {
        val export = useCase(
            listOf(
                annotation("c", chapterIndex = 2, start = 0, end = 18),
                annotation("b", chapterIndex = 1, start = 17, end = 32, note = "Belle image"),
                annotation("a", chapterIndex = 1, start = 0, end = 16),
            ),
        )("pub")!!

        assertEquals(listOf("La Chambre des cartes", "Une croisière"), export.sections.map { it.title })
        assertEquals(listOf("Premier passage.", "Second passage."), export.sections[0].entries.map { it.passage })
        assertEquals("Belle image", export.sections[0].entries[1].note)
        assertEquals("Dans la croisière.", export.sections[1].entries.single().passage)
    }

    @Test
    fun hors_sommaire_la_section_reste_sans_titre() = runTest {
        val export = useCase(listOf(annotation("a", chapterIndex = 0, start = 0, end = 13)))("pub")!!

        val section = export.sections.single()
        assertNull(section.title)
        assertEquals(0, section.start.chapterIndex)
    }

    @Test
    fun lit_chaque_chapitre_une_seule_fois() = runTest {
        val parser = CountingParser(FakeChapterParser(chaptersByHref = chapters))
        useCase(
            listOf(annotation("a", 1, 0, 16), annotation("b", 1, 17, 32), annotation("c", 2, 0, 18)),
            parser,
        )("pub")

        assertEquals(listOf("ch1.xhtml", "ch2.xhtml"), parser.parsed)
    }

    @Test
    fun chapitre_illisible_retombe_sur_l_extrait_stocke() = runTest {
        val export = useCase(
            listOf(annotation("a", 1, 0, 16, excerpt = "Premier passage.")),
            FakeChapterParser(failingHrefs = setOf("ch1.xhtml"), chaptersByHref = chapters),
        )("pub")!!

        assertEquals("Premier passage.", export.sections.single().entries.single().passage)
    }

    @Test
    fun rien_a_exporter_sans_annotation_ou_sans_livre() = runTest {
        assertNull(useCase(emptyList())("pub"))
        assertNull(useCase(listOf(annotation("a", 1, 0, 16)))("absent"))
    }

    @Test
    fun markdown_cite_le_passage_puis_la_note_et_la_date() = runTest {
        val export = useCase(
            listOf(annotation("a", 0, 0, 13, note = "À relire"), annotation("b", 1, 0, 16)),
        )("pub")!!

        val markdown = export.toMarkdown(untitledSection = { "Chapitre ${it.chapterIndex + 1}" }, formatDate = { "18 déc. 2026" })

        assertEquals(
            """
            # Le Rivage des Syrtes

            Julien Gracq

            ## Chapitre 1

            > Avant-propos.

            À relire

            *18 déc. 2026*

            ## La Chambre des cartes

            > Premier passage.

            *18 déc. 2026*

            """.trimIndent(),
            markdown,
        )
    }

    @Test
    fun html_echappe_le_texte_du_livre() = runTest {
        val export = useCase(listOf(annotation("a", 1, 0, 16, note = "<b>a & b</b>")))("pub")!!

        val html = export.toHtml(untitledSection = { "" }, formatDate = { "date" })

        assertTrue(html.contains("<p class=\"note\">&lt;b&gt;a &amp; b&lt;/b&gt;</p>"))
        assertFalse(html.contains("<b>a"))
        assertTrue(html.contains("<blockquote>Premier passage.</blockquote>"))
    }

    @Test
    fun nom_de_fichier_sans_caracteres_interdits() {
        assertEquals("Qui a peur - annotations.md", annotationsExportFileName("Qui a peur ?", AnnotationsExportFormat.MARKDOWN))
        assertEquals("AC DC - annotations.html", annotationsExportFileName("AC/DC", AnnotationsExportFormat.HTML))
        assertEquals("annotations.md", annotationsExportFileName(" / ", AnnotationsExportFormat.MARKDOWN))
    }
}
