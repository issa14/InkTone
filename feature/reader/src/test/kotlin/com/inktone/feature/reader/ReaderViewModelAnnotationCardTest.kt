package com.inktone.feature.reader

import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakeBookmarkRepository
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeThemeRepository
import com.inktone.core.testing.fake.FakeTtsEngine
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AnnotationKind
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationMetadata
import com.inktone.domain.usecase.AddAnnotationUseCase
import com.inktone.domain.usecase.CreateBookmarkUseCase
import com.inktone.domain.usecase.DeleteBookmarkUseCase
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.GetVoiceProfilesUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakeEpubResourceResolver

/** Carte d'une annotation posée : style, suppression rétablissable, narration depuis le passage. */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelAnnotationCardTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainRule = ReaderMainDispatcherRule(dispatcher)

    private fun oneSentenceChapter(text: String = TEXT) = Chapter(
        index = 0,
        href = "OEBPS/chapter1.xhtml",
        title = null,
        content = ChapterContent.Rich(
            blocks = listOf(
                BookBlock.ParagraphBlock(
                    richText = StyledText.plain(text),
                    globalOffsetRange = 0 until text.length,
                ),
            ),
        ),
        sentences = listOf(
            Sentence(index = 0, text = FIRST, startOffset = 0, endOffset = FIRST.length),
            Sentence(index = 1, text = SECOND, startOffset = FIRST.length + 1, endOffset = text.length),
        ),
    )

    private suspend fun buildViewModel(
        readingStateRepository: FakeReadingStateRepository,
        publicationRepository: FakePublicationRepository,
        bookmarkRepository: FakeBookmarkRepository,
        annotationRepository: FakeAnnotationRepository,
        chapter: Chapter = oneSentenceChapter(),
    ): ReaderViewModel {
        val preferencesRepository = FakePreferencesRepository()
        preferencesRepository.update(UserPreferences(eyeRestReminderEnabled = false))
        val parser = FakePublicationParser(
            result = ParseResult.Success(
                documentModel = DocumentModel(
                    chapters = listOf(chapter),
                    tableOfContents = emptyList(),
                    resources = emptyList(),
                ),
                isDrmProtected = false,
                metadata = PublicationMetadata(title = "Titre de test"),
            ),
        )

        return mainRule.track(ReaderViewModel(
            ttsEngine = FakeTtsEngine(),
            playbackOrchestrator = PlaybackOrchestrator(FakeTtsEngine(), FakeAudioPlayer(), UpdateReadingStateUseCase(readingStateRepository), GetReadingStateUseCase(readingStateRepository), FakeChapterParser(), FakePublicationRepository(), FakePublicationParser(), FakePreferencesRepository(), FakeVoiceProfileRepository(), FakeTtsSegmentCache(), FakePronunciationRuleRepository()),
            publicationParser = parser,
            updateReadingState = UpdateReadingStateUseCase(readingStateRepository),
            getReadingState = GetReadingStateUseCase(readingStateRepository),
            publicationRepository = publicationRepository,
            preferencesRepository = preferencesRepository,
            annotationRepository = annotationRepository,
            addAnnotation = AddAnnotationUseCase(annotationRepository),
            bookmarkRepository = bookmarkRepository,
            createBookmark = CreateBookmarkUseCase(bookmarkRepository),
            deleteBookmark = DeleteBookmarkUseCase(bookmarkRepository),
            voiceProfileRepository = FakeVoiceProfileRepository(),
            readingSessionRepository = FakeReadingSessionRepository(),
            themeRepository = FakeThemeRepository(),
            fixedPageRenderer = com.inktone.core.testing.fake.FakeFixedPageRenderer(),
            chapterParser = FakeChapterParser(chaptersByHref = mapOf(chapter.href to chapter)),
            epubResourceResolver = FakeEpubResourceResolver(),
            narrationSessionContinuation = NarrationSessionContinuation(
                PlaybackOrchestrator(FakeTtsEngine(), FakeAudioPlayer(), UpdateReadingStateUseCase(FakeReadingStateRepository()), GetReadingStateUseCase(FakeReadingStateRepository()), FakeChapterParser(), FakePublicationRepository(), FakePublicationParser(), FakePreferencesRepository(), FakeVoiceProfileRepository(), FakeTtsSegmentCache(), FakePronunciationRuleRepository()),
                FakeReadingSessionRepository(),
            ),
        ))
    }

    private suspend fun openTestPublication(
        viewModel: ReaderViewModel,
        publicationRepository: FakePublicationRepository,
    ) {
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()
    }

    /** Pose une annotation jaune sur « monde » et la renvoie, sélection refermée. */
    private fun annotate(viewModel: ReaderViewModel, note: String? = null): Annotation {
        viewModel.onIntent(ReaderIntent.SetFreeSelection(anchorOffset = 11, focusOffset = 15))
        viewModel.onIntent(ReaderIntent.ConfirmAnnotation(AnnotationColor.YELLOW, content = note))
        dispatcher.scheduler.runCurrent()
        viewModel.onIntent(ReaderIntent.ClearFreeSelection)
        dispatcher.scheduler.runCurrent()
        return viewModel.state.value.annotations.single()
    }

    @Test
    fun changer_le_style_depuis_la_carte_garde_la_note_et_le_passage() = runTest {
        val publicationRepository = FakePublicationRepository()
        val viewModel = buildViewModel(FakeReadingStateRepository(), publicationRepository, FakeBookmarkRepository(), FakeAnnotationRepository())
        openTestPublication(viewModel, publicationRepository)
        val annotation = annotate(viewModel, note = "Une note")

        viewModel.onIntent(ReaderIntent.UpdateAnnotationStyle(annotation.id, AnnotationColor.BLUE, AnnotationKind.UNDERLINE))
        dispatcher.scheduler.runCurrent()

        val updated = viewModel.state.value.annotations.single()
        assertEquals(AnnotationColor.BLUE, updated.color)
        assertEquals(AnnotationKind.UNDERLINE, updated.kind)
        assertEquals("Une note", updated.content)
        assertEquals(annotation.startLocator, updated.startLocator)
        assertEquals(annotation.endLocator, updated.endLocator)

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun supprimer_depuis_le_texte_propose_de_retablir_l_annotation_a_l_identique() = runTest {
        val publicationRepository = FakePublicationRepository()
        val viewModel = buildViewModel(FakeReadingStateRepository(), publicationRepository, FakeBookmarkRepository(), FakeAnnotationRepository())
        openTestPublication(viewModel, publicationRepository)
        val annotation = annotate(viewModel, note = "Une note")

        val effects = mutableListOf<ReaderEffect>()
        val collection = launch(dispatcher) { viewModel.effects.collect { effects += it } }
        dispatcher.scheduler.runCurrent()
        viewModel.onIntent(ReaderIntent.DeleteAnnotation(annotation.id, offerUndo = true))
        dispatcher.scheduler.runCurrent()
        collection.cancel()

        assertTrue(viewModel.state.value.annotations.isEmpty())
        assertEquals(listOf(ReaderEffect.AnnotationDeleted(annotation)), effects)

        viewModel.onIntent(ReaderIntent.RestoreAnnotation(annotation))
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf(annotation), viewModel.state.value.annotations)

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun supprimer_depuis_le_panneau_ne_propose_pas_de_retablir() = runTest {
        val publicationRepository = FakePublicationRepository()
        val viewModel = buildViewModel(FakeReadingStateRepository(), publicationRepository, FakeBookmarkRepository(), FakeAnnotationRepository())
        openTestPublication(viewModel, publicationRepository)
        val annotation = annotate(viewModel)

        val effects = mutableListOf<ReaderEffect>()
        val collection = launch(dispatcher) { viewModel.effects.collect { effects += it } }
        dispatcher.scheduler.runCurrent()
        viewModel.onIntent(ReaderIntent.DeleteAnnotation(annotation.id))
        dispatcher.scheduler.runCurrent()
        collection.cancel()

        assertTrue(viewModel.state.value.annotations.isEmpty())
        assertTrue(effects.isEmpty())

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun lire_d_ici_lance_la_narration_a_la_phrase_du_passage() = runTest {
        val publicationRepository = FakePublicationRepository()
        val viewModel = buildViewModel(FakeReadingStateRepository(), publicationRepository, FakeBookmarkRepository(), FakeAnnotationRepository())
        openTestPublication(viewModel, publicationRepository)
        assertEquals(0, viewModel.state.value.currentSentenceIndex)

        val chapter = viewModel.state.value.currentChapter
        assertNotNull(chapter)
        val inSecondSentence = Locator(resourceHref = chapter!!.href, chapterIndex = 0, charOffset = FIRST.length + 3)
        viewModel.onIntent(ReaderIntent.ReadAloudFrom(inSecondSentence))
        dispatcher.scheduler.runCurrent()

        assertEquals(1, viewModel.state.value.currentSentenceIndex)
        assertTrue(viewModel.state.value.isPlaying)

        viewModel.onIntent(ReaderIntent.Pause)
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    private companion object {
        const val FIRST = "Bonjour le monde."
        const val SECOND = "Il fait beau."
        const val TEXT = "$FIRST $SECOND"
    }
}
