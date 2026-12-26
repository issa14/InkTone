package com.inktone.feature.reader

import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakeBookmarkRepository
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeTtsEngine
import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.usecase.AddAnnotationUseCase
import com.inktone.domain.usecase.CreateBookmarkUseCase
import com.inktone.domain.usecase.DeleteBookmarkUseCase
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.service.PublicationMetadata
import com.inktone.domain.service.ParseResult
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.Chapter
import kotlinx.coroutines.flow.flowOf
import com.inktone.domain.repository.VocabularyRepository
import com.inktone.domain.model.VocabularyWord
import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakeEpubResourceResolver
import com.inktone.core.testing.fake.FakeVoiceProfileRepository

/** « Définir » dans le livre : recherche, renvois d'un article à l'autre, retour et fermeture. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelDictionaryTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainRule = ReaderMainDispatcherRule(dispatcher)

    private val installed = MutableStateFlow(emptyList<InstalledDictionary>())
    private val articles = mapOf("arbre" to "Végétal.", "végétal" to "Être vivant.")

    private val dictionaries = object : DictionaryRepository {
        override fun observe() = installed
        override suspend fun import(uris: List<String>): Result<List<InstalledDictionary>> = Result.success(emptyList())
        override suspend fun delete(id: String) = Unit
        override suspend fun lookup(forms: List<String>): List<DictionaryEntry> =
            listOfNotNull(forms.firstOrNull { it in articles }?.let { DictionaryEntry(it, "Dico", articles.getValue(it)) })
    }

    private val remembered = mutableListOf<VocabularyWord>()
    private val vocabulary = object : VocabularyRepository {
        override fun observe() = flowOf(remembered.toList())
        override suspend fun remember(word: VocabularyWord) { remembered += word }
        override suspend fun setReview(headword: String, review: com.inktone.domain.model.VocabularyReview) = Unit
        override suspend fun delete(headword: String) = Unit
    }

    private val chapter = Chapter(
        index = 0, href = "ch0.xhtml", title = null,
        content = ChapterContent.Rich(
            listOf(BookBlock.ParagraphBlock(richText = StyledText.plain("Il pleut. Un arbre tombe."), globalOffsetRange = 0 until 25)),
        ),
        sentences = listOf(Sentence(0, "Il pleut. ", 0, 10), Sentence(1, "Un arbre tombe.", 10, 25)),
    )

    private val publicationRepository = FakePublicationRepository()

    private fun createViewModel(): ReaderViewModel {
        val preferencesRepository = FakePreferencesRepository()
        val readingStateRepository = FakeReadingStateRepository()
        val bookmarkRepository = FakeBookmarkRepository()
        val annotationRepository = FakeAnnotationRepository()

        return mainRule.track(ReaderViewModel(
            ttsEngine = FakeTtsEngine(),
            playbackOrchestrator = PlaybackOrchestrator(FakeTtsEngine(), FakeAudioPlayer(), UpdateReadingStateUseCase(readingStateRepository), GetReadingStateUseCase(readingStateRepository), FakeChapterParser(), FakePublicationRepository(), FakePublicationParser(), FakePreferencesRepository(), FakeVoiceProfileRepository(), FakeTtsSegmentCache(), FakePronunciationRuleRepository()),
            publicationParser = FakePublicationParser(
                ParseResult.Success(
                    documentModel = DocumentModel(chapters = listOf(chapter), tableOfContents = emptyList(), resources = emptyList()),
                    isDrmProtected = false,
                    metadata = PublicationMetadata(title = "Livre"),
                ),
            ),
            updateReadingState = UpdateReadingStateUseCase(readingStateRepository),
            getReadingState = GetReadingStateUseCase(readingStateRepository),
            publicationRepository = publicationRepository,
            preferencesRepository = preferencesRepository,
            annotationRepository = annotationRepository,
            addAnnotation = AddAnnotationUseCase(annotationRepository),
            bookmarkRepository = bookmarkRepository,
            createBookmark = CreateBookmarkUseCase(bookmarkRepository),
            deleteBookmark = DeleteBookmarkUseCase(bookmarkRepository),
            voiceProfileRepository = com.inktone.core.testing.fake.FakeVoiceProfileRepository(),
            readingSessionRepository = com.inktone.core.testing.fake.FakeReadingSessionRepository(),
            themeRepository = com.inktone.core.testing.fake.FakeThemeRepository(),
            fixedPageRenderer = com.inktone.core.testing.fake.FakeFixedPageRenderer(),
            chapterParser = FakeChapterParser(chaptersByHref = mapOf(chapter.href to chapter)),
            epubResourceResolver = FakeEpubResourceResolver(),
            narrationSessionContinuation = NarrationSessionContinuation(
                PlaybackOrchestrator(FakeTtsEngine(), FakeAudioPlayer(), UpdateReadingStateUseCase(FakeReadingStateRepository()), GetReadingStateUseCase(FakeReadingStateRepository()), FakeChapterParser(), FakePublicationRepository(), FakePublicationParser(), FakePreferencesRepository(), FakeVoiceProfileRepository(), FakeTtsSegmentCache(), FakePronunciationRuleRepository()),
                FakeReadingSessionRepository(),
            ),
            dictionaryRepository = dictionaries,
            vocabularyRepository = vocabulary,
        ))
    }

    @Test
    fun le_dictionnaire_hors_ligne_est_propose_des_qu_il_est_installe() = runTest(dispatcher) {
        val viewModel = createViewModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, viewModel.state.value.hasOfflineDictionary)

        installed.value = listOf(InstalledDictionary("1", "Dico", 2))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(true, viewModel.state.value.hasOfflineDictionary)
    }

    @Test
    fun ouvrir_un_livre_garde_le_dictionnaire_hors_ligne() = runTest(dispatcher) {
        installed.value = listOf(InstalledDictionary("1", "Dico", 2))
        publicationRepository.insert(
            Publication(
                id = "livre", title = "Livre", format = PublicationFormat.EPUB,
                fileUri = "content://livre", fileHash = "hash", fileSize = 100,
                chapterCount = 0, importDate = 0L,
            ),
        )
        val viewModel = createViewModel()
        dispatcher.scheduler.runCurrent()
        viewModel.onIntent(ReaderIntent.OpenPublication("livre"))
        dispatcher.scheduler.runCurrent()
        try {
            assertEquals("livre", viewModel.state.value.publicationId)
            assertEquals(true, viewModel.state.value.hasOfflineDictionary)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun un_mot_trouve_est_retenu_avec_sa_phrase_et_sa_place() = runTest(dispatcher) {
        publicationRepository.insert(
            Publication(
                id = "livre", title = "Livre", format = PublicationFormat.EPUB,
                fileUri = "content://livre", fileHash = "hash", fileSize = 100,
                chapterCount = 1, importDate = 0L,
            ),
        )
        val viewModel = createViewModel()
        dispatcher.scheduler.runCurrent()
        viewModel.onIntent(ReaderIntent.OpenPublication("livre"))
        dispatcher.scheduler.runCurrent()
        try {
            viewModel.onIntent(ReaderIntent.LookUpWord("arbre", charOffset = 13))
            dispatcher.scheduler.runCurrent()
            // Ni un mot absent du dictionnaire, ni un renvoi suivi dans un article n'entrent au carnet.
            viewModel.onIntent(ReaderIntent.LookUpWord("xyz", charOffset = 13))
            dispatcher.scheduler.runCurrent()
            viewModel.onIntent(ReaderIntent.LookUpWord("végétal"))
            dispatcher.scheduler.runCurrent()

            val word = remembered.single()
            assertEquals("arbre", word.headword)
            assertEquals("Végétal.", word.definition)
            assertEquals("Un arbre tombe.", word.sentence)
            assertEquals("Livre", word.bookTitle)
            assertEquals("livre", word.publicationId)
            assertEquals(Locator(resourceHref = "ch0.xhtml", chapterIndex = 0, charOffset = 13), word.locator)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun un_renvoi_se_suit_puis_se_remonte() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.onIntent(ReaderIntent.LookUpWord(" l’arbre "))
        assertNull("recherche en cours", viewModel.state.value.dictionaryLookup!!.entries)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("arbre", viewModel.state.value.dictionaryLookup!!.entries!!.single().headword)

        viewModel.onIntent(ReaderIntent.LookUpWord("végétal"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf("l’arbre"), viewModel.state.value.dictionaryLookup!!.previousTerms)

        viewModel.onIntent(ReaderIntent.PreviousDictionaryWord)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("l’arbre", viewModel.state.value.dictionaryLookup!!.term)
        assertEquals(emptyList<String>(), viewModel.state.value.dictionaryLookup!!.previousTerms)
    }

    @Test
    fun un_mot_inconnu_rend_une_liste_vide_et_fermer_annule_la_recherche() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.onIntent(ReaderIntent.LookUpWord("xyz"))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(emptyList<DictionaryEntry>(), viewModel.state.value.dictionaryLookup!!.entries)

        viewModel.onIntent(ReaderIntent.LookUpWord("arbre"))
        viewModel.onIntent(ReaderIntent.CloseDictionary)
        dispatcher.scheduler.advanceUntilIdle()
        assertNull(viewModel.state.value.dictionaryLookup)
    }

    @Test
    fun seuls_les_renvois_internes_donnent_un_mot() {
        assertEquals("pomme de terre", dictionaryLinkTarget("bword://pomme%20de%20terre"))
        assertEquals("C++", dictionaryLinkTarget("bword://C++"))
        assertNull(dictionaryLinkTarget("https://fr.wiktionary.org"))
    }
}
