package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakeBookmarkRepository
import com.inktone.core.testing.fake.FakePreAnalysisBuilder
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeSearchService
import com.inktone.domain.model.Bookmark
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.ChapterHeading
import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.TableOfContentsEntry
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PreAnalysisBuilder
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.SEARCH_INDEX_VERSION
import com.inktone.domain.service.PDF_TEXT_VERSION
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Passe de fond qui suit un changement de version du parseur ou de l'index : index de recherche,
 * longueurs de chapitres et ancrage des positions (ADR-027) sont refaits en mémoire, livre par
 * livre ; la pré-analyse n'est persistée que pour un livre déjà ouvert (lot Stockage allégé).
 */
class RefreshTextDerivedDataUseCaseTest {

    private val repository = FakePublicationRepository()
    private val store = FakePreAnalysisStore()
    private val search = FakeSearchService()
    private val states = FakeReadingStateRepository()
    private val bookmarks = FakeBookmarkRepository()
    private val annotations = FakeAnnotationRepository()

    private val oldText = "Il était une fois un roi qui avait trois fils. Le plus jeune partit seul."

    /** Un livre à jour par défaut : chaque test déclare ce qui le met en retard. */
    private fun publication(
        id: String,
        format: PublicationFormat = PublicationFormat.EPUB,
        searchIndexVersion: Int = SEARCH_INDEX_VERSION,
        locatorAnchorVersion: Int = PARSER_VERSION,
        chapterLengths: ChapterLengths? = ChapterLengths(listOf(10, 10)),
    ) = Publication(
        id = id, title = "Titre $id", format = format,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 2, importDate = 0L, searchIndexVersion = searchIndexVersion,
        locatorAnchorVersion = locatorAnchorVersion, chapterLengths = chapterLengths,
    )

    private fun shell(href: String) =
        Chapter(index = 0, href = href, title = null, content = ChapterContent.Rich(blocks = emptyList()))

    private fun parserWith(vararg hrefs: String) = FakePublicationParser(
        result = ParseResult.Success(
            documentModel = DocumentModel(chapters = hrefs.map(::shell), tableOfContents = emptyList(), resources = emptyList()),
            isDrmProtected = false,
        ),
    )

    private fun parserWithTwoChapters() = parserWith("cover.xhtml", "chap1.xhtml")

    private fun useCase(
        parser: PublicationParser = parserWithTwoChapters(),
        builder: PreAnalysisBuilder = FakePreAnalysisBuilder(),
        version: Int = PARSER_VERSION,
    ) = RefreshTextDerivedDataUseCase(
        repository, parser, builder, store, search,
        PublicationLocatorReanchorer(states, bookmarks, annotations),
        currentParserVersion = version,
    )

    private suspend fun stored(id: String = "pub-1") = repository.observeAll().first().single { it.id == id }

    @Test
    fun `un livre a l'index perime est reindexe sans persister de pre-analyse`() = runTest {
        repository.insert(publication("pub-1", searchIndexVersion = 0))

        val outcome = useCase()()

        assertEquals(1, outcome.refreshed)
        assertEquals("l'index du livre est vidé puis refait", listOf("pub-1"), search.deletedPublications)
        assertEquals(listOf(0 to "cover.xhtml", 1 to "chap1.xhtml"), search.indexedChapters)
        assertEquals(SEARCH_INDEX_VERSION, stored().searchIndexVersion)
        assertEquals(PARSER_VERSION, stored().locatorAnchorVersion)
        assertNull("jamais ouvert : pas de pré-analyse sur disque", store.savedChapters("pub-1"))
    }

    @Test
    fun `un livre deja ouvert garde une pre-analyse a jour`() = runTest {
        repository.insert(publication("pub-1", locatorAnchorVersion = PARSER_VERSION - 1))
        store.save("pub-1", "ancien-hash", listOf(shell("chap1.xhtml")))
        val builder = FakePreAnalysisBuilder()

        useCase(builder = builder)()

        assertEquals(listOf("cover.xhtml", "chap1.xhtml"), store.savedChapters("pub-1")?.map { it.href })
        assertTrue(store.isFresh("pub-1", "hash-pub-1"))
        assertEquals("la mémoïsation du Lecteur est vidée", listOf("pub-1"), builder.rewrittenPublicationIds)
    }

    @Test
    fun `une structure qui change met a jour le nombre de chapitres et leurs longueurs`() = runTest {
        // Le livre avait 3 chapitres (couverture ajoutée) ; la structure actuelle en compte 2.
        repository.insert(publication("pub-1", searchIndexVersion = 0, chapterLengths = null).copy(chapterCount = 3))

        useCase()()

        assertEquals(2, stored().chapterCount)
        assertEquals(2, stored().chapterLengths?.values?.size)
    }

    @Test
    fun `un livre sans longueurs de chapitres est analyse`() = runTest {
        repository.insert(publication("pub-1", chapterLengths = null))

        assertEquals(1, useCase()().refreshed)
        assertNotNull(stored().chapterLengths)
    }

