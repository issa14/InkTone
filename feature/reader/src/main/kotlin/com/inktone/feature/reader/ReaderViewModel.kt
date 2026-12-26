package com.inktone.feature.reader

import com.inktone.domain.model.AnnotationsExportFormat
import com.inktone.domain.usecase.ExportAnnotationsUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.inktone.domain.model.PageTapZones
import com.inktone.domain.model.withVoiceProfileId
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.voiceProfileIdFor
import com.inktone.domain.repository.profileFor
import com.inktone.feature.reader.selection.expandToWordBoundaries
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.Publication
import com.inktone.domain.model.withSituatedTitles
import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.replacementTableOfContents
import com.inktone.domain.model.isTableOfContentsSuspect
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AnnotationKind
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Bookmark
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.EffectiveReadingSettings
import com.inktone.domain.model.PdfLayout
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingMode as DomainReadingMode
import com.inktone.domain.model.ReadingOverrides
import com.inktone.domain.service.PlaybackMetadata
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.ReadingTheme
import com.inktone.domain.model.SleepTimerState
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.BookmarkRepository
import com.inktone.domain.model.dictionaryLookupForms
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.repository.EmptyDictionaryRepository
import com.inktone.domain.repository.EmptyVocabularyRepository
import com.inktone.domain.repository.VocabularyRepository
import com.inktone.domain.model.VocabularyWord
import com.inktone.domain.model.DictionaryInstallOutcome
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.model.bareDictionaryWord
import com.inktone.domain.service.OnlineDictionaryCatalog
import com.inktone.domain.usecase.InstallOnlineDictionaryUseCase
import com.inktone.domain.model.definitionExcerpt
import com.inktone.domain.repository.EmptyImportedFontRepository
import com.inktone.domain.repository.ImportedFontRepository
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import com.inktone.domain.repository.ThemeRepository
import com.inktone.domain.repository.VoiceProfileRepository
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.service.EpubResourceResolver
import com.inktone.domain.service.EdgeServiceStatus
import com.inktone.domain.service.EdgeServiceStatusSource
import com.inktone.domain.usecase.NaturalVoiceOfferUseCase
import com.inktone.domain.model.FixedPageLink
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import com.inktone.domain.model.PageArea
import com.inktone.domain.service.FixedPageDocument
import com.inktone.domain.service.FixedPageOpenResult
import com.inktone.domain.service.FixedPageRenderer
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.ReadingSessionTracker
import com.inktone.domain.service.TrackerSnapshot
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.service.WordTimestamp
import com.inktone.domain.usecase.AddAnnotationUseCase
import com.inktone.domain.usecase.CreateBookmarkUseCase
import com.inktone.domain.usecase.DeleteAnnotationUseCase
import com.inktone.domain.usecase.DeleteBookmarkUseCase
import com.inktone.domain.usecase.UpdateAnnotationUseCase
import com.inktone.domain.usecase.UpdateBookmarkNoteUseCase
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import com.inktone.domain.usecase.GetAnnotationPassageUseCase
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorText
import com.inktone.feature.reader.di.ApplicationScope
import com.inktone.feature.reader.navigation.ExplicitNavigationKind
import com.inktone.feature.reader.navigation.NavigationEvent
import com.inktone.feature.reader.navigation.NavigationMode
import com.inktone.feature.reader.navigation.ReadingNavigationReducer
import com.inktone.feature.reader.navigation.ViewportPosition
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import java.util.UUID
import java.nio.ByteBuffer
import javax.inject.Inject
import com.inktone.domain.model.plainText
import com.inktone.domain.model.sliceChapterText

/**
 * MVI complet du Reader (Tâche 4.5) — remplace le squelette à une seule
 * phrase de la Phase 3 par la navigation par chapitre, la TOC et la
 * reprise de position réelle. L'audio est joué via [PlaybackOrchestrator]
 * (pipeline gapless, Lot 15) ; `isPlaying`/
 * `currentSentenceIndex` dérivent de l'état de l'ordonnanceur.
 */
