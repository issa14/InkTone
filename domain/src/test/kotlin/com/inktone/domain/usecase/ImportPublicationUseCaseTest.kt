package com.inktone.domain.usecase

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakeFileStorageService
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeSearchService
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.service.ConvertibleDocument
import com.inktone.domain.service.DocumentConversion
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationMetadata
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPublicationUseCaseTest {

    /**
     * Progression : les longueurs de TOUS les chapitres sont posées dès
     * l'import, à partir des chapitres déjà parsés pour l'indexation — c'est
     * ce qui permet au Lecteur et à la Bibliothèque d'afficher une
     * progression juste sans avoir chargé le livre entier.
     */
    /**
     * Bug réel corrigé (audit UX D2) : l'index de recherche reprenait
     * l'index du parseur, qui ignore la couverture ajoutée en tête ; un
     * résultat désignait alors le chapitre précédent. [FakeChapterParser]
     * renvoie toujours l'index 0, comme ce défaut.
     */
    @Test
    fun `l'index de recherche numerote les chapitres dans l'ordre de lecture`() = runTest {
        val searchService = FakeSearchService()
        val shells = listOf("cover.xhtml", "ch1.xhtml", "ch2.xhtml").map { href ->
            Chapter(index = 0, href = href, title = null, content = ChapterContent.Rich(emptyList()))
        }
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(chapters = shells, tableOfContents = emptyList(), resources = emptyList()),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(title = "Titre"),
                ),
            ),
            publicationRepository = FakePublicationRepository(),
            fileStorageService = FakeFileStorageService(),
            searchService = searchService,
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )

        val publication = (importPublication("content://fake/livre.epub") as ImportResult.Success).publication

        assertEquals(
            listOf(0 to "cover.xhtml", 1 to "ch1.xhtml", 2 to "ch2.xhtml"),
            searchService.indexedDocuments[publication.id]?.chapters?.map { it.index to it.href },
        )
        assertEquals(listOf(publication.id), searchService.indexedDocumentCalls)
    }

    /** Audit UX 14 : un livre tout juste importé nomme ses positions d'après son sommaire. */
    @Test
    fun `l'import pose les reperes du sommaire`() = runTest {
        val publicationRepository = FakePublicationRepository()
        val shells = listOf("cover.xhtml", "ch1.xhtml", "ch2.xhtml").map { href ->
            Chapter(index = 0, href = href, title = null, content = ChapterContent.Rich(emptyList()))
        }
        val toc = listOf(
            com.inktone.domain.model.TableOfContentsEntry("1. Le départ", chapterIndex = 1),
            com.inktone.domain.model.TableOfContentsEntry("2. Des étrangers", chapterIndex = 2),
        )
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(chapters = shells, tableOfContents = toc, resources = emptyList()),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(title = "Titre"),
                ),
            ),
            publicationRepository = publicationRepository,
            fileStorageService = FakeFileStorageService(),
            searchService = FakeSearchService(),
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )

        val result = importPublication("content://fake/livre.epub")

        check(result is ImportResult.Success)
        val headings = publicationRepository.getById(result.publication.id)?.chapterHeadings
        val inChapter2 = com.inktone.domain.valueobject.Locator(resourceHref = "ch2.xhtml", chapterIndex = 2, charOffset = 40)
        assertEquals("2. Des étrangers", headings?.titleAt(inChapter2))
    }

    /** Une BD n'a que des images : rien à analyser ni à indexer, mais des pages et un sens de lecture. */
    @Test
    fun `une BD s'importe avec ses pages et son sens de lecture, sans index de recherche`() = runTest {
        val publicationRepository = FakePublicationRepository()
        val searchService = FakeSearchService()
        val chapterParser = FakeChapterParser()
        val pages = (0 until 3).map { Chapter(index = it, href = "page-$it", title = null, content = ChapterContent.Rich(emptyList())) }
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(chapters = pages, tableOfContents = emptyList(), resources = emptyList()),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(readsRightToLeft = true),
                ),
            ),
            publicationRepository = publicationRepository,
            fileStorageService = FakeFileStorageService(),
            searchService = searchService,
            chapterParser = chapterParser,
            currentParserVersion = 1,
        )

        val publication = (importPublication("content://fake/Tome 1.cbz") as ImportResult.Success).publication

        assertEquals("Tome 1", publication.title)
        assertEquals(com.inktone.domain.model.PublicationFormat.CBZ, publication.format)
        assertEquals(3, publication.pageCount)
        assertTrue(publication.readsRightToLeft)
        assertTrue(searchService.indexedDocumentCalls.isEmpty())
        assertEquals(null, publicationRepository.getById(publication.id)?.chapterLengths)
    }

    @Test
    fun `l'import pose les longueurs de tous les chapitres`() = runTest {
        val publicationRepository = FakePublicationRepository()
        val shells = listOf("cover.xhtml", "ch1.xhtml", "ch2.xhtml").map { href ->
            Chapter(index = 0, href = href, title = null, content = ChapterContent.Rich(emptyList()))
        }
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(chapters = shells, tableOfContents = emptyList(), resources = emptyList()),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(title = "Titre"),
                ),
            ),
            publicationRepository = publicationRepository,
            fileStorageService = FakeFileStorageService(),
            searchService = FakeSearchService(),
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )

        val result = importPublication("content://fake/livre.epub")

        check(result is ImportResult.Success)
        val stored = publicationRepository.getById(result.publication.id)
        assertEquals("une longueur par chapitre, couverture comprise", 3, stored?.chapterLengths?.values?.size)
        assertEquals("tous les chapitres indexés : index complet", com.inktone.domain.service.SEARCH_INDEX_VERSION, stored?.searchIndexVersion)
    }

    @Test
    fun `sans titre dans le fichier, le titre est le nom d'origine sans extension, jamais celui de la copie`() = runTest {
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(
                        chapters = listOf(Chapter(index = 0, href = "copie.txt", title = null, content = ChapterContent.Rich(emptyList()))),
                        tableOfContents = emptyList(),
                        resources = emptyList(),
                    ),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(),
                ),
            ),
            publicationRepository = FakePublicationRepository(),
            fileStorageService = FakeFileStorageService(),
            searchService = FakeSearchService(),
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )

        val result = importPublication("content://fake/Notes sur Montaigne.txt")

        check(result is ImportResult.Success)
        assertEquals("Notes sur Montaigne", result.publication.title)
    }

    @Test
    fun `un epub a mise en page fixe s'importe, signale comme tel`() = runTest {
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(
                        chapters = listOf(Chapter(index = 0, href = "p1.xhtml", title = null, content = ChapterContent.Rich(emptyList()))),
                        tableOfContents = emptyList(),
                        resources = emptyList(),
                    ),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(title = "Echecs", isFixedLayout = true),
                ),
            ),
            publicationRepository = FakePublicationRepository(),
            fileStorageService = FakeFileStorageService(),
            searchService = FakeSearchService(),
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )

        val result = importPublication("content://fake/echecs.epub")

        check(result is ImportResult.Success)
        assertTrue(result.isFixedLayout)
    }

    @Test
    fun `importer deux fois le meme fichier ne cree pas de doublon`() = runTest {
        val publicationRepository = FakePublicationRepository()
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(),
            publicationRepository = publicationRepository,
            fileStorageService = FakeFileStorageService(),
            searchService = FakeSearchService(),
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )
        val fixtureUri = "content://fake/fixture-minimal.epub"

        val first = importPublication(fixtureUri)
        val second = importPublication(fixtureUri)

        check(first is ImportResult.Success)
        check(second is ImportResult.Duplicate)
        assertEquals(first.publication.id, second.existingPublicationId)

        // Le vrai test : un seul enregistrement en base, pas deux.
        val all = publicationRepository.observeAll().first()
        assertEquals(1, all.size)
    }

    @Test
    fun `deux imports concurrents du meme fichier ne creent pas de doublon (Tache 6_3)`() = runTest {
        val publicationRepository = FakePublicationRepository()
        // delayMs > 0 elargit deliberement la fenetre entre la verification
        // hors verrou et la reverification sous mutex - sans ca, le fake
        // n'a aucune IO reelle et les deux coroutines ne s'entrelaceraient
        // jamais (reproduirait un faux negatif, pas une preuve d'absence
        // de course - la meme discipline que K2 avec le legacy).
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(delayMs = 10),
            publicationRepository = publicationRepository,
            fileStorageService = FakeFileStorageService(),
            searchService = FakeSearchService(),
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )
        val fixtureUri = "content://fake/fixture-minimal.epub"

        val results = listOf(
            async { importPublication(fixtureUri) },
            async { importPublication(fixtureUri) },
        ).awaitAll()

        assertEquals(1, results.count { it is ImportResult.Success })
        assertEquals(1, results.count { it is ImportResult.Duplicate })
        assertEquals(1, publicationRepository.observeAll().first().size)
    }

    /**
     * Audit UX D56 : un chapitre illisible interrompait l'indexation, la
     * pré-analyse et le calcul des longueurs pour tout le livre.
     */
    @Test
    fun `un chapitre illisible n'interrompt pas l'import du reste du livre`() = runTest {
        val searchService = FakeSearchService()
        val publicationRepository = FakePublicationRepository()
        val shells = listOf("ch1.xhtml", "casse.xhtml", "ch3.xhtml").map { href ->
            Chapter(index = 0, href = href, title = null, content = ChapterContent.Rich(emptyList()))
        }
        val parser = object : com.inktone.domain.service.ChapterParser {
            override fun registerPublication(publicationId: String, fileUri: String, language: ContentLanguage) = Unit
            override suspend fun parseChapter(publicationId: String, chapterHref: String, fragment: String?): Chapter {
                if (chapterHref == "casse.xhtml") error("chapitre illisible")
                return Chapter(
                    index = 0, href = chapterHref, title = null, content = ChapterContent.Rich(emptyList()),
                    sentences = listOf(com.inktone.domain.model.Sentence(0, "Une phrase.", 0, 11)),
                )
            }
            override fun preload(publicationId: String, chapterHref: String, scope: kotlinx.coroutines.CoroutineScope) =
                kotlinx.coroutines.Job().apply { complete() }
            override fun invalidate(publicationId: String) = Unit
        }
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(chapters = shells, tableOfContents = emptyList(), resources = emptyList()),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(title = "Titre"),
                ),
            ),
            publicationRepository = publicationRepository,
            fileStorageService = FakeFileStorageService(),
            searchService = searchService,
            chapterParser = parser,
            currentParserVersion = 1,
        )

        val publication = (importPublication("content://fake/livre.epub") as ImportResult.Success).publication

        // Les chapitres lisibles restent indexés à leur position dans le lot.
        assertEquals(
            listOf(0 to "ch1.xhtml", 2 to "ch3.xhtml"),
            searchService.indexedDocuments[publication.id]?.chapters
                ?.filter { it.sentences.isNotEmpty() }
                ?.map { it.index to it.href },
        )
        // Livre neuf : ancré d'emblée pour ce parseur, aucune position à recaler.
        assertEquals(1, publicationRepository.getById(publication.id)?.locatorAnchorVersion)
        // Longueurs alignées sur les positions : 0 pour le chapitre cassé.
        val lengths = publicationRepository.getById(publication.id)?.chapterLengths
        assertEquals(listOf(11, 0, 11), lengths?.values)
        // Un chapitre manque à l'index : le livre reste à réindexer en tâche de fond (audit UX D11).
        assertEquals(0, publicationRepository.getById(publication.id)?.searchIndexVersion)
    }

    @Test
    fun `un echec de l'indexation groupee laisse la publication a finaliser`() = runTest {
        val publicationRepository = FakePublicationRepository()
        val searchService = FakeSearchService().apply {
            indexPublicationFailure = IllegalStateException("échec d'indexation")
        }
        val importPublication = ImportPublicationUseCase(
            publicationParser = FakePublicationParser(
                result = ParseResult.Success(
                    documentModel = DocumentModel(
                        chapters = listOf(
                            Chapter(
                                index = 0,
                                href = "ch1.xhtml",
                                title = null,
                                content = ChapterContent.Rich(emptyList()),
                            ),
                        ),
                        tableOfContents = emptyList(),
                        resources = emptyList(),
                    ),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(title = "Titre"),
                ),
            ),
            publicationRepository = publicationRepository,
            fileStorageService = FakeFileStorageService(),
            searchService = searchService,
            chapterParser = FakeChapterParser(),
            currentParserVersion = 1,
        )

        val publication = (importPublication("content://fake/livre.epub") as ImportResult.Success).publication

        assertEquals(listOf(publication.id), searchService.indexedDocumentCalls)
        assertEquals(0, publicationRepository.getById(publication.id)?.searchIndexVersion)
        assertEquals(1, publicationRepository.getById(publication.id)?.locatorAnchorVersion)
        assertEquals(1, publicationRepository.getById(publication.id)?.chapterLengths?.values?.size)
    }

    @Test
    fun `un document converti devient un EPUB, reconnu a son fichier d'origine`() = runTest {
        val storage = FakeFileStorageService()
        val epub = java.io.File.createTempFile("conversion", ".epub")
        val importPublication = convertingImport(storage) { _, kind, title ->
            assertEquals(ConvertibleDocument.FB2, kind)
            assertEquals("Le phare", title)
            DocumentConversion.Success(epub)
        }

        val publication = (importPublication("content://fake/Le phare.fb2.zip") as ImportResult.Success).publication

        assertEquals(com.inktone.domain.model.PublicationFormat.EPUB, publication.format)
        assertEquals(storage.computeSha256("content://fake/Le phare.fb2.zip"), publication.fileHash)
        assertTrue(publication.fileUri.endsWith(".epub"))
        assertTrue("le fichier temporaire est supprimé", !epub.exists())
        assertTrue(importPublication("content://fake/Le phare.fb2.zip") is ImportResult.Duplicate)
    }

    @Test
    fun `un document illisible est refuse sans rien garder`() = runTest {
        val importPublication = convertingImport(FakeFileStorageService()) { _, _, _ -> DocumentConversion.Unreadable }

        assertTrue(importPublication("content://fake/abime.docx") is ImportResult.Corrupted)
    }

    @Test
    fun `un livre Kindle protege est annonce comme tel`() = runTest {
        val importPublication = convertingImport(FakeFileStorageService()) { _, _, _ -> DocumentConversion.DrmProtected }

        assertTrue(importPublication("content://fake/achat.azw") is ImportResult.DrmProtected)
    }

    private fun convertingImport(
        storage: FakeFileStorageService,
        convert: (String, ConvertibleDocument, String) -> DocumentConversion,
    ) = ImportPublicationUseCase(
        publicationParser = FakePublicationParser(
            result = ParseResult.Success(
                documentModel = DocumentModel(chapters = emptyList(), tableOfContents = emptyList(), resources = emptyList()),
                isDrmProtected = false,
                metadata = PublicationMetadata(title = "Titre"),
            ),
        ),
        publicationRepository = FakePublicationRepository(),
        fileStorageService = storage,
        searchService = FakeSearchService(),
        chapterParser = FakeChapterParser(),
        currentParserVersion = 1,
        documentConverter = object : com.inktone.domain.service.DocumentConverter {
            override suspend fun toEpub(fileUri: String, kind: ConvertibleDocument, fallbackTitle: String) = convert(fileUri, kind, fallbackTitle)
        },
    )
}