    @Test
    fun `un livre reanalyse recoit son sommaire range par position`() = runTest {
        repository.insert(publication("pub-1", chapterLengths = null))
        val parser = FakePublicationParser(
            result = ParseResult.Success(
                documentModel = DocumentModel(
                    chapters = listOf(shell("cover.xhtml"), shell("chap1.xhtml")),
                    tableOfContents = listOf(TableOfContentsEntry("Premier", 1), TableOfContentsEntry("Second", 1, fragment = "s")),
                    resources = emptyList(),
                ),
                isDrmProtected = false,
            ),
        )
        val builder = FakePreAnalysisBuilder(anchorsByHref = mapOf("chap1.xhtml" to mapOf("s" to 40)))

        useCase(parser = parser, builder = builder)()

        assertEquals(
            ChapterHeadings(listOf(ChapterHeading(1, 0, "Premier"), ChapterHeading(1, 40, "Second"))),
            stored().chapterHeadings,
        )
    }

    @Test
    fun `un livre a jour n'est jamais refait`() = runTest {
        repository.insert(publication("pub-1"))
        val builder = FakePreAnalysisBuilder()

        val outcome = useCase(builder = builder)()

        assertEquals(RefreshTextDerivedDataUseCase.Outcome(refreshed = 0, alreadyFresh = 1, failed = 0), outcome)
        assertTrue(builder.analyzedFileUris.isEmpty())
    }

    @Test
    fun `un TXT est ignore`() = runTest {
        repository.insert(publication("txt", PublicationFormat.TXT, searchIndexVersion = 0))
        val builder = FakePreAnalysisBuilder()

        assertEquals(0, useCase(builder = builder)().refreshed)

        assertTrue(builder.analyzedFileUris.isEmpty())
    }

    @Test
    fun `un PDF au texte perime est reindexe et ses positions re-ancrees, sans toucher a sa structure`() = runTest {
        repository.insert(publication("pub-1", PublicationFormat.PDF, locatorAnchorVersion = 0, chapterLengths = null))
        val before = "La ligne coupée\r\nfinit ici. Une autre phrase commence là."
        val after = "La ligne coupée finit ici. Une autre phrase commence là."
        val offset = before.indexOf("Une autre")
        states.save(
            ReadingState(
                "pub-1",
                Locator("page-1", 1, charOffset = offset, text = LocatorText.capture(before, offset)),
                lastReadAt = 0L,
            ),
        )

        val outcome = useCase(
            parser = parserWith("page-0", "page-1"),
            builder = FakePreAnalysisBuilder(textByHref = mapOf("page-1" to after)),
        )()

        assertEquals(1, outcome.refreshed)
        assertEquals(after.indexOf("Une autre"), states.get("pub-1")?.locator?.charOffset)
        assertEquals(listOf("pub-1"), search.deletedPublications)
        assertEquals(PDF_TEXT_VERSION, stored().locatorAnchorVersion)
        assertNull(stored().chapterLengths)
        assertEquals(1, useCase(parser = parserWith("page-0", "page-1"))().alreadyFresh)
    }

    @Test
    fun `un changement de parseur EPUB ne fait pas reanalyser les PDF`() = runTest {
        repository.insert(
            publication("pdf", PublicationFormat.PDF, locatorAnchorVersion = PDF_TEXT_VERSION, chapterLengths = null),
        )

        assertEquals(1, useCase(version = PARSER_VERSION + 1)().alreadyFresh)
    }

    @Test
    fun `un livre illisible est compte en echec sans bloquer les suivants`() = runTest {
        repository.insert(publication("pub-1", searchIndexVersion = 0))
        repository.insert(publication("pub-2", searchIndexVersion = 0))
        val builder = FakePreAnalysisBuilder(failingFileUris = setOf("content://fake/pub-1"))

        val outcome = useCase(builder = builder)()

        assertEquals(1, outcome.refreshed)
        assertEquals(1, outcome.failed)
        assertEquals(SEARCH_INDEX_VERSION, stored("pub-2").searchIndexVersion)
    }

    @Test
    fun `un livre en echec est marque puis saute tant que les versions ne changent pas`() = runTest {
        repository.insert(publication("pub-1", searchIndexVersion = 0))
        val builder = FakePreAnalysisBuilder(failingFileUris = setOf("content://fake/pub-1"))

        val first = useCase(builder = builder)()
        val second = useCase(builder = builder)()

        assertEquals(1, first.failed)
        assertEquals("la cause est remontée pour le journal", "Titre pub-1", first.failures.single().title)
        assertEquals("parser=$PARSER_VERSION;index=$SEARCH_INDEX_VERSION", stored().refreshFailedFor)
        assertEquals(RefreshTextDerivedDataUseCase.Outcome(refreshed = 0, alreadyFresh = 0, failed = 0, skippedAfterFailure = 1), second)
    }

