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
import com.inktone.core.testing.fake.FakeTtsEngine
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.FontFamily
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakeEpubResourceResolver

/**
 * Tâche 3c.1 — vérifie que `ReaderIntent.UpdateScrollPosition` (émis par
 * `ReaderScreen` pendant un défilement manuel silencieux, voir
 * `topmostVisibleSentenceIndex`) tient `currentSentenceIndex` à jour
 * immédiatement (test 1 : pourcentage et compteur de page dérivent de la
 * même valeur) et persiste la position, débounced, en base — la
 * régression de l'antipattern legacy que ce lot corrige (test 3).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelScrollPositionTest {

    private val dispatcher = StandardTestDispatcher()

    @get:Rule
    val mainRule = ReaderMainDispatcherRule(dispatcher)

    private fun threeSentenceChapter() = Chapter(
        index = 0,
        href = "OEBPS/chapter1.xhtml",
        title = null,
        content = ChapterContent.Rich(
            blocks = listOf(
                BookBlock.ParagraphBlock(
                    richText = StyledText.plain("Phrase un. Phrase deux. Phrase trois."),
                    globalOffsetRange = 0 until 37,
                ),
            ),
        ),
        sentences = listOf(
            Sentence(index = 0, text = "Phrase un.", startOffset = 0, endOffset = 10),
            Sentence(index = 1, text = "Phrase deux.", startOffset = 11, endOffset = 23),
            Sentence(index = 2, text = "Phrase trois.", startOffset = 24, endOffset = 37),
        ),
    )

    private fun defaultParser() = FakePublicationParser(
        result = ParseResult.Success(
            documentModel = DocumentModel(
                chapters = listOf(threeSentenceChapter()),
                tableOfContents = emptyList(),
                resources = emptyList(),
            ),
            isDrmProtected = false,
            metadata = PublicationMetadata(title = "Titre de test"),
        ),
    )

    private suspend fun buildViewModel(
        readingStateRepository: FakeReadingStateRepository,
        publicationRepository: FakePublicationRepository,
        parser: FakePublicationParser = defaultParser(),
        preferences: UserPreferences = UserPreferences(eyeRestReminderEnabled = false),
    ): ReaderViewModel {
        // 3d.5 — le rappel de repos oculaire est activé par défaut et se
        // reprogramme indéfiniment (voir ReaderViewModel.resumeFromEyeRestReminder) :
        // laissé activé, dispatcher.scheduler.advanceUntilIdle() ci-dessous
        // ne terminerait jamais (la file de délais virtuels ne se vide
        // jamais). Ce test ne porte pas sur le repos oculaire, on le
        // désactive pour ne pas coupler les deux. Même raison pour
        // remplacer advanceUntilIdle() par runCurrent()/advanceTimeBy()
        // borné ci-dessous : le timer de checkpoint de session (Lot
        // Sessions, `startCheckpointTimer`) est lui aussi auto-récurrent
        // et démarre inconditionnellement à l'ouverture d'une publication.
        val preferencesRepository = FakePreferencesRepository()
        preferencesRepository.update(preferences)
        val bookmarkRepository = FakeBookmarkRepository()
        val annotationRepository = FakeAnnotationRepository()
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
            themeRepository = com.inktone.core.testing.fake.FakeThemeRepository(),
            fixedPageRenderer = com.inktone.core.testing.fake.FakeFixedPageRenderer(),
            chapterParser = FakeChapterParser(),
            epubResourceResolver = FakeEpubResourceResolver(),
            narrationSessionContinuation = NarrationSessionContinuation(
                PlaybackOrchestrator(FakeTtsEngine(), FakeAudioPlayer(), UpdateReadingStateUseCase(FakeReadingStateRepository()), GetReadingStateUseCase(FakeReadingStateRepository()), FakeChapterParser(), FakePublicationRepository(), FakePublicationParser(), FakePreferencesRepository(), FakeVoiceProfileRepository(), FakeTtsSegmentCache(), FakePronunciationRuleRepository()),
                FakeReadingSessionRepository(),
            ),
        ))
    }

    @Test
    fun defilement_manuel_avance_currentSentenceIndex_immediatement() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
                // Longueurs posées à l'import : base de la progression.
                chapterLengths = ChapterLengths.of(listOf(threeSentenceChapter())),
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        assertEquals(0, viewModel.state.value.currentSentenceIndex)
        val progressionBefore = viewModel.state.value.bookProgression!!

        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2))

        // Reflete immediatement, sans attendre le debounce de persistance
        // (test 1 du lot : le pourcentage derive de la meme valeur que le
        // compteur de page, jamais un second calcul en retard).
        assertEquals(2, viewModel.state.value.currentSentenceIndex)
        assertEquals(true, viewModel.state.value.bookProgression!! > progressionBefore)

        // Casse le timer de checkpoint (auto-récurrent) comme le ferait
        // onCleared() sur un vrai ViewModel détruit — sinon le drain
        // implicite de fin de runTest boucle indéfiniment.
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun defilement_manuel_persiste_la_position_apres_debounce_pas_avant() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2))

        // Immediatement apres l'intent, avant l'ecoulement du debounce :
        // rien n'est encore ecrit en base (throttle, pas d'ecriture a
        // chaque changement d'index).
        dispatcher.scheduler.advanceTimeBy(50)
        assertEquals(0, readingStateRepository.get("pub-1")?.locator?.charOffset ?: 0)

        // Test 3 (persistance) — antipattern legacy corrige : un
        // defilement silencieux (sans TTS) est bien persiste une fois le
        // debounce ecoule, pas seulement la derniere position TTS. Avance
        // bornee (400ms de debounce + marge) plutot qu'advanceUntilIdle() :
        // le timer de checkpoint de session, demarre par OpenPublication,
        // est auto-recurrent et viderait sinon la file indefiniment.
        dispatcher.scheduler.advanceTimeBy(500L)
        dispatcher.scheduler.runCurrent()
        val restored = readingStateRepository.get("pub-1")
        assertEquals(0, restored?.locator?.chapterIndex)
        assertEquals(24, restored?.locator?.charOffset) // Sentence(2).startOffset

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    /**
     * Fermeture du livre pendant le débounce de persistance : la position
     * défilée doit être écrite quand même (K3).
     *
     * Passe par `ViewModelStore.clear()` — le chemin réel d'une destination
     * dépilée — et jamais par un appel direct à `onCleared()` : depuis
     * lifecycle 2.8, `ViewModel.clear()` ferme `viewModelScope` AVANT
     * d'appeler `onCleared()`. Un `launch` posé dans `onCleared()` sur ce
     * scope ne s'exécute donc jamais ; seul ce chemin le révèle.
     */
    @Test
    fun fermer_le_livre_pendant_le_debounce_persiste_la_derniere_position() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        val store = ViewModelStore()
        ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T = viewModel as T
            },
        )[ReaderViewModel::class.java]

        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2))
        // Débounce (400 ms) encore en attente : rien n'est écrit.
        dispatcher.scheduler.advanceTimeBy(50)
        assertEquals(0, readingStateRepository.get("pub-1")?.locator?.charOffset ?: 0)

        // Retour à la Bibliothèque : la destination est dépilée.
        store.clear()
        dispatcher.scheduler.advanceTimeBy(1_000L)
        dispatcher.scheduler.runCurrent()

        assertEquals(
            "la position défilée juste avant la fermeture doit survivre à la fermeture",
            24, // Sentence(2).startOffset
            readingStateRepository.get("pub-1")?.locator?.charOffset,
        )
    }

    /**
     * Ouvrir un livre passe par l'ouverture pour LECTURE, jamais par le
     * parsing d'IMPORT : ce dernier ré-extrait et réécrit la couverture, ce
     * qui retardait le premier affichage de ~7 s sur un EPUB à couverture
     * déclarée dans `<guide>` (L'Arcane des Épées, V2206).
     */
    @Test
    fun ouvrir_un_livre_n_utilise_jamais_le_parsing_d_import() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val parser = defaultParser()
        val viewModel = buildViewModel(readingStateRepository, publicationRepository, parser)

        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        assertEquals(1, parser.openForReadingCount)
        assertEquals("le parsing d'import ne doit jamais servir à ouvrir un livre", 0, parser.importParseCount)

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    /**
     * Bug réel trouvé sur appareil : `openPublication` remplaçait tout l'état
     * par un `ReaderUiState` neuf qui ne reprenait qu'une partie des
     * préférences globales. Les autres revenaient à leur valeur par défaut
     * jusqu'à la prochaine modification d'une préférence — « Réduire les
     * animations » activé restait ainsi sans effet dans le Lecteur.
     */
    @Test
    fun ouvrir_un_livre_conserve_toutes_les_preferences_globales() = runTest {
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val preferences = UserPreferences(
            eyeRestReminderEnabled = false,
            eyeRestReminderIntervalMinutes = 45,
            reduceMotion = true,
            readingRulerEnabled = true,
            readerBrightness = 0.4f,
            autoScrollSpeed = 2,
            lineHeightMultiplier = 1.8f,
            readerMarginStep = 2,
            textJustified = true,
            keepScreenOn = true,
        )
        val viewModel = buildViewModel(FakeReadingStateRepository(), publicationRepository, preferences = preferences)
        dispatcher.scheduler.runCurrent()

        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        // Minuterie de checkpoint auto-récurrente : annulée AVANT les
        // assertions, sinon un échec laisserait `runTest` vider indéfiniment
        // sa file de délais au lieu de rapporter l'échec.
        val state = viewModel.state.value
        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
        assertEquals("Titre", "Test", state.title) // la publication est bien ouverte
        assertEquals(true, state.reduceMotion)
        assertEquals(true, state.isReadingRulerEnabled)
        assertEquals(0.4f, state.readerBrightness)
        assertEquals(2, state.autoScrollSpeed)
        assertEquals(false, state.eyeRestReminderEnabled)
        assertEquals(45, state.eyeRestReminderIntervalMinutes)
        assertEquals(1.8f, state.lineHeightMultiplier)
        assertEquals(2, state.readerMarginStep)
        assertEquals(true, state.isTextJustified)
        assertEquals(true, state.keepScreenOn)
    }

    // ───── Lot 21, tâche 9 — auto-scroll visuel (vitesse persistée) ─────

    @Test
    fun regler_la_vitesse_d_auto_scroll_la_persiste_et_l_observe() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        // Désactivé par défaut (0), et le réglage est observé en continu.
        assertEquals(0, viewModel.state.value.autoScrollSpeed)

        viewModel.onIntent(ReaderIntent.SetAutoScrollSpeed(2))
        dispatcher.scheduler.runCurrent()

        // L'état reflète la préférence persistée (même patron que
        // reduceMotion) : le rendu peut démarrer l'auto-scroll.
        assertEquals(2, viewModel.state.value.autoScrollSpeed)

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    // ───── Lot 21 (correctif) — le sélecteur de police recalcule
    // `effectiveSettings` (sans quoi la préférence était persistée mais
    // jamais appliquée au rendu) ─────

    @Test
    fun changer_de_police_recalcule_effectiveSettings() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        // Défaut : pas de préférence de police explicite.
        assertEquals(FontFamily.DEFAULT, viewModel.state.value.effectiveSettings.fontFamily)

        // Le sélecteur du panneau TT : la police doit s'appliquer au rendu.
        viewModel.onIntent(ReaderIntent.SetFontFamily(FontFamily.OPEN_DYSLEXIC))
        dispatcher.scheduler.runCurrent()

        assertEquals(FontFamily.OPEN_DYSLEXIC, viewModel.state.value.effectiveSettings.fontFamily)

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    // Le scenario K3 "defilement ignore pendant le TTS" n'est pas testable
    // ici en JUnit JVM pur : declencher une lecture reelle
    // (ReaderIntent.PlayCurrentSentence) invoque AudioSegmentPlayer, qui
    // construit un android.media.AudioTrack reel - non simule par le JVM
    // de test (« Method getMinBufferSize in android.media.AudioTrack not
    // mocked »), contrairement a Robolectric ou a un test instrumente.
    // Le garde `if (_state.value.isPlaying) return` dans
    // ReaderViewModel.updateScrollPosition() reste verifiable par lecture
    // du code ; sa couverture par un test executable est un ecart declare
    // de ce lot, a lever par un test instrumente avec appareil (androidTest).

    // ───── Comptage des mots lus (chantier statistiques V1) ─────

    @Test
    fun le_defilement_credite_les_phrases_franchies_et_jamais_deux_fois() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        assertEquals(0, viewModel.sessionWordsReadForTest())

        // Arriver à la phrase 2 : les phrases 0 et 1 sont terminées, la 2 est
        // en cours de lecture — 2 mots chacune.
        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2))
        assertEquals(4, viewModel.sessionWordsReadForTest())

        // Remonter puis redescendre ne recompte rien : la marque haute retient
        // ce qui a déjà été crédité.
        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(0))
        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2))
        assertEquals(
            "relire un passage déjà parcouru ne doit pas gonfler les statistiques",
            4,
            viewModel.sessionWordsReadForTest(),
        )

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun avancer_d_une_phrase_a_la_fois_credite_autant_qu_un_saut_direct() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(1))
        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2))

        assertEquals(
            "le comptage ne doit pas dépendre de la finesse du défilement",
            4,
            viewModel.sessionWordsReadForTest(),
        )

        viewModel.cancelCheckpointTimerForTest()
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun aucune_publication_ouverte_n_ecrit_rien() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val publicationRepository = FakePublicationRepository()
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)

        viewModel.onIntent(ReaderIntent.UpdateScrollPosition(1))
        dispatcher.scheduler.advanceUntilIdle()

        assertNull(readingStateRepository.get("pub-1"))
    }

    /**
     * Audit UX D29 : après un saut par signet dans le même chapitre, le prochain
     * petit défilement créditait tout l'intervalle sauté.
     */
    @Test
    fun un_saut_par_signet_ne_credite_pas_l_intervalle_saute() = runTest {
        val sentences = (0 until 6).map { i ->
            Sentence(index = i, text = "Phrase numero $i.", startOffset = i * 20, endOffset = i * 20 + 16)
        }
        val chapter = Chapter(
            index = 0, href = "OEBPS/chapter1.xhtml", title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain(sentences.joinToString(" ") { it.text }),
                        globalOffsetRange = 0 until 116,
                    ),
                ),
            ),
            sentences = sentences,
        )
        val parser = FakePublicationParser(
            result = ParseResult.Success(
                documentModel = DocumentModel(chapters = listOf(chapter), tableOfContents = emptyList(), resources = emptyList()),
                isDrmProtected = false,
                metadata = PublicationMetadata(title = "Titre de test"),
            ),
        )
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(FakeReadingStateRepository(), publicationRepository, parser)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()

        try {
            // Lecture réelle des deux premières phrases : 3 mots chacune.
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(1))
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2))
            assertEquals(6, viewModel.sessionWordsReadForTest())

            // Saut par signet à la phrase 5, puis un petit défilement jusqu'à la suivante.
            viewModel.onIntent(
                ReaderIntent.NavigateToLocator(
                    com.inktone.domain.valueobject.Locator(resourceHref = "OEBPS/chapter1.xhtml", chapterIndex = 0, charOffset = 100),
                ),
            )
            dispatcher.scheduler.runCurrent()
            assertEquals(5, viewModel.state.value.currentSentenceIndex)
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(4))
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(5))

            assertEquals(
                "les phrases 3 et 4, sautées, ne comptent pas comme lues",
                6,
                viewModel.sessionWordsReadForTest(),
            )

        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }
    private suspend fun openedViewModel(readingStateRepository: FakeReadingStateRepository): ReaderViewModel {
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Test", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1,
                importDate = 0L,
            ),
        )
        val viewModel = buildViewModel(readingStateRepository, publicationRepository)
        viewModel.onIntent(ReaderIntent.OpenPublication("pub-1"))
        dispatcher.scheduler.runCurrent()
        return viewModel
    }

    private fun settlePersistence() {
        dispatcher.scheduler.advanceTimeBy(500L)
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun la_position_enregistree_est_le_caractere_en_haut_de_l_ecran() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val viewModel = openedViewModel(readingStateRepository)
        try {
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2, charOffset = 30))
            settlePersistence()

            assertEquals(30, viewModel.state.value.viewportCharOffset)
            assertEquals(30, readingStateRepository.get("pub-1")?.locator?.charOffset)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun une_page_tournee_dans_la_meme_phrase_deplace_quand_meme_la_position() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val viewModel = openedViewModel(readingStateRepository)
        try {
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(1, charOffset = 14))
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(1, charOffset = 18))
            settlePersistence()

            assertEquals(1, viewModel.state.value.currentSentenceIndex)
            assertEquals(18, readingStateRepository.get("pub-1")?.locator?.charOffset)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun un_caractere_hors_de_la_phrase_courante_est_ignore() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val viewModel = openedViewModel(readingStateRepository)
        try {
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(1, charOffset = 30))
            settlePersistence()

            assertEquals(11, viewModel.state.value.viewportCharOffset)
            assertEquals(11, readingStateRepository.get("pub-1")?.locator?.charOffset)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun la_bascule_de_mode_garde_le_caractere_en_haut_de_l_ecran() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val viewModel = openedViewModel(readingStateRepository)
        try {
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2, charOffset = 30))
            viewModel.onIntent(ReaderIntent.ToggleReadingMode)
            dispatcher.scheduler.runCurrent()

            assertEquals(2, viewModel.state.value.currentSentenceIndex)
            assertEquals(30, viewModel.state.value.viewportCharOffset)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun une_navigation_vise_le_caractere_du_locator() = runTest {
        val readingStateRepository = FakeReadingStateRepository()
        val viewModel = openedViewModel(readingStateRepository)
        try {
            viewModel.onIntent(ReaderIntent.UpdateScrollPosition(2, charOffset = 30))
            viewModel.onIntent(
                ReaderIntent.NavigateToLocator(
                    com.inktone.domain.valueobject.Locator(resourceHref = "OEBPS/chapter1.xhtml", chapterIndex = 0, charOffset = 15),
                ),
            )
            dispatcher.scheduler.runCurrent()

            assertEquals(1, viewModel.state.value.currentSentenceIndex)
            assertEquals(15, viewModel.state.value.viewportCharOffset)
        } finally {
            viewModel.cancelCheckpointTimerForTest()
            dispatcher.scheduler.runCurrent()
        }
    }

    @Test
    fun un_caractere_entre_deux_phrases_revient_a_la_suivante() {
        val chapter = threeSentenceChapter().copy(
            sentences = listOf(
                Sentence(index = 0, text = "Phrase un.", startOffset = 0, endOffset = 10),
                Sentence(index = 1, text = "Phrase deux.", startOffset = 12, endOffset = 24),
            ),
        )
        assertEquals(0 to 4, chapter.sentenceAtOffset(4))
        assertEquals(1 to 12, chapter.sentenceAtOffset(11))
        assertEquals(null, chapter.sentenceAtOffset(40))
    }
}