@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val ttsEngine: TtsEngine, // injecte AndroidNativeTtsEngine (Palier 1) via Hilt (infrastructure/tts/di/TtsModule)
    private val playbackOrchestrator: PlaybackOrchestrator,
    private val publicationParser: PublicationParser, // CompositePublicationParser via Hilt (infrastructure/parser/di/ParserModule)
    private val updateReadingState: UpdateReadingStateUseCase,
    private val getReadingState: GetReadingStateUseCase,
    private val publicationRepository: PublicationRepository,
    private val preferencesRepository: PreferencesRepository,
    private val voiceProfileRepository: VoiceProfileRepository,
    private val annotationRepository: AnnotationRepository,
    private val addAnnotation: AddAnnotationUseCase,
    // Lot 22, tâche 11 — édition de note et suppression depuis
    // `BookmarkPanel` ; même patron que updateBookmarkNote (valeur par
    // défaut pour ne pas casser les tests qui construisent ce ViewModel
    // sans passer ces paramètres).
    private val updateAnnotation: UpdateAnnotationUseCase = UpdateAnnotationUseCase(annotationRepository),
    private val deleteAnnotation: DeleteAnnotationUseCase = DeleteAnnotationUseCase(annotationRepository),
    private val bookmarkRepository: BookmarkRepository,
    private val createBookmark: CreateBookmarkUseCase,
    private val deleteBookmark: DeleteBookmarkUseCase,
    // Correctif Lot 21 — même patron que createBookmark/deleteBookmark ;
    // valeur par défaut pour ne pas casser les tests qui construisent ce
    // ViewModel sans passer ce paramètre.
    private val updateBookmarkNote: UpdateBookmarkNoteUseCase = UpdateBookmarkNoteUseCase(bookmarkRepository),
    // ───── Lot Sessions ─────
    private val readingSessionRepository: ReadingSessionRepository,
    // Lot 9 — résolution id → ReadingTheme complet (couleurs + police).
    private val themeRepository: ThemeRepository,
    // Lot 12, Palier 2 — rendu bitmap PDF (PdfPageRendererImpl via Hilt,
    // infrastructure/parser/di/ParserModule). Jamais le binding PDFium
    // directement (règle de dépendance, Blueprint §4.7).
    private val fixedPageRenderer: FixedPageRenderer,
    private val chapterParser: ChapterParser,
    private val epubResourceResolver: EpubResourceResolver,
    // P2-b — relais du suivi statistique quand cet écran meurt pendant une
    // narration : le tracker lui est cédé, jamais partagé.
    private val narrationSessionContinuation: NarrationSessionContinuation,
    // Sauvegarde finale à la fermeture (voir `onCleared`) : `viewModelScope`
    // y est déjà fermé. Valeur par défaut pour les tests qui construisent ce
    // ViewModel directement — `Dispatchers.Main` y est le dispatcher de test,
    // ce qui garde ces écritures déterministes ; Hilt injecte, lui, le scope
    // processus d'`ApplicationScopeModule`.
    @ApplicationScope
    private val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    // État du service Edge publié à distance (ADR-024) ; disponible par défaut dans les tests.
    private val edgeServiceStatus: EdgeServiceStatusSource = EdgeServiceStatusSource { EdgeServiceStatus.AVAILABLE },
    // Null dans les tests qui ne portent pas sur la proposition de voix : la narration part directement.
    private val naturalVoiceOffer: NaturalVoiceOfferUseCase? = null,
    // Passage entier d'une annotation, à copier ou partager ; construit des dépendances déjà là par défaut dans les tests.
    private val getAnnotationPassage: GetAnnotationPassageUseCase = GetAnnotationPassageUseCase(publicationRepository, chapterParser),
    private val exportAnnotations: ExportAnnotationsUseCase =
        ExportAnnotationsUseCase(annotationRepository, publicationRepository, chapterParser),
    // Survit à la mort du processus avec la pile de navigation : retient que la cible de la
    // route est déjà appliquée (lot Détour, décision 9).
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val importedFontRepository: ImportedFontRepository = EmptyImportedFontRepository,
    private val dictionaryRepository: DictionaryRepository = EmptyDictionaryRepository,
    private val vocabularyRepository: VocabularyRepository = EmptyVocabularyRepository,
    // Null dans les tests qui ne portent pas sur le dictionnaire à télécharger : rien n'est proposé.
    private val dictionaryCatalog: OnlineDictionaryCatalog? = null,
    private val installDictionary: InstallOnlineDictionaryUseCase? = null,
) : ViewModel() {

    /** Sérialise les réécritures du profil vocal actif (audit UX D67). */
    private val voiceProfileMutex = Mutex()

    private val _state = MutableStateFlow(ReaderUiState())
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val _effects = Channel<ReaderEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    // §3.3 — le surlignage mot-à-mot est publié dans un StateFlow distinct,
    // hors de l'état monolithique : sa cadence (un mot prononcé, 3 à 5 fois/s)
    // ne doit plus dicter la recomposition du corps entier de ReaderScreen.
    // Le motif est celui de `highlightedRangeState` déjà utilisé en interne.
    private val _highlightedWordRange = MutableStateFlow<IntRange?>(null)
    val highlightedWordRange: StateFlow<IntRange?> = _highlightedWordRange.asStateFlow()

    // À part de l'état : l'avancement arrive d'un autre fil, plusieurs fois par seconde.
    private val _dictionaryInstall = MutableStateFlow(DictionaryInstall())
    val dictionaryInstall: StateFlow<DictionaryInstall> = _dictionaryInstall.asStateFlow()

    init {
        // Tache 9bis.3.6 - reglage global (UserPreferences.readingRulerEnabled,
        // Tache 9bis.5), pas une cascade overrides/preferences comme
        // effectiveSettings : observation continue, independante de toute
        // publication ouverte (meme principe que ImportProgressObserver
        // dans LibraryViewModel).
        viewModelScope.launch {
            dictionaryRepository.observe().collect { dictionaries ->
                _state.value = _state.value.copy(installedDictionaries = dictionaries)
            }
        }

        viewModelScope.launch {
            importedFontRepository.observe().collect { fonts ->
                _state.value = _state.value.copy(importedFonts = fonts)
            }
        }

        viewModelScope.launch {
            preferencesRepository.observe().collect { preferences ->
                val current = _state.value
                val resolved = resolveActiveTheme(current.effectiveSettings.theme, preferences, current.currentOverrides != null)
                _state.value = current.withGlobalPreferences(preferences).copy(resolvedTheme = resolved)
            }
        }

        // Lot 15 (Tâche 4.1) — `isPlaying` dérive de l'état de
        // l'ordonnanceur ; la fin naturelle d'un chapitre (Idle alors que la
        // lecture était engagée) déclenche l'auto-avance.
        viewModelScope.launch {
            playbackOrchestrator.state.collect { status ->
                // Audit UX D36 : la narration d'un autre livre ne concerne pas
                // ce Lecteur, qui ne doit ni se dire « en lecture » ni afficher
                // son erreur.
                if (narratesAnotherBook()) {
                    _highlightedWordRange.value = null
                    _state.value = _state.value.copy(isPlaying = false, isNarrationPaused = false)
                    return@collect
                }
                when (status) {
                    PlaybackOrchestrator.PlaybackStatus.Idle -> {
                        // P1 — plus d'auto-avance déduite ici : `Idle` signifie
                        // seulement « plus rien ne joue », qu'il s'agisse d'une
                        // fin de chapitre, d'un arrêt volontaire ou d'une pause
                        // demandée pendant la synthèse. La fin de chapitre a son
                        // signal propre (`chapterCompleted`, collecté plus bas).
                        _highlightedWordRange.value = null
                        _state.value = _state.value.copy(
                            isPlaying = false,
                        )
                    }
                    // La synthèse de la narration de ce livre est une lecture
                    // engagée : l'`Idle` qui la précède quand une autre narration
                    // est arrêtée ne doit pas laisser le bouton sur Play (D36).
                    PlaybackOrchestrator.PlaybackStatus.Buffering ->
                        _state.value = _state.value.copy(isPlaying = true, isNarrationPaused = false)
                    PlaybackOrchestrator.PlaybackStatus.Playing -> {
                        // P1 — isPlaying = true ici (et pas seulement dans
                        // playCurrentSentence) : une reprise déclenchée par la
                        // notification (PlaybackSession.resume) doit se
                        // refléter dans l'état du Lecteur.
                        _state.value = _state.value.copy(isPlaying = true, isNarrationPaused = false)
                    }
                    PlaybackOrchestrator.PlaybackStatus.Paused ->
                        // P1 — vraie pause (PlaybackSession.pause) : le Lecteur
                        // doit refléter isPlaying = false sans auto-avancer
                        // (seul Idle déclenche la fin de chapitre).
                        _state.value = _state.value.copy(isPlaying = false, isNarrationPaused = true)
                    is PlaybackOrchestrator.PlaybackStatus.Error -> {
                        _highlightedWordRange.value = null
                        // Message passager : un échec de la voix ne doit pas
                        // remplacer la page par l'écran d'erreur d'ouverture,
                        // dont « Réessayer » rouvre le livre (audit UX D40).
                        _state.value = _state.value.copy(
                            isPlaying = false, isNarrationPaused = false,
                            narrationError = status.message,
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            playbackOrchestrator.chapterRemainingMs.collect { remaining ->
                _state.value = _state.value.copy(narrationChapterRemainingMs = remaining?.takeIf { narratesThisBook() })
            }
        }

        // P2-b — le minuteur de sommeil est porté par la session ; l'écran ne
        // fait que l'afficher (SleepTimerPanel, ligne de statut).
        viewModelScope.launch {
            playbackOrchestrator.sleepTimer.collect { timer ->
                _state.value = _state.value.copy(sleepTimer = timer)
            }
        }

        // P2-b — l'écran SUIT la position narrée, il ne la pilote plus.
        // L'auto-avance vit dans l'ordonnanceur (seul capable de continuer
        // quand cet écran est détruit) ; ici on recale l'affichage sur ce
        // qu'il joue. Lecture seule hors narration : la navigation manuelle
        // reste propriétaire de la position (K3, chemins jamais simultanés).
        //
        // UN SEUL collecteur, sur la position atomique (chapitre + phrase) :
        // deux collecteurs séparés appliquaient la phrase 0 du nouveau
        // chapitre à l'ANCIEN chapitre avant de changer de chapitre — la
        // progression reculait puis bondissait à chaque fin de chapitre.
        viewModelScope.launch {
            playbackOrchestrator.narrationPosition.collect { position ->
                if (!_state.value.isPlaying || narratesAnotherBook()) return@collect
                if (position.chapterIndex != _state.value.currentChapterIndex) {
                    _highlightedWordRange.value = null
                    syncDisplayToNarratedChapter(position.chapterIndex, position.sentenceIndex)
                } else {
                    if (position.sentenceIndex != _state.value.currentSentenceIndex) {
                        _highlightedWordRange.value = null
                    }
                    _state.value = _state.value.copy(currentSentenceIndex = position.sentenceIndex, currentCharOffset = null)
                }
            }
        }

        // Lot 16 (Tâche 2.2) — le surlignage mot suit la position réelle de
        // l'ordonnanceur (getTimestamp, repli delay() géré ci-dessous).
        viewModelScope.launch {
            playbackOrchestrator.currentWordRange.collect { range ->
                if (_state.value.isPlaying && !narratesAnotherBook()) {
                    _highlightedWordRange.value = range
                }
            }
        }

        // Lot 16 (Tâche 2.2) — repli delay() quand la position est invalide :
        // l'ancien startWordHighlight devient le filet de sécurité, déclenché
        // uniquement si l'ordonnanceur n'a pas de position exploitable.
        viewModelScope.launch {
            combine(
                playbackOrchestrator.currentWordTimestamps,
                playbackOrchestrator.positionValid,
            ) { timestamps, valid -> timestamps to valid }
                .collect { (timestamps, valid) ->
                    if (!_state.value.isPlaying || narratesAnotherBook()) return@collect
                    if (!valid) {
                        startWordHighlight(timestamps)
                    } else {
                        highlightJob?.cancel()
                    }
                }
        }

        // Chantier statistiques V1 — les mots prononcés alimentent le tracker
        // tant que CET écran en est propriétaire. Dès qu'il le cède au relais
        // (`continueTracking`), `sessionTracker` est nul et ce collecteur ne
        // crédite plus rien : c'est le relais qui prend la suite, jamais les
        // deux ensemble.
        viewModelScope.launch {
            playbackOrchestrator.narratedSentenceWords.collect { words ->
                if (!narratesAnotherBook()) sessionTracker?.addProgress(words)
            }
        }
    }

    internal var currentPublicationId: String? = null

    // Titre, auteur et couverture du livre ouvert, posés sur la session de
    // narration quand celle-ci démarre (voir applyNarrationMetadata).
    private var narrationMetadata: PlaybackMetadata? = null
    /** Plan v4 — scope dédié aux préchargements, annulé indépendamment du chargement courant. */
    private var preloadScope: CoroutineScope? = null
    private val annotationSelectionHandler = AnnotationSelectionHandler()

    // ───── Lot Sessions ─────
    private var sessionTracker: ReadingSessionTracker? = null

    /** Chapitre auquel se rapporte [visualProgressHighWaterMark]. */
    private var visualProgressChapterIndex: Int = -1

    /** Phrase la plus avancée déjà créditée au défilement dans ce chapitre. */
    private var visualProgressHighWaterMark: Int = -1

    /** Instant du dernier crédit de lecture visuelle, borne de vraisemblance du suivant (D29). */
    private var lastVisualCreditAtMs: Long = 0L

    /**
     * Une navigation (signet, résultat de recherche, sommaire) saute à [sentenceIndex] :
     * ce qui précède n'a pas été lu, le prochain petit défilement ne doit pas
     * créditer tout l'intervalle sauté (audit UX D29).
     */
    private fun resetVisualProgress(chapterIndex: Int, sentenceIndex: Int) {
        visualProgressChapterIndex = chapterIndex
        visualProgressHighWaterMark = sentenceIndex - 1
        lastVisualCreditAtMs = System.currentTimeMillis()
    }
    private var checkpointJob: Job? = null
    private var lastFragmentSavedMs: Long = 0L
    // ───── Fin Lot Sessions ─────

    // 3d.5 — rappel de repos oculaire : eyeRestReminderJob porte le délai
    // jusqu'à l'échéance (relancé à chaque reprise, jamais deux en
    // parallèle) ; eyeRestCountdownJob porte le
    // compte à rebours de 60s du popup une fois affiché.
    private var eyeRestReminderJob: Job? = null
    private var eyeRestCountdownJob: Job? = null

    // Écran Lecteur visible (ON_START … ON_STOP, voir onAppForeground /
    // onAppBackground). Le rappel de repos oculaire ne s'affiche qu'écran
    // visible : un rappel pour les yeux n'a pas de sens écran éteint.
    private var isInForeground: Boolean = true

    // Lot 15 (Tâche 4.1) — job du surlignage mot-à-mot courant, remplacé à
    // chaque nouvelle phrase (mécanique delay() sur les wordTimestamps,
    // inchangée par rapport au Lot 14 — seul le déclencheur change).
    private var highlightJob: Job? = null

    // Lot 4, tâche 4.7 — flash différé : pendingHighlightTimeoutJob est la
    // sortie de secours (mise en page qui n'aboutit jamais) ; flashClearJob
    // efface le flash affiché après un court délai. Un seul de chaque à la
    // fois, même discipline que les autres jobs de cet écran.
    private var pendingHighlightTimeoutJob: Job? = null
    private var flashClearJob: Job? = null

    fun onIntent(intent: ReaderIntent) {
        // Tout intent vient d'un geste, sauf la fin de mesure d'un chapitre :
        // le temps de lecture visuelle s'arrête après 5 min sans geste (D25).
        if (intent !is ReaderIntent.ChapterLayoutCompleted) sessionTracker?.noteActivity()
        when (intent) {
            is ReaderIntent.OpenPublication -> {
                val resourceHref = intent.targetResourceHref
                // Après une mort du processus, la pile restaurée renvoie la même route : sa cible
                // (une note) ne doit pas être réappliquée, la reprise se fait sur la position engagée.
                val targetAlreadyApplied = savedStateHandle.get<Boolean>(KEY_ROUTE_TARGET_APPLIED) == true
                val targetLocator = if (
                    !targetAlreadyApplied && !resourceHref.isNullOrBlank() && intent.targetChapterIndex != null && intent.targetCharOffset != null
                ) {
                    Locator(
                        resourceHref = resourceHref,
                        chapterIndex = intent.targetChapterIndex,
                        paragraphIndex = intent.targetParagraphIndex,
                        charOffset = intent.targetCharOffset,
                        pageOffsetY = intent.targetPageOffsetY,
                        text = if (intent.targetTextBefore != null && intent.targetTextAfter != null) {
                            LocatorText(intent.targetTextBefore, intent.targetTextAfter)
                        } else {
                            null
                        },
                    )
                } else {
                    null
                }
                openPublication(
                    intent.publicationId, targetLocator, intent.flashOnArrival, intent.autoStartTts, intent.asDetour,
                )
            }
            is ReaderIntent.NextChapter ->
                navigateToChapter(_state.value.currentChapterIndex + 1, event = explicit(ExplicitNavigationKind.NEXT_CHAPTER))
            is ReaderIntent.PreviousChapter ->
                navigateToChapter(_state.value.currentChapterIndex - 1, event = explicit(ExplicitNavigationKind.PREVIOUS_CHAPTER))
            is ReaderIntent.JumpToChapter ->
                navigateToChapter(intent.chapterIndex, event = explicit(ExplicitNavigationKind.TOC))
            is ReaderIntent.OpenTocEntry -> openTocEntry(intent.chapterIndex, intent.fragment)
            is ReaderIntent.OpenLink -> {
                // Un renvoi interne est un détour : la puce ramène à l'endroit quitté (audit UX D15).
                val detour = detourEvent()
                openTocEntry(
                    intent.chapterIndex,
                    intent.fragment,
                    stayIfAnchorMissingInCurrentChapter = true,
                    resumePlayback = detour == null,
                    event = detour ?: explicit(ExplicitNavigationKind.TOC),
                )
            }
            is ReaderIntent.OpenFootnote -> openFootnote(intent.path, intent.fragment)
            is ReaderIntent.OpenNote -> openNote(intent)
            ReaderIntent.DismissFootnote -> _state.value = _state.value.copy(footnote = null)
            is ReaderIntent.LookUpWord -> _state.value.dictionaryLookup.let { current ->
                lookUpWord(intent.term, previousTerms = current?.let { it.previousTerms + it.term }.orEmpty(), charOffset = intent.charOffset)
            }
            is ReaderIntent.RememberWord -> rememberWord(intent.term, intent.charOffset)
            is ReaderIntent.InstallDictionary -> installOffered(intent.dictionary)
            ReaderIntent.PreviousDictionaryWord -> _state.value.dictionaryLookup?.previousTerms?.let { terms ->
                if (terms.isNotEmpty()) lookUpWord(terms.last(), previousTerms = terms.dropLast(1))
            }
            ReaderIntent.CloseDictionary -> {
                dictionaryJob?.cancel()
                _state.value = _state.value.copy(dictionaryLookup = null)
            }
            is ReaderIntent.ToggleToc -> _state.value = _state.value.copy(isTocVisible = !_state.value.isTocVisible)
            is ReaderIntent.PlayCurrentSentence -> requestNarration()
            is ReaderIntent.Pause -> {
                pausePlayback()
                if (!narratesAnotherBook()) _state.value = _state.value.copy(isNarrationPaused = true)
            }
            is ReaderIntent.DismissError -> _state.value = _state.value.copy(errorMessage = null)
            is ReaderIntent.AnswerVoiceOffer -> answerVoiceOffer(intent.install)
            is ReaderIntent.DismissVoiceOffer -> _state.value = _state.value.copy(voiceOffer = null)
            is ReaderIntent.RetryOpen -> {
                val id = currentPublicationId
                if (id != null) {
                    _state.value = _state.value.copy(errorMessage = null)
                    openPublication(id, targetLocator = null, flashOnArrival = false)
                }
            }
            is ReaderIntent.ToggleReadingMode -> {
                // Lot 12, tâche 12.10 — un PDF est nativement paginé,
                // la bascule SCROLL/PAGED n'a pas de sens pour ce format
                // (décision actée 16). Le bouton est déjà masqué dans
                // UnifiedControlPanel (showTtsControls = !isPdf) ; cette
                // garde couvre un déclencheur externe éventuel.
                if (_state.value.publicationFormat.hasFixedPages) return
                val newMode = if (_state.value.readingMode == ReadingMode.SCROLL) ReadingMode.PAGED else ReadingMode.SCROLL
                _state.value = _state.value.copy(readingMode = newMode)
                // B.1 — persiste le mode de lecture
                viewModelScope.launch {
                    preferencesRepository.update { it.copy(readingMode = newMode.name) }
                }
            }
            is ReaderIntent.SetFreeSelection -> {
                // Lot 24, tâche 1 — une annotation déjà appliquée
                // (pendingAnnotationId) ne doit survivre qu'à la plage pour
                // laquelle elle a été créée. Si la sélection change de
                // plage (poignée déplacée, ou nouvelle sélection sans
                // ClearFreeSelection intermédiaire), le prochain tap de
                // couleur/type doit créer une nouvelle annotation, jamais
                // continuer à modifier l'ancienne sur un texte différent.
                val previousRange = _state.value.freeSelectionRange
                val newRange = minOf(intent.anchorOffset, intent.focusOffset)..maxOf(intent.anchorOffset, intent.focusOffset)
                val resetPending = _state.value.pendingAnnotationId != null && previousRange != newRange
                _state.value = _state.value.copy(
                    freeSelectionAnchorOffset = intent.anchorOffset, freeSelectionFocusOffset = intent.focusOffset,
                    pendingAnnotationId = if (resetPending) null else _state.value.pendingAnnotationId,
                )
            }
            is ReaderIntent.ClearFreeSelection -> _state.value = _state.value.copy(
                freeSelectionAnchorOffset = null, freeSelectionFocusOffset = null, pendingAnnotationId = null,
            )
            is ReaderIntent.ConfirmAnnotation -> confirmAnnotation(intent.color, intent.kind, intent.content)
            is ReaderIntent.ToggleBookmarkAtCurrentPosition -> toggleBookmarkAtCurrentPosition(pageSentences = null)
            is ReaderIntent.ToggleBookmarkOnPage -> toggleBookmarkAtCurrentPosition(intent.pageSentences)
            is ReaderIntent.ToggleBookmarkList -> _state.value = _state.value.copy(
                isBookmarkListVisible = !_state.value.isBookmarkListVisible,
            )
            is ReaderIntent.DeleteBookmark -> viewModelScope.launch { deleteBookmark(intent.id) }
            is ReaderIntent.SaveBookmarkNote -> saveBookmarkNote(intent.note)
            is ReaderIntent.DismissBookmarkNotePrompt -> _state.value = _state.value.copy(pendingBookmarkNoteId = null)
            is ReaderIntent.EditBookmarkNote -> viewModelScope.launch {
                updateBookmarkNote(intent.id, intent.note.trim().ifBlank { null })
            }
            is ReaderIntent.DeleteAnnotation -> removeAnnotation(intent.id, intent.offerUndo)
            is ReaderIntent.RestoreAnnotation -> viewModelScope.launch { addAnnotation(intent.annotation) }
            is ReaderIntent.UpdateAnnotationStyle -> updateAnnotationStyle(intent.id, intent.color, intent.kind)
            is ReaderIntent.ReadAloudFrom -> navigateToLocator(
                intent.locator,
                resumePlayback = false,
                event = explicit(ExplicitNavigationKind.READ_ALOUD_FROM),
                afterArrival = ::requestNarration,
            )
            is ReaderIntent.CopyAnnotationPassage -> deliverAnnotationPassage(intent.id, share = false)
            is ReaderIntent.ShareAnnotationPassage -> deliverAnnotationPassage(intent.id, share = true)
            is ReaderIntent.ExportAnnotations -> exportAnnotations(intent.format, intent.share)
            is ReaderIntent.UpdateAnnotationNote -> updateAnnotationNote(intent.id, intent.content)
            is ReaderIntent.NavigateToLocator ->
                navigateToLocator(intent.locator, event = explicit(ExplicitNavigationKind.TOC))
            is ReaderIntent.OpenInDetour -> openInDetour(intent.locator)
            ReaderIntent.ReturnToDetourAnchor -> dispatchNavigation(NavigationEvent.ReturnToAnchor)
            is ReaderIntent.GoToSearchResult -> navigateToLocator(
                Locator(resourceHref = intent.resourceHref, chapterIndex = intent.chapterIndex, charOffset = intent.charOffset),
                flashOnArrival = true,
                event = explicit(ExplicitNavigationKind.SEARCH),
            )
            is ReaderIntent.ChapterLayoutCompleted -> onChapterLayoutCompleted(intent.chapterIndex)
            is ReaderIntent.SetOverrides -> setOverrides(intent.overrides)
            is ReaderIntent.SetFontSize -> setFontSize(intent.fontSize)
            is ReaderIntent.SetReadingTheme -> setReadingTheme(intent.themeId)
            is ReaderIntent.SetReadingThemeFollowsSystem -> setReadingThemeFollowsSystem(intent.enabled)
            is ReaderIntent.SetSystemDarkMode -> setSystemDarkMode(intent.isDark)
            is ReaderIntent.SetBookSpecificSettings -> setBookSpecificSettings(intent.enabled)
            ReaderIntent.DismissNarrationError -> _state.value = _state.value.copy(narrationError = null)
            is ReaderIntent.SetSleepTimer -> setSleepTimer(intent.minutes)
            is ReaderIntent.SetSleepTimerAtChapterEnd -> playbackOrchestrator.setSleepTimerAtChapterEnd()
            is ReaderIntent.SkipToPreviousSentence -> skipSentence(-1)
            is ReaderIntent.SkipToNextSentence -> skipSentence(1)
            is ReaderIntent.UpdateScrollPosition ->
                updateScrollPosition(intent.sentenceIndex, intent.pageIndex, intent.detourTargetPageIndex, intent.charOffset)
            is ReaderIntent.SetTtsSpeed -> setTtsSpeed(intent.speed)
            is ReaderIntent.SetLineHeight -> setLineHeight(intent.multiplier)
            is ReaderIntent.SetReaderMarginStep -> setReaderMarginStep(intent.step)
            is ReaderIntent.SetParagraphSpacingStep -> setParagraphSpacingStep(intent.step)
            is ReaderIntent.SetLetterSpacing -> setLetterSpacing(intent.em)
            is ReaderIntent.SetFontWeightStep -> setFontWeightStep(intent.step)
            is ReaderIntent.SetTextJustified -> setTextJustified(intent.justified)
            is ReaderIntent.SetReadingRulerEnabled -> setReadingRulerEnabled(intent.enabled)
            is ReaderIntent.SetVolumeKeysTurnPages -> viewModelScope.launch {
                preferencesRepository.update { it.copy(volumeKeysTurnPages = intent.enabled) }
            }
            is ReaderIntent.SetPageTapZones -> viewModelScope.launch {
                preferencesRepository.update { it.copy(pageTapZones = intent.zones) }
            }
            is ReaderIntent.SetBrightnessSwipeEnabled -> viewModelScope.launch {
                preferencesRepository.update { it.copy(brightnessSwipeEnabled = intent.enabled) }
            }
            is ReaderIntent.SetReaderOrientation -> viewModelScope.launch {
                preferencesRepository.update { it.copy(readerOrientation = intent.orientation) }
            }
            is ReaderIntent.SetStatusLineShowsClock -> viewModelScope.launch {
                preferencesRepository.update { it.copy(statusLineShowsClock = intent.enabled) }
            }
            is ReaderIntent.SetStatusLineShowsBattery -> viewModelScope.launch {
                preferencesRepository.update { it.copy(statusLineShowsBattery = intent.enabled) }
            }
            is ReaderIntent.ChooseDictionary -> viewModelScope.launch {
                preferencesRepository.update { it.copy(dictionaryChoices = it.dictionaryChoices + (intent.language to intent.choice)) }
            }
            is ReaderIntent.ChooseAssistantApp -> viewModelScope.launch {
                preferencesRepository.update { it.copy(assistantApp = intent.component) }
            }
            is ReaderIntent.SetFontFamily -> setFontFamily(intent.fontFamily)
            is ReaderIntent.SelectCustomFont -> selectCustomFont(intent.fontId)
            is ReaderIntent.ImportFont -> importFont(intent.uri)
            is ReaderIntent.DeleteImportedFont -> deleteImportedFont(intent.fontId)
            is ReaderIntent.SetKeepScreenOn -> setKeepScreenOn(intent.enabled)
            is ReaderIntent.SetAutoScrollSpeed -> setAutoScrollSpeed(intent.speed)
            is ReaderIntent.SetReaderBrightness -> setReaderBrightness(intent.value)
            is ReaderIntent.SetEyeRestReminderEnabled -> setEyeRestReminderEnabled(intent.enabled)
            is ReaderIntent.SetEyeRestReminderInterval -> setEyeRestReminderInterval(intent.minutes)
            is ReaderIntent.ResumeFromEyeRestReminder -> resumeFromEyeRestReminder()
            is ReaderIntent.SnoozeEyeRestReminder -> snoozeEyeRestReminder()
            is ReaderIntent.UpdatePageOffset -> updatePageOffset(intent.offsetY)
            is ReaderIntent.ToggleForcePdfInversion -> _state.value = _state.value.copy(
                forcePdfInversion = !_state.value.forcePdfInversion,
            )
            is ReaderIntent.SetPdfMarginsCropped -> setPdfMarginsCropped(intent.cropped)
            is ReaderIntent.SetPdfLayout -> setPdfLayout(intent.layout)
            is ReaderIntent.SetPdfSpreads -> setPdfSpreads(intent.shows)
            is ReaderIntent.SetPagesRightToLeft -> setPagesRightToLeft(intent.rightToLeft)
            is ReaderIntent.SelectPdfWord -> selectPdfWord(intent.pageIndex, intent.offset)
            // Pages voisines du mode Texte : une page illisible y reste vide, sans écran d'erreur.
            is ReaderIntent.LoadPdfPages -> if (_state.value.publicationFormat == PublicationFormat.PDF) {
                intent.pages.forEach { loadChapterContentIfNeeded(it, reportsFailure = false) }
            }
        }
    }

    private fun setPdfMarginsCropped(cropped: Boolean) {
        val publicationId = currentPublicationId ?: return
        _state.value = _state.value.copy(cropsPdfMargins = cropped)
        viewModelScope.launch { publicationRepository.setCropsPdfMargins(publicationId, cropped) }
    }

    /**
     * Sélection d'un mot sur une page PDF. Une autre page que la page lue le devient
     * d'abord : la sélection libre et ses annotations portent sur la page courante.
     */
    private fun selectPdfWord(pageIndex: Int, offset: Int) {
        if (_state.value.publicationFormat != PublicationFormat.PDF) return
        // La page touchée est à l'écran : un déplacement de la vue, pas une navigation explicite.
        if (pageIndex != _state.value.currentChapterIndex) {
            navigateToChapter(pageIndex) { position ->
                NavigationEvent.ViewportMoved(position, pageIndex = null, detourTargetPageIndex = null, isFixedPage = true)
            }
        }
        val loadJob = loadChapterContentIfNeeded(pageIndex)
        viewModelScope.launch {
            loadJob?.join()
            if (_state.value.currentChapterIndex != pageIndex) return@launch
            val chapter = _state.value.chapters.getOrNull(pageIndex) ?: return@launch
            val text = contextTextOf(chapter)?.takeIf { offset in it.indices } ?: return@launch
            val word = expandToWordBoundaries(text, offset..offset)
            _state.value = _state.value.copy(
                freeSelectionAnchorOffset = word.first,
                freeSelectionFocusOffset = word.last,
                pendingAnnotationId = null,
            )
        }
    }

    suspend fun pdfTextOffsetAt(pageIndex: Int, x: Float, y: Float): Int? = fixedPageDocument?.textOffsetAt(pageIndex, x, y)

    suspend fun pdfTextAreas(pageIndex: Int, start: Int, endExclusive: Int): List<PageArea> =
        fixedPageDocument?.textAreas(pageIndex, start, endExclusive).orEmpty()

    private fun setPdfSpreads(shows: Boolean) {
        val publicationId = currentPublicationId ?: return
        _state.value = _state.value.copy(showsPdfSpreads = shows)
        viewModelScope.launch { publicationRepository.setShowsPdfSpreads(publicationId, shows) }
    }

    private fun setPagesRightToLeft(rightToLeft: Boolean) {
        val publicationId = currentPublicationId ?: return
        _state.value = _state.value.copy(pagesRightToLeft = rightToLeft)
        viewModelScope.launch { publicationRepository.setReadsRightToLeft(publicationId, rightToLeft) }
    }

    private fun setPdfLayout(layout: PdfLayout) {
        val publicationId = currentPublicationId ?: return
        _state.value = _state.value.copy(pdfLayout = layout)
        viewModelScope.launch { publicationRepository.setPdfLayout(publicationId, layout) }
    }

    private var scrollPersistJob: Job? = null
    private var deferredPersistJob: Job? = null

    /**
     * Position déplacée par un geste (défilement, panoramique PDF) mais pas
     * encore écrite en base — le débounce court. Posée au début du débounce,
     * levée à l'écriture.
     *
     * État EXPLICITE plutôt que `scrollPersistJob?.isActive` : à
     * `onCleared()`, `viewModelScope` est déjà fermé et ses jobs avec lui —
     * `isActive` y vaut toujours faux, et la sauvegarde finale était sautée.
     */
    private var pendingPosition: ViewportPosition? = null

    /** Débounce de persistance commun au défilement et au panoramique PDF. */
    private fun schedulePositionPersist(position: ViewportPosition): Job {
        pendingPosition = position
        return viewModelScope.launch {
            delay(SCROLL_PERSIST_DEBOUNCE_MS)
            pendingPosition = null
            persistPosition(position)
        }
    }

    // Lot 12, Palier 2 (tache 12.9) — cycle de vie distinct du parsing
    // (decision actee 14 du plan) : ouvert une fois a l'ouverture d'une
    // publication PDF, ferme explicitement a la fermeture de celle-ci ou
    // du ViewModel (onCleared), jamais rouvert par page.
    private var fixedPageDocument: FixedPageDocument? = null
    private var pageOffsetPersistJob: Job? = null

    /**
     * Tâche 3c.1 — antipattern legacy corrigé : la position de lecture en
     * défilement silencieux (sans TTS) n'était jamais persistée avant ce
     * lot. Écrit `currentSentenceIndex` immédiatement (pour que le
     * pourcentage/la page dérivés dans `ReaderUiState`/`ReaderScreen`
     * restent cohérents pendant le geste), mais débounce la persistance en
     * base — un défilement rapide traverse potentiellement des dizaines de
     * phrases par seconde, écrire à chaque changement d'index saturerait
     * Room pour une position qui n'a d'intérêt qu'une fois le défilement
     * stabilisé.
     *
     * Ignoré pendant le TTS (K3, chemins manuel et TTS jamais simultanés) :
     * `playCurrentSentence` avance déjà `currentSentenceIndex` et persiste
     * sa propre position, un second écrivain concurrent créerait la
     * divergence que K3 interdit.
     */
    private fun updateScrollPosition(sentenceIndex: Int, pageIndex: Int?, detourTargetPageIndex: Int?, charOffset: Int?) {
        if (_state.value.isPlaying) return
        if (sentenceIndex == _state.value.currentSentenceIndex && charOffset == _state.value.currentCharOffset) return
        val chapterIndex = _state.value.currentChapterIndex
        // Avant la mise à jour de l'état : le crédit lit la phrase d'où l'on part.
        dispatchNavigation(
            NavigationEvent.ViewportMoved(
                position = ViewportPosition(chapterIndex, sentenceIndex, charOffset),
                pageIndex = pageIndex,
                detourTargetPageIndex = detourTargetPageIndex,
                isFixedPage = false,
            ),
        )
        _state.value = _state.value.copy(currentSentenceIndex = sentenceIndex, currentCharOffset = charOffset)
    }

    /**
     * Seul point d'écriture de la position du Lecteur : le réducteur décide du mode et de ce
     * qui s'écrit ; aucune navigation n'appelle [persistPosition] elle-même (lot Détour).
     */
    private fun dispatchNavigation(event: NavigationEvent) {
        val wasDetour = _state.value.navigationMode is NavigationMode.Detour
        val transition = ReadingNavigationReducer.reduce(_state.value.navigationMode, event)
        _state.value = _state.value.copy(navigationMode = transition.mode)
        val position = transition.persist
        if (position != null) {
            if (transition.persistImmediately) {
                scrollPersistJob?.cancel()
                pageOffsetPersistJob?.cancel()
                pendingPosition = null
                persistPosition(position)
            } else if ((event as? NavigationEvent.ViewportMoved)?.isFixedPage == true) {
                pageOffsetPersistJob?.cancel()
                pageOffsetPersistJob = schedulePositionPersist(position)
            } else {
                scrollPersistJob?.cancel()
                scrollPersistJob = schedulePositionPersist(position)
            }
        }
        transition.navigateTo?.let { anchor ->
            navigateToLocator(anchor, event = explicit(ExplicitNavigationKind.RETURN_TO_ANCHOR))
        }
        if (transition.creditVisualProgress && event is NavigationEvent.ViewportMoved) {
            creditVisuallyReadSentences(event.position.chapterIndex, event.position.sentenceIndex)
        } else if (wasDetour && transition.mode == NavigationMode.Normal && position != null) {
            // Adoption : ce qui a été parcouru en détour n'est pas crédité (décision 4 du lot).
            resetVisualProgress(position.chapterIndex, position.sentenceIndex)
        }
    }

    /**
     * Note, surlignage ou signet : la position affichée sert d'ancre. Elle est déjà en base, sauf
     * un défilement encore en débounce, engagé d'abord ([pendingPosition]) — jamais réécrite
     * sinon, ce qui toucherait `lastReadAt` sans déplacement. La narration en cours est arrêtée
     * et pas relancée : son démarrage vaudrait adoption de la note (lot Détour, décision 7).
     */
    private fun openInDetour(locator: Locator) {
        val detour = detourEvent()
        if (detour == null) {
            navigateToLocator(locator, flashOnArrival = true, event = explicit(ExplicitNavigationKind.TOC))
            return
        }
        navigateToLocator(locator, flashOnArrival = true, resumePlayback = false, event = detour)
    }

    /**
     * Entrée en détour vers la cible qu'on lui passera, ancrée sur l'ancre en cours ou sur la
     * position affichée ; `null` si le chapitre affiché n'a pas de phrase (image seule) : il n'y
     * a alors aucune position à protéger.
     */
    private fun detourEvent(): ((ViewportPosition) -> NavigationEvent)? {
        val current = pendingPosition
        val anchor = (_state.value.navigationMode as? NavigationMode.Detour)?.returnAnchor
            ?: currentLocatorOrNull()
            ?: return null
        return { target -> NavigationEvent.OpenDetour(target = target, current = current, committed = anchor) }
    }

    private fun explicit(kind: ExplicitNavigationKind): (ViewportPosition) -> NavigationEvent =
        { position -> NavigationEvent.ExplicitNavigation(position, kind) }

    /**
     * Chantier statistiques V1 — comptabilise les phrases franchies au
     * défilement manuel, pendant du comptage TTS de [PlaybackOrchestrator].
     *
     * Sans ce chemin, la vitesse de lecture ne serait mesurée que sur les
     * sessions narrées, où elle ne mesure rien d'autre que le débit du
     * synthétiseur. Un lecteur silencieux resterait, lui, à zéro mot à vie.
     *
     * Une **marque haute par chapitre** empêche le recomptage : elle retient la
     * dernière phrase déjà créditée, si bien qu'un aller-retour de défilement,
     * ou la relecture d'un passage, n'ajoute rien. La marque est propre à un
     * chapitre : en changer la réinitialise.
     *
     * Arriver à la phrase `i` signifie avoir terminé les phrases jusqu'à
     * `i - 1` : celle où le regard se pose est en cours de lecture, pas lue.
     *
     * Appelée depuis [updateScrollPosition] seule, qui refuse déjà de
     * s'exécuter pendant le TTS (K3) — les deux chemins ne peuvent donc pas
     * créditer la même phrase.
     */
    private fun creditVisuallyReadSentences(chapterIndex: Int, sentenceIndex: Int) {
        val tracker = sessionTracker ?: return
        val sentences = _state.value.currentChapter?.sentences ?: return

        if (chapterIndex != visualProgressChapterIndex) {
            visualProgressChapterIndex = chapterIndex
            // Position d'entrée dans le chapitre : rien n'y a encore été lu, et
            // ce qui précède relève d'une reprise, pas d'une lecture.
            visualProgressHighWaterMark = _state.value.currentSentenceIndex - 1
            lastVisualCreditAtMs = System.currentTimeMillis()
        }

        val lastCompleted = sentenceIndex - 1
        if (lastCompleted <= visualProgressHighWaterMark) return

        val from = (visualProgressHighWaterMark + 1).coerceIn(0, sentences.size)
        val to = (lastCompleted + 1).coerceIn(from, sentences.size)
        visualProgressHighWaterMark = lastCompleted

        val crossed = sentences.subList(from, to)
        if (crossed.isEmpty()) return
        // Un défilement trop rapide pour avoir été lu ne crédite que ce qu'un
        // rythme plausible permet, jamais tous les mots franchis (D29).
        val now = System.currentTimeMillis()
        val limit = plausibleWordLimit(now - lastVisualCreditAtMs)
        lastVisualCreditAtMs = now
        var words = 0
        var count = 0
        for (sentence in crossed) {
            if (count > 0 && words + sentence.wordCount > limit) break
            words += sentence.wordCount
            count++
        }
        tracker.addProgress(words = words, sentences = count)
    }

    /**
     * Lot 12, tache 12.9 — miroir de [updateScrollPosition] pour le
     * format PDF, meme debounce (persister a chaque frame d'un geste de
     * panoramique saturerait Room pour une position qui n'interesse
     * qu'une fois le geste stabilise).
     */
    private fun updatePageOffset(offsetY: Float) {
        if (offsetY == _state.value.pageOffsetY) return
        val chapterIndex = _state.value.currentChapterIndex
        _state.value = _state.value.copy(pageOffsetY = offsetY)
        dispatchNavigation(
            NavigationEvent.ViewportMoved(
                position = ViewportPosition(chapterIndex, 0),
                pageIndex = null,
                detourTargetPageIndex = null,
                isFixedPage = true,
            ),
        )
    }

    /**
     * Rendu des pages pour `FixedPageContent`, qui ne connaît ni
     * `FixedPageRenderer` ni PDFium. Sans document ouvert (autre format, échec
     * déjà reflété dans `errorMessage`), aucune page n'est disponible.
     */
    suspend fun pdfPageSize(pageIndex: Int): FixedPageSize? = fixedPageDocument?.pageSize(pageIndex)

    suspend fun pdfPageLinks(pageIndex: Int): List<FixedPageLink> = fixedPageDocument?.links(pageIndex).orEmpty()

    suspend fun renderPdfRegion(pageIndex: Int, region: FixedPageRegion, target: ByteBuffer): Boolean =
        fixedPageDocument?.render(pageIndex, region, target) ?: false

    /**
     * Tache 9bis.3.3 — minuteur de sommeil. Un seul job actif a la fois :
     * une nouvelle duree (ou une desactivation) annule tout minuteur en
     * cours, jamais deux qui coexistent.
     */
    private fun setSleepTimer(minutes: Int?) {
        // P2-b — le minuteur appartient à la session, plus à cet écran :
        // s'endormir en écoutant est précisément le cas où le Lecteur est
        // détruit, et un minuteur qui mourrait avec lui laisserait la
        // narration tourner toute la nuit. Cet écran ne fait plus que
        // transmettre l'intention et refléter l'état (collecteur ci-dessus).
        playbackOrchestrator.setSleepTimer(minutes)
    }

    /**
     * Tâche 8.2 — écrit la surcharge de publication et recalcule
     * immédiatement `effectiveSettings` (cascade Blueprint §3.3) : la
     * surcharge prime sur les préférences globales, jamais l'inverse.
     */
    private fun setOverrides(overrides: ReadingOverrides?) {
        val publicationId = currentPublicationId ?: return
        viewModelScope.launch {
            updateReadingState.update(publicationId) { existing ->
                val baseState = existing ?: ReadingState(
                    publicationId = publicationId,
                    locator = Locator(resourceHref = "unknown", chapterIndex = 0, charOffset = 0),
                    lastReadAt = System.currentTimeMillis(),
                )
                // Un réglage n'est pas une lecture : toucher lastReadAt ferait croire à la synchro
                // que la position locale a bougé (SyncNowManager), d'où un faux conflit.
                baseState.copy(overrides = overrides)
            }
            val prefs = preferencesRepository.get()
            val effectiveSettings = EffectiveReadingSettings.resolve(overrides, prefs)
            _state.value = _state.value.copy(
                currentOverrides = overrides,
                effectiveSettings = effectiveSettings,
                resolvedTheme = resolveActiveTheme(effectiveSettings.theme, prefs, overrides != null),
            )
        }
    }

    /**
     * Audit UX A8 — taille et thème sont globaux par défaut. Ils ne vont dans
     * la surcharge du livre que si l'utilisateur l'a demandé (« Pour ce livre
     * uniquement », [setBookSpecificSettings]) : avant, le Lecteur écrivait
     * toujours une surcharge invisible, et chaque nouveau livre repartait des
     * valeurs par défaut.
     */
    private fun setFontSize(fontSize: Int) {
        val overrides = _state.value.currentOverrides
        if (overrides != null) setOverrides(overrides.copy(fontSize = fontSize))
        else updateGlobalReadingSettings { it.copy(fontSize = fontSize) }
    }

    /** Même règle que [setFontSize], en ciblant le thème sombre si le suivi système est actif. */
    private fun setReadingTheme(themeId: String) {
        val overrides = _state.value.currentOverrides
        if (overrides != null) {
            setOverrides(overrides.copy(theme = themeId))
        } else {
            updateGlobalReadingSettings { prefs ->
                if (prefs.readingThemeFollowsSystem && isSystemDark) {
                    prefs.copy(darkReadingTheme = themeId)
                } else {
                    prefs.copy(theme = themeId)
                }
            }
        }
    }

    private fun setReadingThemeFollowsSystem(enabled: Boolean) {
        updateGlobalReadingSettings { it.copy(readingThemeFollowsSystem = enabled) }
    }

    private fun setSystemDarkMode(isDark: Boolean) {
        if (isSystemDark == isDark) return
        isSystemDark = isDark
        viewModelScope.launch {
            val prefs = preferencesRepository.get()
            if (prefs.readingThemeFollowsSystem && _state.value.currentOverrides == null) {
                _state.value = _state.value.copy(
                    resolvedTheme = resolveActiveTheme(_state.value.effectiveSettings.theme, prefs, hasBookOverride = false),
                )
            }
        }
    }

    /**
     * Activer fige la taille et le thème affichés dans la surcharge du livre ;
     * désactiver l'efface, et le livre suit de nouveau les réglages généraux.
     */
    private fun setBookSpecificSettings(enabled: Boolean) {
        val effective = _state.value.effectiveSettings
        setOverrides(if (enabled) ReadingOverrides(theme = effective.theme, fontSize = effective.fontSize) else null)
    }

    /** Écrit un réglage global de lecture et recalcule les réglages effectifs. */
    private fun updateGlobalReadingSettings(update: (UserPreferences) -> UserPreferences) {
        viewModelScope.launch {
            // Lecture, transformation et écriture d'un bloc (audit UX D67).
            preferencesRepository.update(update)
            val preferences = preferencesRepository.get()
            val effectiveSettings = EffectiveReadingSettings.resolve(_state.value.currentOverrides, preferences)
            _state.value = _state.value.copy(
                effectiveSettings = effectiveSettings,
                resolvedTheme = resolveActiveTheme(effectiveSettings.theme, preferences, _state.value.currentOverrides != null),
            )
        }
    }

    /**
     * A.5/3d.1 — résolution unique du profil vocal actif, partagée par
     * `playCurrentSentence`, `openPublication` (état initial du panneau
     * Voix) et `setTtsSpeed`/`setActiveVoiceProfile` : avant ce lot, le
     * même repli (voix native française par défaut) était dupliqué en
     * ligne dans `playCurrentSentence` uniquement, aucune autre fonction
     * n'avait besoin de connaître le profil actif.
     */
    private var isSystemDark: Boolean = false

    private suspend fun resolveActiveTheme(
        effectiveThemeId: String,
        preferences: UserPreferences,
        hasBookOverride: Boolean,
    ): ReadingTheme {
        val themeId = if (!hasBookOverride && preferences.readingThemeFollowsSystem && isSystemDark) {
            preferences.darkReadingTheme
        } else {
            effectiveThemeId
        }
        return themeRepository.getById(themeId) ?: ReadingTheme.DEFAULT
    }

    private var contextTextCache: Pair<Chapter, String>? = null

    /**
     * Texte du chapitre dans l'espace de ses offsets, pour capturer le contexte
     * textuel d'une position (ADR-027) ; gardé tant que le chapitre ne change pas.
     */
    private fun contextTextOf(chapter: Chapter): String? {
        contextTextCache?.takeIf { it.first === chapter }?.let { return it.second }
        val text = runCatching { chapter.plainText() }.getOrNull() ?: return null
        contextTextCache = chapter to text
        return text
    }

    /** Langue déclarée du livre ouvert, pour la voix système (audit UX D44). */
    private var bookLanguage: String? = null
    private var languageWarningShown = false
    private var edgeNoticeShown = false

    private suspend fun resolveVoiceProfile(prefs: UserPreferences): VoiceProfile =
        voiceProfileRepository.profileFor(prefs, ContentLanguage.ofBook(bookLanguage))

    /**
     * Ouvre une publication déjà importée : récupère son `fileUri` via
     * le repository, parse le contenu (CompositePublicationParser),
     * puis restaure la dernière position connue (K3) si elle existe.
     * Les cas d'erreur de parsing (Corrompu, DRM, format non supporté)
     * ne sont pas encore reflétés dans `ReaderUiState` — Tâche 4.8.
     */
    private fun openPublication(
        publicationId: String,
        targetLocator: Locator? = null,
        flashOnArrival: Boolean = false,
        autoStartTts: Boolean = false,
        asDetour: Boolean = false,
    ) {
        // Audit UX A4 : la route relance cette ouverture à chaque retour d'un
        // sous-écran (Réglages, Recherche). Rouvrir relisait le fichier,
        // ramenait à la cible de la route (signet, résultat) même après avoir
        // lu plus loin, et empilait des collecteurs. Déjà ouvert sans erreur :
        // rien à faire.
        if (currentPublicationId == publicationId && _state.value.errorMessage == null) return
        // Lot 20 — préchauffe le moteur TTS (chargement des modèles ONNX
        // hors du premier tap de lecture) : dans un process neuf, l'init
        // froide (~10-20 s sur V2206) dépassait le timeout de synthèse de
        // l'ordonnanceur et le moteur retombait définitivement sur la voix
        // système (bug trouvé par la vérification device, corrigé ici et
        // dans FallbackTtsEngine qui ne re-avale plus les annulations).
        viewModelScope.launch(Dispatchers.Default) {
            ttsEngine.warmUp(publicationRepository.getById(publicationId)?.contentLanguage ?: ContentLanguage.FRENCH)
        }
        // P2-b — cet écran reprend la propriété des ressources de lecture : si
        // une fermeture précédente avait laissé une libération en attente
        // (narration poursuivie sans écran), elle fermerait le résolveur EPUB
        // sous nos pieds à la première pause.
        playbackOrchestrator.releaseOnSessionEnd(null)
        // Lot 12, tache 12.9 — une publication PDF ouverte precedemment
        // garde son FixedPageDocument vivant jusqu'ici (decision actee 14
        // du plan) ; en ouvrir une nouvelle doit d'abord fermer l'ancien,
        // jamais accumuler des handles natifs non fermes.
        fixedPageDocument?.close()
        fixedPageDocument = null
        // Correctif Lot 21 — un `pendingBookmarkNoteId` laissé par une
        // session précédente (Snackbar ignoré/expiré avant sa résolution,
        // ou fermeture du lecteur en plein milieu) ne doit jamais survivre
        // à l'ouverture d'une AUTRE publication : `saveBookmarkNote`
        // écrirait alors sur l'id d'un signet qui n'a plus de sens ici.
        _state.value = _state.value.copy(
            isFixedPageReady = false, textlessPdfPages = emptySet(), pendingBookmarkNoteId = null,
        )
        viewModelScope.launch {
            val publication = publicationRepository.getById(publicationId) ?: run {
                Log.w("ReaderViewModel", "openPublication: publication introuvable ($publicationId)")
                _state.value = _state.value.copy(errorMessage = UiText(R.string.error_book_not_found))
                return@launch
            }

            // Apparence AVANT l'ouverture du fichier : thème, titre et réglages
            // ne dépendent que de la base, jamais de l'EPUB. Publiés tout de
            // suite, ils remplacent l'écran blanc (thème par défaut) que
            // l'utilisateur voyait pendant toute l'ouverture du livre (~1 s sur
            // V2206). Aucune position n'est encore exposée ici : les chapitres
            // restent vides et `currentPublicationId` nul, donc aucun chemin
            // d'écriture de position (K3) ne peut se déclencher.
            val restored = getReadingState(publicationId)
            val prefs = preferencesRepository.get()
            val effectiveSettings = EffectiveReadingSettings.resolve(
                overrides = restored?.overrides,
                global = prefs,
            )
            val resolvedTheme = resolveActiveTheme(effectiveSettings.theme, prefs, restored?.overrides != null)
            _state.value = _state.value.copy(
                title = publication.title.cleanedForDisplay(),
                author = publication.authors.cleanedAuthorsForDisplay().ifBlank { null },
                coverUri = publication.coverUri,
                effectiveSettings = effectiveSettings,
                resolvedTheme = resolvedTheme,
            )

            // Ouverture pour LECTURE : jamais les effets de bord d'import
            // (extraction de couverture) — voir PublicationParser.openForReading.
            when (val result = publicationParser.openForReading(publication)) {
                is ParseResult.Success -> {
                    currentPublicationId = publicationId
                    bookLanguage = publication.language

                    // Écrit lastOpened à l'ouverture : le livre en cours
                    // (écran Lecture, Statistiques) dérive de ce champ.
                    publicationRepository.setLastOpened(publicationId, System.currentTimeMillis())

                    // ───── Lot Sessions : démarre le tracking ─────
                    // P2-b — si une narration sans écran suivait déjà ce livre,
                    // on REPREND son tracker au lieu d'en ouvrir un second :
                    // deux trackers concurrents produiraient des fragments qui
                    // se chevauchent, donc du temps compté deux fois.
                    val handover = narrationSessionContinuation.takeOver(publicationId)
                    val tracker = handover?.tracker ?: ReadingSessionTracker(publicationId)
                    sessionTracker = tracker
                    lastFragmentSavedMs = handover?.lastFragmentSavedMs ?: tracker.startTimestamp
                    tracker.resume(DomainReadingMode.VISUAL)
                    startCheckpointTimer()
                    // ───── Fin Lot Sessions ─────

                    val activeVoiceProfile = resolveVoiceProfile(prefs)
                    // Structure lue différente de celle enregistrée (audit UX D4) : les index de
                    // chapitre, longueurs et index de recherche du livre sont à refaire. Le travail
                    // de fond reprend ce livre, ses positions suivent leur fichier.
                    if (publication.format == PublicationFormat.EPUB &&
                        result.documentModel.chapters.size != publication.chapterCount
                    ) {
                        publicationRepository.setSearchIndexVersion(publicationId, 0)
                        publicationRepository.setLocatorAnchorVersion(publicationId, 0)
                    }
                    _state.value = ReaderUiState(
                        // 3b.3 — barre du haut (ReaderTopBar) : source
                        // unique, jamais rechargé depuis un repository
                        // dans le composable.
                        title = publication.title.cleanedForDisplay(),
                        author = publication.authors.cleanedAuthorsForDisplay().ifBlank { null },
                        coverUri = publication.coverUri,
                        chapters = result.documentModel.chapters,
                        // Longueurs du livre ENTIER, calculées à l'import —
                        // jamais déduites des seuls chapitres chargés. Écartées
                        // si la structure lue diverge de celle enregistrée :
                        // mieux vaut aucun pourcentage qu'un pourcentage décalé.
                        chapterLengths = publication.chapterLengths
                            ?.takeIf { it.values.size == result.documentModel.chapters.size },
                        tableOfContents = result.documentModel.tableOfContents,
                        // Borné : une position enregistrée au-delà de la structure
                        // lue (synchro, parseur différent) laissait aucun chapitre
                        // courant, donc une page vide sans message (D19).
                        currentChapterIndex = (restored?.locator?.chapterIndex ?: 0)
                            .coerceIn(0, (result.documentModel.chapters.size - 1).coerceAtLeast(0)),
                        effectiveSettings = effectiveSettings,
                        resolvedTheme = resolvedTheme,
                        importedFonts = _state.value.importedFonts,
                        installedDictionaries = _state.value.installedDictionaries,
                        // B.1 — restaure le mode de lecture persisté
                        readingMode = if (prefs.readingMode == "PAGED") ReadingMode.PAGED else ReadingMode.SCROLL,
                        currentOverrides = restored?.overrides,
                        activeVoiceProfile = activeVoiceProfile,
                        // Lot 12, tache 12.9 — jamais reporte avant ce lot.
                        publicationFormat = publication.format,
                        contentLanguage = publication.contentLanguage,
                        declaredLanguage = ContentLanguage.parse(publication.language)?.code,
                        cropsPdfMargins = publication.cropsPdfMargins,
                        pdfLayout = publication.pdfLayout,
                        showsPdfSpreads = publication.showsPdfSpreads,
                        // Un EPUB annonce le sien dans son spine, lu à l'ouverture de ses ressources.
                        pagesRightToLeft = publication.readsRightToLeft,
                        pageOffsetY = restored?.locator?.pageOffsetY ?: 0f,
                        // Plan v3, Palier 3.6 — ID de publication + résolveur images EPUB
                        publicationId = publicationId,
                        epubResourceResolver = if (publication.format == PublicationFormat.EPUB) {
                            this@ReaderViewModel.epubResourceResolver
                        } else null,
                    ).withGlobalPreferences(prefs)
                    // P1 — alimente les métadonnées de la notification média
                    // (titre/auteur), source unique : jamais rechargées depuis
                    // un repository dans le service.
                    // Notification et mini-lecteur décrivent le livre NARRÉ : ne
                    // pas les réécrire si un autre livre est en cours (D36). Ils
                    // sont posés au lancement de la narration de celui-ci.
                    narrationMetadata = PlaybackMetadata(
                        publicationId = publication.id,
                        title = publication.title.cleanedForDisplay(),
                        author = publication.authors.cleanedAuthorsForDisplay().ifBlank { null },
                        coverUri = publication.coverUri,
                    )
                    if (!narratesAnotherBook()) applyNarrationMetadata()
                    // Plan v3, Palier 3.6 — initialiser le parsing lazy.
                    // Correctif : `registerPublication` était réservé à
                    // l'EPUB, alors que `CompositeChapterParser` l'enregistre
                    // déjà des DEUX côtés par construction (son KDoc : « le
                    // format n'est pas connu ici »). Un PDF ouvert une
                    // deuxième fois restaurait une position au-delà des 5
                    // pages sondées à l'import (`PdfPublicationParser.
                    // PROBE_PAGES`) et `PdfChapterParser.parseChapter`
                    // échouait alors avec `IllegalStateException` (`fileUris`
                    // jamais renseigné pour ce publicationId) — rattrapée en
                    // "Impossible de charger ce chapitre." par
                    // `loadChapterContentIfNeeded`. Le TXT n'est pas
                    // concerné (chapitre unique déjà entièrement chargé à
                    // l'import), mais l'enregistrer ne coûte rien de plus
                    // qu'un `put` en mémoire.
                    chapterParser.registerPublication(publicationId, publication.fileUri, publication.contentLanguage)
                    if (publication.format == PublicationFormat.EPUB) {
                        try {
                            epubResourceResolver.open(publicationId, publication.fileUri)
                            val rightToLeft = epubResourceResolver.pagesProgressRightToLeft(publicationId)
                            _state.value = _state.value.copy(pagesRightToLeft = rightToLeft)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Best-effort : le texte (chapterParser) peut encore
                            // s'ouvrir même si la résolution d'images échoue —
                            // ne jamais faire planter l'ouverture du lecteur pour
                            // un chapitre potentiellement illustré (K2/K6).
                            Log.w("ReaderViewModel", "openPublication: echec ouverture resolveur images", e)
                        }
                    }
                    // Bug réel trouvé sur appareil (session Plan v3) : sans cet
                    // appel, le chapitre COURANT à l'ouverture n'était jamais
                    // chargé — preloadAdjacentChapters ne précharge que N-1/N+1/
                    // N+2, jamais N lui-même. Le lecteur s'ouvrait donc sur une
                    // zone de lecture vide (coquille ChapterContent.Rich sans
                    // blocks) jusqu'à ce que l'utilisateur navigue et revienne.
                    val chapterLoadJob = loadChapterContentIfNeeded(_state.value.currentChapterIndex)
                    preloadAdjacentChapters(_state.value.currentChapterIndex)
                    observeAnnotations(publicationId)
                    observeBookmarks(publicationId)
                    if (publication.format == PublicationFormat.EPUB) {
                        replaceUnusableTableOfContents(publication, result.documentModel)
                    }
                    if (prefs.eyeRestReminderEnabled) scheduleEyeRestReminder(prefs.eyeRestReminderIntervalMinutes)
                    // Restauration de position : si aucun locator externe n'est fourni
                    // (ouverture depuis la bibliothèque), on utilise le locator sauvegardé
                    // pour revenir à la position exacte. Bug réel corrigé ici : sans
                    // attendre `chapterLoadJob`, `chapters[i].sentences` était encore
                    // vide au moment de naviguer — navigateToLocator retombait sur la
                    // phrase 0 (indexOfFirst introuvable → coerceAtLeast(0)) ET
                    // persistait cette fausse position 0, écrasant la vraie position
                    // sauvegardée à chaque réouverture. Les autres appels ci-dessus
                    // (préchargement, observateurs, minuteur) restent lancés en
                    // parallèle, seule cette section attend le chapitre courant.
                    val effectiveLocator = targetLocator ?: restored?.locator
                    viewModelScope.launch {
                        chapterLoadJob?.join()
                        if (targetLocator == null && narratesThisBook()) {
                            // Audit UX D35 : livre ouvert pendant sa propre
                            // narration (mini-lecteur, carte « Reprendre »).
                            // Rejoindre la position enregistrée passait par
                            // une navigation qui arrête la narration.
                            joinOngoingNarration()
                        } else if (targetLocator != null && asDetour && restored != null) {
                            // Onglet Notes : détour ancré sur la position engagée. Une narration
                            // de ce livre est arrêtée sans être relancée (décision 7).
                            savedStateHandle[KEY_ROUTE_TARGET_APPLIED] = true
                            navigateToLocator(targetLocator, flashOnArrival, resumePlayback = false) { target ->
                                NavigationEvent.OpenDetour(
                                    target = target,
                                    current = null,
                                    committed = restored.locator,
                                    openedFromOutside = true,
                                )
                            }
                        } else if (effectiveLocator != null) {
                            if (targetLocator != null) savedStateHandle[KEY_ROUTE_TARGET_APPLIED] = true
                            navigateToLocator(
                                effectiveLocator,
                                flashOnArrival,
                                event = explicit(
                                    if (targetLocator == null) ExplicitNavigationKind.RESTORE else ExplicitNavigationKind.SEARCH,
                                ),
                            )
                        }
                        if (autoStartTts) {
                            requestNarration()
                        }
                    }

                    // Lot 12, tache 12.9 — ouvre le document de rendu fixe
                    // pour toute la session de lecture (decision actee 14),
                    // apres avoir peuple l'etat pour que errorMessage
                    // s'affiche sur le meme ecran en cas d'echec.
                    if (publication.format.hasFixedPages) {
                        when (val openResult = fixedPageRenderer.open(publication.fileUri)) {
                            is FixedPageOpenResult.Success -> {
                                fixedPageDocument = openResult.document
                                // Reveille l'effet de rendu de FixedPageContent,
                                // qui a deja pu demander sa page a vide.
                                _state.value = _state.value.copy(isFixedPageReady = true)
                            }
                            is FixedPageOpenResult.Failed -> {
                                Log.w("ReaderViewModel", "openPublication: echec ouverture rendu PDF (${openResult.reason})")
                                _state.value = _state.value.copy(errorMessage = UiText(
                                        if (publication.format == PublicationFormat.PDF) R.string.error_pdf_open else R.string.error_book_open,
                                    ),
                                )
                            }
                        }
                    }
                }
                else -> {
                    // Le détail technique va au journal ci-dessous, jamais à l'écran (audit UI P1-13).
                    val message = when (result) {
                        is ParseResult.DrmProtected -> UiText(R.string.error_drm)
                        is ParseResult.UnsupportedFormat -> UiText(R.string.error_unsupported_format)
                        else -> UiText(R.string.error_book_open)
                    }
                    Log.w("ReaderViewModel", "openPublication: echec de parsing ($result)")
                    _state.value = _state.value.copy(errorMessage = message)
                }
            }
        }
    }

    /**
     * Surlignage persistant (Tâche 7.1, critère de validation) : les
     * annotations déjà créées doivent réapparaître sur le texte
     * sélectionné à l'origine à la réouverture — observation continue,
     * pas un chargement ponctuel figé au moment de l'ouverture.
     */
    /**
     * Remplace un sommaire qui ne guide pas (Zombie Story : trois renvois de notes) par celui tiré
     * des titres des fichiers, lus en arrière-plan sans retarder l'ouverture. Ses repères sont
     * enregistrés : la notification de narration et les cartes de reprise titrent avec eux.
     */
    private fun replaceUnusableTableOfContents(publication: Publication, model: DocumentModel) {
        val publicationId = publication.id
        if (!isTableOfContentsSuspect(model.tableOfContents, model.chapters.size)) return
        viewModelScope.launch {
            val openings = try {
                chapterParser.readOpenings(publicationId, model.chapters.map { it.href })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ReaderViewModel", "sommaire de remplacement : lecture des chapitres impossible", e)
                return@launch
            }
            val replacement = replacementTableOfContents(model.tableOfContents, openings, publication.title) ?: return@launch
            if (_state.value.publicationId == publicationId) _state.value = _state.value.copy(tableOfContents = replacement)
            val headings = ChapterHeadings.of(replacement.withSituatedTitles(), model.chapters)
            if (headings != publication.chapterHeadings) {
                publicationRepository.setChapterHeadings(publicationId, headings)
                playbackOrchestrator.reloadNarratedPublication(publicationId)
            }
        }
    }

    private fun observeAnnotations(publicationId: String) {
        viewModelScope.launch {
            annotationRepository.observeForPublication(publicationId).collect { annotations ->
                _state.value = _state.value.copy(annotations = annotations)
            }
        }
    }

    /** Copie ou partage le passage entier d'une annotation, relu dans le livre (voir [GetAnnotationPassageUseCase]). */
    private fun deliverAnnotationPassage(annotationId: String, share: Boolean) {
        viewModelScope.launch {
            val annotation = _state.value.annotations.firstOrNull { it.id == annotationId }
            val passage = annotation?.let { getAnnotationPassage(it.publicationId, it.startLocator, it.endLocator, it.excerpt) }
            _effects.send(
                when {
                    passage == null -> ReaderEffect.PassageUnavailable
                    share -> ReaderEffect.SharePassage(passage, annotation.content)
                    else -> ReaderEffect.CopyPassage(passage.text, passage.isComplete)
                },
            )
        }
    }

    private fun exportAnnotations(format: AnnotationsExportFormat, share: Boolean) {
        val publicationId = _state.value.publicationId
        viewModelScope.launch {
            val export = publicationId.takeIf { it.isNotEmpty() }?.let { exportAnnotations(it) }
            _effects.send(export?.let { ReaderEffect.ExportAnnotations(it, format, share) } ?: ReaderEffect.NothingToExport)
        }
    }

    /**
     * Construit l'`Annotation` à partir de la sélection libre au mot
     * active (offsets de caractère absolus au chapitre) — jamais d'offset
     * arbitraire, jamais la phrase entière.
     *
     * **Contrat de synchronicité (Phase 4 de la refonte du cycle de vie de
     * la sélection)** : la lecture de `freeSelectionRange` et la résolution
     * des locators sont volontairement faites AVANT tout `launch`. Pour le
     * mode Note (`onSaveNote`), l'UI purge son état de sélection
     * immédiatement après avoir dispatché cet intent
     * (`ReaderScreen.clearSelectionAndPopup`) : si la résolution passait
     * dans la coroutine, ce `ClearFreeSelection` arriverait le premier et
     * l'annotation serait silencieusement perdue. Ne jamais déplacer ces
     * lignes dans le `viewModelScope.launch` ci-dessous (garde-fou :
     * `ReaderViewModelFreeSelectionTest`).
     *
     * **Créer-ou-mettre-à-jour (Lot 24, tâche 2)** : pour le mode
     * Surligner (`onHighlight`), l'UI ne purge PLUS la sélection après
     * dispatch — le popup reste ouvert (décision 1, Lot 24) et
     * `pendingAnnotationId` route les taps suivants vers une mise à jour
     * de la même annotation plutôt qu'une nouvelle création.
     */
    private fun confirmAnnotation(color: AnnotationColor, kind: AnnotationKind = AnnotationKind.HIGHLIGHT, content: String? = null) {
        // Lot 24, tâche 2 — créer-ou-mettre-à-jour : une annotation déjà
        // appliquée pour cette sélection (voir SetFreeSelection/
        // ClearFreeSelection) se voit modifier sa couleur/son type au lieu
        // d'en faire naître une seconde superposée. `content != null` (mode
        // Note, `onSaveNote`) est exclu de ce chemin : ce n'est PAS un
        // ajustement de couleur/type sur l'annotation déjà appliquée, c'est
        // une action distincte qui doit créer sa propre annotation, jamais
        // écraser silencieusement la couleur/le type d'une autre en
        // abandonnant le contenu qu'on cherchait justement à enregistrer
        // (régression trouvée par `ReaderViewModelBookmarkToggleTest`).
        val pendingId = _state.value.pendingAnnotationId
        if (pendingId != null && content == null) {
            val existing = _state.value.annotations.firstOrNull { it.id == pendingId } ?: return
            viewModelScope.launch {
                updateAnnotation(existing.copy(color = color, kind = kind, updatedAt = System.currentTimeMillis()))
                rememberRecentAnnotationColor(color)
            }
            return
        }

        val chapter = _state.value.currentChapter ?: return
        val publicationId = currentPublicationId ?: return
        val sentences = chapter.sentences

        val chapterText = contextTextOf(chapter)
        // Le surlignage reprend la sélection affichée, au caractère près (ADR-029, révision
        // du 2026-12-10) : une lettre, une syllabe ou « l’ » se surlignent aussi.
        val freeRange = _state.value.freeSelectionRange ?: return
        val endOffsetExclusive = freeRange.last + 1
        // Lot 21, tâche 6 — les blocs du chapitre alimentent le
        // `paragraphIndex` des Locators (renfort, `charOffset` reste
        // l'ancre de vérité).
        val blocks = (chapter.content as? ChapterContent.Rich)?.blocks.orEmpty()
        val (startLocator, endLocator) = annotationSelectionHandler.resolveCharRange(
            freeRange.first, endOffsetExclusive, chapter.index, chapter.href, blocks,
            chapterText = chapterText,
        ) ?: return
        val excerpt = sliceChapterText(sentences, freeRange.first, endOffsetExclusive)
            .take(Annotation.MAX_EXCERPT_LENGTH)
        val newId = UUID.randomUUID().toString()

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            addAnnotation(
                Annotation(
                    id = newId,
                    publicationId = publicationId,
                    startLocator = startLocator,
                    endLocator = endLocator,
                    color = color,
                    kind = kind,
                    content = content,
                    excerpt = excerpt,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            rememberRecentAnnotationColor(color)
        }
        // Lot 24, tâche 2 — devient tout de suite l'annotation « en cours
        // d'édition » du popup (pas seulement à la fin de la coroutine) :
        // `freeSelectionAnchorOffset`/`freeSelectionFocusOffset` restent
        // INCHANGÉS ici (contrairement à l'ancien comportement one-shot) —
        // la sélection doit rester visible tant que le popup reste ouvert
        // (décision 1, Lot 24), sa purge ne se fait plus qu'à la fermeture
        // du popup (`ClearFreeSelection`, `ReaderScreen.clearSelectionAndPopup`).
        _state.value = _state.value.copy(pendingAnnotationId = newId)
    }

    /** Lot 22, tâche 12 — mémorise la couleur pour la proposer en tête du sélecteur au prochain surlignage. */
    private suspend fun rememberRecentAnnotationColor(color: AnnotationColor) {
        preferencesRepository.update { it.copy(recentAnnotationColors = it.recentAnnotationColors.withRecentColor(color)) }
    }

    /** Tâche 7.2 — même principe que [observeAnnotations] : observation continue, pas un chargement figé. */
    private fun observeBookmarks(publicationId: String) {
        viewModelScope.launch {
            bookmarkRepository.observeForPublication(publicationId).collect { bookmarks ->
                _state.value = _state.value.copy(bookmarks = bookmarks)
            }
        }
    }

    /**
     * Tâche 3c.3 — toggle « Marquer cette page » : retire le signet déjà
     * présent à la position courante s'il existe (jamais de doublon,
     * cible confirmée dans `UX_FLOW_DESIGN.md`), sinon en crée un. Même
     * conversion `Sentence.startLocator` que [persistPosition]/
     * [playCurrentSentence] — une seule source pour « la position
     * courante », jamais un second calcul.
     */
    private fun toggleBookmarkAtCurrentPosition(pageSentences: IntRange?) {
        val publicationId = currentPublicationId ?: return

        // Lot 12, tache 12.9, decision actee 17 — meme Locator, memes Use
        // Cases, granularite page (pas de Sentence a chercher).
        if (_state.value.publicationFormat.hasFixedPages) {
            val chapterIndex = _state.value.currentChapterIndex
            val existing = _state.value.bookmarks.firstOrNull { it.locator.chapterIndex == chapterIndex }
            viewModelScope.launch {
                if (existing != null) {
                    deleteBookmark(existing.id)
                } else {
                    val bookmark = Bookmark(
                        id = UUID.randomUUID().toString(),
                        publicationId = publicationId,
                        locator = Locator(
                            resourceHref = "page-$chapterIndex",
                            chapterIndex = chapterIndex,
                            charOffset = 0,
                            pageOffsetY = _state.value.pageOffsetY,
                        ),
                        // Sans titre ni extrait : l'affichage nomme la page d'après le
                        // Locator, dans la langue de l'interface (positionText).
                        createdAt = System.currentTimeMillis(),
                    )
                    createBookmark(bookmark)
                    // Lot 21, tâche 5 — note optionnelle proposée après la
                    // création (jamais un dialogue bloquant : le signet est
                    // déjà créé, l'utilisateur peut fermer sans note).
                    _state.value = _state.value.copy(pendingBookmarkNoteId = bookmark.id)
                }
            }
            return
        }

        val chapter = _state.value.currentChapter ?: return
        val sentence = chapter.sentences.getOrNull(_state.value.currentSentenceIndex) ?: return
        val existing = _state.value.bookmarkOnCurrentPage(pageSentences)

        viewModelScope.launch {
            if (existing != null) {
                deleteBookmark(existing.id)
            } else {
                val bookmark = Bookmark(
                    id = UUID.randomUUID().toString(),
                    publicationId = publicationId,
                    locator = sentence.startLocator(
                        chapterIndex = chapter.index, resourceHref = chapter.href,
                        chapterText = contextTextOf(chapter),
                    ),
                    // Lot 21, tâche 5 — le signet porte un titre lisible
                    // (début de la phrase) au lieu de rester sans titre ;
                    // la note optionnelle est proposée après la création.
                    // Correctif — ellipse explicite quand le titre est
                    // réellement tronqué (coupe en plein mot sinon).
                    title = sentence.text.truncateWithEllipsis(BOOKMARK_TITLE_MAX_CHARS),
                    excerpt = sentence.text.take(Bookmark.MAX_EXCERPT_LENGTH),
                    createdAt = System.currentTimeMillis(),
                )
                createBookmark(bookmark)
                _state.value = _state.value.copy(pendingBookmarkNoteId = bookmark.id)
            }
        }
    }

    /**
     * Lot 21, tâche 5 — pose la note optionnelle sur le signet en attente
     * (`pendingBookmarkNoteId`), puis referme le dialogue. `note` vide ou
     * blanche = note nulle, le signet reste valide (jamais un signet
     * invalide).
     */
    private fun saveBookmarkNote(note: String) {
        val bookmarkId = _state.value.pendingBookmarkNoteId ?: return
        _state.value = _state.value.copy(pendingBookmarkNoteId = null)
        // Correctif Lot 21 — le signet peut avoir été supprimé entre la
        // création et la résolution du Snackbar (un autre chemin : le
        // panneau de signets, une synchronisation distante) ; écrire quand
        // même produirait un `UPDATE` silencieux sur une ligne inexistante.
        if (_state.value.bookmarks.none { it.id == bookmarkId }) return
        viewModelScope.launch {
            updateBookmarkNote(bookmarkId, note.trim().ifBlank { null })
        }
    }

    /**
     * Lot 22, tâche 11 — édition de note depuis `BookmarkPanel` (onglet
     * Notes). Préserve tous les autres champs de l'annotation ; met à
     * jour `updatedAt`. Sans effet si l'annotation a été supprimée entre
     * l'affichage du panneau et la confirmation (même garde que
     * [saveBookmarkNote]).
     */
    private fun updateAnnotationNote(id: String, content: String?) {
        val existing = _state.value.annotations.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            updateAnnotation(existing.copy(content = content, updatedAt = System.currentTimeMillis()))
        }
    }

    private fun removeAnnotation(id: String, offerUndo: Boolean) {
        val existing = _state.value.annotations.firstOrNull { it.id == id }
        viewModelScope.launch {
            deleteAnnotation(id)
            if (offerUndo && existing != null) _effects.send(ReaderEffect.AnnotationDeleted(existing))
        }
    }

    private fun updateAnnotationStyle(id: String, color: AnnotationColor, kind: AnnotationKind) {
        val existing = _state.value.annotations.firstOrNull { it.id == id } ?: return
        if (existing.color == color && existing.kind == kind) return
        viewModelScope.launch {
            updateAnnotation(existing.copy(color = color, kind = kind, updatedAt = System.currentTimeMillis()))
            rememberRecentAnnotationColor(color)
        }
    }

    /**
     * Navigue vers un `Locator` de signet (Tâche 7.2) — change de chapitre
     * si besoin puis positionne sur la `Sentence` la plus proche de
     * `charOffset`, contrairement à `navigateToChapter` seul qui repositionne
     * toujours à l'index 0.
     */
    private fun navigateToLocator(
        locator: Locator,
        flashOnArrival: Boolean = false,
        resumePlayback: Boolean = true,
        afterArrival: (() -> Unit)? = null,
        event: (ViewportPosition) -> NavigationEvent,
    ) {
        val targetIndex = resolveChapterIndex(locator) ?: return
        // Audit UX A14 : un chapitre pas encore lu n'est qu'une coquille sans
        // phrases ni blocs (un chapitre évincé garde ses phrases, plus ses
        // blocs). Il faut le charger avant de résoudre la phrase, sinon on
        // affiche une page vide au début du chapitre.
        val loadJob = loadChapterContentIfNeeded(targetIndex)
        if (loadJob == null) {
            if (applyNavigation(locator, targetIndex, flashOnArrival, resumePlayback, event)) afterArrival?.invoke()
        } else {
            viewModelScope.launch {
                loadJob.join()
                if (applyNavigation(locator, targetIndex, flashOnArrival, resumePlayback, event)) afterArrival?.invoke()
            }
        }
    }

    /**
     * Chapitre désigné par [locator] : son `resourceHref` fait foi, l'index
     * n'est qu'un repli. L'index de recherche plein texte est écrit à
     * l'import sans le décalage de la couverture ajoutée en tête (audit UX
     * D2, D3) : un résultat ouvrait le chapitre précédent.
     */
    private fun resolveChapterIndex(locator: Locator): Int? {
        val chapters = _state.value.chapters
        if (chapters.getOrNull(locator.chapterIndex)?.href == locator.resourceHref) return locator.chapterIndex
        val byHref = chapters.indexOfFirst { it.href == locator.resourceHref }
        return if (byHref >= 0) byHref else locator.chapterIndex.takeIf { it in chapters.indices }
    }

    private fun applyNavigation(
        locator: Locator,
        targetIndex: Int,
        flashOnArrival: Boolean,
        resumePlayback: Boolean,
        event: (ViewportPosition) -> NavigationEvent,
    ): Boolean {
        val sentences = _state.value.chapters.getOrNull(targetIndex)?.sentences ?: return false
        val sentenceIndex = sentences.indexOfFirst { locator.charOffset in it.startOffset..it.endOffset }.coerceAtLeast(0)

        // Bug réel trouvé à l'audit, même famille que Pause avant
        // correction : sans pausePlayback() ici, un saut vers un signet
        // ou un résultat de recherche pendant une lecture TTS active
        // laissait l'ancien AudioTrack jouer et la boucle d'auto-avance
        // de playCurrentSentence() continuer sur les indices de l'ancien
        // chapitre — désynchronisation audio/affichage, violation directe
        // de K3 (chemins manuel et TTS jamais simultanés). Reprend la
        // lecture sur la nouvelle position si elle était déjà active,
        // même principe que skipSentence().
        val wasPlaying = _state.value.isPlaying
        pausePlayback()

        _highlightedWordRange.value = null
        _state.value = _state.value.copy(
            currentChapterIndex = targetIndex, currentSentenceIndex = sentenceIndex,
            currentCharOffset = locator.charOffset,
            isTocVisible = false, isBookmarkListVisible = false,
            pageOffsetY = locator.pageOffsetY ?: 0f,
        )
        resetVisualProgress(targetIndex, sentenceIndex)
        dispatchNavigation(event(ViewportPosition(targetIndex, sentenceIndex, locator.charOffset)))
        preloadAdjacentChapters(targetIndex)
        if (wasPlaying && resumePlayback) playCurrentSentence()
        if (flashOnArrival) armPendingHighlight(PendingHighlightTarget(targetIndex, sentenceIndex))
        return true
    }

    /**
     * Lot 4, tâche 4.7 — arme la cible en attente et sa sortie de secours :
     * si `ChapterLayoutCompleted` n'arrive jamais (chapitre en erreur,
     * livre refermé avant la fin de la mesure), la cible est abandonnée
     * plutôt que de rester en attente indéfiniment.
     */
    private fun armPendingHighlight(target: PendingHighlightTarget) {
        pendingHighlightTimeoutJob?.cancel()
        _state.value = _state.value.copy(pendingHighlightTarget = target)
        pendingHighlightTimeoutJob = viewModelScope.launch {
            delay(PENDING_HIGHLIGHT_TIMEOUT_MS)
            if (_state.value.pendingHighlightTarget == target) {
                _state.value = _state.value.copy(pendingHighlightTarget = null)
            }
        }
    }

    /**
     * Lot 4, tâche 4.7 — déclenché par `ReaderScreen` une fois la mise en
     * page du chapitre confirmée complète. Consommation unique : la cible
     * est effacée immédiatement, une mesure suivante (changement de taille
     * de police, par exemple) ne peut donc pas rejouer le flash.
     */
    private fun onChapterLayoutCompleted(chapterIndex: Int) {
        val target = _state.value.pendingHighlightTarget ?: return
        if (target.chapterIndex != chapterIndex) return
        pendingHighlightTimeoutJob?.cancel()
        val sentence = _state.value.chapters.getOrNull(chapterIndex)
            ?.sentences?.getOrNull(target.sentenceIndex)
        _highlightedWordRange.value = sentence?.let { 0 until it.text.length }
        _state.value = _state.value.copy(
            pendingHighlightTarget = null,
        )
        flashClearJob?.cancel()
        flashClearJob = viewModelScope.launch {
            delay(FLASH_HIGHLIGHT_DURATION_MS)
            if (_state.value.currentSentenceIndex == target.sentenceIndex && !_state.value.isPlaying) {
                _highlightedWordRange.value = null
            }
        }
    }

    /**
     * Ouvre une entrée du sommaire (audit UX B5) : à son ancre quand le chapitre la connaît,
     * sinon au début du chapitre comme avant (livre dont les ancres sont absentes, ou
     * pré-analyse d'avant les ancres).
     */
    private fun openTocEntry(
        chapterIndex: Int,
        fragment: String?,
        stayIfAnchorMissingInCurrentChapter: Boolean = false,
        resumePlayback: Boolean = true,
        event: (ViewportPosition) -> NavigationEvent = explicit(ExplicitNavigationKind.TOC),
    ) {
        if (fragment == null) {
            navigateToChapter(chapterIndex, resumePlayback, event)
            return
        }
        val href = _state.value.chapters.getOrNull(chapterIndex)?.href ?: return
        val loadJob = loadChapterContentIfNeeded(chapterIndex)
        viewModelScope.launch {
            loadJob?.join()
            val offset = _state.value.chapters.getOrNull(chapterIndex)?.anchors?.get(fragment)
            if (offset == null) {
                // Un renvoi cassé vers le chapitre où l'on est ne doit pas remettre sa lecture à zéro.
                if (!(stayIfAnchorMissingInCurrentChapter && chapterIndex == _state.value.currentChapterIndex)) {
                    navigateToChapter(chapterIndex, resumePlayback, event)
                }
            } else {
                navigateToLocator(
                    Locator(resourceHref = href, chapterIndex = chapterIndex, charOffset = offset),
                    resumePlayback = resumePlayback,
                    event = event,
                )
            }
        }
    }

    /** Position de lecture courante (phrase affichée), ou null si le chapitre n'a pas de phrase. */
    private fun currentLocatorOrNull(): Locator? {
        val chapterIndex = _state.value.currentChapterIndex
        val chapter = _state.value.chapters.getOrNull(chapterIndex) ?: return null
        val sentence = chapter.sentences.getOrNull(_state.value.currentSentenceIndex) ?: return null
        return lineLocator(chapter, sentence, _state.value.currentCharOffset)
    }

    /** Position de [sentence], précisée par le caractère en haut de l'écran s'il y tombe. */
    private fun lineLocator(chapter: Chapter, sentence: Sentence, charOffset: Int?): Locator {
        val start = sentence.startLocator(
            chapterIndex = chapter.index, resourceHref = chapter.href,
            chapterText = contextTextOf(chapter),
        )
        val offset = charOffset?.takeIf { it in sentence.startOffset..sentence.endOffset && it != sentence.startOffset }
            ?: return start
        return start.copy(
            charOffset = offset,
            text = contextTextOf(chapter)?.let { LocatorText.capture(it, offset) },
        )
    }

    private fun navigateToChapter(
        targetIndex: Int,
        resumePlayback: Boolean = true,
        event: (ViewportPosition) -> NavigationEvent,
    ) {
        val chapters = _state.value.chapters
        if (targetIndex !in chapters.indices) return // pas de navigation hors bornes silencieuse

        // Même correction que navigateToLocator (bug réel trouvé à
        // l'audit, K3) : couvre à la fois la navigation manuelle
        // (chevrons, TOC) ET l'auto-avance interne de playCurrentSentence
        // en fin de chapitre — dans ce dernier cas, pausePlayback()
        // annule sa propre coroutine (playbackJob pointe déjà vers elle),
        // mais playCurrentSentence() ci-dessous en relance aussitôt une
        // nouvelle pour le chapitre suivant ; la coroutine d'origine se
        // termine alors silencieusement à son prochain point de
        // suspension (delay), sans rejouer la phrase en double.
        val wasPlaying = _state.value.isPlaying
        pausePlayback()

        _highlightedWordRange.value = null
        // Une page quittée perd son zoom (FixedPageContent) : son défilement
        // ne vaut pas pour la suivante (D18).
        _state.value = _state.value.copy(
            currentChapterIndex = targetIndex, currentSentenceIndex = 0, currentCharOffset = null,
            isTocVisible = false, pageOffsetY = 0f,
        )
        dispatchNavigation(event(ViewportPosition(targetIndex, 0)))
        // Plan v3, Palier 3.6 — charger le contenu Rich si chapitre vide
        loadChapterContentIfNeeded(targetIndex)
        preloadAdjacentChapters(targetIndex)
        if (wasPlaying && resumePlayback) playCurrentSentence()
    }

    /**
     * Plan v3, Palier 3.6 — charge le contenu d'un chapitre Rich vide
     * via [ChapterParser.parseChapter]. Les chapitres Legacy (PDF/TXT)
     * ou déjà chargés sont ignorés.
     *
     * Retourne le [Job] du parsing lancé, ou `null` si rien à charger
     * (déjà en cache) — permet à l'appelant d'attendre la fin du
     * chargement uniquement quand c'est nécessaire (restauration de
     * position à l'ouverture), sans bloquer les autres appelants qui
     * l'utilisent en tir-et-oublie (changement de chapitre manuel).
     */
    private fun loadChapterContentIfNeeded(chapterIndex: Int, reportsFailure: Boolean = true): Job? {
        // Une planche n'a rien à analyser : son image se rend à part.
        if (!_state.value.publicationFormat.canHaveText) return null
        val chapter = _state.value.chapters.getOrNull(chapterIndex) ?: return null
        val rich = chapter.content as? ChapterContent.Rich ?: return null
        if (rich.blocks.isNotEmpty()) return null // déjà chargé

        val publicationId = currentPublicationId ?: return null
        return viewModelScope.launch {
            // Un href introuvable (K6 : encodage divergent entre le spine
            // et la ressource, ou EPUB malformé) ne doit jamais crasher le
            // lecteur — juste laisser ce chapitre vide et le signaler.
            val richChapter = try {
                chapterParser.parseChapter(publicationId, chapter.href)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ReaderViewModel", "loadChapterContentIfNeeded: echec chapitre ${chapter.href}", e)
                if (reportsFailure) _state.value = _state.value.copy(errorMessage = UiText(R.string.error_chapter_load))
                return@launch
            }
            val chapters = _state.value.chapters.toMutableList()
            // Bug réel trouvé à l'audit (livres à couverture prépendue, ex.
            // "L'Arcane des Épées") : EpubChapterParser recalcule
            // `chapterIndex` depuis `publication.readingOrder.indexOf(link)`,
            // sans connaître le décalage +1 appliqué par
            // ReadiumPublicationParser.parseLazy quand une couverture est
            // insérée en tête. `richChapter.index` peut donc diverger de sa
            // position réelle dans `chapters` — invisible pour la pagination
            // (auto-cohérente, toujours indexée par `chapter.index`), mais
            // fatal pour le surlignage : `confirmAnnotation` sauvegarde le
            // Locator avec ce `chapter.index` faux, alors que le rendu
            // (BookBlockItem/PagedChapterContent) filtre par
            // `state.currentChapterIndex` (la position, correcte) — les deux
            // ne matchent jamais, la couleur ne s'affiche donc jamais.
            // Seule source de vérité désormais : la position dans `chapters`.
            chapters[chapterIndex] = richChapter.copy(index = chapterIndex)
            val isTextlessPdfPage = _state.value.publicationFormat == PublicationFormat.PDF &&
                richChapter.sentences.isEmpty()
            _state.value = _state.value.copy(
                chapters = chapters,
                textlessPdfPages = _state.value.textlessPdfPages.let { if (isTextlessPdfPage) it + chapterIndex else it },
            )
        }
    }

    /**
     * Plan v4 — lance le préchargement asynchrone des chapitres adjacents
     * (N+1 prioritaire, N-1, N+2). Annule les préchargements précédents
     * (anti-starvation). Les chapitres déjà chargés (Rich avec blocks non
     * vides) sont sautés. Fire-and-forget : pas de joinAll.
     */
    private fun preloadAdjacentChapters(centerIndex: Int) {
        preloadScope?.coroutineContext[Job]?.cancel()
        val publicationId = currentPublicationId ?: return
        if (!_state.value.publicationFormat.canHaveText) return
        val chapters = _state.value.chapters
        preloadScope = CoroutineScope(
            viewModelScope.coroutineContext + Job(viewModelScope.coroutineContext[Job]),
        )
        preloadScope?.launch {
            // N+1 puis N-1 chargés dans l'état : le mode Pages en dessine les pages de seuil et
            // en prépare l'entrée. N+2 seulement préchauffé chez le parseur.
            for (idx in sequenceOf(centerIndex + 1, centerIndex - 1)) {
                if (idx == centerIndex || chapters.getOrNull(idx) == null) continue
                loadChapterContentIfNeeded(idx, reportsFailure = false)?.join()
            }
            val chapter = chapters.getOrNull(centerIndex + 2) ?: return@launch
            val rich = chapter.content as? ChapterContent.Rich
            if (rich != null && rich.blocks.isNotEmpty()) return@launch // déjà chargé
            chapterParser.preload(publicationId, chapter.href, this)
        }
        evictChapterContentOutsideWindow(centerIndex)
    }

    /**
     * AUDIT_REACTIVITE_UX §5.2 — un chapitre visité n'était jamais évincé de
     * l'état : `chapters[i].content` (les [BookBlock] riches — texte stylé,
     * images) reste retenu pour tout chapitre déjà ouvert une fois, alors
     * que le parseur (`EpubChapterParser`/`PdfChapterParser`) borne déjà SON
     * propre cache par un `LruCache` en octets — un budget neutralisé en
     * aval par cette rétention.
     *
     * Fenêtre glissante identique à [preloadAdjacentChapters] (N-1 à N+2,
     * centrée sur le chapitre affiché) : hors de cette fenêtre, le contenu
     * riche revient à sa coquille vide ([ChapterContent.Rich] sans blocs) —
     * [loadChapterContentIfNeeded] la considère alors comme non chargée et
     * la redemande au parseur si ce chapitre redevient courant, qui la
     * reproduit depuis SON cache (coût d'un hit LRU, pas un re-parsing).
     *
     * `chapter.sentences` n'est volontairement PAS touché : léger comparé
     * aux blocs riches, et toujours lu (TTS, surlignage) pour tout chapitre
     * déjà visité, même hors fenêtre.
     */
    private fun evictChapterContentOutsideWindow(centerIndex: Int) {
        val window = (centerIndex - 1)..(centerIndex + 2)
        val chapters = _state.value.chapters
        var changed = false
        val trimmed = chapters.mapIndexed { index, chapter ->
            if (index in window) return@mapIndexed chapter
            val rich = chapter.content as? ChapterContent.Rich ?: return@mapIndexed chapter
            if (rich.blocks.isEmpty()) return@mapIndexed chapter
            changed = true
            chapter.copy(content = ChapterContent.Rich(emptyList()))
        }
        if (changed) {
            _state.value = _state.value.copy(chapters = trimmed)
        }
    }

    /**
     * Chemin manuel K3 (Blueprint §7.7) — distinct du chemin TTS
     * (playCurrentSentence). Les deux ne s'exécutent jamais simultanément :
     * la navigation manuelle interrompt implicitement toute lecture en
     * cours (isPlaying repasse a false via l'etat recompose).
     */
    /**
     * @param scope `viewModelScope` en usage courant ; `applicationScope`
     *   pour la sauvegarde finale d'`onCleared`, où `viewModelScope` est déjà
     *   fermé. Le [Locator] est calculé AVANT le lancement, sur l'état du
     *   moment : la coroutine n'a ainsi plus besoin de relire l'état d'un
     *   ViewModel éventuellement détruit.
     */
    private fun persistPosition(position: ViewportPosition, scope: CoroutineScope = viewModelScope) {
        val (chapterIndex, sentenceIndex, charOffset) = position
        val publicationId = currentPublicationId ?: return
        // Une écriture plus récente rend caduque celle qui attendait encore son chapitre.
        deferredPersistJob?.cancel()
        deferredPersistJob = null
        val target = _state.value.chapters.getOrNull(chapterIndex)
        if (!_state.value.publicationFormat.hasFixedPages &&
            (target?.content as? ChapterContent.Rich)?.blocks?.isEmpty() == true
        ) {
            // Chapitre pas encore chargé (on vient d'y entrer) : sans phrases, pas de Locator.
            // La position s'écrit dès son arrivée, sinon on rouvrirait le livre dans le chapitre quitté.
            deferredPersistJob = scope.launch {
                withTimeoutOrNull(CHAPTER_LOAD_WAIT_MS) {
                    state.first { (it.chapters.getOrNull(chapterIndex)?.content as? ChapterContent.Rich)?.blocks?.isNotEmpty() != false }
                } ?: return@launch
                deferredPersistJob = null
                persistPosition(position, scope)
            }
            return
        }
        // Lot 12, tache 12.9 — branche PDF : page = chapitre, jamais
        // de Sentence a chercher (une page scannee n'en a aucune, ce
        // qui faisait echouer silencieusement ce chemin avant cette
        // branche — bug trouve en cablant cette tache). `sentenceIndex`
        // est ignore pour ce format, `pageOffsetY` deja dans l'etat.
        val locator = if (_state.value.publicationFormat.hasFixedPages) {
            Locator(
                resourceHref = "page-$chapterIndex",
                chapterIndex = chapterIndex,
                charOffset = 0,
                pageOffsetY = _state.value.pageOffsetY,
            )
        } else {
            val chapter = _state.value.chapters.getOrNull(chapterIndex) ?: return
            val sentence = chapter.sentences.getOrNull(sentenceIndex) ?: return
            lineLocator(chapter, sentence, charOffset)
        }
        scope.launch {
            // Bug réel trouvé au diagnostic : reconstruire un ReadingState
            // « nu » ici écrasait silencieusement overrides/voiceProfileId
            // déjà enregistrés à chaque scroll ou phrase TTS — préserver
            // l'existant, comme setOverrides le fait déjà pour son propre champ.
            updateReadingState.update(publicationId) { existing ->
                ReadingState(
                    publicationId = publicationId,
                    locator = locator,
                    lastReadAt = System.currentTimeMillis(),
                    voiceProfileId = existing?.voiceProfileId,
                    overrides = existing?.overrides,
                )
            }
        }
    }

    /**
     * Positionne l'affichage sur la premiere page porteuse de texte a partir
     * de la page courante, en les chargeant paresseusement une a une.
     *
     * @return `false` si aucune page en aval n'a de texte dans la fenetre
     *   exploree — il n'y a alors rien a narrer, et la lecture ne demarre pas.
     *
     * [skipAnyEmpty] : toute page sans texte se traverse (PDF) ; sinon les seules pages d'image
     * ([isImagePage]), jamais un chapitre dont l'analyse a echoue.
     *
     * Fenetre bornee ([MAX_EMPTY_PAGE_LOOKAHEAD]) : sur un PDF entierement
     * scanne, parcourir 994 pages pour ne rien trouver bloquerait le geste
     * de l'utilisateur sans rien lui apprendre de plus.
     */
    private suspend fun advanceToFirstNarratablePage(skipAnyEmpty: Boolean): Boolean {
        val start = _state.value.currentChapterIndex
        val last = minOf(_state.value.chapters.lastIndex, start + MAX_EMPTY_PAGE_LOOKAHEAD)
        for (index in start..last) {
            loadChapterContentIfNeeded(index)?.join()
            if (_state.value.chapters.getOrNull(index)?.sentences?.isNotEmpty() == true) {
                if (index != start) {
                    _state.value = _state.value.copy(currentChapterIndex = index, currentSentenceIndex = 0, currentCharOffset = null)
                }
                // AUDIT_REACTIVITE_UX §5.2 — jusqu'à MAX_EMPTY_PAGE_LOOKAHEAD
                // pages ont pu être chargées avant de trouver celle-ci ;
                // preloadAdjacentChapters (appelé plus loin sur navigation
                // normale) ne les revoit pas dans ce chemin, donc éviction
                // explicite ici pour ne pas les retenir toutes.
                evictChapterContentOutsideWindow(index)
                return true
            }
            if (!skipAnyEmpty && _state.value.chapters.getOrNull(index)?.isImagePage() != true) break
        }
        evictChapterContentOutsideWindow(start)
        return false
    }

    /**
     * A.1 (Lot 15, Tâche 4.1) — délègue la lecture continue au
     * [PlaybackOrchestrator] (producteur/consommateur gapless). Le ViewModel
     * ne fait plus la synthèse ni la boucle : il résout le profil vocal et
     * passe la main. Le surlignage et l'auto-avance sont pilotés par l'état
     * de l'ordonnanceur (voir init).
     */
    private fun narratesAnotherBook(): Boolean {
        val narrated = playbackOrchestrator.narratedPublicationId
        return narrated != null && narrated != currentPublicationId
    }

    private fun narratesThisBook(): Boolean {
        val narrated = playbackOrchestrator.narratedPublicationId
        return narrated != null && narrated == currentPublicationId
    }

    private fun applyNarrationMetadata() {
        val metadata = narrationMetadata ?: return
        playbackOrchestrator.setMetadata(metadata.publicationId, metadata.title, metadata.author, metadata.coverUri)
    }

    /** Affiche la position et l'état de la narration en cours de ce livre, sans l'interrompre. */
    private fun joinOngoingNarration() {
        val position = playbackOrchestrator.narrationPosition.value
        syncDisplayToNarratedChapter(position.chapterIndex, position.sentenceIndex)
        val status = playbackOrchestrator.state.value
        val playing = status == PlaybackOrchestrator.PlaybackStatus.Playing ||
            status == PlaybackOrchestrator.PlaybackStatus.Buffering
        _state.value = _state.value.copy(
            isPlaying = playing,
        )
        if (playing) sessionTracker?.switchMode(DomainReadingMode.AUDIO)
    }

    private fun playCurrentSentence() {
        // Lancer la narration en détour vaut reprise de lecture à la position affichée.
        if (_state.value.navigationMode is NavigationMode.Detour) {
            dispatchNavigation(
                NavigationEvent.TtsStarted(ViewportPosition(_state.value.currentChapterIndex, _state.value.currentSentenceIndex)),
            )
        }
        // ADR-017 volet 2 — sur un PDF, la page courante peut ne porter aucun
        // texte (planche scannee, illustration pleine page). Depuis le
        // passage au parsing paresseux, `sentences` vide ne suffit PLUS a le
        // conclure : la page peut simplement ne pas encore etre chargee. Il
        // faut donc la charger avant de decider, ce qui suspend — d'ou le
        // detour par une coroutine, contrairement au reste de cette methode.
        //
        // Abandon silencieux si rien n'est narrable dans la fenetre exploree :
        // `errorMessage` n'est PAS une notification, il remplace tout l'ecran
        // de lecture par un `ErrorState` a deux boutons (ReaderScreen ~391).
        // Le cas « aucune page du livre n'a de texte » est deja traite en
        // amont — `ReaderUiState.supportsTts` masque les commandes TTS — donc
        // n'arrive ici qu'un livre dont une longue section est scannee.
        //
        // EPUB : meme detour quand le chapitre courant n'a pas de texte (couverture,
        // planche), ou le bouton restait sans effet.
        val isPdf = _state.value.publicationFormat == PublicationFormat.PDF
        if (isPdf || _state.value.currentChapter?.sentences?.isEmpty() == true) {
            viewModelScope.launch {
                if (advanceToFirstNarratablePage(skipAnyEmpty = isPdf)) startNarrationAtCurrentPosition()
            }
            return
        }
        startNarrationAtCurrentPosition()
    }

    /**
     * Demarre la narration a la position courante, celle-ci etant tenue pour
     * narrable — c'est a l'appelant de s'en etre assure (voir
     * [advanceToFirstNarratablePage] pour le PDF).
     */
    private fun startNarrationAtCurrentPosition() {
        val chapter = _state.value.currentChapter ?: return
        val sentences = chapter.sentences
        if (sentences.isEmpty()) return
        val publicationId = currentPublicationId ?: return

        // ───── Lot Sessions : bascule en mode TTS ─────
        sessionTracker?.switchMode(DomainReadingMode.AUDIO)
        // ───── Fin Lot Sessions ─────

        applyNarrationMetadata()
        _state.value = _state.value.copy(isPlaying = true, isNarrationPaused = false)
        val startFrom = _state.value.currentSentenceIndex

        // P2-b — donne à l'ordonnanceur de quoi enchaîner seul les chapitres
        // suivants, y compris si cet écran est détruit entre-temps. Reposé à
        // chaque lancement : la liste des chapitres peut avoir changé (contenu
        // Rich chargé paresseusement), et l'href reste stable, lui.
        playbackOrchestrator.setNarrationProgram(
            publicationId = publicationId,
            chapterHrefs = _state.value.chapters.map { it.href },
            skipEmptyChapters = _state.value.publicationFormat == PublicationFormat.PDF,
        )

        viewModelScope.launch {
            val prefs = preferencesRepository.get()
            val voiceProfile = resolveVoiceProfile(prefs).withBookLanguage(bookLanguage)
            // Avertit une fois par ouverture : le livre ne sera pas lu avec la bonne
            // phonétique (audit UX D44). Réutilise le message passager de la narration.
            // Edge coupée à distance : le lecteur sait pourquoi la voix change (ADR-024).
            val edgeStatus = if (voiceProfile.engine == TtsEngineId.EDGE_TTS && !edgeNoticeShown) {
                edgeServiceStatus.current()
            } else {
                EdgeServiceStatus.AVAILABLE
            }
            if (!edgeStatus.enabled) {
                edgeNoticeShown = true
                _state.value = _state.value.copy(
                    narrationError = edgeStatus.message?.let(UiText::Verbatim) ?: UiText(R.string.narration_online_voice_unavailable),
                )
            } else if (!languageWarningShown && voiceProfile.readsOtherLanguageThan(bookLanguage)) {
                languageWarningShown = true
                _state.value = _state.value.copy(
                    narrationError = UiText(R.string.narration_voice_other_language),
                )
            }
            playbackOrchestrator.play(
                sentences = sentences,
                voiceProfile = voiceProfile,
                startFrom = startFrom,
                publicationId = publicationId,
                chapterIndex = chapter.index,
                resourceHref = chapter.href,
            )
        }
    }

    /**
     * Charge la note ciblée par [fragment] dans [path] (ressource hors lecture linéaire) et
     * l'expose en fenêtre, un paragraphe par ligne (audit UX D15). Rien ne s'affiche si la
     * ressource ou l'ancre est introuvable.
     */
    private fun openFootnote(path: String, fragment: String) {
        val publicationId = currentPublicationId ?: return
        viewModelScope.launch {
            val text = listOf(path, "/$path").firstNotNullOfOrNull { candidate ->
                passageBlocks(publicationId, candidate, fragment).asPlainText()
            }
            if (text != null) _state.value = _state.value.copy(footnote = Footnote(text))
        }
    }

    /** Un titre ou un passage trop long n'est pas une note : le renvoi s'ouvre alors comme un lien ordinaire. */
    private fun openNote(intent: ReaderIntent.OpenNote) {
        val publicationId = currentPublicationId ?: return
        val href = _state.value.chapters.getOrNull(intent.chapterIndex)?.href ?: return
        val link = ReaderIntent.OpenLink(intent.chapterIndex, intent.fragment)
        viewModelScope.launch {
            val blocks = passageBlocks(publicationId, href, intent.fragment)
            val text = blocks.asPlainText()?.takeIf { blocks.none { block -> block is BookBlock.HeadingBlock } && it.length <= MAX_NOTE_LENGTH }
            if (text != null) _state.value = _state.value.copy(footnote = Footnote(text, link)) else onIntent(link)
        }
    }

    private suspend fun passageBlocks(publicationId: String, href: String, fragment: String): List<BookBlock> =
        try {
            (chapterParser.parseChapter(publicationId, href, fragment).content as? ChapterContent.Rich)?.blocks.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    private fun List<BookBlock>.asPlainText(): String? = mapNotNull { block ->
        when (block) {
            is BookBlock.ParagraphBlock -> block.richText.plainText
            is BookBlock.HeadingBlock -> block.richText.plainText
            else -> null
        }?.trim()?.takeIf { it.isNotEmpty() }
    }
        // Un numéro seul sur sa ligne n'apprend rien : le lecteur vient de le toucher.
        .let { lines -> lines.dropWhile { line -> line.none(Char::isLetter) }.ifEmpty { lines } }
        .joinToString("\n").ifEmpty { null }

    /**
     * Repli `delay()` du surlignage mot-à-mot (mécanique inchangée depuis le
     * Lot 14), déclenché uniquement quand la position réelle est invalide
     * (Lot 16, Tâche 2.2). Annule et remplace le job précédent.
     */
    private fun startWordHighlight(timestamps: List<WordTimestamp>) {
        highlightJob?.cancel()
        if (timestamps.isEmpty()) {
            _highlightedWordRange.value = null
            return
        }
        highlightJob = viewModelScope.launch {
            timestamps.forEach { wt ->
                _highlightedWordRange.value = wt.charOffset until (wt.charOffset + wt.word.length)
                delay((wt.endMs - wt.startMs).coerceAtLeast(0L))
            }
            _highlightedWordRange.value = null
        }
    }

    /**
     * Audit UX 2 : avant de lancer une narration, propose une fois la voix naturelle si elle
     * manque. La narration attend la réponse ([answerVoiceOffer]).
     */
    private fun requestNarration() {
        val offers = naturalVoiceOffer ?: return playCurrentSentence()
        viewModelScope.launch {
            val offer = offers.offerFor(ContentLanguage.ofBook(bookLanguage))
            if (offer == null) playCurrentSentence() else _state.value = _state.value.copy(voiceOffer = offer)
        }
    }

    private fun answerVoiceOffer(install: Boolean) {
        val offer = _state.value.voiceOffer ?: return
        _state.value = _state.value.copy(voiceOffer = null)
        viewModelScope.launch {
            naturalVoiceOffer?.answer(offer, install)
            playCurrentSentence()
        }
    }

    /**
     * Fin naturelle d'un chapitre (l'ordonnanceur passe Idle alors que la
     * lecture était engagée) : auto-avance au chapitre suivant et reprend,
     * ou s'arrête en fin de livre.
     */
    /**
     * P2-b — recale l'affichage sur le chapitre que l'ordonnanceur a enchaîné
     * de lui-même (auto-avance).
     *
     * Distinct de [navigateToChapter] sur trois points, et c'est toute la
     * différence : ne coupe pas la lecture (elle est déjà en cours sur le
     * chapitre cible), ne relance pas `playCurrentSentence` (ce serait rejouer
     * depuis le début ce que l'ordonnanceur joue déjà), et ne persiste pas la
     * position — pendant la narration, l'ordonnanceur en est le seul écrivain
     * (K3, chemins TTS et manuel jamais simultanés).
     */
    private fun syncDisplayToNarratedChapter(targetIndex: Int, sentenceIndex: Int) {
        if (targetIndex !in _state.value.chapters.indices) return
        _highlightedWordRange.value = null
        _state.value = _state.value.copy(
            currentChapterIndex = targetIndex,
            currentSentenceIndex = sentenceIndex,
            currentCharOffset = null,
        )
        loadChapterContentIfNeeded(targetIndex)
        preloadAdjacentChapters(targetIndex)
    }

    /**
     * Interrompt réellement la lecture en cours : arrête l'ordonnanceur
     * (le pipeline producteur/consommateur est annulé et la file du lecteur
     * vidée). `isPlaying` repasse à faux avant l'arrêt — l'état Idle qui
     * suit est un arrêt volontaire, pas une fin naturelle de chapitre.
     */
    private fun pausePlayback() {
        _highlightedWordRange.value = null
        _state.value = _state.value.copy(isPlaying = false)
        highlightJob?.cancel()
        // La narration d'un autre livre n'appartient pas à ce Lecteur : ses
        // navigations (position enregistrée, signet, chapitre) n'y touchent pas (D36).
        if (!narratesAnotherBook()) playbackOrchestrator.stop()

        // ───── Lot Sessions : retour en mode visuel ─────
        sessionTracker?.switchMode(DomainReadingMode.VISUAL)
        // ───── Fin Lot Sessions ─────
    }

    /**
     * Panneau TTS (Tâche B.3) — recule/avance d'une phrase dans le
     * chapitre courant. Reprend immédiatement la lecture sur la nouvelle
     * phrase si elle était déjà en cours ; sinon se contente de déplacer
     * la position (mêmes règles K3 que la navigation manuelle).
     */
    private fun skipSentence(delta: Int) {
        val chapter = _state.value.currentChapter ?: return
        val sentences = chapter.sentences
        if (sentences.isEmpty()) return
        val wasPlaying = _state.value.isPlaying
        pausePlayback()
        val newIndex = (_state.value.currentSentenceIndex + delta).coerceIn(0, sentences.lastIndex)
        _state.value = _state.value.copy(currentSentenceIndex = newIndex, currentCharOffset = null)
        dispatchNavigation(
            NavigationEvent.ExplicitNavigation(ViewportPosition(chapter.index, newIndex), ExplicitNavigationKind.SKIP_SENTENCE),
        )
        if (wasPlaying) playCurrentSentence()
    }

    /**
     * 3d.1 — écrit la vitesse sur le profil vocal actif (jamais sur
     * `UserPreferences`, voir doc du lot 3d tâche 3d.1). Si aucun profil
     * n'était actif (repli natif par défaut, jamais persisté), ce premier
     * réglage le persiste et l'active — sinon la vitesse choisie serait
     * perdue à la prochaine résolution (`resolveVoiceProfile` retomberait
     * sur le même repli non modifié).
     */
    private fun setTtsSpeed(speed: Float) {
        viewModelScope.launch {
            // Profil relu et réécrit sous verrou : deux réglages rapprochés ne
            // repartent pas du même profil (audit UX D67).
            val updated = voiceProfileMutex.withLock {
                val prefs = preferencesRepository.get()
                val profile = resolveVoiceProfile(prefs).copy(speed = speed)
                voiceProfileRepository.save(profile)
                val language = ContentLanguage.ofBook(bookLanguage)
                if (prefs.voiceProfileIdFor(language) != profile.id) {
                    preferencesRepository.update { it.withVoiceProfileId(language, profile.id) }
                }
                profile
            }
            _state.value = _state.value.copy(activeVoiceProfile = updated)
            restartNarrationWithNewProfile()
        }
    }

    /**
     * Audit UX A6 : l'ordonnanceur garde le profil reçu au lancement. Un
     * changement de vitesse ou de voix pendant la narration ne s'entendait
     * qu'après une pause et une reprise : la narration est relancée à la
     * phrase en cours, avec le profil enregistré.
     */
    private fun restartNarrationWithNewProfile() {
        if (!_state.value.isPlaying) return
        pausePlayback()
        playCurrentSentence()
    }


    /** 3d.2 — réglage global d'interligne, voir `ReaderUiState.lineHeightMultiplier`. */
    private fun setLineHeight(multiplier: Float) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(lineHeightMultiplier = multiplier) }
        }
    }

    /**
     * P4 — cran de marge latérale. Borné ici plutôt que laissé au `require()`
     * du domaine : un cran hors bornes venant de l'UI est un défaut de
     * l'appelant, pas une donnée utilisateur à faire planter l'app.
     */
    private fun setReaderMarginStep(step: Int) {
        val bounded = step.coerceIn(UserPreferences.MARGIN_STEP_RANGE)
        viewModelScope.launch {
            preferencesRepository.update { it.copy(readerMarginStep = bounded) }
        }
    }

    private fun setParagraphSpacingStep(step: Int) {
        val bounded = step.coerceIn(UserPreferences.PARAGRAPH_SPACING_STEP_RANGE)
        viewModelScope.launch {
            preferencesRepository.update { it.copy(paragraphSpacingStep = bounded) }
        }
    }

    private fun setLetterSpacing(em: Float) {
        val bounded = em.coerceIn(UserPreferences.LETTER_SPACING_RANGE)
        viewModelScope.launch {
            preferencesRepository.update { it.copy(letterSpacingEm = bounded) }
        }
    }

    private fun setFontWeightStep(step: Int) {
        val bounded = step.coerceIn(UserPreferences.FONT_WEIGHT_STEP_RANGE)
        viewModelScope.launch {
            preferencesRepository.update { it.copy(fontWeightStep = bounded) }
        }
    }

    private fun setReadingRulerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(readingRulerEnabled = enabled) }
        }
    }

    /** P4 — justification du texte (césure comprise, jamais l'une sans l'autre). */
    private fun setTextJustified(justified: Boolean) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(textJustified = justified) }
        }
    }

    /**
     * Correctif Lot 21 — sélecteur de police du panneau de réglages du
     * Lecteur (`ReaderSettingsPanel`). La police fait partie
     * d'`effectiveSettings` : sans le recalcul ci-dessous, la préférence
     * était persistée mais jamais appliquée au rendu (le collect
     * preferences n'émettant pas `effectiveSettings`), et le sélecteur
     * paraissait mort — le même recalcul que `setOverrides`, sans
     * toucher aux surcharges par publication.
     */
    private fun setFontFamily(fontFamily: FontFamily) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(fontFamily = fontFamily, customFontId = null) }
            val overrides = _state.value.currentOverrides
            val effectiveSettings = EffectiveReadingSettings.resolve(overrides, preferencesRepository.get())
            _state.value = _state.value.copy(effectiveSettings = effectiveSettings)
        }
    }

    private fun selectCustomFont(fontId: String) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(customFontId = fontId) }
        }
    }

    private fun importFont(uri: String) {
        viewModelScope.launch {
            importedFontRepository.importFromUri(uri)
                .onSuccess { font ->
                    preferencesRepository.update { it.copy(customFontId = font.id) }
                    _effects.send(ReaderEffect.FontImportMessage(UiText(R.string.appearance_font_imported, font.displayName)))
                }
                .onFailure {
                    _effects.send(ReaderEffect.FontImportMessage(UiText(R.string.appearance_font_import_error)))
                }
        }
    }

    private var dictionaryJob: Job? = null

    /** Place du mot affiché, gardée pour le chercher de nouveau une fois le dictionnaire proposé installé. */
    private var lookupOffset: Int? = null

    private fun lookUpWord(term: String, previousTerms: List<String>, charOffset: Int? = null) {
        val word = term.trim()
        if (word.isEmpty()) return
        dictionaryJob?.cancel()
        lookupOffset = charOffset
        // Relevé tout de suite : la page peut avoir tourné quand l'article arrive.
        val source = charOffset?.let(::vocabularySource)
        val forms = lookupForms(word, charOffset)
        _state.value = _state.value.copy(dictionaryLookup = DictionaryLookup(word, previousTerms = previousTerms))
        dictionaryJob = viewModelScope.launch {
            val entries = dictionaryRepository.lookup(forms, _state.value.declaredLanguage)
            val offer = missingDefinitions()
            _state.value = _state.value.copy(dictionaryLookup = _state.value.dictionaryLookup?.copy(entries = entries, offer = offer))
            val entry = entries.firstOrNull()
            if (entry != null && source != null) {
                vocabularyRepository.remember(source(entry.headword, entry.definitionExcerpt()))
            }
        }
    }

    /** Dictionnaire de définitions de la langue du livre, s'il existe et n'est pas installé. */
    private suspend fun missingDefinitions(): OnlineDictionary? {
        val language = _state.value.let { it.declaredLanguage ?: it.contentLanguage.code }
        val dictionary = dictionaryCatalog?.definitions()?.firstOrNull { it.sourceLanguage == language } ?: return null
        // Lu à la source : l'état peut ignorer encore celui qui vient de s'installer.
        return dictionary.takeUnless { it.isInstalledIn(dictionaryRepository.observe().first()) }
    }

    /** La majuscule d'un début de phrase ne dit pas un nom propre : le mot commun est essayé d'abord. */
    private fun lookupForms(word: String, charOffset: Int?): List<String> {
        val language = _state.value.contentLanguage
        val forms = dictionaryLookupForms(word, language)
        val opensSentence = charOffset != null && sentenceAt(charOffset)?.let { it.text.take(charOffset - it.startOffset).none(Char::isLetter) } == true
        return if (opensSentence) (dictionaryLookupForms(word.replaceFirstChar(Char::lowercaseChar), language) + forms).distinct() else forms
    }

    private fun rememberWord(term: String, charOffset: Int) {
        val source = vocabularySource(charOffset) ?: return
        val forms = lookupForms(term, charOffset).ifEmpty { return }
        val language = _state.value.contentLanguage
        viewModelScope.launch {
            val entry = dictionaryRepository.lookup(forms, _state.value.declaredLanguage).firstOrNull()
            val headword = entry?.headword ?: bareDictionaryWord(forms.first(), language)
            val definition = entry?.definitionExcerpt()
                // Le sens déjà connu du carnet n'est pas remplacé par rien.
                ?: vocabularyRepository.observe().first().firstOrNull { it.headword == headword }?.definition.orEmpty()
            vocabularyRepository.remember(source(headword, definition))
        }
    }

    private fun installOffered(dictionary: OnlineDictionary) {
        val install = installDictionary ?: return
        if (_dictionaryInstall.value.progress != null) return
        _dictionaryInstall.value = DictionaryInstall(progress = 0f)
        viewModelScope.launch {
            val outcome = install(dictionary) { progress -> _dictionaryInstall.value = DictionaryInstall(progress = progress) }
            _dictionaryInstall.value = DictionaryInstall(
                failure = when (outcome) {
                    DictionaryInstallOutcome.Installed -> null
                    DictionaryInstallOutcome.Unreachable -> UiText(R.string.dictionary_offer_unreachable)
                    DictionaryInstallOutcome.Failed -> UiText(R.string.dictionary_offer_failed)
                },
            )
            val shown = _state.value.dictionaryLookup
            if (outcome == DictionaryInstallOutcome.Installed && shown != null) lookUpWord(shown.term, shown.previousTerms, lookupOffset)
        }
    }

    private fun sentenceAt(charOffset: Int) = _state.value.currentChapter?.sentences?.firstOrNull { charOffset in it.startOffset until it.endOffset }

    /** Fabrique du mot à retenir (mot-vedette, sens), avec la phrase, le livre et la place où il est cherché. */
    private fun vocabularySource(charOffset: Int): ((String, String) -> VocabularyWord)? {
        val live = _state.value
        val chapter = live.currentChapter ?: return null
        val sentence = sentenceAt(charOffset)?.text?.trim()
        val locator = Locator(resourceHref = chapter.href, chapterIndex = live.currentChapterIndex, charOffset = charOffset)
        val publicationId = currentPublicationId
        return { headword, definition ->
            VocabularyWord(
                headword = headword,
                definition = definition,
                sentence = sentence,
                bookTitle = live.title,
                publicationId = publicationId,
                locator = locator,
                lookedUpAt = System.currentTimeMillis(),
            )
        }
    }

    private fun deleteImportedFont(fontId: String) {
        viewModelScope.launch {
            importedFontRepository.delete(fontId)
            if (_state.value.customFontId == fontId) {
                preferencesRepository.update { it.copy(customFontId = null) }
            }
        }
    }

    /** P4 — maintien de l'écran allumé, appliqué à la fenêtre par ReaderScreen. */
    private fun setKeepScreenOn(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(keepScreenOn = enabled) }
        }
    }

    /**
     * Lot 21, tâche 9 — vitesse d'auto-scroll visuel (0 = désactivé).
     * Bornée dans le domaine, comme setReaderMarginStep : un cran hors
     * bornes venant de l'UI est un défaut de l'appelant.
     */
    private fun setAutoScrollSpeed(speed: Int) {
        val bounded = speed.coerceIn(UserPreferences.AUTO_SCROLL_SPEED_RANGE)
        viewModelScope.launch {
            preferencesRepository.update { it.copy(autoScrollSpeed = bounded) }
        }
    }

    /** 3d.3 — réglage global de luminosité, voir `ReaderUiState.readerBrightness`. */
    private fun setReaderBrightness(value: Float?) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(readerBrightness = value) }
        }
    }

    /**
     * 3d.5 — programme l'échéance du rappel de repos oculaire. Un seul job
     * actif à la fois (même principe que `setSleepTimer`) : reprogrammer
     * annule tout délai en cours plutôt que d'en laisser deux coexister.
     */
    private fun scheduleEyeRestReminder(afterMinutes: Int) {
        eyeRestReminderJob?.cancel()
        eyeRestReminderJob = viewModelScope.launch {
            delay(afterMinutes * 60_000L)
            triggerEyeRestReminder()
        }
    }

    /**
     * 3d.5 — à l'échéance : affiche le popup et démarre le compte à rebours
     * de 60s.
     *
     * Audit UX A5 : le rappel ne coupe JAMAIS la narration. Avant, il mettait
     * le TTS en pause une minute toutes les heures, y compris téléphone
     * verrouillé, où l'utilisateur n'entendait qu'un silence sans rien voir.
     * Pendant une écoute, ou écran non visible, le rappel est simplement
     * reporté d'un intervalle complet : il vise la lecture des yeux, pas
     * l'écoute.
     */
    private fun triggerEyeRestReminder() {
        if (_state.value.isPlaying || !isInForeground) {
            viewModelScope.launch {
                val prefs = preferencesRepository.get()
                if (prefs.eyeRestReminderEnabled) scheduleEyeRestReminder(prefs.eyeRestReminderIntervalMinutes)
            }
            return
        }
        _state.value = _state.value.copy(
            isEyeRestReminderVisible = true,
            eyeRestReminderCountdownS = EYE_REST_REMINDER_COUNTDOWN_S,
        )
        eyeRestCountdownJob?.cancel()
        eyeRestCountdownJob = viewModelScope.launch {
            repeat(EYE_REST_REMINDER_COUNTDOWN_S) {
                delay(1_000L)
                _state.value = _state.value.copy(
                    eyeRestReminderCountdownS = (_state.value.eyeRestReminderCountdownS - 1).coerceAtLeast(0),
                )
            }
            // Countdown écoulé sans action explicite : équivalent à
            // "Reprendre" (le popup se referme, l'intervalle repart).
            resumeFromEyeRestReminder()
        }
    }

    /** 3d.5 — « Reprendre » (explicite ou countdown écoulé), voir `ReaderIntent.ResumeFromEyeRestReminder`. */
    private fun resumeFromEyeRestReminder() {
        eyeRestCountdownJob?.cancel()
        _state.value = _state.value.copy(isEyeRestReminderVisible = false)
        viewModelScope.launch {
            val prefs = preferencesRepository.get()
            if (prefs.eyeRestReminderEnabled) scheduleEyeRestReminder(prefs.eyeRestReminderIntervalMinutes)
        }
    }

    /** 3d.5 — « Reporter », voir `ReaderIntent.SnoozeEyeRestReminder`. */
    private fun snoozeEyeRestReminder() {
        eyeRestCountdownJob?.cancel()
        _state.value = _state.value.copy(isEyeRestReminderVisible = false)
        scheduleEyeRestReminder(EYE_REST_REMINDER_SNOOZE_MINUTES)
    }

    /** 3d.5 — réglage global, voir `ReaderUiState.eyeRestReminderEnabled`. */
    private fun setEyeRestReminderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(eyeRestReminderEnabled = enabled) }
            val prefs = preferencesRepository.get()
            if (enabled) {
                scheduleEyeRestReminder(prefs.eyeRestReminderIntervalMinutes)
            } else {
                eyeRestReminderJob?.cancel()
            }
        }
    }

    /** 3d.5 — réglage global, voir `ReaderUiState.eyeRestReminderIntervalMinutes`. */
    private fun setEyeRestReminderInterval(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(eyeRestReminderIntervalMinutes = minutes) }
            if (preferencesRepository.get().eyeRestReminderEnabled) scheduleEyeRestReminder(minutes)
        }
    }

    /**
     * A.2 — Nettoyage des ressources audio et du minuteur de sommeil
     * quand le ViewModel est détruit.
     *
     * P1-d — la narration en cours **survit** désormais à la destruction de
     * l'écran : quitter le Lecteur pour la bibliothèque ne coupe plus la voix,
     * puisque la session appartient au service foreground et à sa notification
     * (`AudioPlaybackService`), pas à cet écran. L'ordonnanceur est un
     * `@Singleton` : il garde son contexte de session (phrases, voix,
     * publication) et continue de persister la position lue.
     *
     * L'arrêt reste inconditionnel quand rien n'est engagé — sinon un segment
     * résiduel continuerait de jouer sans notification pour le contrôler, ce
     * que corrigeait la Tâche A.2 à l'origine.
     */
    override fun onCleared() {
        // `viewModelScope` est DÉJÀ fermé ici : depuis lifecycle 2.8,
        // `ViewModel.clear()` ferme ses closeables (dont ce scope) avant
        // d'appeler `onCleared()`. Toute écriture finale passe donc par
        // `applicationScope` — un `viewModelScope.launch` posé ici ne
        // s'exécuterait jamais (c'était le cas jusqu'ici, malgré le
        // commentaire qui affirmait le contraire).

        // ───── Lot Sessions : sauvegarde finale + arrêt timer ─────
        saveCurrentFragment(scope = applicationScope)
        checkpointJob?.cancel()
        // ───── Fin Lot Sessions ─────

        // Débounce de position encore en attente (SCROLL_PERSIST_DEBOUNCE_MS) :
        // fermer le livre juste après un défilement ou un geste PDF perdait
        // ce dernier déplacement, la reprise retombant sur la position
        // précédente (K3). Écrit immédiatement la position qu'il portait —
        // repérée par `pendingPosition`, jamais par l'état du job (déjà annulé).
        pendingPosition?.let { pending ->
            pendingPosition = null
            persistPosition(pending, scope = applicationScope)
        }

        super.onCleared()
        // Seule la narration de CE livre se poursuit sans l'écran ; celle d'un
        // autre livre n'est ni arrêtée ni rattachée à ce livre (audit UX D36).
        val anyNarration = playbackOrchestrator.isSessionEngaged()
        val sessionEngaged = narratesThisBook()
        if (!anyNarration) playbackOrchestrator.stop()
        scrollPersistJob?.cancel()
        eyeRestReminderJob?.cancel()
        eyeRestCountdownJob?.cancel()
        // Lot 12, tache 12.9 — libere les ressources natives PDFium du
        // renderer, jamais laisse au ramasse-miettes (decision actee 14).
        pageOffsetPersistJob?.cancel()
        fixedPageDocument?.close()
        fixedPageDocument = null
        // Plan v4 — libère le cache LRU du ChapterParser + ferme le resolver EPUB
        preloadScope?.coroutineContext[Job]?.cancel()
        // P2-b — sauf si la narration continue sans cet écran : l'ordonnanceur
        // parse lui-même le chapitre suivant à l'auto-avance, ce qui exige que
        // le cache ET le résolveur de ressources EPUB restent ouverts. Les
        // libérer ici couperait la narration au premier changement de chapitre,
        // avec une erreur de ressource introuvable au lieu d'un arrêt propre.
        // Ils sont alors libérés à la fermeture réelle de la session
        // (`PlaybackServiceLauncher`, quand `sessionState` retombe à IDLE).
        if (sessionEngaged) {
            // P2-b — cède le tracker au relais : l'écoute qui continue sans cet
            // écran doit rester comptabilisée. `saveCurrentFragment()` vient de
            // flusher, `lastFragmentSavedMs` borne donc correctement le premier
            // fragment que le relais posera.
            sessionTracker?.let {
                narrationSessionContinuation.continueTracking(it, lastFragmentSavedMs)
            }
            // Capture volontairement restreinte au parseur, au résolveur et à
            // l'identifiant : aucune référence à ce ViewModel, qui doit rester
            // collectable pendant que la narration se poursuit sans lui.
            val parser = chapterParser
            val resolver = epubResourceResolver
            val publicationId = currentPublicationId
            playbackOrchestrator.releaseOnSessionEnd {
                publicationId?.let { parser.invalidate(it) }
                resolver.close()
            }
        } else {
            currentPublicationId?.let { chapterParser.invalidate(it) }
            epubResourceResolver.close()
            // Le programme appartient au livre narré : jamais effacé par
            // la fermeture du Lecteur d'un autre livre.
            if (!anyNarration) playbackOrchestrator.clearNarrationProgram()
        }
    }

    // ═══════════════════════════════════════════════
    // Lot Sessions — checkpointing et persistance
    // ═══════════════════════════════════════════════

    /**
     * Appelé par [ReaderScreen] sur ON_STOP. Sauve un fragment
     * et met le tracker en pause — le temps en background ne doit
     * pas être comptabilisé comme du temps de lecture.
     */
    fun onAppBackground() {
        isInForeground = false
        saveCurrentFragment()
        // P1 (plan polissage Pareto) — ne pauser le tracker que si aucune
        // écoute TTS n'est active : le temps écoulé écran éteint pendant la
        // narration doit rester imputé à l'AUDIO, pas figé. Sinon l'écoute
        // en arrière-plan n'est jamais comptabilisée dans les statistiques.
        if (!_state.value.isPlaying) {
            sessionTracker?.pause()
        }
    }

    /**
     * Appelé par [ReaderScreen] sur ON_START. Reprend le tracker
     * dans le mode dicté par l'état TTS courant.
     */
    fun onAppForeground() {
        isInForeground = true
        val tracker = sessionTracker ?: return
        val mode = if (_state.value.isPlaying) DomainReadingMode.AUDIO else DomainReadingMode.VISUAL
        tracker.resume(mode)
    }

    /**
     * Annule le timer de checkpoint depuis un test JVM. `ViewModel.clear()`
     * et `onCleared()` sont respectivement `internal` et `protected` dans
     * androidx.lifecycle et donc inaccessibles depuis les classes de test
     * (ni sous-classes, ni même module externe) — ce timer étant
     * auto-récurrent (`while(true) { delay(...) }`), l'oublier annuler
     * ferait boucler indéfiniment le drain implicite de fin de `runTest`.
     */
    @VisibleForTesting
    internal fun cancelCheckpointTimerForTest() {
        checkpointJob?.cancel()
    }

    /**
     * Déclenche l'échéance du rappel de repos oculaire sans attendre son
     * délai. Pendant une narration, avancer l'horloge virtuelle laisserait
     * l'ordonnanceur (Dispatchers.IO, hors du planificateur de test) finir
     * ou non sa phrase : l'état `isPlaying` au moment de l'échéance ne
     * serait pas déterministe.
     */
    @VisibleForTesting
    internal fun triggerEyeRestReminderForTest() {
        triggerEyeRestReminder()
    }

    /**
     * Exposé pour les tests de [onAppBackground]/[onAppForeground] : le
     * tracker de session est privé, mais son état `paused` détermine si le
     * temps d'écoute en arrière-plan est comptabilisé ou figé. `true` par
     * défaut quand aucune publication n'est ouverte (rien à suivre).
     */
    @VisibleForTesting
    internal fun isSessionTrackerPausedForTest(): Boolean = sessionTracker?.isPaused ?: true

    /**
     * Mots crédités à la session en cours — exposé pour vérifier le comptage
     * sans attendre qu'un fragment soit persisté (il faut 5 s d'activité).
     */
    @VisibleForTesting
    internal fun sessionWordsReadForTest(): Int = sessionTracker?.wordsRead ?: 0

    /** Timer de checkpoint : sauve un fragment toutes les 5 minutes. */
    private fun startCheckpointTimer() {
        checkpointJob?.cancel()
        checkpointJob = viewModelScope.launch {
            while (true) {
                delay(CHECKPOINT_INTERVAL_MS)
                val t = sessionTracker ?: continue
                if (t.isPaused) continue
                val snapshot = t.snapshot()
                if (snapshot.totalMs < 5_000L) continue
                persistFragment(t.publicationId, snapshot)
                t.reset()
            }
        }
    }

    /** Flush + save d'un fragment sans pauser le tracker. */
    private fun saveCurrentFragment(scope: CoroutineScope = viewModelScope) {
        val t = sessionTracker ?: return
        val snapshot = t.snapshot()
        if (snapshot.totalMs < 5_000L) return
        persistFragment(t.publicationId, snapshot, scope)
        t.reset()
    }

    /**
     * Insère un fragment de session en base (Dispatchers.IO).
     * Chaque fragment est non-chevauchant : [lastFragmentSavedMs]
     * avance à chaque sauvegarde.
     *
     * Bornes et publication capturées AVANT le lancement : lues dans la
     * coroutine, `lastFragmentSavedMs` pouvait déjà avoir avancé (fragment
     * suivant) et `sessionTracker` être cédé au relais de narration.
     *
     * @param scope `applicationScope` depuis `onCleared` (voir
     *   [persistPosition]).
     */
    private fun persistFragment(publicationId: String, snapshot: TrackerSnapshot, scope: CoroutineScope = viewModelScope) {
        val fragmentEnd = System.currentTimeMillis()
        val fragmentStart = snapshot.startedAt(endMs = fragmentEnd, previousEndMs = lastFragmentSavedMs)
        lastFragmentSavedMs = fragmentEnd
        scope.launch(Dispatchers.IO) {
            readingSessionRepository.insert(
                ReadingSession(
                    id = java.util.UUID.randomUUID().toString(),
                    publicationId = publicationId,
                    startedAt = fragmentStart,
                    endedAt = fragmentEnd,
                    mode = if (snapshot.ttsMs >= snapshot.visualMs) DomainReadingMode.AUDIO
                    else DomainReadingMode.VISUAL,
                    sentencesRead = snapshot.sentences,
                    wordsRead = snapshot.words,
                    visualWordsRead = snapshot.visualWords,
                    visualDurationMs = snapshot.visualMs,
                    ttsDurationMs = snapshot.ttsMs,
                )
            )
        }
    }

    /**
     * SEULE correspondance préférences globales → état du Lecteur, appliquée
     * à l'observation des préférences ET à l'ouverture d'un livre.
     *
     * Bug réel trouvé sur appareil : `openPublication` reconstruisait l'état
     * avec sa propre liste, qui ne reprenait que 4 des 11 préférences. Les
     * autres (réduction des animations, réglette, luminosité, défilement
     * automatique, repos oculaire, couleurs récentes) revenaient à leur
     * valeur par défaut jusqu'à la prochaine modification d'une préférence.
     * Une préférence ajoutée ici vaut pour les deux chemins.
     */
    private fun ReaderUiState.withGlobalPreferences(preferences: UserPreferences): ReaderUiState = copy(
        isReadingRulerEnabled = preferences.readingRulerEnabled,
        volumeKeysTurnPages = preferences.volumeKeysTurnPages,
        pageTapZones = preferences.pageTapZones,
        brightnessSwipeEnabled = preferences.brightnessSwipeEnabled,
        readerOrientation = preferences.readerOrientation,
        statusLineShowsClock = preferences.statusLineShowsClock,
        statusLineShowsBattery = preferences.statusLineShowsBattery,
        lineHeightMultiplier = preferences.lineHeightMultiplier,
        readerMarginStep = preferences.readerMarginStep,
        paragraphSpacingStep = preferences.paragraphSpacingStep,
        letterSpacingEm = preferences.letterSpacingEm,
        fontWeightStep = preferences.fontWeightStep,
        readingThemeFollowsSystem = preferences.readingThemeFollowsSystem,
        customFontId = preferences.customFontId,
        isTextJustified = preferences.textJustified,
        keepScreenOn = preferences.keepScreenOn,
        readerBrightness = preferences.readerBrightness,
        eyeRestReminderEnabled = preferences.eyeRestReminderEnabled,
        eyeRestReminderIntervalMinutes = preferences.eyeRestReminderIntervalMinutes,
        reduceMotion = preferences.reduceMotion,
        autoScrollSpeed = preferences.autoScrollSpeed,
        recentAnnotationColors = preferences.recentAnnotationColors,
        dictionaryChoices = preferences.dictionaryChoices,
        assistantApp = preferences.assistantApp,
    )

    companion object {
        /** Clé du [SavedStateHandle] : cible de la route déjà appliquée (lot Détour). */
        internal const val KEY_ROUTE_TARGET_APPLIED = "reader.routeTargetApplied"

        /** Intervalle de checkpoint : 5 minutes. */
        private const val CHECKPOINT_INTERVAL_MS = 5 * 60 * 1000L

        /** Pages sans texte tolerees avant de renoncer a narrer un PDF. */
        private const val MAX_EMPTY_PAGE_LOOKAHEAD = 20

        /**
         * Lot 21, tâche 5 — longueur max du titre lisible d'un signet
         * (début de la phrase), affiché en gras dans `BookmarkPanel`.
         */
        private const val BOOKMARK_TITLE_MAX_CHARS = 60
    }
}