    @Test
    fun `un livre en echec est retente quand la version du parseur change`() = runTest {
        repository.insert(
            publication("pub-1", searchIndexVersion = 0)
                .copy(refreshFailedFor = "parser=${PARSER_VERSION - 1};index=$SEARCH_INDEX_VERSION"),
        )

        val outcome = useCase()()

        assertEquals(1, outcome.refreshed)
        assertNull("le succès efface la marque d'échec", stored().refreshFailedFor)
    }

    @Test
    fun `une analyse d'EPUB en echec marque aussi le livre`() = runTest {
        repository.insert(publication("pub-1", searchIndexVersion = 0))
        val parser = FakePublicationParser(result = ParseResult.Corrupted("archive illisible"))

        val outcome = useCase(parser = parser)()

        assertEquals(1, outcome.failed)
        assertTrue(outcome.failures.single().cause.contains("archive illisible"))
        assertNotNull(stored().refreshFailedFor)
    }

    // ---- Ancrage des positions (ADR-027), refait dans la même passe ----

    @Test
    fun `le rattrapage donne leur contexte aux positions existantes sans les deplacer`() = runTest {
        repository.insert(publication("pub-1", locatorAnchorVersion = 0))
        bookmarks.insert(Bookmark("b1", "pub-1", Locator("chap1.xhtml", 1, charOffset = 40), createdAt = 0L))
        states.save(ReadingState("pub-1", Locator("chap1.xhtml", 1, charOffset = 25), lastReadAt = 0L))

        useCase(builder = FakePreAnalysisBuilder(textByHref = mapOf("chap1.xhtml" to oldText)))()

        val bookmark = bookmarks.observeForPublication("pub-1").first().single()
        assertEquals(40, bookmark.locator.charOffset)
        assertEquals(LocatorText.capture(oldText, 40), bookmark.locator.text)
        assertNotNull(states.get("pub-1")!!.locator.text)
        assertEquals(PARSER_VERSION, stored().locatorAnchorVersion)
    }

    @Test
    fun `une position avec contexte suit le passage quand le texte du chapitre a change`() = runTest {
        repository.insert(publication("pub-1", locatorAnchorVersion = PARSER_VERSION - 1))
        val newText = "Chapitre un\n" + oldText
        bookmarks.insert(
            Bookmark("b1", "pub-1", Locator("chap1.xhtml", 1, charOffset = 40, text = LocatorText.capture(oldText, 40)), createdAt = 0L),
        )

        val outcome = useCase(builder = FakePreAnalysisBuilder(textByHref = mapOf("chap1.xhtml" to newText)))()

        assertEquals(1, outcome.reanchored)
        assertEquals(40 + "Chapitre un\n".length, bookmarks.observeForPublication("pub-1").first().single().locator.charOffset)
    }

    @Test
    fun `une position suit son fichier quand la structure du livre decale les index`() = runTest {
        // Avant : chap1 au rang 0. Après : couverture ajoutée en tête, chap1 au rang 1 (audit UX D2).
        repository.insert(publication("pub-1", locatorAnchorVersion = PARSER_VERSION - 1))
        bookmarks.insert(Bookmark("b1", "pub-1", Locator("chap1.xhtml", 0, charOffset = 40), createdAt = 0L))
        states.save(ReadingState("pub-1", Locator("chap1.xhtml", 0, charOffset = 25), lastReadAt = 0L))

        useCase(builder = FakePreAnalysisBuilder(textByHref = mapOf("chap1.xhtml" to oldText)))()

        assertEquals(1, bookmarks.observeForPublication("pub-1").first().single().locator.chapterIndex)
        assertEquals(1, states.get("pub-1")!!.locator.chapterIndex)
        assertEquals(40, bookmarks.observeForPublication("pub-1").first().single().locator.charOffset)
    }

    @Test
    fun `un livre deja ancre n'est pas touche`() = runTest {
        repository.insert(publication("pub-1"))
        bookmarks.insert(Bookmark("b1", "pub-1", Locator("chap1.xhtml", 1, charOffset = 40), createdAt = 0L))

        useCase(builder = FakePreAnalysisBuilder(textByHref = mapOf("chap1.xhtml" to oldText)))()

        assertNull(bookmarks.observeForPublication("pub-1").first().single().locator.text)
    }

    @Test
    fun `l'ancrage est idempotent`() = runTest {
        repository.insert(publication("pub-1", locatorAnchorVersion = 0))
        bookmarks.insert(Bookmark("b1", "pub-1", Locator("chap1.xhtml", 1, charOffset = 40), createdAt = 0L))
        val builder = FakePreAnalysisBuilder(textByHref = mapOf("chap1.xhtml" to oldText))

        useCase(builder = builder)()
        val second = useCase(builder = builder)()

        assertEquals(0, second.refreshed)
        assertEquals(40, bookmarks.observeForPublication("pub-1").first().single().locator.charOffset)
        assertFalse(builder.analyzedFileUris.size > 1)
    }

    private companion object {
        const val PARSER_VERSION = 12
    }
}
