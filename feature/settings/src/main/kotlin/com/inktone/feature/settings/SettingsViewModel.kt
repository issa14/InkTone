package com.inktone.feature.settings

import com.inktone.domain.model.withVoiceProfileId
import com.inktone.domain.model.voiceProfileIdFor
import com.inktone.domain.repository.profileFor
import com.inktone.domain.valueobject.ContentLanguage
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.domain.model.AppTheme
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.usecase.RegenerateCoversUseCase
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.PronunciationRule
import com.inktone.domain.model.ReadingTheme
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.model.defaultVoiceFor
import com.inktone.domain.model.AccessibilityPresetBackup
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PronunciationRuleRepository
import com.inktone.domain.repository.VoiceProfileRepository
import com.inktone.domain.service.AudioPlayer
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.PlayerState
import com.inktone.domain.service.TtsCapabilityCatalog
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.service.VoiceModelDownloadScheduler
import com.inktone.domain.service.VoiceModelDownloadService
import com.inktone.domain.usecase.ApplyAccessibilityPresetUseCase
import com.inktone.domain.usecase.GetVoiceProfilesUseCase
import com.inktone.feature.settings.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

/**
 * MVI standard (Tache 8.1) — chaque intent écrit par
 * `preferencesRepository.update { it.copy(...) }` (audit UX D67). Rien de nouveau
 * cote domaine ici, uniquement le branchement UI (Phase 2, Tache 1.6/2.6
 * deja fonctionnel).
 *
 * Lot 6 — etendu avec les intents : presets reversibles, vitesse/pitch
 * de voix (meme cible VoiceProfile que le panneau lecteur), theme systeme,
 * objectif quotidien, rappel oculaire.
 *
 * Lot 6, Palier B — carte Données (cache, réinitialisation) et carte
 * Prononciation inline. `Context` (cache uniquement, `cacheDir` est une API
 * plateforme, pas un type `domain`/`data`) et `PronunciationRuleRepository`
 * (domaine, déjà accessible depuis `feature/settings`) sont injectés
 * directement ici — l'export/import de sauvegarde reste hors de ce
 * ViewModel : `BackupManager` vit dans `:data`, invisible depuis
 * `feature/settings` (Blueprint §12.4), câblé depuis le module `app`.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val applyAccessibilityPreset: ApplyAccessibilityPresetUseCase,
    private val getVoiceProfiles: GetVoiceProfilesUseCase,
    private val voiceProfileRepository: VoiceProfileRepository,
    private val pronunciationRuleRepository: PronunciationRuleRepository,
    private val voiceModelDownloadService: VoiceModelDownloadService,
    @ApplicationContext private val appContext: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    // Audit v1.0.0 (B1) — « Écouter un extrait » ré-implémenté : les deux
    // contrats domaine (TtsEngine routeur + AudioPlayer gapless), câblés
    // par infrastructure/tts et infrastructure/media dans le graphe Hilt
    // de l'app. feature/settings ne voit que les contrats, jamais les
    // implémentations (Blueprint §12.4).
    private val ttsEngine: TtsEngine,
    private val audioPlayer: AudioPlayer,
    private val ttsCapabilityCatalog: TtsCapabilityCatalog,
    private val voiceModelDownloadScheduler: VoiceModelDownloadScheduler,
    private val regenerateCovers: RegenerateCoversUseCase,
    private val publicationRepository: PublicationRepository,
    // Le lecteur audio est partagé avec la narration : l'extrait doit d'abord la suspendre.
    private val playbackSession: PlaybackSession,
) : ViewModel() {

    /** Sérialise les réécritures du profil vocal actif (audit UX D67). */
    private val voiceProfileMutex = Mutex()

    private val _state = MutableStateFlow(
        SettingsUiState(
            pitchEngines = TtsEngineId.entries
                .filter { ttsCapabilityCatalog.capabilitiesOf(it)?.pitchControl == true }
                .toSet(),
            availableEngines = TtsEngineId.entries.filter { ttsCapabilityCatalog.capabilitiesOf(it) != null },
        ),
    )
    private var previewJob: Job? = null
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.observe().collect { preferences ->
                _state.value = _state.value.copy(preferences = preferences)
            }
        }
        // A.5 — charge les profils vocaux une fois au démarrage
        viewModelScope.launch {
            val profiles = getVoiceProfiles()
            _state.value = _state.value.copy(voiceProfiles = profiles)
        }
        // Lot 6, Palier B — carte Prononciation inline
        viewModelScope.launch {
            pronunciationRuleRepository.observeAll().collect { rules ->
                _state.value = _state.value.copy(pronunciationRules = rules)
            }
        }
        // Lot 6, Palier B — taille réelle du cache à l'ouverture de l'écran
        viewModelScope.launch { refreshCacheSize() }
        // Lot 20 — l'état de téléchargement de la voix est en mémoire
        // (perdu à la navigation) ; au retour sur l'écran, l'installation
        // réelle sur disque fait foi : « installée » si les modèles sont
        // prêts, sans quoi le bouton de téléchargement reste proposé.
        _state.value = _state.value.copy(alignmentInstalled = voiceModelDownloadService.isAlignmentInstalled())
        ContentLanguage.SUPPORTED.filter { voiceModelDownloadService.isVoiceInstalled(it) }.forEach { language ->
            setVoiceDownload(language, com.inktone.domain.service.VoiceDownloadProgress.Complete)
        }
        // Audit UX A7 : le téléchargement tourne en tâche de fond, hors de cet
        // écran ; sa progression se retrouve en revenant aux Réglages.
        ContentLanguage.SUPPORTED.forEach { language ->
            viewModelScope.launch {
                voiceModelDownloadScheduler.progress(language).collect { progress ->
                    if (progress != null) setVoiceDownload(language, progress)
                }
            }
        }
        // Audit v1.0.0 (B1) — fin naturelle de l'extrait (file vidée) ou
        // arrêt explicite : isPreviewing repasse à false. Aucune minuterie
        // au hasard : l'état du lecteur EST la source de vérité.
        viewModelScope.launch {
            audioPlayer.state.collect { playerState ->
                if (playerState == PlayerState.Idle || playerState == PlayerState.Stopped) {
                    if (_state.value.isPreviewing) {
                        _state.value = _state.value.copy(isPreviewing = false)
                    }
                }
            }
        }
    }

    private fun setVoiceDownload(language: ContentLanguage, progress: com.inktone.domain.service.VoiceDownloadProgress?) {
        val downloads = _state.value.voiceDownloads
        _state.value = _state.value.copy(
            voiceDownloads = if (progress == null) downloads - language else downloads + (language to progress),
            alignmentInstalled = voiceModelDownloadService.isAlignmentInstalled(),
        )
    }

    override fun onCleared() {
        previewJob?.cancel()
        audioPlayer.stop()
        super.onCleared()
    }

    fun onIntent(intent: SettingsIntent) {
        viewModelScope.launch {
            // Chaque écriture relit les préférences au moment d'écrire (`update { }`,
            // verrou du profil vocal) : deux intents en rafale ne s'écrasent pas (D67).
            when (intent) {
                is SettingsIntent.SetTheme -> preferencesRepository.update { it.copy(theme = intent.themeId) }
                is SettingsIntent.SetFontSize -> preferencesRepository.update { it.copy(fontSize = intent.fontSize) }
                is SettingsIntent.SetFontFamily -> preferencesRepository.update { it.copy(fontFamily = intent.fontFamily) }
                is SettingsIntent.SelectNarrationLanguage -> {
                    stopPreview()
                    _state.value = _state.value.copy(narrationLanguage = intent.language)
                }
                is SettingsIntent.SetDefaultTtsEngine -> setDefaultTtsEngine(intent.engine)
                is SettingsIntent.SetActiveVoiceProfileVoice ->
                    updateActiveVoiceProfile { it.copy(voice = intent.voice) }
                is SettingsIntent.SetCrashReportingEnabled ->
                    preferencesRepository.update { it.copy(crashReportingEnabled = intent.enabled) }
                is SettingsIntent.SetReduceMotion -> preferencesRepository.update { it.copy(reduceMotion = intent.enabled) }
                is SettingsIntent.SetDynamicColorEnabled ->
                    preferencesRepository.update { it.copy(dynamicColorEnabled = intent.enabled) }
                is SettingsIntent.SetReadingRulerEnabled ->
                    preferencesRepository.update { it.copy(readingRulerEnabled = intent.enabled) }
                is SettingsIntent.SetOnlineMetadataEnabled ->
                    preferencesRepository.update { it.copy(onlineMetadataEnabled = intent.enabled) }
                is SettingsIntent.SetActiveVoiceProfile ->
                    preferencesRepository.update { it.copy(activeVoiceProfileId = intent.profileId) }
                // Lot 6 — thème système (ne touche pas ReadingTheme)
                is SettingsIntent.SetAppTheme ->
                    preferencesRepository.update { it.copy(appTheme = intent.appTheme) }
                // Lot 6 — objectif quotidien et bien-être
                is SettingsIntent.SetDailyGoalMinutes ->
                    preferencesRepository.update { it.copy(dailyGoalMinutes = intent.minutes) }
                // Audit v1.0.0 (B1) — « Écouter un extrait » ré-implémenté :
                // bascule lecture/arrêt d'une phrase d'exemple.
                is SettingsIntent.PlayPreview -> togglePreview(
                    if (_state.value.narrationLanguage == ContentLanguage.ENGLISH) PREVIEW_TEXT_ENGLISH else PREVIEW_TEXT,
                )
                is SettingsIntent.PlayPronunciation -> togglePreview(intent.text)
                is SettingsIntent.StopPreview -> stopPreview()
                // Lot 6 — vitesse et intonation : même cible VoiceProfile que setTtsSpeed() dans ReaderViewModel
                is SettingsIntent.SetVoiceSpeed -> updateActiveVoiceProfile { it.copy(speed = intent.speed) }
                is SettingsIntent.SetVoicePitch -> updateActiveVoiceProfile { it.copy(pitch = intent.pitch) }
                // Lot 6 — présets réversibles (désapplication vers les valeurs par défaut)
                is SettingsIntent.SetAccessibilityPreset -> applyAccessibilityPresetToggle(intent.enabled)
                // Compat — remplacé par SetAccessibilityPreset mais conservé pour les tests existants
                is SettingsIntent.ApplyAccessibilityPreset -> applyAccessibilityPreset()
                // Lot 6 — écouter un extrait : RETIRÉ à l'audit v1.0.0
                // (AUDIT_CONSOLIDATION_V1.md, B1) — l'intent PlayPreview
                // n'était branché sur aucun moteur (no-op) ; le bouton a été
                // retiré de l'UI et l'intent supprimé. À réintroduire avec
                // une vraie PlayTtsPreviewUseCase, pas avant.
                // Lot 10 — point de besoin réel du téléchargement de voix,
                // retiré de l'onboarding (Tâche 10.3). Même mécanisme que
                // l'ancien OnboardingViewModel.startVoiceDownload.
                is SettingsIntent.StartVoiceDownload -> startVoiceDownload(allowMetered = false)
                is SettingsIntent.StartVoiceDownloadOnMobileData -> startVoiceDownload(allowMetered = true)
                is SettingsIntent.CancelVoiceDownload -> cancelVoiceDownload()
                is SettingsIntent.PauseVoiceDownload -> voiceModelDownloadScheduler.pause(_state.value.narrationLanguage)

                // Lot 6, Palier B — carte Données
                is SettingsIntent.RefreshCacheSize -> refreshCacheSize()
                is SettingsIntent.ClearCache -> clearCache()
                is SettingsIntent.ResetPreferences -> preferencesRepository.update { it.withSettingsReset() }
                is SettingsIntent.RegenerateCovers -> regenerateAllCovers()
                is SettingsIntent.RestoreDefaultCovers -> {
                    publicationRepository.resetAllCoversToDefault()
                    _state.value = _state.value.copy(coverStatus = UiText(R.string.settings_covers_replaced))
                }

                // Lot 6, Palier B — carte Prononciation inline
                is SettingsIntent.SavePronunciationRule -> savePronunciationRule(intent)
                is SettingsIntent.TogglePronunciationRule ->
                    pronunciationRuleRepository.save(intent.rule.copy(isEnabled = !intent.rule.isEnabled))
                is SettingsIntent.DeletePronunciationRule -> pronunciationRuleRepository.delete(intent.id)
            }
        }
    }

    // Audit UX A7 : le téléchargement mourait avec cet écran (viewModelScope) ;
    // il est confié à une tâche de fond, annulable depuis la même carte.
    private fun startVoiceDownload(allowMetered: Boolean) {
        voiceModelDownloadScheduler.start(_state.value.narrationLanguage, allowMetered)
    }

    private fun cancelVoiceDownload() {
        val language = _state.value.narrationLanguage
        voiceModelDownloadScheduler.cancel(language)
        setVoiceDownload(language, null)
    }

    /**
     * Audit v1.0.0 (B1) — « Écouter un extrait » ré-implémenté : bascule
     * lecture/arrêt d'une phrase d'exemple avec le profil vocal actif.
     * Même chemin que le Reader (TtsEngine → AudioSegment PCM → AudioPlayer
     * gapless), sans l'ordonnanceur : une seule phrase, enqueue + play.
     * L'échec de synthèse n'est jamais silencieux : le repli interne
     * (FallbackTtsEngine) couvre Sherpa, un échec résiduel remonte dans
     * `previewError` affiché sous le bouton.
     */
    private fun stopPreview() {
        if (!_state.value.isPreviewing) return
        previewJob?.cancel()
        previewJob = null
        audioPlayer.stop()
        _state.value = _state.value.copy(isPreviewing = false, previewError = null)
    }

    private fun togglePreview(text: String) {
        if (_state.value.isPreviewing) {
            stopPreview()
            return
        }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _state.value = _state.value.copy(isPreviewing = true, previewError = null)
            try {
                val prefs = preferencesRepository.get()
                val profile = voiceProfileRepository.profileFor(prefs, _state.value.narrationLanguage)
                val sample = Sentence(
                    index = 0,
                    text = text,
                    startOffset = 0,
                    endOffset = text.length,
                )
                // La synthèse peut être longue (moteur local) : jamais sur Main.
                val segment = withContext(ioDispatcher) { ttsEngine.synthesize(sample, profile) }
                playbackSession.pauseForOtherAudio()
                audioPlayer.sampleRate = segment.sampleRate
                audioPlayer.enqueue(segment)
                audioPlayer.play()
                // Fin naturelle : le segment complet est déjà synthétisé, sa
                // durée est donc connue. GaplessPlaybackCore ne passe PAS à
                // Idle quand sa file se vide (il attend des segments suivants,
                // `pollTimeoutMs`) — sans ce délai borné, le bouton resterait
                // sur « Arrêter l'extrait » après la fin de l'audio.
                delay(segment.durationMs + PREVIEW_END_MARGIN_MS)
                if (_state.value.isPreviewing) {
                    audioPlayer.stop()
                    _state.value = _state.value.copy(isPreviewing = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isPreviewing = false,
                    previewError = UiText(R.string.settings_preview_failed),
                )
            }
        }
    }

    private companion object {
        /** Phrase d'exemple — courte, française, avec ponctuation de fin. */
        const val PREVIEW_TEXT = "Bonjour. Voici un aperçu de la voix choisie."
        const val PREVIEW_TEXT_ENGLISH = "Hello. This is a preview of the selected voice."

        /** Marge après la fin du segment avant l'arrêt propre du lecteur. */
        const val PREVIEW_END_MARGIN_MS = 300L
    }

    /** Lot 6, Palier B — taille réelle occupée par `Context.cacheDir`, pas une estimation. */
    private suspend fun refreshCacheSize() {
        val size = withContext(ioDispatcher) {
            appContext.cacheDir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        }
        _state.value = _state.value.copy(cacheSizeBytes = size)
    }

    /** Lot 6, Palier B — n'est appelé qu'après confirmation côté UI (aucune action destructive sans elle). */
    private suspend fun regenerateAllCovers() {
        if (_state.value.coverRegeneration != null) return
        _state.value = _state.value.copy(coverRegeneration = CoverProgress(0, 0), coverStatus = null)
        val result = regenerateCovers { processed, total ->
            _state.value = _state.value.copy(coverRegeneration = CoverProgress(processed, total))
        }
        val succeeded = result.processed - result.failed
        _state.value = _state.value.copy(
            coverRegeneration = null,
            coverStatus = UiText(R.string.settings_covers_regenerated, succeeded, result.processed),
        )
    }

    private suspend fun clearCache() {
        _state.value = _state.value.copy(isClearingCache = true)
        withContext(ioDispatcher) {
            appContext.cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
        }
        refreshCacheSize()
        _state.value = _state.value.copy(isClearingCache = false)
    }

    /**
     * Lot 6, Palier B — ajout ou édition d'une règle. Sur édition
     * (`id` non-null), l'état `isEnabled` de la règle existante est
     * préservé — reconstruire un `PronunciationRule` par défaut aurait
     * silencieusement réactivé une règle désactivée par l'utilisateur.
     */
    private suspend fun savePronunciationRule(intent: SettingsIntent.SavePronunciationRule) {
        // Une règle inapplicable (motif mal formé, groupe absent…) serait
        // ignorée en silence à chaque synthèse : refusée ici, signalée par le
        // dialogue de saisie qui applique la même vérification.
        if (PronunciationRule.problemOf(intent.originalText, intent.replacementText, intent.isRegex) != null) return
        val existing = intent.id?.let { id -> _state.value.pronunciationRules.find { it.id == id } }
        pronunciationRuleRepository.save(
            PronunciationRule(
                id = intent.id ?: UUID.randomUUID().toString(),
                originalText = intent.originalText,
                replacementText = intent.replacementText,
                isRegex = intent.isRegex,
                isEnabled = existing?.isEnabled ?: true,
                // Un motif gère lui-même ses limites ; seul un motif porte un nom.
                wholeWord = intent.wholeWord && !intent.isRegex,
                label = intent.label?.trim()?.takeIf { it.isNotEmpty() && intent.isRegex },
            ),
        )
    }

    /**
     * Lot 6 — met à jour le profil vocal actif (vitesse, intonation, voix).
     * Si aucun profil n'est actif, part du profil par défaut du domaine
     * (VoiceProfile.defaultFor) et l'enregistre. Même cible que setTtsSpeed() dans ReaderViewModel : un seul
     * champ dans la base, pas un second emplacement.
     */
    private suspend fun updateActiveVoiceProfile(update: (VoiceProfile) -> VoiceProfile) {
        // Relu et réécrit sous verrou : vitesse puis intonation en rafale ne
        // repartent pas du même profil, l'une effaçant l'autre (audit UX D67).
        voiceProfileMutex.withLock {
            val prefs = preferencesRepository.get()
            val language = _state.value.narrationLanguage
            val updated = update(voiceProfileRepository.profileFor(prefs, language))
            voiceProfileRepository.save(updated)
            if (prefs.voiceProfileIdFor(language) != updated.id) {
                preferencesRepository.update { it.withVoiceProfileId(language, updated.id) }
            }
        }
        // Recharger les profils pour mettre à jour l'UI
        _state.value = _state.value.copy(voiceProfiles = getVoiceProfiles())
    }

    /**
     * Lot 14, Tâche 4.1 — corrige le défaut préalable n°2 du plan : changer
     * de moteur mettait à jour `defaultTtsEngine` SANS synchroniser le
     * `VoiceProfile` actif. Or `SelectiveTtsEngine` route sur
     * `voiceProfile.engine` : sans cette synchronisation, sélectionner Edge
     * ne routerait jamais vers Edge (resolveVoiceProfile retombe sur l'ancien
     * profil ou le repli ANDROID_NATIVE).
     */
    private suspend fun setDefaultTtsEngine(engine: TtsEngineId) {
        val language = _state.value.narrationLanguage
        // Le moteur des préférences est celui du français ; une autre langue ne change que son profil.
        if (language == ContentLanguage.FRENCH) preferencesRepository.update { it.copy(defaultTtsEngine = engine) }
        updateActiveVoiceProfile {
            it.copy(engine = engine, voice = defaultVoiceFor(engine, language))
        }
    }


    /**
     * Lot 6/9 — Préset Accessibilité (toggle réversible).
     * ON : OpenDyslexic + 24sp + ReadingTheme.PAPIER_CLAIR (Lot 9 — id du
     * thème intégré remplaçant l'ancien `ReadingTheme.LIGHT`) + reduceMotion
     * + readingRuler + bascule de la bibliothèque en mode Liste (décision
     * actée au lot 2b — cohérent avec l'esprit du préréglage :
     * reconnaissance d'un livre par le texte plutôt que par la seule
     * couverture).
     * OFF : retour à l'état d'avant l'activation (audit UX A11).
     */
    private suspend fun applyAccessibilityPresetToggle(enabled: Boolean) {
        if (enabled) {
            preferencesRepository.update {
                it.copy(
                    fontSize = 24,
                    theme = ReadingTheme.PAPIER_CLAIR.id,
                    fontFamily = FontFamily.OPEN_DYSLEXIC,
                    reduceMotion = true,
                    readingRulerEnabled = true,
                    libraryLayoutMode = "LIST",
                    accessibilityPresetBackup = AccessibilityPresetBackup(
                        fontSize = it.fontSize,
                        theme = it.theme,
                        fontFamily = it.fontFamily,
                        reduceMotion = it.reduceMotion,
                        readingRulerEnabled = it.readingRulerEnabled,
                        libraryLayoutMode = it.libraryLayoutMode,
                    ),
                )
            }
        } else {
            val defaults = UserPreferences()
            preferencesRepository.update {
                val previous = it.accessibilityPresetBackup ?: AccessibilityPresetBackup(
                    fontSize = defaults.fontSize,
                    theme = defaults.theme,
                    fontFamily = defaults.fontFamily,
                    reduceMotion = defaults.reduceMotion,
                    readingRulerEnabled = defaults.readingRulerEnabled,
                    libraryLayoutMode = defaults.libraryLayoutMode,
                )
                it.copy(
                    fontSize = previous.fontSize,
                    theme = previous.theme,
                    fontFamily = previous.fontFamily,
                    reduceMotion = previous.reduceMotion,
                    readingRulerEnabled = previous.readingRulerEnabled,
                    libraryLayoutMode = previous.libraryLayoutMode,
                    accessibilityPresetBackup = null,
                )
            }
        }
    }
}