/** Tâche 3c.1 — au changement de phrase visible, pas à chaque pixel défilé. */
private const val SCROLL_PERSIST_DEBOUNCE_MS = 400L

/** Attente maximale du contenu d'un chapitre où l'on vient d'entrer, pour y écrire la position. */
private const val CHAPTER_LOAD_WAIT_MS = 10_000L

/** Lot 4, tâche 4.7 — sortie de secours si la mise en page n'aboutit jamais. */
private const val PENDING_HIGHLIGHT_TIMEOUT_MS = 8_000L

/** Lot 4, tâche 4.7 — durée d'affichage du flash avant effacement automatique. */
private const val FLASH_HIGHLIGHT_DURATION_MS = 2_500L

/** 3d.5 — snooze court du popup de repos oculaire, distinct de l'intervalle configuré. */
private const val EYE_REST_REMINDER_SNOOZE_MINUTES = 10

/** Au-delà, le renvoi mène à un passage du livre, pas à une note. */
private const val MAX_NOTE_LENGTH = 4_000

/**
 * Correctif Lot 21 — coupe [maxLength] caractères en ajoutant une
 * ellipse `…` quand [this] est réellement tronqué, plutôt qu'une coupure
 * brute en plein mot indiscernable d'un texte court.
 */
private fun String.truncateWithEllipsis(maxLength: Int): String =
    if (length <= maxLength) this else take((maxLength - 1).coerceAtLeast(0)) + "…"

