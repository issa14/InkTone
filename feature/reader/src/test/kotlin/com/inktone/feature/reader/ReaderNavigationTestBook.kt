package com.inktone.feature.reader

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakeBookmarkRepository
import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakeEpubResourceResolver
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeTtsEngine
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.usecase.AddAnnotationUseCase
import com.inktone.domain.usecase.CreateBookmarkUseCase
import com.inktone.domain.usecase.DeleteBookmarkUseCase
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import com.inktone.domain.valueobject.Locator

/** Dépôt de position qui compte les écritures : « aucune écriture » se vérifie, pas se déduit. */
class CountingReadingStateRepository(
    private val delegate: FakeReadingStateRepository = FakeReadingStateRepository(),
) : ReadingStateRepository by delegate {
    var writes = 0
        private set

    override suspend fun save(state: ReadingState) {
        writes++
        delegate.save(state)
    }

    override suspend fun update(publicationId: String, transform: (ReadingState?) -> ReadingState) {
        writes++
        delegate.update(publicationId, transform)
    }
}

/**
 * Livre EPUB de 3 chapitres de 10 phrases (« Phrase c.i. »), pour les tests de navigation du
 * Lecteur. La phrase `i` du chapitre `c` commence à l'offset `i * 20`.
 */
object ReaderNavigationTestBook {
    const val PUBLICATION_ID = "pub-nav"
    const val SENTENCES_PER_CHAPTER = 10

    fun href(chapterIndex: Int) = "OEBPS/ch$chapterIndex.xhtml"

    fun locator(chapterIndex: Int, sentenceIndex: Int) =
        Locator(resourceHref = href(chapterIndex), chapterIndex = chapterIndex, charOffset = sentenceIndex * 20)

    fun chapter(index: Int): Chapter {
        val sentences = (0 until SENTENCES_PER_CHAPTER).map { i ->
            Sentence(index = i, text = "Phrase $index.$i.", startOffset = i * 20, endOffset = i * 20 + 11)
        }
        val text = sentences.joinToString(separator = "") { it.text.padEnd(20) }
        return Chapter(
            index = index,
            href = href(index),
            title = "Chapitre $index",
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(richText = StyledText.plain(text), globalOffsetRange = 0 until text.length),
                ),
            ),
            sentences = sentences,
        )
    }

    val chapters = (0 until 3).map(::chapter)

    fun publication() = Publication(
        id = PUBLICATION_ID, title = "Livre de navigation", format = PublicationFormat.EPUB,
        fileUri = "content://nav", fileHash = "hash-nav", fileSize = 10, chapterCount = chapters.size,
        importDate = 0L, chapterLengths = ChapterLengths.of(chapters),
    )

    /** Moteur dont la synthèse ne rend jamais la main : la narration reste « en cours » (cf. `ReaderViewModelNarrationOwnershipTest`). */
    class HangingTtsEngine : TtsEngine {
        @Volatile var requests = 0
        override val id = com.inktone.domain.model.TtsEngineId.ANDROID_NATIVE
        override val capabilities = com.inktone.domain.service.TtsCapabilities(
            offline = true, wordTimestamps = false, sentenceTimestamps = false, languages = listOf("fr"),
            streamingSynthesis = false, speedControl = true, pitchControl = false, modelSizeMb = 0, license = "test",
        )

        override suspend fun synthesize(
            sentence: Sentence,
            voiceProfile: com.inktone.domain.model.VoiceProfile,
        ): com.inktone.domain.service.AudioSegment {
            requests++
            kotlinx.coroutines.awaitCancellation()
        }

        override fun observePlaybackEvents(): kotlinx.coroutines.flow.Flow<com.inktone.domain.service.PlaybackEvent> =
            kotlinx.coroutines.flow.emptyFlow()
    }

    /** Rend les chapitres de ce livre : le Lecteur recharge un chapitre évincé, il doit retrouver ses phrases. */
    class BookChapterParser : com.inktone.domain.service.ChapterParser {
        override fun registerPublication(publicationId: String, fileUri: String, language: ContentLanguage) = Unit
        override suspend fun parseChapter(publicationId: String, chapterHref: String, fragment: String?): Chapter =
            chapters.first { it.href == chapterHref }
        override fun preload(
            publicationId: String,
            chapterHref: String,
            scope: kotlinx.coroutines.CoroutineScope,
        ): kotlinx.coroutines.Job = kotlinx.coroutines.Job().apply { complete() }
        override fun invalidate(publicationId: String) = Unit
    }

    suspend fun buildViewModel(
        readingStateRepository: ReadingStateRepository,
        narrationEngine: TtsEngine = FakeTtsEngine(),
        savedStateHandle: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle(),
        initialChapters: List<Chapter> = chapters,
        chapterParser: com.inktone.domain.service.ChapterParser = BookChapterParser(),
    ): ReaderViewModel {
        val publicationRepository = FakePublicationRepository().apply { insert(publication()) }
        val parser = FakePublicationParser(
            result = ParseResult.Success(
                documentModel = DocumentModel(chapters = initialChapters, tableOfContents = emptyList(), resources = emptyList()),
                isDrmProtected = false,
                metadata = com.inktone.domain.service.PublicationMetadata(title = "Livre de navigation"),
            ),
        )
        val preferencesRepository = FakePreferencesRepository().apply {
            update(UserPreferences(eyeRestReminderEnabled = false))
        }
        val bookmarkRepository = FakeBookmarkRepository()
        val annotationRepository = FakeAnnotationRepository()
        val orchestrator = PlaybackOrchestrator(
            narrationEngine, FakeAudioPlayer(), UpdateReadingStateUseCase(readingStateRepository),
            GetReadingStateUseCase(readingStateRepository), FakeChapterParser(), publicationRepository, parser,
            preferencesRepository, FakeVoiceProfileRepository(), FakeTtsSegmentCache(), FakePronunciationRuleRepository(),
        )
        return ReaderViewModel(
            ttsEngine = FakeTtsEngine(),
            playbackOrchestrator = orchestrator,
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
            themeRepository = com.inktone.core.testing.fake.FakeThemeRepository(),
            fixedPageRenderer = com.inktone.core.testing.fake.FakeFixedPageRenderer(),
            chapterParser = chapterParser,
            epubResourceResolver = FakeEpubResourceResolver(),
            narrationSessionContinuation = NarrationSessionContinuation(orchestrator, FakeReadingSessionRepository()),
            savedStateHandle = savedStateHandle,
        )
    }
}
