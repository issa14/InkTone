package com.inktone.feature.reader

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.voiceProfileIdFor
import com.inktone.domain.repository.profileFor
import android.util.Log
import com.inktone.core.ui.UiText
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.Publication
import com.inktone.domain.model.progressionAt
import com.inktone.domain.service.NarrationProgress
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.SleepTimerState
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.AudioPlayer
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.service.PlaybackMetadata
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.ShakeGesture
import com.inktone.domain.service.PlaybackSessionState
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.service.TtsSegmentCache
import com.inktone.domain.service.cacheIdentity
import com.inktone.domain.service.WordTimestamp
import com.inktone.domain.service.sha256Hex
import com.inktone.domain.service.ttsCacheKey
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PronunciationRuleRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.VoiceProfileRepository
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import com.inktone.domain.valueobject.LocatorText

/**
 * Ordonnanceur de lecture gapless (Lot 15, ADR-025) — **borné**, sans preWarm
 * ni seuils d'erreur adaptatifs. Il ne connaît que les contrats domaine
 * [TtsEngine] et [AudioPlayer] — jamais `AudioTrack`, jamais un moteur concret.
 *
 * Depuis P1/P2 (plan polissage Pareto) il porte aussi la **session** :
 * métadonnées, programme de narration, auto-avance de chapitre et minuteur de
 * sommeil. Ces éléments vivaient dans le `ReaderViewModel` et mouraient donc
 * avec l'écran de lecture, alors qu'ils décrivent une écoute qui lui survit.
 * Le focus audio reste hors d'ici : c'est de l'I/O Android, porté par
 * `AudioFocusController` (infrastructure).
 *
 * Architecture producteur/consommateur :
 * - **Producteur** : synthétise les phrases dans l'ordre, avec un [Channel]
 *   borné à [LOOKAHEAD] (la synthèse de la phrase n+2 chevauche ainsi la
 *   lecture de la phrase n, sans courir plus loin que nécessaire). Un timeout
 *   de synthèse **unique** pour tous les moteurs ; en cas d'échec, un silence
 *   court est injecté et la lecture poursuit.
 * - **Consommateur** : enfile chaque [AudioSegment] + son silence ponctué dans
 *   le lecteur, appelle `play()` au premier, puis **pace** l'avancement de
 *   l'index de phrase à la vitesse de lecture (durées cumulées) — c'est ce qui
 *   déclenche le surlignage côté ViewModel, sans flux de position (LOT 16).
 *
 * [playGeneration] (AtomicLong) invalide les coroutines d'une génération
 * précédente : toute relance (ou arrêt, Tâche 3.2) fait sortir proprement le
 * producteur et le consommateur de l'ancienne génération — jamais deux
 * pipelines en concurrence.
 */
