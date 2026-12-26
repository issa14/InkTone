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
import com.inktone.core.ui.UiText
import com.inktone.domain.model.DictionaryChoice
import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.service.DictionaryDownload
import com.inktone.domain.service.OnlineDictionaryCatalog
import com.inktone.domain.usecase.InstallOnlineDictionaryUseCase
import kotlinx.coroutines.CompletableDeferred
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
    private var articles = mapOf("arbre" to "Végétal.", "végétal" to "Être vivant.")

    private val dictionaries = object : DictionaryRepository {
        override fun observe() = installed
        override suspend fun import(uris: List<String>): Result<List<InstalledDictionary>> {
            articles = articles + ("chat" to "Félin.")
            installed.value = listOf(InstalledDictionary("fr", "reader.dict FR", 3))
            return Result.success(installed.value)
        }
        override suspend fun delete(id: String) = Unit
        override suspend fun lookup(forms: List<String>, language: String?): List<DictionaryEntry> {
            asked += forms
            return listOfNotNull(forms.firstOrNull { it in articles }?.let { DictionaryEntry(it, "Dico", articles.getValue(it)) })
        }
    }

    private val asked = mutableListOf<List<String>>()

    private val french = OnlineDictionary("fr", "fr", "fr", 1, 10, "https://a", "0")
    private val download = CompletableDeferred<DictionaryDownload>()
    private val catalog = object : OnlineDictionaryCatalog {
        override fun definitions() = listOf(french)
        override suspend fun list(): List<OnlineDictionary>? = null
        override suspend fun download(dictionary: OnlineDictionary, onProgress: (Float) -> Unit): DictionaryDownload {
            onProgress(0.5f)
            return download.await()
        }
        override suspend fun discard(localUri: String) = Unit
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
            dictionaryCatalog = catalog,
            installDictionary = InstallOnlineDictionaryUseCase(catalog, dictionaries),
        ))
    }

    @Test
    fun un_dictionnaire_installe_est_connu_du_lecteur() = runTest(dispatcher) {
        val viewModel = createViewModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(emptyList<InstalledDictionary>(), viewModel.state.value.installedDictionaries)

        installed.value = listOf(InstalledDictionary("1", "Dico", 2))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(installed.value, viewModel.state.value.installedDictionaries)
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
            assertEquals(installed.value, viewModel.state.value.installedDictionaries)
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

    private fun withOpenBook(block: (ReaderViewModel) -> Unit) = runTest(dispatcher) {
        publicationRepository.insert(
            Publication(
                id = "livre", title = "Livre", format = PublicationFormat.EPUB,
                fileUri = "content://livre", fileHash = "hash", fileSize = 100,
                chapterCount = 1, importDate = 0L, language = "fr",
            ),
        )
        val viewModel = createViewModel()
        dispatcher.scheduler.runCurrent()
        viewModel.onIntent(ReaderIntent.OpenPublication("livre"))
        dispatcher.scheduler.runCurrent()
        try {
            block(viewModel)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun le_dictionnaire_qui_manque_s_installe_dans_la_fenetre_et_repond() = withOpenBook { viewModel ->
        viewModel.onIntent(ReaderIntent.LookUpWord("chat", charOffset = 13))
        dispatcher.scheduler.runCurrent()
        assertEquals(french, viewModel.state.value.dictionaryLookup!!.offer)

        viewModel.onIntent(ReaderIntent.InstallDictionary(french))
        dispatcher.scheduler.runCurrent()
        assertEquals(0.5f, viewModel.dictionaryInstall.value.progress)

        download.complete(DictionaryDownload.Ready("file:/tmp/fr"))
        dispatcher.scheduler.runCurrent()

        assertEquals(DictionaryInstall(), viewModel.dictionaryInstall.value)
        assertNull(viewModel.state.value.dictionaryLookup!!.offer)
        assertEquals("Félin.", viewModel.state.value.dictionaryLookup!!.entries!!.single().definition)
        assertEquals("le mot entre au carnet avec sa place", 13, remembered.single().locator?.charOffset)
    }

    @Test
    fun un_telechargement_coupe_se_dit_et_se_redemande() = withOpenBook { viewModel ->
        viewModel.onIntent(ReaderIntent.LookUpWord("chat"))
        viewModel.onIntent(ReaderIntent.InstallDictionary(french))
        download.complete(DictionaryDownload.Unreachable)
        dispatcher.scheduler.runCurrent()

        assertEquals(DictionaryInstall(failure = UiText(R.string.dictionary_offer_unreachable)), viewModel.dictionaryInstall.value)
        assertEquals(french, viewModel.state.value.dictionaryLookup!!.offer)
    }

    @Test
    fun un_mot_ouvert_ailleurs_entre_au_carnet_meme_sans_definition() = withOpenBook { viewModel ->
        viewModel.onIntent(ReaderIntent.RememberWord("l’Orme", charOffset = 13))
        viewModel.onIntent(ReaderIntent.RememberWord("arbre", charOffset = 13))
        dispatcher.scheduler.runCurrent()

        assertEquals(listOf("Orme" to "", "arbre" to "Végétal."), remembered.map { it.headword to it.definition })
        assertEquals("Un arbre tombe.", remembered.first().sentence)
        assertNull("aucune fenêtre", viewModel.state.value.dictionaryLookup)
    }

    @Test
    fun la_majuscule_d_un_debut_de_phrase_ne_fait_pas_un_nom_propre() = withOpenBook { viewModel ->
        viewModel.onIntent(ReaderIntent.LookUpWord("Un", charOffset = 10))
        viewModel.onIntent(ReaderIntent.LookUpWord("Arbre", charOffset = 13))
        dispatcher.scheduler.runCurrent()
        viewModel.onIntent(ReaderIntent.LookUpWord("Un", charOffset = 10))
        dispatcher.scheduler.runCurrent()

        assertEquals("au milieu d'une phrase, la majuscule compte", "Arbre", asked.first().first())
        assertEquals("un", asked.last().first())
    }

    @Test
    fun le_choix_garde_l_application_quand_inktone_repond() = withOpenBook { viewModel ->
        val choice = DictionaryChoice("livio/.Mot", inBook = true)
        viewModel.onIntent(ReaderIntent.ChooseDictionary(ContentLanguage.FRENCH, choice))
        dispatcher.scheduler.runCurrent()

        assertEquals(mapOf(ContentLanguage.FRENCH to choice), viewModel.state.value.dictionaryChoices)
    }
}