@Singleton
class PlaybackOrchestrator @Inject constructor(
    private val ttsEngine: TtsEngine,
    private val audioPlayer: AudioPlayer,
    private val updateReadingState: UpdateReadingStateUseCase,
    private val getReadingState: GetReadingStateUseCase,
    private val chapterParser: ChapterParser,
    // Démarrage à froid depuis la Bibliothèque ([startNarration]) : lancer une
    // narration sans écran Lecteur exige de résoudre soi-même la publication,
    // son spine, sa position de reprise et sa voix — le Lecteur ne peut plus
    // les apporter, puisqu'il n'est pas ouvert.
    private val publicationRepository: PublicationRepository,
    private val publicationParser: PublicationParser,
    private val preferencesRepository: PreferencesRepository,
    private val voiceProfileRepository: VoiceProfileRepository,
    private val ttsSegmentCache: TtsSegmentCache,
    private val pronunciationRuleRepository: PronunciationRuleRepository,
    private val shakeGesture: ShakeGesture = ShakeGesture.None,
) : PlaybackSession {

    /**
     * Programme de narration (P2-b) : la suite ordonnée des chapitres du livre
     * narré, **par href** et non par contenu.
     *
     * C'est ce qui permet à l'auto-avance de chapitre de survivre à la
     * destruction de l'écran Lecteur : l'ordonnanceur n'a plus besoin qu'on lui
     * apporte les phrases du chapitre suivant, il les obtient lui-même de
     * [ChapterParser] (qui cache déjà le résultat). Auparavant, la chaîne
     * complète passait par le ViewModel — quitter le Lecteur arrêtait donc la
     * narration à la fin du chapitre en cours.
     *
     * On ne retient volontairement pas les phrases ici : un livre entier de
     * phrases en mémoire, pour un seul chapitre utile à la fois, dupliquerait
     * l'état déjà porté par l'écran et deviendrait périmé au moindre
     * rechargement.
     *
     * Le PDF passe par le même chemin depuis le 2026-08-26
     * ([PdfChapterParser]) : une page `page-N` se recharge comme un chapitre
     * EPUB, il n'y a donc rien de particulier à retenir ici pour ce format.
     */
    data class NarrationProgram(
        val publicationId: String,
        /** Hrefs des chapitres, **dans l'ordre du spine** : la position dans la liste EST l'index de chapitre. */
        val chapterHrefs: List<String>,
        /**
         * Un chapitre sans phrase interrompt-il la narration, ou se saute-t-il ?
         *
         * Faux pour l'EPUB : un chapitre vide sans image y signale un échec
         * de parsing, et sauter par-dessus ferait perdre du texte à l'auditeur
         * sans qu'il le sache ; une page d'image s'y traverse
         * ([isImagePage]). Vrai pour le PDF, où une page sans texte est une
         * planche ou une illustration — parfaitement normale, et sans rien
         * à narrer (ADR-017 volet 2).
         */
        val skipEmptyChapters: Boolean = false,
    )

    /** État de lecture exposé à la couche présentation. */
    sealed interface PlaybackStatus {
        data object Idle : PlaybackStatus
        data object Buffering : PlaybackStatus
        data object Playing : PlaybackStatus
        data object Paused : PlaybackStatus
        data class Error(val message: UiText) : PlaybackStatus
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow<PlaybackStatus>(PlaybackStatus.Idle)
    val state: StateFlow<PlaybackStatus> = _state.asStateFlow()

    /** Index de la phrase en cours de lecture (surlignage, progression). */
    private val _currentSentenceIndex = MutableStateFlow(0)
    override val currentSentenceIndex: StateFlow<Int> = _currentSentenceIndex.asStateFlow()

    /**
     * Index du chapitre en cours de narration (P2-b).
     *
     * Émis par l'ordonnanceur, **suivi** par l'écran Lecteur — et non l'inverse.
     * C'est le renversement qu'impose une session qui survit à l'écran : quand
     * l'auto-avance change de chapitre alors que le Lecteur est détruit, ce flux
     * porte la vérité, et l'écran s'y recale s'il revient.
     */
    private val _currentChapterIndex = MutableStateFlow(0)
    val currentChapterIndex: StateFlow<Int> = _currentChapterIndex.asStateFlow()

    /**
     * Position narrée — chapitre ET phrase — publiée d'UN SEUL bloc. C'est le
     * flux que l'écran Lecteur doit suivre, jamais les deux flux séparés
     * ci-dessus.
     *
     * Bug réel corrigé : au passage d'un chapitre, [play] publiait la phrase 0
     * PUIS le nouveau chapitre sur deux flux distincts, que le Lecteur
     * collectait dans deux coroutines distinctes. Entre les deux, son état
     * valait « ancien chapitre, phrase 0 » : la progression reculait au début
     * du chapitre qui venait de finir, puis bondissait au suivant (et le
     * mode paginé revenait une image sur la page 1 de l'ancien chapitre).
     */
    private val _narrationPosition = MutableStateFlow(NarrationPosition(chapterIndex = 0, sentenceIndex = 0))
    val narrationPosition: StateFlow<NarrationPosition> = _narrationPosition.asStateFlow()

    /** Seul point d'écriture de la position narrée : les trois flux restent toujours cohérents. */
    private fun publishPosition(chapterIndex: Int, sentenceIndex: Int) {
        _narrationPosition.value = NarrationPosition(chapterIndex, sentenceIndex)
        _currentChapterIndex.value = chapterIndex
        _currentSentenceIndex.value = sentenceIndex
        refreshNarrationProgress()
    }

    /** Livre narré, relu à chaque [setMetadata] : son sommaire et ses longueurs situent la position. */
    @Volatile private var narratedPublication: Publication? = null

    private val narrationPace = NarrationPace()
    private val _chapterRemainingMs = MutableStateFlow<Long?>(null)

    /**
     * Temps d'écoute restant dans le chapitre narré, depuis la phrase en cours, au rythme mesuré
     * de la voix ([NarrationPace]) ; `null` tant que ce rythme n'est pas connu.
     */
    val chapterRemainingMs: StateFlow<Long?> = _chapterRemainingMs.asStateFlow()

    private val _narrationProgress = MutableStateFlow<NarrationProgress?>(null)
    override val narrationProgress: StateFlow<NarrationProgress?> = _narrationProgress.asStateFlow()

    private fun refreshNarrationProgress() {
        val publication = narratedPublication?.takeIf { it.id == _metadata.value.publicationId } ?: return
        val position = _narrationPosition.value
        // Seule la session du chapitre narré situe la phrase dans son fichier.
        val ctx = session?.takeIf {
            it.chapterIndex == position.chapterIndex && it.publicationId == publication.id && it.resourceHref.isNotBlank()
        } ?: return
        val locator = Locator(
            resourceHref = ctx.resourceHref,
            chapterIndex = position.chapterIndex,
            charOffset = ctx.sentences.getOrNull(position.sentenceIndex)?.startOffset ?: 0,
        )
        val isPdf = publication.format == PublicationFormat.PDF
        _narrationProgress.value = NarrationProgress(
            chapterTitle = if (isPdf) null else publication.chapterHeadings?.titleAt(locator),
            chapterIndex = position.chapterIndex,
            isFixedPage = isPdf,
            progression = publication.progressionAt(locator),
        )
    }

    /**
     * Mots des phrases **effectivement prononcées jusqu'au bout**, émis une
     * phrase à la fois (Chantier statistiques V1).
     *
     * Émis ici et non depuis le Lecteur parce que l'ordonnanceur est le seul à
     * survivre à la destruction de l'écran : une heure d'écoute écran éteint
     * doit compter comme le reste. Le propriétaire courant du tracker de
     * session — `ReaderViewModel` ou `NarrationSessionContinuation`, jamais les
     * deux — collecte ce flux et le reporte au tracker.
     *
     * Une phrase n'est comptée qu'après avoir été jouée entièrement : une
     * narration coupée en plein milieu ne crédite pas la phrase en cours.
     */
    private val _narratedSentenceWords = MutableSharedFlow<Int>(extraBufferCapacity = 64)
    override val narratedSentenceWords: SharedFlow<Int> = _narratedSentenceWords.asSharedFlow()

    /** Timestamps mot-à-mot de la phrase courante — consommés par le surlignage. */
    private val _currentWordTimestamps = MutableStateFlow<List<WordTimestamp>>(emptyList())
    val currentWordTimestamps: StateFlow<List<WordTimestamp>> = _currentWordTimestamps.asStateFlow()

    /**
     * Intervalle de caractères du mot courant, déduit de la position jouée
     * (Lot 16, Tâche 2.1). `null` hors des bornes de tout mot ou quand la
     * position est invalide — le consommateur (ReaderViewModel) retombe alors
     * sur son repli `delay()`.
     */
    private val _currentWordRange = MutableStateFlow<IntRange?>(null)
    val currentWordRange: StateFlow<IntRange?> = _currentWordRange.asStateFlow()

    /**
     * Vrai quand [AudioPlayer.playbackPosition] est valide. Reflète le flux du
     * lecteur : faux avant le premier échantillon, vrai pendant la lecture,
     * faux à l'arrêt. Consommé par le ReaderViewModel pour choisir entre le
     * surlignage par position et le repli `delay()`.
     */
    private val _positionValid = MutableStateFlow(false)
    val positionValid: StateFlow<Boolean> = _positionValid.asStateFlow()

    /**
     * Fin **naturelle** du chapitre : la dernière phrase a été jouée jusqu'au
     * bout (P1-c/d).
     *
     * Signal dédié, et non plus l'heuristique « `Idle` alors que la lecture
     * était engagée » : cette dernière confondait la fin d'un chapitre avec
     * tout arrêt survenant en cours de lecture — notamment une pause demandée
     * pendant la synthèse (`Buffering`), qui passe par `stop()`. Depuis la
     * notification média, mettre en pause au mauvais instant faisait ainsi
     * sauter un chapitre. Ici, l'émission n'a qu'une seule cause possible.
     */
    private val _chapterCompleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val chapterCompleted: SharedFlow<Unit> = _chapterCompleted.asSharedFlow()

    /** Métadonnées du livre narré (titre/auteur) — posées par le Lecteur, lues par la notification. */
    private val _metadata = MutableStateFlow(PlaybackMetadata())
    override val metadata: StateFlow<PlaybackMetadata> = _metadata.asStateFlow()

    /**
     * Vrai quand l'audio est engagé (buffering ou lecture réelle). Dérivé de
     * [state] — jamais un second drapeau maintenu à la main (source classique
     * de désynchronisation entre l'écran et la notification).
     */
    override val isPlaying: StateFlow<Boolean> = _state
        .map { it == PlaybackStatus.Playing || it == PlaybackStatus.Buffering }
        .stateIn(scope, SharingStarted.Eagerly, false)

    /**
     * État de vie complet de la session (contrat [PlaybackSession]) — miroir
     * domaine du [PlaybackStatus] interne, pour que la notification puisse
     * distinguer une pause réelle (`PAUSED`) d'un arrêt (`IDLE`).
     */
    override val sessionState: StateFlow<PlaybackSessionState> = _state
        .map { it.toSessionState() }
        .stateIn(scope, SharingStarted.Eagerly, PlaybackSessionState.IDLE)

    /**
     * Contexte de la dernière session démarrée (phrases, voix, publication),
     * retenu pour que la notification puisse reprendre/sauter une phrase sans
     * repasser par le Lecteur. `null` tant qu'aucune lecture n'a été lancée.
     */
    private var session: SessionContext? = null

    /**
     * Programme de narration courant (P2-b). `null` tant que le Lecteur n'en a
     * pas posé : l'auto-avance est alors inactive et la narration s'arrête en
     * fin de chapitre, comportement d'avant ce palier.
     */
    private var program: NarrationProgram? = null

    private val playGeneration = AtomicLong(0)
    private var playbackJob: Job? = null
    private var wordTrackingJob: Job? = null

    /**
     * Libération différée des ressources de lecture (P2-b), posée par le
     * Lecteur quand il se ferme alors qu'une narration continue sans lui.
     *
     * Ne capture que des objets de session (résolveur EPUB, parseur,
     * identifiant de publication) — jamais le ViewModel, qui doit rester
     * collectable.
     */
    private var pendingSessionRelease: (() -> Unit)? = null

    init {
        // Miroir de la validité de la position du lecteur, sans verrou ni
        // contention (simple collecte d'un StateFlow) — c'est le signal qui
        // fait basculer le ReaderViewModel vers le repli `delay()`.
        scope.launch {
            audioPlayer.playbackPosition.collect { position ->
                _positionValid.value = position.valid
            }
        }

        // P2-b — fin RÉELLE de la narration : libère les ressources que le
        // Lecteur nous a laissées. `collectLatest` fait tout le travail
        // délicat : l'`Idle` transitoire d'une auto-avance de chapitre annule
        // le délai dès que l'état repasse à `Buffering`, si bien qu'un seul
        // point couvre tous les chemins de fin (arrêt depuis la notification,
        // fin du livre, chapitre illisible) sans distinguer l'arrêt volontaire
        // du `stop()` interne que `play()` déclenche à chaque relance.
        scope.launch {
            state.collectLatest { status ->
                if (status is PlaybackStatus.Idle || status is PlaybackStatus.Error) {
                    delay(SESSION_RELEASE_DEBOUNCE_MS)
                    runPendingSessionRelease()
                }
            }
        }
    }

    /**
     * Enregistre la libération à exécuter quand la narration s'arrêtera pour de
     * bon. Remplace toute libération déjà en attente (une seule session à la
     * fois) ; `null` l'annule — cas d'un Lecteur rouvert sur le même livre, qui
     * reprend la propriété de ses ressources.
     */
    fun releaseOnSessionEnd(release: (() -> Unit)?) {
        pendingSessionRelease = release
    }

    private fun runPendingSessionRelease() {
        val release = pendingSessionRelease ?: return
        pendingSessionRelease = null
        program = null
        release()
    }

    /** Sérialise pause/resume/stop (appelés depuis UI, MediaSession, etc.). */
    private val stateLock = ReentrantLock()

    /**
     * Lance la lecture gapless à partir de [startFrom]. Requiert `startFrom`
     * dans les bornes de [sentences] (garanti par l'appelant).
     */
    fun play(
        sentences: List<Sentence>,
        voiceProfile: VoiceProfile,
        startFrom: Int,
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
    ) = startPlayback(sentences, voiceProfile, startFrom, publicationId, chapterIndex, resourceHref, refreshVoice = false)

    /**
     * Relance sans appelant pour fournir la voix (reprise, saut, chapitre suivant) : la voix
     * enregistrée est relue, sinon un choix fait aux Réglages ne s'entendait qu'au lancement suivant.
     */
    private fun replay(
        ctx: SessionContext,
        startFrom: Int,
        sentences: List<Sentence> = ctx.sentences,
        chapterIndex: Int = ctx.chapterIndex,
        resourceHref: String = ctx.resourceHref,
    ) = startPlayback(sentences, ctx.voiceProfile, startFrom, ctx.publicationId, chapterIndex, resourceHref, refreshVoice = true)

    private fun startPlayback(
        sentences: List<Sentence>,
        voiceProfile: VoiceProfile,
        startFrom: Int,
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
        refreshVoice: Boolean,
    ) {
        if (sentences.isEmpty()) return
        session = SessionContext(sentences, voiceProfile, publicationId, chapterIndex, resourceHref)
        stop()
        consecutiveSynthesisFailures.set(0)
        ttsEngine.onNarrationBoundary()
        val generation = playGeneration.incrementAndGet()
        _chapterRemainingMs.value = null
        publishPosition(chapterIndex = chapterIndex, sentenceIndex = startFrom)
        _state.value = PlaybackStatus.Buffering
        playbackJob = scope.launch {
            val voice = if (refreshVoice) storedVoiceProfile(publicationId) ?: voiceProfile else voiceProfile
            if (voice != voiceProfile && isCurrent(generation)) session = session?.copy(voiceProfile = voice)
            run(generation, sentences, voice, startFrom, publicationId, chapterIndex, resourceHref)
        }
    }

    /** Profil vocal enregistré pour la langue du livre, adapté à elle ; `null` si aucun n'est enregistré. */
    private suspend fun storedVoiceProfile(publicationId: String): VoiceProfile? {
        val bookLanguage = publicationRepository.getById(publicationId)?.language
        val stored = preferencesRepository.get().voiceProfileIdFor(ContentLanguage.ofBook(bookLanguage))
            ?.let { voiceProfileRepository.getById(it) }
            ?: return null
        return stored.withBookLanguage(bookLanguage)
    }

    /** Suspend la lecture sans vider la file ni perdre la position. */
    override fun pause() {
        if (_state.value == PlaybackStatus.Buffering) {
            pauseDiscardingPipeline()
            return
        }
        stateLock.lock()
        try {
            if (_state.value != PlaybackStatus.Playing) return
            _state.value = PlaybackStatus.Paused
            pausedSinceNanos = System.nanoTime()
            audioPlayer.pause()
        } finally {
            stateLock.unlock()
        }
    }

    /** Reprend la lecture après [pause]. */
    override fun resume() {
        if (_state.value == PlaybackStatus.Paused && resumeFromCurrentSentence) {
            resumeFromCurrentSentence = false
            restart()
            return
        }
        stateLock.lock()
        try {
            if (_state.value != PlaybackStatus.Paused) return
            _state.value = PlaybackStatus.Playing
            val since = pausedSinceNanos
            if (since != 0L) pausedNanosTotal += System.nanoTime() - since
            pausedSinceNanos = 0L
            audioPlayer.resume()
        } finally {
            stateLock.unlock()
        }
    }

    override fun pauseForOtherAudio() {
        if (isSessionEngaged()) pauseDiscardingPipeline()
    }

    /** Arrête la lecture, vide la file du lecteur et invalide la génération courante. */
    override fun stop() {
        stateLock.lock()
        try {
            pausedNanosTotal = 0L
            pausedSinceNanos = 0L
            resumeFromCurrentSentence = false
            playGeneration.incrementAndGet()
            playbackJob?.cancel()
            playbackJob = null
            wordTrackingJob?.cancel()
            wordTrackingJob = null
            audioPlayer.stop()
            _currentWordRange.value = null
            _positionValid.value = false
            _state.value = PlaybackStatus.Idle
        } finally {
            stateLock.unlock()
        }
    }

    /**
     * Vrai quand une session de lecture est engagée — en cours, en synthèse,
     * ou en pause réelle (P1-d).
     *
     * Lit l'état interne [_state] et non le flux dérivé [sessionState] : ce
     * dernier est un `stateIn` alimenté par une coroutine, donc périmé d'un
     * tick après une mutation. Pour une décision immédiate (« faut-il couper
     * la voix en détruisant l'écran ? »), seule la source directe convient.
     *
     * Une pause compte comme engagée : la notification est toujours affichée
     * et propose la reprise, la couper serait un arrêt déguisé.
     */
    fun isSessionEngaged(): Boolean = when (_state.value) {
        PlaybackStatus.Playing, PlaybackStatus.Buffering, PlaybackStatus.Paused -> true
        PlaybackStatus.Idle, is PlaybackStatus.Error -> false
    }

    /**
     * Livre de la session engagée ([isSessionEngaged]), `null` sinon. Un
     * Lecteur ouvert sur un autre livre doit ignorer cette narration (audit
     * UX D36).
     */
    val narratedPublicationId: String?
        get() = if (isSessionEngaged()) session?.publicationId else null

    // ── Minuteur de sommeil (P2-b, écart 4 de P1) ──────────────────────

    private val _sleepTimer = MutableStateFlow<SleepTimerState?>(null)
    override val sleepTimer: StateFlow<SleepTimerState?> = _sleepTimer.asStateFlow()

    // Réarmé aussi depuis le minuteur lui-même (secousse), sur un autre fil que l'écran.
    @Volatile private var sleepTimerJob: Job? = null

    /**
     * Arme le minuteur de sommeil, ou l'annule si [minutes] est `null`.
     *
     * Vit ici plutôt que dans le Lecteur (où il était jusqu'à ce palier) parce
     * que s'endormir en écoutant est exactement le cas où l'écran de lecture
     * n'existe plus : un minuteur attaché à l'écran laissait la narration
     * tourner toute la nuit dès qu'on quittait le Lecteur.
     *
     * Décompte à la seconde plutôt qu'un unique `delay` : la notification doit
     * pouvoir afficher le temps restant, ce qu'une simple attente ne permet
     * pas. À l'expiration, `stop()` — jamais une simple mise à faux d'un
     * drapeau, qui laisserait la phrase en cours finir de jouer.
     */
    @Synchronized
    override fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes == null || minutes <= 0) {
            _sleepTimer.value = null
            return
        }
        val totalMs = minutes * 60_000L
        _sleepTimer.value = SleepTimerState(remainingMs = totalMs, totalMs = totalMs)
        // Décompte sur l'horloge : retrancher un pas fixe à chaque `delay`
        // allongeait la durée réelle de tout retard de réveil (audit UX D37).
        val deadlineNanos = System.nanoTime() + totalMs * 1_000_000L
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            var shakeWatch: Job? = null
            try {
                while (remaining > 0) {
                    // Pas fin pendant le fondu : une marche par seconde s'entendrait.
                    delay(if (remaining <= SLEEP_TIMER_FADE_MS) SLEEP_TIMER_FADE_TICK_MS else SLEEP_TIMER_TICK_MS)
                    remaining = ((deadlineNanos - System.nanoTime()) / 1_000_000L).coerceIn(0L, totalMs)
                    val fading = remaining <= SLEEP_TIMER_FADE_MS
                    _sleepTimer.value = SleepTimerState(remainingMs = remaining, totalMs = totalMs, isFading = fading)
                    if (fading) {
                        audioPlayer.setVolume(sleepFadeVolume(remaining))
                        // Le capteur n'est écouté que pendant le fondu : pas de coût le reste du temps.
                        if (shakeWatch == null) {
                            shakeWatch = launch {
                                // Sans capteur, le flux finit sans secousse : le minuteur suit son cours.
                                shakeGesture.shakes().firstOrNull() ?: return@launch
                                shakeGesture.confirm()
                                setSleepTimer(minutes)
                            }
                        }
                    }
                }
                _sleepTimer.value = null
                stop()
            } finally {
                shakeWatch?.cancel()
                audioPlayer.setVolume(1f)
            }
        }
    }

    /**
     * Arrête la narration à la fin du chapitre en cours au lieu d'enchaîner le suivant (voir
     * [consume]). Remplace tout minuteur armé, comme [setSleepTimer].
     */
    @Synchronized
    override fun setSleepTimerAtChapterEnd() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimer.value = SleepTimerState(remainingMs = 0L, totalMs = 0L, endOfChapter = true)
    }

    /**
     * Pose le programme de narration (P2-b) : la suite ordonnée des hrefs de
     * chapitres du livre ouvert. Appelé par le Lecteur à l'ouverture ; c'est ce
     * qui autorise l'auto-avance à survivre à la destruction de l'écran.
     *
     * Sans appel, [program] reste `null` et la narration s'arrête en fin de
     * chapitre — jamais de comportement à moitié câblé.
     */
    fun setNarrationProgram(publicationId: String, chapterHrefs: List<String>, skipEmptyChapters: Boolean = false) {
        program = NarrationProgram(publicationId, chapterHrefs, skipEmptyChapters)
    }

    /**
     * Retire le programme : l'auto-avance redevient inactive. Appelé quand le
     * Lecteur se ferme **sans** session engagée — sinon le programme doit
     * survivre, c'est tout l'objet du palier.
     */
    fun clearNarrationProgram() {
        program = null
    }

    /**
     * Pose les métadonnées (titre/auteur) du livre narré. Appelé par le
     * Lecteur à l'ouverture, consommé par la notification média.
     */
    fun setMetadata(publicationId: String?, title: String?, author: String?, coverUri: String? = null) {
        _metadata.value = PlaybackMetadata(
            publicationId = publicationId,
            title = title,
            author = author,
            coverUri = coverUri,
        )
        if (publicationId == null) {
            narratedPublication = null
            _narrationProgress.value = null
            return
        }
        if (narratedPublication?.id == publicationId) return
        _narrationProgress.value = null
        scope.launch {
            narratedPublication = publicationRepository.getById(publicationId)
            refreshNarrationProgress()
        }
    }

    /**
     * Relit le livre [publicationId] s'il est celui de la narration : ses repères de chapitre
     * viennent d'être réécrits (sommaire de remplacement) et la notification doit les suivre.
     */
    fun reloadNarratedPublication(publicationId: String) {
        if (narratedPublication?.id != publicationId) return
        scope.launch {
            val publication = publicationRepository.getById(publicationId) ?: return@launch
            if (narratedPublication?.id != publicationId) return@launch
            narratedPublication = publication
            refreshNarrationProgress()
        }
    }

    /**
     * Démarrage à froid d'une narration (contrat [PlaybackSession]) — depuis
     * le bouton « Écouter » de l'écran Lecture, sans ouvrir le Lecteur.
     *
     * Refait ici, sans écran, ce que `ReaderViewModel.openPublication` +
     * `playCurrentSentence` font avec lui : résoudre la publication, son
     * spine, sa position de reprise, sa voix, puis lancer la lecture. Le
     * service foreground et sa notification suivent tout seuls (
     * `PlaybackServiceLauncher` observe [sessionState]) — rien à déclencher
     * ici.
     *
     * Deux points de vigilance, tous deux des bugs déjà payés ailleurs :
     * - l'index de chapitre qui fait foi est la **position dans le spine**
     *   (`chapters`), jamais `Chapter.index` recalculé par le parseur, qui
     *   diverge sur les livres à couverture prépendue (même correction que
     *   `loadChapterContentIfNeeded` et [advanceToNextChapter]) ;
     * - la phrase de départ vient du `charOffset` du `Locator` restauré, pas
     *   d'un départ implicite à zéro (K3).
     */
    override fun startNarration(publicationId: String) {
        scope.launch {
            val publication = publicationRepository.getById(publicationId) ?: return@launch
            if (!publication.format.canHaveText) return@launch
            // Préchauffe comme le fait le Lecteur à l'ouverture : dans un
            // process neuf, l'init froide des modèles ONNX dépasse le timeout
            // de synthèse et le moteur retomberait sur la voix système.
            ttsEngine.warmUp(publication.contentLanguage)

            val chapters = when (val result = publicationParser.openForReading(publication)) {
                is ParseResult.Success -> result.documentModel.chapters
                // K6/K7 : un livre corrompu, protégé ou illisible ne fait pas
                // planter l'app — la narration ne démarre simplement pas. Le
                // message d'erreur détaillé reste l'affaire du Lecteur, qui
                // sait l'afficher ; ici il n'y a pas d'écran pour le porter.
                else -> return@launch
            }
            if (chapters.isEmpty()) return@launch
            chapterParser.registerPublication(publicationId, publication.fileUri, publication.contentLanguage)

            val restored = getReadingState(publicationId)
            val isPdf = publication.format == PublicationFormat.PDF
            val restoredIndex = (restored?.locator?.chapterIndex ?: 0).coerceIn(chapters.indices)
            val (chapterIndex, sentences) =
                firstNarratableChapter(publicationId, chapters, restoredIndex, skipAnyEmpty = isPdf) ?: return@launch
            val chapter = chapters[chapterIndex]

            // Page sans texte sautée : l'offset enregistré n'est pas celui de ce chapitre.
            val charOffset = restored?.locator?.charOffset?.takeIf { chapterIndex == restoredIndex } ?: 0
            val startFrom = sentences
                .indexOfFirst { charOffset in it.startOffset..it.endOffset }
                .coerceAtLeast(0)

            val prefs = preferencesRepository.get()
            val voiceProfile = voiceProfileRepository.profileFor(prefs, publication.contentLanguage)
                .withBookLanguage(publication.language)

            setMetadata(
                publicationId = publication.id,
                title = publication.title.cleanedForDisplay(),
                author = publication.authors.cleanedAuthorsForDisplay().ifBlank { null },
                coverUri = publication.coverUri,
            )
            setNarrationProgram(publicationId, chapters.map { it.href }, skipEmptyChapters = isPdf)
            // Écouter, c'est ouvrir : sinon un livre lancé sans le Lecteur ne deviendrait pas le livre en cours.
            publicationRepository.setLastOpened(publicationId, System.currentTimeMillis())
            play(
                sentences = sentences,
                voiceProfile = voiceProfile,
                startFrom = startFrom,
                publicationId = publicationId,
                chapterIndex = chapterIndex,
                resourceHref = chapter.href,
            )
        }
    }

    /**
     * Premier chapitre narrable à partir de [from], avec ses phrases ; `null` s'il n'y en a pas.
     *
     * Une page d'image (couverture, planche) se traverse : sans cela, « Écouter » restait muet sur un
     * livre arrêté à sa couverture. Un chapitre vide SANS image signale un échec d'analyse et arrête la
     * recherche ([NarrationProgram.skipEmptyChapters]), sauf [skipAnyEmpty] (PDF).
     */
    internal suspend fun firstNarratableChapter(
        publicationId: String,
        chapters: List<Chapter>,
        from: Int,
        skipAnyEmpty: Boolean,
    ): Pair<Int, List<Sentence>>? {
        for (index in from..minOf(chapters.lastIndex, from + MAX_EMPTY_CHAPTER_SKIPS)) {
            // EPUB : contenu paresseux, `sentences` est vide tant que le chapitre n'a pas été
            // analysé. TXT/PDF : déjà porté par le document (même distinction que
            // `loadChapterContentIfNeeded`).
            val known = chapters[index]
            val chapter = if (known.sentences.isNotEmpty()) {
                known
            } else {
                try {
                    chapterParser.parseChapter(publicationId, known.href)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return null
                }
            }
            if (chapter.sentences.isNotEmpty()) return index to chapter.sentences
            if (!skipAnyEmpty && !chapter.isImagePage()) return null
        }
        return null
    }

    /**
     * Bascule lecture ↔ pause (contrat [PlaybackSession], P1). La pause est
     * une **vraie pause** (`pause()`, état `Paused`) — distincte de l'arrêt
     * `stop()` que l'écran Lecteur emploie pour « mettre en pause ». Reprend
     * (ou relance) depuis la phrase courante après un arrêt.
     */
    override fun togglePlayPause() {
        when (_state.value) {
            PlaybackStatus.Playing -> pause()
            PlaybackStatus.Paused -> resume()
            // Buffering : une vraie pause, reprise à la phrase courante
            // (audit UX D46 — un arrêt faisait disparaître le mini-lecteur).
            PlaybackStatus.Buffering -> pause()
            PlaybackStatus.Idle -> restart()
            is PlaybackStatus.Error -> restart()
        }
    }

    /**
     * Recule/avance d'une phrase (contrat [PlaybackSession], P1). Reprend
     * immédiatement si la lecture était engagée ; sinon se contente de
     * déplacer l'index (la position sera persistée au prochain [play]).
     */
    override fun skip(delta: Int) {
        val ctx = session ?: return
        val wasPlaying = _state.value == PlaybackStatus.Playing || _state.value == PlaybackStatus.Buffering
        val newIndex = (_currentSentenceIndex.value + delta).coerceIn(0, ctx.sentences.lastIndex)
        if (wasPlaying) {
            replay(ctx, newIndex)
        } else {
            publishPosition(chapterIndex = ctx.chapterIndex, sentenceIndex = newIndex)
            // En pause, la file audio porte encore l'ancienne phrase : la
            // reprise doit repartir de la nouvelle (audit UX D46).
            if (_state.value == PlaybackStatus.Paused) pauseDiscardingPipeline()
        }
    }

    /** Relance la lecture depuis la session retenue, à la phrase courante. */
    private fun restart() {
        val ctx = session ?: return
        replay(ctx, _currentSentenceIndex.value)
    }

    private suspend fun run(
        generation: Long,
        sentences: List<Sentence>,
        voiceProfile: VoiceProfile,
        startFrom: Int,
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
    ) {
        val rulesHash = computeRulesHash()
        val channel = Channel<AudioSegment>(LOOKAHEAD)
        val producer = scope.launch {
            produce(generation, channel, sentences, voiceProfile, startFrom, publicationId, chapterIndex, rulesHash)
        }
        try {
            consume(generation, channel, sentences, startFrom, publicationId, chapterIndex, resourceHref, voiceProfile, rulesHash)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isCurrent(generation)) {
                Log.w("PlaybackOrchestrator", "narration interrompue", e)
                _state.value = PlaybackStatus.Error(UiText(R.string.narration_interrupted))
            }
        } finally {
            producer.cancel()
            channel.close()
        }
    }

    /**
     * Producteur : synthétise, timeout unique, silence court sur erreur, et
     * livre les segments **dans l'ordre**.
     *
     * Edge (cloud) : chaque phrase coûte un aller-retour réseau complet
     * (handshake WebSocket + synthèse + décodage), plus lent que le temps réel
     * quand il est séquentiel (mesuré : 1,42 s de calcul par seconde d'audio,
     * d'où des underruns audibles). Jusqu'à [EDGE_PARALLELISM] requêtes sont
     * donc en vol, et les [EDGE_PREFILL] premiers segments sont retenus puis
     * livrés d'un bloc, pour que `play()` démarre avec de l'avance. Les moteurs
     * locaux restent strictement séquentiels (CPU-bound, une seule synthèse à
     * la fois) : fenêtre de 1, aucun préremplissage.
     */
    private suspend fun produce(
        generation: Long,
        channel: Channel<AudioSegment>,
        sentences: List<Sentence>,
        voiceProfile: VoiceProfile,
        startFrom: Int,
        publicationId: String,
        chapterIndex: Int,
        rulesHash: String,
    ) {
        val isEdge = voiceProfile.engine == TtsEngineId.EDGE_TTS
        val parallelism = if (isEdge) EDGE_PARALLELISM else 1
        val prefill = if (isEdge) EDGE_PREFILL else 1
        try {
            coroutineScope {
                val inFlight = ArrayDeque<Pair<Sentence, Deferred<Synthesized>>>()
                val held = ArrayList<AudioSegment>()
                var released = false
                var next = startFrom
                // Une fois un segment de repli livré, plus aucun segment Edge ne
                // suit dans ce passage : les requêtes parallèles déjà réussies (ou
                // le cache) feraient sinon alterner les deux voix.
                var fellBack = false
                try {
                    while (isCurrent(generation)) {
                        while (inFlight.size < parallelism && next < sentences.size) {
                            val sentence = sentences[next]
                            inFlight.addLast(
                                sentence to async {
                                    segmentFor(sentence, voiceProfile, publicationId, chapterIndex, rulesHash)
                                },
                            )
                            next++
                        }
                        if (inFlight.isEmpty()) break
                        val (sentence, pending) = inFlight.removeFirst()
                        var produced = pending.await()
                        if (isEdge && produced.segment.substitutedBy != null) {
                            fellBack = true
                        } else if (fellBack && produced.voicedByRequestedEngine) {
                            produced = segmentFor(sentence, voiceProfile, publicationId, chapterIndex, rulesHash, useCache = false)
                        }
                        val segment = produced.segment
                        if (!isCurrent(generation)) break
                        if (released) {
                            channel.send(segment)
                        } else {
                            held.add(segment)
                            val exhausted = next >= sentences.size && inFlight.isEmpty()
                            if (held.size >= prefill || exhausted) {
                                for (h in held) channel.send(h)
                                held.clear()
                                released = true
                            }
                        }
                    }
                } finally {
                    // Sans ceci, coroutineScope attendrait la fin des
                    // synthèses réseau encore en vol après un stop/skip.
                    inFlight.forEach { it.second.cancel() }
                }
            }
        } finally {
            channel.close()
        }
    }

    /**
     * Segment produit, et s'il a la voix demandée (cache ou synthèse sans repli)
     * — un silence de secours ne l'a pas : il ne doit pas être resynthétisé.
     */
    private class Synthesized(val segment: AudioSegment, val voicedByRequestedEngine: Boolean)

    /** Un segment : cache d'abord, sinon synthèse ; silence de secours sur échec (jamais caché). */
    private suspend fun segmentFor(
        sentence: Sentence,
        voiceProfile: VoiceProfile,
        publicationId: String,
        chapterIndex: Int,
        rulesHash: String,
        useCache: Boolean = true,
    ): Synthesized {
        val key = ttsCacheKey(
            publicationId = publicationId,
            chapterIndex = chapterIndex,
            sentenceOffset = sentence.startOffset,
            sentenceText = sentence.text,
            voiceProfileId = voiceProfile.cacheIdentity(),
            pronunciationRulesHash = rulesHash,
            engineVersion = ttsEngine.synthesisVersion(voiceProfile),
        )
        // Lot 22, Palier B — consultation AVANT synthèse, écriture après.
        if (useCache) ttsSegmentCache.get(publicationId, key)?.let { return Synthesized(it, voicedByRequestedEngine = true) }
        var synthesized = false
        val fresh = try {
            val timeoutMs = if (voiceProfile.engine == TtsEngineId.EDGE_TTS) EDGE_SYNTHESIS_TIMEOUT_MS else SYNTHESIS_TIMEOUT_MS
            val s = withTimeout(timeoutMs) { ttsEngine.synthesize(sentence, voiceProfile) }
            synthesized = true
            s
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "Synthèse en timeout, phrase sautée : ${sentence.describeForLog()}")
            onSynthesisFailure()
            silence(TIMEOUT_SILENCE_MS, audioPlayer.sampleRate)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sans trace, une phrase sautée en lecture était indiagnostiquable.
            Log.w(TAG, "Synthèse en échec, phrase sautée : ${sentence.describeForLog()} — $e")
            onSynthesisFailure()
            silence(TIMEOUT_SILENCE_MS, audioPlayer.sampleRate)
        }
        if (synthesized) consecutiveSynthesisFailures.set(0)
        // Seule une synthèse RÉUSSIE est cachée — jamais un silence de
        // secours (le rejouer serait du faux texte), ni un segment de repli :
        // il serait rejoué plus tard sous la voix demandée (audit UX D76).
        if (synthesized && fresh.substitutedBy == null) ttsSegmentCache.put(publicationId, key, fresh)
        return Synthesized(fresh, voicedByRequestedEngine = synthesized && fresh.substitutedBy == null)
    }

    /**
     * Consommateur : enfile segment + silence, `play()` au premier, et pace
     * l'index de phrase sur une **timeline absolue** (cumul des durées depuis
     * le `play()`), indépendamment du temps passé à attendre la synthèse.
     * Chaque segment suivant est enfilé dès qu'il arrive (le producteur court
     * à LOOKAHEAD) pour rester gapless.
     */
    private suspend fun consume(
        generation: Long,
        channel: Channel<AudioSegment>,
        sentences: List<Sentence>,
        startFrom: Int,
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
        voiceProfile: VoiceProfile,
        rulesHash: String,
    ) {
        var index = startFrom
        var playStartNanos = 0L
        var nextPhraseStartMs = 0L
        var first = true

        for (segment in channel) {
            if (!isCurrent(generation)) return
            val sentence = sentences.getOrNull(index)
            val silenceMs = silenceDurationFor(sentence, sentences.getOrNull(index + 1))
            val phraseDurationMs = segment.durationMs + silenceMs
            // Position jouée au début de l'audio de cette phrase (cumul des
            // durées précédentes) — repère du surlignage mot par position.
            val sentenceStartMs = nextPhraseStartMs

            // Un segment d'une voix de repli ne dit rien du rythme de la voix demandée.
            if (sentence != null && segment.substitutedBy == null) {
                narrationPace.record(voiceProfile, sentence.endOffset - sentence.startOffset, phraseDurationMs)
            }

            audioPlayer.sampleRate = segment.sampleRate
            audioPlayer.enqueue(segment)
            audioPlayer.enqueue(silence(silenceMs, segment.sampleRate))

            if (first) {
                // Remis à zéro AVANT de passer à Playing : une pause n'est
                // possible qu'à partir de cet état, elle ne peut donc plus
                // être effacée par cette remise à zéro.
                pausedNanosTotal = 0L
                pausedSinceNanos = 0L
                playStartNanos = System.nanoTime()
                audioPlayer.play()
                _state.value = PlaybackStatus.Playing
                advanceTo(generation, index, publicationId, chapterIndex, resourceHref, sentence, segment.wordTimestamps, voiceProfile, rulesHash)
                first = false
            } else {
                // Pace jusqu'au début ABSOLU de cette phrase (cumul des durées),
                // pas un délai relatif : le temps passé à attendre la synthèse
                // de cette phrase ne doit pas décaler le surlignage.
                val elapsedMs = (System.nanoTime() - playStartNanos - pausedNanos()) / 1_000_000L
                val waitMs = nextPhraseStartMs - elapsedMs
                if (waitMs > 0) pace(generation, waitMs)
                // Le pace ci-dessus s'achève quand l'audio de la phrase
                // précédente est écoulé : c'est là, et pas à son démarrage,
                // qu'elle est acquise pour les statistiques.
                creditNarratedSentence(sentences.getOrNull(index - 1))
                advanceTo(generation, index, publicationId, chapterIndex, resourceHref, sentence, segment.wordTimestamps, voiceProfile, rulesHash)
            }
            _chapterRemainingMs.value = narrationPace.msPerChar?.let { remainingNarrationMs(sentences, index, it) }
            launchWordTracking(generation, sentenceStartMs, segment.wordTimestamps, sentence)
            nextPhraseStartMs += phraseDurationMs
            index++
        }

        if (isCurrent(generation)) {
            if (!first) {
                val elapsedMs = (System.nanoTime() - playStartNanos - pausedNanos()) / 1_000_000L
                val waitMs = nextPhraseStartMs - elapsedMs
                if (waitMs > 0) pace(generation, waitMs)
                // Dernière phrase du chapitre : aucune transition ne viendra
                // plus la créditer, c'est cette attente-ci qui la termine.
                creditNarratedSentence(sentences.getOrNull(index - 1))
            }
            _state.value = PlaybackStatus.Idle
            // Après l'`Idle` : l'écran doit d'abord enregistrer la fin de la
            // lecture courante, puis seulement enchaîner le chapitre suivant.
            _chapterCompleted.tryEmit(Unit)
            if (_sleepTimer.value?.endOfChapter == true) {
                _sleepTimer.value = null
                return
            }
            advanceToNextChapter(generation, chapterIndex)
        }
    }

    /**
     * Enchaîne le chapitre suivant du [program] (P2-b), phrases obtenues de
     * [ChapterParser] plutôt que de l'écran — c'est ce qui rend l'auto-avance
     * indépendante de la vie du Lecteur.
     *
     * Repasse en `Buffering` **avant** de parser : le parsing peut prendre
     * plusieurs centaines de millisecondes, et laisser l'état à `Idle` pendant
     * ce temps ferait retirer la notification puis la reposer (le service
     * foreground suit `sessionState`) — un clignotement visible, et un
     * arrêt/redémarrage de service pour rien.
     *
     * Toute impasse (fin du livre, href introuvable, chapitre vide sans image)
     * laisse simplement la narration terminée : jamais de saut silencieux d'un
     * texte, que l'auditeur perdrait sans le savoir.
     */
    private suspend fun advanceToNextChapter(generation: Long, completedChapterIndex: Int) {
        val prog = program ?: return
        val ctx = session ?: return
        if (!isCurrent(generation)) return

        _state.value = PlaybackStatus.Buffering

        // Sur un PDF, on traverse les pages sans texte jusqu'a la prochaine
        // page narrable ([NarrationProgram.skipEmptyChapters]) ; sur un EPUB,
        // les seules pages d'image ([isImagePage]).
        var nextIndex = completedChapterIndex + 1
        var skipped = 0
        var chapter: Chapter
        var nextHref: String
        while (true) {
            nextHref = prog.chapterHrefs.getOrNull(nextIndex) ?: run {
                // Fin du livre : sans ce retour à `Idle`, la session restait en préparation.
                _state.value = PlaybackStatus.Idle
                return
            }

            chapter = try {
                chapterParser.parseChapter(prog.publicationId, nextHref)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Même politique que le Lecteur (K6/K7) : un href introuvable ou un
                // chapitre malformé n'interrompt pas l'app, il termine la narration.
                _state.value = PlaybackStatus.Idle
                return
            }
            // Une pause ou un arrêt survenu pendant le parsing a péremé la
            // génération : ne pas relancer une narration que l'utilisateur vient
            // d'interrompre.
            if (!isCurrent(generation)) return
            if (chapter.sentences.isNotEmpty()) break

            val canSkip = prog.skipEmptyChapters || chapter.isImagePage()
            if (!canSkip || skipped >= MAX_EMPTY_CHAPTER_SKIPS) {
                _state.value = PlaybackStatus.Idle
                return
            }
            skipped++
            nextIndex++
        }
        // `chapter.index` recalculé par le parseur peut diverger de la position
        // réelle dans le spine (livres à couverture prépendue — même bug que
        // `loadChapterContentIfNeeded`). La position dans le programme fait foi.
        replay(
            ctx.copy(publicationId = prog.publicationId),
            startFrom = 0,
            sentences = chapter.sentences,
            chapterIndex = nextIndex,
            resourceHref = nextHref,
        )
    }

    /**
     * Crédite une phrase entièrement prononcée sur [narratedSentenceWords].
     * `null` ou phrase vide : rien à créditer, silencieusement.
     */
    private fun creditNarratedSentence(sentence: Sentence?) {
        val words = sentence?.wordCount ?: return
        if (words > 0) _narratedSentenceWords.tryEmit(words)
    }

    /**
     * Avance l'index de phrase courant et persiste la position de reprise
     * (progression à la phrase — jamais au mot, écart déclaré).
     */
    private suspend fun advanceTo(
        generation: Long,
        index: Int,
        publicationId: String,
        chapterIndex: Int,
        resourceHref: String,
        sentence: Sentence?,
        wordTimestamps: List<WordTimestamp>,
        voiceProfile: VoiceProfile,
        rulesHash: String,
    ) {
        if (!isCurrent(generation)) return
        publishPosition(chapterIndex = chapterIndex, sentenceIndex = index)
        _currentWordTimestamps.value = wordTimestamps
        if (publicationId.isNotEmpty() && sentence != null) {
            // Bug réel trouvé au diagnostic (même famille que ReaderViewModel
            // .persistPosition) : construire un ReadingState « nu » ici
            // écrasait silencieusement overrides/voiceProfileId déjà
            // enregistrés à CHAQUE transition de phrase narrée — préserver
            // l'existant, comme le chemin manuel le fait déjà.
            // Le texte du chapitre n'est pas là : le contexte n'a que son « après »
            // (le début de la phrase), ce qu'ADR-027 admet comme repli.
            val locator = sentence.startLocator(chapterIndex = chapterIndex, resourceHref = resourceHref).copy(
                text = LocatorText(before = "", after = sentence.text.take(LocatorText.MAX_CONTEXT_LENGTH)),
            )
            updateReadingState.update(publicationId) { existing ->
                ReadingState(
                    publicationId = publicationId,
                    locator = locator,
                    lastReadAt = System.currentTimeMillis(),
                    voiceProfileId = existing?.voiceProfileId,
                    overrides = existing?.overrides,
                )
            }
            // Lot 22, Palier B, décision 4 — épingle le segment de la
            // position de reprise : c'est le cœur du gain, le tap sur
            // « reprendre » doit démarrer sans synthèse. Épinglé à chaque
            // transition, le pin suit la position persistée ci-dessus.
            ttsSegmentCache.pinResumePoint(
                publicationId,
                ttsCacheKey(
                    publicationId = publicationId,
                    chapterIndex = chapterIndex,
                    sentenceOffset = sentence.startOffset,
                    sentenceText = sentence.text,
                    voiceProfileId = voiceProfile.cacheIdentity(),
                    pronunciationRulesHash = rulesHash,
                    engineVersion = ttsEngine.synthesisVersion(voiceProfile),
                ),
            )
        }
    }

    /** Hash stable des règles de prononciation actives — dimension d'invalidation du cache TTS. */
    private suspend fun computeRulesHash(): String =
        pronunciationRuleRepository.observeAll().first()
            .filter { it.isEnabled }
            .sortedBy { it.id }
            .joinToString("|") { "${it.originalText}\u0000${it.replacementText}\u0000${it.isRegex}" }
            .let(::sha256Hex)

    // Audit UX D39 : temps passé en pause depuis le début de la lecture en
    // cours, retiré du temps écoulé. Sans cela, l'horloge murale continuait
    // pendant la pause et les phrases suivantes étaient « avancées » sans
    // attendre au retour, devant le son.
    @Volatile private var pausedNanosTotal = 0L
    @Volatile private var pausedSinceNanos = 0L

    // Audit UX D40 : une phrase en échec est sautée (silence court), mais un
    // moteur en panne continue faisait « lire » le livre en silence — la
    // position avançait, les mots étaient crédités, sans son ni message.
    private val consecutiveSynthesisFailures = java.util.concurrent.atomic.AtomicInteger(0)

    private fun onSynthesisFailure() {
        if (consecutiveSynthesisFailures.incrementAndGet() < MAX_CONSECUTIVE_SYNTHESIS_FAILURES) return
        stateLock.lock()
        try {
            playGeneration.incrementAndGet()
            playbackJob?.cancel()
            playbackJob = null
            wordTrackingJob?.cancel()
            wordTrackingJob = null
            audioPlayer.stop()
            _currentWordRange.value = null
            _positionValid.value = false
            _state.value = PlaybackStatus.Error(UiText(R.string.narration_voice_not_responding))
        } finally {
            stateLock.unlock()
        }
    }

    // Vrai quand la pause a abandonné la file audio : la reprise relance à la
    // phrase courante au lieu de reprendre le lecteur.
    @Volatile private var resumeFromCurrentSentence = false

    /**
     * Pause sans file audio réutilisable — pendant l'attente de synthèse, ou
     * après un saut de phrase en pause. La session reste engagée (Paused) :
     * notification et mini-lecteur restent, la reprise relance la narration
     * à la phrase courante.
     */
    private fun pauseDiscardingPipeline() {
        stateLock.lock()
        try {
            playGeneration.incrementAndGet()
            playbackJob?.cancel()
            playbackJob = null
            wordTrackingJob?.cancel()
            wordTrackingJob = null
            audioPlayer.stop()
            _currentWordRange.value = null
            _positionValid.value = false
            resumeFromCurrentSentence = true
            _state.value = PlaybackStatus.Paused
        } finally {
            stateLock.unlock()
        }
    }

    private fun pausedNanos(): Long {
        val since = pausedSinceNanos
        return pausedNanosTotal + if (since != 0L) System.nanoTime() - since else 0L
    }

    /**
     * Attend [durationMs] par pas courts, en suspendant pendant une pause et
     * en s'interrompant si la génération est périmée. Approximatif par nature
     * (durées cumulées, pas position AudioTrack) — la synchronisation « par
     * position réelle » est reportée au LOT 16.
     */
    private suspend fun pace(generation: Long, durationMs: Long) {
        var remaining = durationMs
        while (remaining > 0 && isCurrent(generation)) {
            if (_state.value == PlaybackStatus.Paused) {
                delay(PACE_STEP_MS)
                continue
            }
            val step = minOf(remaining, PACE_STEP_MS)
            delay(step)
            remaining -= step
        }
    }

    /**
     * Surlignage mot par position (Lot 16, Tâche 2.1) : un coroutine par
     * phrase déduit [wordRangeAt] de la position jouée et met à jour
     * [_currentWordRange]. Si la position est invalide, aucune plage n'est
     * émise (le consommateur retombe sur le repli `delay()`). Sort dès que la
     * position dépasse le dernier mot, ou que la génération est périmée.
     *
     * AUDIT_REACTIVITE_UX §5.3 — le sondage était cadencé sur un intervalle
     * fixe ([WORD_TRACKING_STEP_MS], 20 ms) tout du long, soit 50 réveils par
     * seconde pendant des heures de narration cumulées. La prochaine échéance
     * est connue à l'avance ([msUntilNextWordBoundary], déduite des
     * [WordTimestamp] déjà en main) : le sondage y dort directement, avec une
     * marge ([WORD_TRACKING_RESYNC_MARGIN_MS]) pour se recaler sur la
     * position réelle avant l'échéance plutôt qu'après.
     */
    private fun launchWordTracking(
        generation: Long,
        sentenceStartMs: Long,
        wordTimestamps: List<WordTimestamp>,
        sentence: Sentence?,
    ) {
        wordTrackingJob?.cancel()
        _currentWordRange.value = null
        if (wordTimestamps.isEmpty()) {
            // Sans repères par mot, la phrase entière est surlignée : ses bornes sont
            // connues, aucun mot n'est deviné (audit UX D65).
            _currentWordRange.value = sentence?.let(::sentenceHighlightRange)
            return
        }
        val lastEndMs = sentenceStartMs + wordTimestamps.last().endMs
        wordTrackingJob = scope.launch {
            while (isCurrent(generation)) {
                if (_state.value == PlaybackStatus.Paused) {
                    delay(WORD_TRACKING_STEP_MS)
                    continue
                }
                val position = audioPlayer.playbackPosition.value
                val range = if (position.valid) {
                    wordRangeAt(position.playedMs, sentenceStartMs, wordTimestamps)
                } else {
                    null
                }
                // Un mot ne cède la place qu'au mot suivant : dans le silence qui sépare deux
                // mots, ou quand la position est un instant invalide, il reste affiché au lieu
                // de clignoter. Le début de la phrase suivante l'efface (plus haut).
                if (range != null && _currentWordRange.value != range) {
                    _currentWordRange.value = range
                }
                if (position.valid && position.playedMs >= lastEndMs) return@launch
                val nextStep = if (position.valid) {
                    (msUntilNextWordBoundary(position.playedMs, sentenceStartMs, wordTimestamps) - WORD_TRACKING_RESYNC_MARGIN_MS)
                        .coerceIn(WORD_TRACKING_STEP_MS, WORD_TRACKING_MAX_STEP_MS)
                } else {
                    WORD_TRACKING_STEP_MS
                }
                delay(nextStep)
            }
        }
    }

    private fun isCurrent(generation: Long): Boolean = playGeneration.get() == generation

    /** Génère un silence PCM16 de [durationMs] au [sampleRate] donné. */
    private fun silence(durationMs: Long, sampleRate: Int): AudioSegment {
        val frameCount = (sampleRate * durationMs / 1000L).toInt().coerceAtLeast(1)
        return AudioSegment(
            audioData = ByteArray(frameCount * 2),
            durationMs = durationMs,
            wordTimestamps = emptyList(),
            sampleRate = sampleRate,
        )
    }

    internal fun silenceDurationFor(sentence: Sentence?, next: Sentence?): Long {
        // Audit UX D47 : la fin de paragraphe se lisait sur un « \n » final,
        // testé APRÈS trimEnd() — jamais vrai, la pause de paragraphe n'était
        // jamais appliquée. Elle se lit sur le changement de bloc.
        if (sentence != null && next != null && sentence.blockIndex >= 0 && next.blockIndex != sentence.blockIndex) {
            return SILENCE_PARAGRAPH_MS
        }
        val trimmed = sentence?.text?.trimEnd().orEmpty()
        if (trimmed.isEmpty()) return SILENCE_SENTENCE_MS
        return when (trimmed.last()) {
            ',', ';' -> SILENCE_COMMA_MS
            else -> SILENCE_SENTENCE_MS
        }
    }

    /** Mappe le statut interne vers l'état domaine du contrat [PlaybackSession]. */
    private fun PlaybackStatus.toSessionState(): PlaybackSessionState = when (this) {
        PlaybackStatus.Idle -> PlaybackSessionState.IDLE
        PlaybackStatus.Buffering -> PlaybackSessionState.BUFFERING
        PlaybackStatus.Playing -> PlaybackSessionState.PLAYING
        PlaybackStatus.Paused -> PlaybackSessionState.PAUSED
        is PlaybackStatus.Error -> PlaybackSessionState.ERROR
    }

    /** Contexte d'une session de lecture retenu pour la reprise/skip sans le Lecteur. */
    private data class SessionContext(
        val sentences: List<Sentence>,
        val voiceProfile: VoiceProfile,
        val publicationId: String,
        val chapterIndex: Int,
        val resourceHref: String,
    )

    private fun Sentence.describeForLog(): String =
        "#$index offset=$startOffset ${text.length} car. « ${text.take(40).replace('\n', ' ')} »"

    private companion object {
        private const val TAG = "PlaybackOrchestrator"

        /** Pages sans texte traversees avant de renoncer (PDF entierement scanne). */
        const val MAX_EMPTY_CHAPTER_SKIPS = 20

        const val LOOKAHEAD = 3
        /** Requêtes Edge simultanées (cloud : la latence réseau domine, pas le CPU). */
        const val EDGE_PARALLELISM = 3
        /** Segments Edge retenus avant le premier `play()` pour éviter l'underrun initial. */
        const val EDGE_PREFILL = 2
        /** Timeout de synthèse des moteurs locaux (init froide de Sherpa-ONNX comprise). */
        const val SYNTHESIS_TIMEOUT_MS = 20_000L
        /**
         * Timeout Edge : couvre le budget d'`EdgeTtsClient` (20 s au plus)
         * PUIS la synthèse de repli hors ligne ; plus court, la phrase serait
         * sautée au lieu d'être repliée.
         */
        const val EDGE_SYNTHESIS_TIMEOUT_MS = 30_000L
        /** Silence injecté après une synthèse en échec. */
        const val TIMEOUT_SILENCE_MS = 50L
        const val MAX_CONSECUTIVE_SYNTHESIS_FAILURES = 3
        const val PACE_STEP_MS = 50L
        // AUDIT_REACTIVITE_UX §5.3 — plancher (position invalide, en pause,
        // ou échéance déjà dépassée de moins de ce délai) et plafond (un mot
        // anormalement long ne doit pas endormir le sondage trop longtemps
        // sans possibilité de recalage) de l'attente cadencée sur les
        // WordTimestamp — voir launchWordTracking.
        const val WORD_TRACKING_STEP_MS = 20L
        const val WORD_TRACKING_MAX_STEP_MS = 300L
        const val WORD_TRACKING_RESYNC_MARGIN_MS = 15L
        const val SILENCE_COMMA_MS = 150L
        const val SILENCE_SENTENCE_MS = 650L
        const val SILENCE_PARAGRAPH_MS = 1000L

        /**
         * Délai avant de libérer les ressources de lecture sur un état terminal
         * (P2-b). Doit couvrir largement l'`Idle` transitoire d'une auto-avance
         * — le parsing du chapitre suivant repasse en `Buffering` bien avant.
         */
        const val SESSION_RELEASE_DEBOUNCE_MS = 1_500L

        /** Pas de décompte du minuteur de sommeil (affichage à la seconde). */
        const val SLEEP_TIMER_TICK_MS = 1_000L
        const val SLEEP_TIMER_FADE_TICK_MS = 100L
    }
}

/** Position narrée, chapitre et phrase indissociables (voir [PlaybackOrchestrator.narrationPosition]). */
data class NarrationPosition(val chapterIndex: Int, val sentenceIndex: Int)

/** Durée du fondu avant l'arrêt du minuteur, pendant laquelle une secousse le relance. */
internal const val SLEEP_TIMER_FADE_MS = 30_000L

/**
 * Volume pendant le fondu du minuteur, de 1 à 0 sur [SLEEP_TIMER_FADE_MS]. Au
 * carré : l'oreille entend une baisse linéaire du volume comme trop lente au début, trop brusque à la
 * fin.
 */
internal fun sleepFadeVolume(remainingMs: Long): Float {
    val ratio = (remainingMs.toFloat() / SLEEP_TIMER_FADE_MS).coerceIn(0f, 1f)
    return ratio * ratio
}
