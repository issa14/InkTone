package com.inktone.feature.settings

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.usecase.RegenerateCoversUseCase
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.Publication
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakePublicationParser
import androidx.test.core.app.ApplicationProvider
import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakeTtsCapabilityCatalog
import com.inktone.core.testing.fake.FakeVoiceModelDownloadScheduler
import com.inktone.core.testing.fake.FakeTtsEngine
import com.inktone.core.testing.fake.FakeVoiceModelDownloadService
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.core.ui.UiText
import com.inktone.domain.model.AppTheme
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.PronunciationRule
import com.inktone.domain.model.ReadingTheme
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.repository.VoiceProfileRepository
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.service.AudioPlayer
import com.inktone.domain.service.TtsCapabilityCatalog
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.PlaybackPosition
import com.inktone.domain.service.PlayerState
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.service.VoiceModelDownloadService
import com.inktone.domain.usecase.ApplyAccessibilityPresetUseCase
import com.inktone.domain.usecase.GetVoiceProfilesUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Lot 6, Tâche 6.6 — tests du palier A. Se concentre sur ce que le
 * ViewModel peut garantir seul (écriture des préférences et du profil
 * vocal) ; le calcul de l'état "toggle éteint si un réglage manuel a été
 * changé" vit dans SettingsScreen.kt (dérivé de UserPreferences), pas
 * testé ici séparément — non couvert par un test Compose dans ce palier.
 *
 * Lot 6, Tâche 6.9 (Palier B) : cache réel (Robolectric — `Context.cacheDir`
 * exige un vrai environnement Android, indisponible en JVM pur) et carte
 * Prononciation inline. L'export/import de sauvegarde (`BackupManager`,
 * module `data`) n'est pas testé ici : il vit dans `BackupViewModel`
 * (module `app`), hors de portée de `feature/settings`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(dispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    private fun viewModel(
        preferencesRepository: FakePreferencesRepository = FakePreferencesRepository(),
        voiceProfileRepository: VoiceProfileRepository = FakeVoiceProfileRepository(),
        pronunciationRuleRepository: FakePronunciationRuleRepository = FakePronunciationRuleRepository(),
        voiceModelDownloadService: VoiceModelDownloadService = FakeVoiceModelDownloadService(),
        ttsEngine: TtsEngine = FakeTtsEngine(),
        audioPlayer: AudioPlayer = FakeAudioPlayer(),
        ttsCapabilityCatalog: TtsCapabilityCatalog = FakeTtsCapabilityCatalog(),
        voiceModelDownloadScheduler: FakeVoiceModelDownloadScheduler = FakeVoiceModelDownloadScheduler(),
        publicationRepository: FakePublicationRepository = FakePublicationRepository(),
        publicationParser: FakePublicationParser = FakePublicationParser(),
        playbackSession: FakePlaybackSession = FakePlaybackSession(),
    ) = SettingsViewModel(
        preferencesRepository,
        ApplyAccessibilityPresetUseCase(preferencesRepository),
        GetVoiceProfilesUseCase(voiceProfileRepository),
        voiceProfileRepository,
        pronunciationRuleRepository,
        voiceModelDownloadService,
        ApplicationProvider.getApplicationContext(),
        // Même dispatcher que Dispatchers.setMain(dispatcher) ci-dessus : sans
        // ça, withContext(Dispatchers.IO) saute sur un vrai pool de threads
        // qu'advanceUntilIdle() (kotlinx-coroutines-test) ne voit pas, et la
        // coroutine reprend en temps réel — course avec l'assertion (trouvé
        // par un échec intermittent, pas en théorie).
        dispatcher,
        ttsEngine,
        audioPlayer,
        ttsCapabilityCatalog,
        voiceModelDownloadScheduler,
        RegenerateCoversUseCase(publicationRepository, publicationParser),
        publicationRepository,
        playbackSession,
    )

    // ADR-035 : la variante play n'embarque pas Edge, le sélecteur ne le propose pas.
    @Test
    fun `seuls les moteurs embarques sont proposes au choix`() = runTest {
        val vm = viewModel(
            ttsCapabilityCatalog = FakeTtsCapabilityCatalog(
                installedEngines = setOf(TtsEngineId.SHERPA_ONNX, TtsEngineId.ANDROID_NATIVE),
            ),
        )

        assertEquals(listOf(TtsEngineId.SHERPA_ONNX, TtsEngineId.ANDROID_NATIVE), vm.state.value.availableEngines)
    }

    @Test
    fun `l intonation n est proposee que pour les moteurs qui l appliquent`() = runTest {
        // Audit UX A16 : le curseur s'affichait quel que soit le moteur.
        val vm = viewModel(ttsCapabilityCatalog = FakeTtsCapabilityCatalog(setOf(TtsEngineId.EDGE_TTS)))

        assertEquals(setOf(TtsEngineId.EDGE_TTS), vm.state.value.pitchEngines)
    }

    @Test
    fun `l intonation reglee est enregistree dans le profil vocal actif`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val voiceProfileRepository = FakeVoiceProfileRepository()
        val vm = viewModel(preferencesRepository = preferencesRepository, voiceProfileRepository = voiceProfileRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetVoicePitch(1.3f))
        dispatcher.scheduler.advanceUntilIdle()

        val activeId = preferencesRepository.get().activeVoiceProfileId
        assertEquals(1.3f, voiceProfileRepository.getById(activeId!!)!!.pitch)
    }

    @Test
    fun `changer de moteur synchronise le VoiceProfile actif - defaut prealable n2`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val voiceProfileRepository = FakeVoiceProfileRepository()
        val vm = viewModel(preferencesRepository, voiceProfileRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetDefaultTtsEngine(TtsEngineId.EDGE_TTS))
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferencesRepository.get()
        assertEquals(TtsEngineId.EDGE_TTS, prefs.defaultTtsEngine)

        // Le profil actif doit exister et porter le moteur Edge — sans cela,
        // SelectiveTtsEngine (qui route sur voiceProfile.engine) ne routerait
        // jamais vers Edge : resolveVoiceProfile retomberait sur le repli.
        val activeProfile = voiceProfileRepository.getById(prefs.activeVoiceProfileId!!)
        assertTrue("un profil actif doit être créé", activeProfile != null)
        assertEquals(TtsEngineId.EDGE_TTS, activeProfile!!.engine)
        assertEquals("fr-FR-DeniseNeural", activeProfile.voice)
    }

    @Test
    fun `choisir une voix met a jour le profil actif`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val voiceProfileRepository = FakeVoiceProfileRepository()
        val vm = viewModel(preferencesRepository, voiceProfileRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetDefaultTtsEngine(TtsEngineId.EDGE_TTS))
        dispatcher.scheduler.advanceUntilIdle()
        vm.onIntent(SettingsIntent.SetActiveVoiceProfileVoice("fr-FR-RemyMultilingualNeural"))
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferencesRepository.get()
        val activeProfile = voiceProfileRepository.getById(prefs.activeVoiceProfileId!!)
        assertEquals("fr-FR-RemyMultilingualNeural", activeProfile!!.voice)
    }

    @Test
    fun `le preset Accessibilite applique tous ses reglages y compris le mode Liste`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val vm = viewModel(preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetAccessibilityPreset(true))
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferencesRepository.get()
        assertEquals(FontFamily.OPEN_DYSLEXIC, prefs.fontFamily)
        assertEquals(24, prefs.fontSize)
        assertEquals(ReadingTheme.PAPIER_CLAIR.id, prefs.theme)
        assertEquals(true, prefs.reduceMotion)
        assertEquals("LIST", prefs.libraryLayoutMode)
    }

    @Test
    fun `desactiver le preset Accessibilite defait tous les reglages qu il a poses`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val vm = viewModel(preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetAccessibilityPreset(true))
        dispatcher.scheduler.advanceUntilIdle()
        vm.onIntent(SettingsIntent.SetAccessibilityPreset(false))
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferencesRepository.get()
        assertEquals(FontFamily.DEFAULT, prefs.fontFamily)
        assertEquals(18, prefs.fontSize)
        assertEquals(ReadingTheme.DEFAULT.id, prefs.theme)
        assertEquals(false, prefs.reduceMotion)
        assertEquals("GRID_DETAILED", prefs.libraryLayoutMode)
    }

    /**
     * Audit UX A11 : désactiver « Accessibilité » remettait les valeurs par
     * défaut, pas les réglages d'avant : un lecteur en Sépia et Serif se
     * retrouvait en Papier Clair, police système, 18 sp, grille détaillée.
     */
    @Test
    fun `desactiver le preset Accessibilite restaure les reglages d avant`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        preferencesRepository.update(
            UserPreferences(
                theme = "sepia_vintage", fontSize = 21, fontFamily = FontFamily.SERIF,
                reduceMotion = false, readingRulerEnabled = false, libraryLayoutMode = "GRID_COMPACT",
            ),
        )
        val before = preferencesRepository.get()
        val vm = viewModel(preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetAccessibilityPreset(true))
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(24, preferencesRepository.get().fontSize)
        vm.onIntent(SettingsIntent.SetAccessibilityPreset(false))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(before, preferencesRepository.get())
    }

    @Test
    fun `le theme systeme et le theme de lecture sont deux valeurs independantes`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val vm = viewModel(preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetAppTheme(AppTheme.DARK))
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferencesRepository.get()
        assertEquals(AppTheme.DARK, prefs.appTheme)
        assertEquals(ReadingTheme.DEFAULT.id, prefs.theme) // inchangé
    }

    @Test
    fun `la vitesse d elocution ecrit dans le profil vocal actif, meme cible que le panneau lecteur`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val voiceProfileRepository = FakeVoiceProfileRepository()
        val profile = VoiceProfile(id = "vp-1", engine = TtsEngineId.SHERPA_ONNX, voice = "fr-1", language = "fr")
        voiceProfileRepository.save(profile)
        preferencesRepository.update(preferencesRepository.get().copy(activeVoiceProfileId = "vp-1"))
        val vm = viewModel(preferencesRepository, voiceProfileRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetVoiceSpeed(1.5f))
        dispatcher.scheduler.advanceUntilIdle()

        val updated = voiceProfileRepository.getById("vp-1")
        assertEquals(1.5f, updated?.speed)
        // La vitesse reste dans VoiceProfile, pas un second emplacement dans UserPreferences.
        assertNotEquals(null, updated)
    }

    /**
     * Audit UX D67 : vitesse puis intonation en rafale. Sans verrou, les deux
     * coroutines lisent le même profil (le `yield` de la lecture les entrelace)
     * et la seconde écriture efface la première.
     */
    @Test
    fun `vitesse et intonation en rafale sont toutes deux conservees`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val stored = FakeVoiceProfileRepository()
        val interleaving = object : VoiceProfileRepository by stored {
            override suspend fun getById(id: String): VoiceProfile? {
                val profile = stored.getById(id)
                yield()
                return profile
            }
        }
        stored.save(VoiceProfile(id = "vp-1", engine = TtsEngineId.SHERPA_ONNX, voice = "fr-1", language = "fr"))
        preferencesRepository.update { it.copy(activeVoiceProfileId = "vp-1") }
        val vm = viewModel(preferencesRepository, interleaving)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetVoiceSpeed(1.5f))
        vm.onIntent(SettingsIntent.SetVoicePitch(1.3f))
        dispatcher.scheduler.advanceUntilIdle()

        val updated = stored.getById("vp-1")
        assertEquals(1.5f, updated?.speed)
        assertEquals(1.3f, updated?.pitch)
    }

    @Test
    fun `l objectif quotidien se met a jour`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val vm = viewModel(preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetDailyGoalMinutes(45))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(45, preferencesRepository.get().dailyGoalMinutes)
    }

    @Test
    fun `reinitialiser les parametres revient aux valeurs par defaut`() = runTest {
        val preferencesRepository = FakePreferencesRepository()
        val vm = viewModel(preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SetDailyGoalMinutes(90))
        vm.onIntent(SettingsIntent.SetAppTheme(AppTheme.DARK))
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.ResetPreferences)
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferencesRepository.get()
        assertEquals(30, prefs.dailyGoalMinutes)
        assertEquals(AppTheme.SYSTEM, prefs.appTheme)
    }

    @Test
    fun `reinitialiser les parametres conserve le parcours l identite de l appareil et la synchronisation`() = runTest {
        // Avant le correctif, la réinitialisation écrivait `UserPreferences()`
        // entier : retour à l'onboarding (hasSeenOnboarding pilote la
        // destination de départ), nouvelle identité d'appareil et compte de
        // synchronisation effacé.
        val preferencesRepository = FakePreferencesRepository()
        preferencesRepository.update(
            preferencesRepository.get().copy(
                hasSeenOnboarding = true,
                hasPromptedVoiceDownload = true,
                deviceId = "device-1",
                deviceDisplayName = "Téléphone d'Issa",
                syncProvider = "GOOGLE_DRIVE",
                syncAccountLabel = "compte",
                syncLinkedAt = 1_000L,
                syncLastSyncAt = 2_000L,
                syncAutoEnabled = true,
                syncWifiOnly = true,
                recentAnnotationColors = listOf(com.inktone.domain.model.AnnotationColor.GREEN),
                dailyGoalMinutes = 90,
            ),
        )
        val vm = viewModel(preferencesRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.ResetPreferences)
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferencesRepository.get()
        assertEquals(30, prefs.dailyGoalMinutes)
        assertTrue(prefs.hasSeenOnboarding)
        assertTrue(prefs.hasPromptedVoiceDownload)
        assertEquals("device-1", prefs.deviceId)
        assertEquals("Téléphone d'Issa", prefs.deviceDisplayName)
        assertEquals("GOOGLE_DRIVE", prefs.syncProvider)
        assertEquals("compte", prefs.syncAccountLabel)
        assertEquals(1_000L, prefs.syncLinkedAt)
        assertEquals(2_000L, prefs.syncLastSyncAt)
        assertTrue(prefs.syncAutoEnabled)
        assertTrue(prefs.syncWifiOnly)
        assertEquals(listOf(com.inktone.domain.model.AnnotationColor.GREEN), prefs.recentAnnotationColors)
    }

    @Test
    fun `mot entier et nom ne sont gardes que la ou ils ont un sens`() = runTest {
        val ruleRepository = FakePronunciationRuleRepository()
        val vm = viewModel(pronunciationRuleRepository = ruleRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(
            SettingsIntent.SavePronunciationRule(
                id = "simple", originalText = "Gu", replacementText = "Gou", isRegex = false,
                wholeWord = true, label = "ignoré",
            ),
        )
        vm.onIntent(
            SettingsIntent.SavePronunciationRule(
                id = "avance", originalText = "\\bHa\\b", replacementText = "Ah", isRegex = true,
                wholeWord = true, label = "  Rires  ",
            ),
        )
        dispatcher.scheduler.advanceUntilIdle()

        val rules = vm.state.value.pronunciationRules.associateBy { it.id }
        assertTrue(rules.getValue("simple").wholeWord)
        assertEquals(null, rules.getValue("simple").label)
        assertEquals(false, rules.getValue("avance").wholeWord)
        assertEquals("Rires", rules.getValue("avance").label)
    }

    @Test
    fun `ajouter une regle de prononciation l ajoute a l etat`() = runTest {
        val ruleRepository = FakePronunciationRuleRepository()
        val vm = viewModel(pronunciationRuleRepository = ruleRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SavePronunciationRule(id = null, originalText = "Dr.", replacementText = "Docteur", isRegex = false))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, vm.state.value.pronunciationRules.size)
        val rule = vm.state.value.pronunciationRules.single()
        assertEquals("Dr.", rule.originalText)
        assertEquals("Docteur", rule.replacementText)
        assertTrue(rule.isEnabled) // valeur par défaut sur création
    }

    @Test
    fun `une regle regex inapplicable n est pas enregistree`() = runTest {
        // Avant : enregistrée, affichée active, ignorée en silence à chaque
        // synthèse (PronunciationRuleApplier rattrape l'exception).
        val ruleRepository = FakePronunciationRuleRepository()
        val vm = viewModel(pronunciationRuleRepository = ruleRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SavePronunciationRule(id = null, originalText = "[Dr", replacementText = "Docteur", isRegex = true))
        vm.onIntent(SettingsIntent.SavePronunciationRule(id = null, originalText = "Dr", replacementText = "$1", isRegex = true))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.state.value.pronunciationRules.isEmpty())
    }

    @Test
    fun `editer une regle preserve son etat isEnabled existant`() = runTest {
        val ruleRepository = FakePronunciationRuleRepository()
        ruleRepository.save(
            PronunciationRule(id = "r1", originalText = "Dr.", replacementText = "Docteur", isEnabled = false),
        )
        val vm = viewModel(pronunciationRuleRepository = ruleRepository)
        dispatcher.scheduler.advanceUntilIdle()

        // L'édition change le texte, mais ne doit pas réactiver une règle
        // désactivée par l'utilisateur — reconstruire un PronunciationRule
        // par défaut l'aurait fait silencieusement.
        vm.onIntent(SettingsIntent.SavePronunciationRule(id = "r1", originalText = "Dr", replacementText = "Docteur", isRegex = false))
        dispatcher.scheduler.advanceUntilIdle()

        val rule = vm.state.value.pronunciationRules.single { it.id == "r1" }
        assertEquals("Dr", rule.originalText)
        assertEquals(false, rule.isEnabled)
    }

    @Test
    fun `basculer une regle inverse son etat isEnabled`() = runTest {
        val ruleRepository = FakePronunciationRuleRepository()
        val rule = PronunciationRule(id = "r1", originalText = "Dr.", replacementText = "Docteur", isEnabled = true)
        ruleRepository.save(rule)
        val vm = viewModel(pronunciationRuleRepository = ruleRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.TogglePronunciationRule(rule))
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, vm.state.value.pronunciationRules.single { it.id == "r1" }.isEnabled)
    }

    @Test
    fun `supprimer une regle la retire de l etat`() = runTest {
        val ruleRepository = FakePronunciationRuleRepository()
        ruleRepository.save(PronunciationRule(id = "r1", originalText = "Dr.", replacementText = "Docteur"))
        val vm = viewModel(pronunciationRuleRepository = ruleRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.DeletePronunciationRule("r1"))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.state.value.pronunciationRules.isEmpty())
    }

    @Test
    fun `une regle avec un texte d origine vide n est pas enregistree`() = runTest {
        val ruleRepository = FakePronunciationRuleRepository()
        val vm = viewModel(pronunciationRuleRepository = ruleRepository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SavePronunciationRule(id = null, originalText = "   ", replacementText = "x", isRegex = false))
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(vm.state.value.pronunciationRules.isEmpty())
    }

    @Test
    fun `la taille du cache est calculee au demarrage puis apres vidage`() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val tempFile = java.io.File(context.cacheDir, "test-cache-file.bin")
        tempFile.writeBytes(ByteArray(2048))

        val vm = viewModel()
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue("la taille doit refléter le fichier réel", vm.state.value.cacheSizeBytes >= 2048)

        vm.onIntent(SettingsIntent.ClearCache)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(0L, vm.state.value.cacheSizeBytes)
        assertEquals(false, tempFile.exists())
    }

    // ───── Lot 10, Tâche 10.3 — point de besoin réel du téléchargement de voix ─────

    @Test
    fun `StartVoiceDownload confie le telechargement a la tache de fond et reflete sa progression`() = runTest {
        // Audit UX A7 : le téléchargement ne vit plus dans cet écran, il
        // survit à sa fermeture ; l'écran ne fait que lancer et suivre.
        val scheduler = FakeVoiceModelDownloadScheduler()
        val vm = viewModel(
            voiceModelDownloadService = FakeVoiceModelDownloadService(emptyList(), installed = false),
            voiceModelDownloadScheduler = scheduler,
        )
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(null, vm.state.value.voiceDownloadProgress)

        vm.onIntent(SettingsIntent.StartVoiceDownload)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, scheduler.startCount)

        scheduler.progressFlow.value = com.inktone.domain.service.VoiceDownloadProgress.InProgress(50, 100)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(com.inktone.domain.service.VoiceDownloadProgress.InProgress(50, 100), vm.state.value.voiceDownloadProgress)

        scheduler.progressFlow.value = com.inktone.domain.service.VoiceDownloadProgress.Complete
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(com.inktone.domain.service.VoiceDownloadProgress.Complete, vm.state.value.voiceDownloadProgress)
    }

    @Test
    fun `le telechargement attend le Wi-Fi sauf accord explicite pour le reseau mobile`() = runTest {
        val scheduler = FakeVoiceModelDownloadScheduler()
        val vm = viewModel(
            voiceModelDownloadService = FakeVoiceModelDownloadService(emptyList(), installed = false),
            voiceModelDownloadScheduler = scheduler,
        )
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.StartVoiceDownload)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(false, scheduler.lastAllowMetered)

        scheduler.progressFlow.value = com.inktone.domain.service.VoiceDownloadProgress.WaitingForUnmeteredNetwork
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(com.inktone.domain.service.VoiceDownloadProgress.WaitingForUnmeteredNetwork, vm.state.value.voiceDownloadProgress)

        vm.onIntent(SettingsIntent.StartVoiceDownloadOnMobileData)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(true, scheduler.lastAllowMetered)
        assertEquals(2, scheduler.startCount)
    }

    @Test
    fun `CancelVoiceDownload annule la tache de fond et efface la progression`() = runTest {
        val scheduler = FakeVoiceModelDownloadScheduler()
        val vm = viewModel(
            voiceModelDownloadService = FakeVoiceModelDownloadService(emptyList(), installed = false),
            voiceModelDownloadScheduler = scheduler,
        )
        scheduler.progressFlow.value = com.inktone.domain.service.VoiceDownloadProgress.InProgress(50, 100)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.CancelVoiceDownload)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, scheduler.cancelCount)
        assertEquals(null, vm.state.value.voiceDownloadProgress)
    }

    @Test
    fun `PauseVoiceDownload arrete la tache de fond et affiche la pause`() = runTest {
        val scheduler = FakeVoiceModelDownloadScheduler()
        val vm = viewModel(
            voiceModelDownloadService = FakeVoiceModelDownloadService(emptyList(), installed = false),
            voiceModelDownloadScheduler = scheduler,
        )
        scheduler.progressFlow.value = com.inktone.domain.service.VoiceDownloadProgress.InProgress(50, 100)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.PauseVoiceDownload)
        scheduler.progressFlow.value = com.inktone.domain.service.VoiceDownloadProgress.Paused(50, 100)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, scheduler.pauseCount)
        assertEquals(0, scheduler.cancelCount)
        assertEquals(com.inktone.domain.service.VoiceDownloadProgress.Paused(50, 100), vm.state.value.voiceDownloadProgress)
    }

    // ADR-031 : un ancien utilisateur d'upmc a l'alignement mais pas siwis ; seule la voix reste à télécharger.
    @Test
    fun `l alignement deja installe est signale meme sans voix installee`() = runTest {
        val vm = viewModel(
            voiceModelDownloadService = FakeVoiceModelDownloadService(emptyList(), installed = false, alignmentInstalled = true),
        )
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(true, vm.state.value.alignmentInstalled)
        assertEquals(null, vm.state.value.voiceDownloadProgress)
    }

    // ───── Audit v1.0.0 (B1) — « Écouter un extrait » ré-implémenté ─────

    @Test
    fun `PlayPreview synthetise joue puis s arrete naturellement a la fin du segment`() = runTest {
        val audioPlayer = FakeAudioPlayer()
        val vm = viewModel(audioPlayer = audioPlayer)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.PlayPreview)
        // runCurrent : la synthèse et le play ont eu lieu, le délai de fin
        // n'est pas encore écoulé → l'extrait « joue ».
        dispatcher.scheduler.runCurrent()
        assertEquals(1, audioPlayer.enqueued.size)
        assertEquals(1, audioPlayer.playCount)
        assertEquals(true, vm.state.value.isPreviewing)

        // advanceUntilIdle : la durée du segment (0 ms chez le fake) + marge
        // est écoulée → arrêt propre, retour à l'état initial.
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, audioPlayer.stopCount)
        assertEquals(false, vm.state.value.isPreviewing)
        assertEquals(null, vm.state.value.previewError)
    }

    @Test
    fun `PlayPreview suspend la narration avant de jouer l extrait`() = runTest {
        // Lecteur audio partagé : mis en file derrière la narration, l'extrait
        // faisait d'abord entendre l'ancienne voix.
        val playbackSession = FakePlaybackSession()
        val vm = viewModel(playbackSession = playbackSession)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.PlayPreview)
        dispatcher.scheduler.runCurrent()

        assertEquals(1, playbackSession.pauseForOtherAudioCount)
    }

    @Test
    fun `PlayPreview une seconde fois arrete la lecture`() = runTest {
        val audioPlayer = FakeAudioPlayer()
        val vm = viewModel(audioPlayer = audioPlayer)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.PlayPreview)
        dispatcher.scheduler.runCurrent()
        assertEquals(true, vm.state.value.isPreviewing)

        vm.onIntent(SettingsIntent.PlayPreview)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, audioPlayer.stopCount)
        assertEquals(false, vm.state.value.isPreviewing)
    }

    @Test
    fun `PlayPreview en echec de synthese affiche une erreur au lieu d echouer en silence`() = runTest {
        val failingEngine = object : TtsEngine {
            override val id = TtsEngineId.ANDROID_NATIVE
            override val capabilities = com.inktone.domain.service.TtsCapabilities(
                offline = true, wordTimestamps = false, sentenceTimestamps = false,
                languages = listOf("fr"), streamingSynthesis = false,
                speedControl = true, pitchControl = true, modelSizeMb = 0, license = "test",
            )
            override suspend fun synthesize(
                sentence: com.inktone.domain.model.Sentence,
                voiceProfile: VoiceProfile,
            ): AudioSegment = throw IllegalStateException("moteur indisponible")
            override fun observePlaybackEvents(): kotlinx.coroutines.flow.Flow<com.inktone.domain.service.PlaybackEvent> =
                kotlinx.coroutines.flow.emptyFlow()
        }
        val vm = viewModel(ttsEngine = failingEngine)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.PlayPreview)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(false, vm.state.value.isPreviewing)
        assertEquals(UiText(R.string.settings_preview_failed), vm.state.value.previewError)
    }

    @Test
    fun `PlayPronunciation fait entendre le texte de la regle puis StopPreview l arrete`() = runTest {
        val spoken = mutableListOf<String>()
        val recordingEngine = object : TtsEngine {
            override val id = TtsEngineId.ANDROID_NATIVE
            override val capabilities = com.inktone.domain.service.TtsCapabilities(
                offline = true, wordTimestamps = false, sentenceTimestamps = false,
                languages = listOf("fr"), streamingSynthesis = false,
                speedControl = true, pitchControl = true, modelSizeMb = 0, license = "test",
            )
            override suspend fun synthesize(
                sentence: com.inktone.domain.model.Sentence,
                voiceProfile: VoiceProfile,
            ): AudioSegment {
                spoken += sentence.text
                return AudioSegment(audioData = ByteArray(0), durationMs = 60_000L, wordTimestamps = emptyList(), sampleRate = 16000)
            }
            override fun observePlaybackEvents(): kotlinx.coroutines.flow.Flow<com.inktone.domain.service.PlaybackEvent> =
                kotlinx.coroutines.flow.emptyFlow()
        }
        val audioPlayer = FakeAudioPlayer()
        val vm = viewModel(ttsEngine = recordingEngine, audioPlayer = audioPlayer)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.PlayPronunciation("Gou"))
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf("Gou"), spoken)
        assertEquals(true, vm.state.value.isPreviewing)

        vm.onIntent(SettingsIntent.StopPreview)
        dispatcher.scheduler.runCurrent()
        assertEquals(false, vm.state.value.isPreviewing)
        assertEquals(1, audioPlayer.stopCount)

        // Sans écoute en cours, StopPreview ne fait rien.
        vm.onIntent(SettingsIntent.StopPreview)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, audioPlayer.stopCount)
    }

    /** Faux lecteur gapless — enregistre les appels, aucun matériel audio. */
    private class FakeAudioPlayer : AudioPlayer {
        val enqueued = mutableListOf<AudioSegment>()
        var playCount = 0
        var stopCount = 0
        private val _state = MutableStateFlow<PlayerState>(PlayerState.Idle)
        private val _playbackPosition = MutableStateFlow(PlaybackPosition(0, 16000, null, false))
        override val state: StateFlow<PlayerState> = _state
        override val playbackPosition: StateFlow<PlaybackPosition> = _playbackPosition
        override var sampleRate: Int = 16000
        override val pendingCount: Int get() = enqueued.size

        override fun enqueue(segment: AudioSegment) { enqueued.add(segment) }
        override fun play() { playCount++; _state.value = PlayerState.Playing }
        override fun pause() { _state.value = PlayerState.Paused }
        override fun resume() { _state.value = PlayerState.Playing }
        override fun stop() { stopCount++; _state.value = PlayerState.Stopped }
        override fun release() {}
        override fun setVolume(volume: Float) {}
    }

    // ───── Maintenance des couvertures (audit UI P1-17, venue de la Bibliothèque) ─────

    private fun publication(id: String) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.EPUB,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 1, importDate = 0L, coverUri = "cover-$id.jpg",
    )

    @Test
    fun `retablir les couvertures remet toutes les couvertures a defaut`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("pub-1"))
        val vm = viewModel(publicationRepository = repository)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.RestoreDefaultCovers)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(null, repository.getById("pub-1")?.coverUri)
        assertEquals(UiText(R.string.settings_covers_replaced), vm.state.value.coverStatus)
    }

    @Test
    fun `regenerer les couvertures ecrit la couverture extraite et dresse le bilan`() = runTest {
        val repository = FakePublicationRepository()
        repository.insert(publication("pub-1"))
        val parser = FakePublicationParser()
        parser.setCoverResult("cover-reconstruit.jpg")
        val vm = viewModel(publicationRepository = repository, publicationParser = parser)
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.RegenerateCovers)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("cover-reconstruit.jpg", repository.getById("pub-1")?.coverUri)
        assertEquals(null, vm.state.value.coverRegeneration)
        assertEquals(UiText(R.string.settings_covers_regenerated, 1, 1), vm.state.value.coverStatus)
    }

    // ---- Lot Lecture anglaise : la carte Narration règle la voix de chaque langue ----

    @Test
    fun `en anglais la vitesse et le moteur ne reglent que le profil anglais`() = runTest {
        val preferences = FakePreferencesRepository()
        val profiles = FakeVoiceProfileRepository()
        val vm = viewModel(preferencesRepository = preferences, voiceProfileRepository = profiles)
        dispatcher.scheduler.advanceUntilIdle()
        vm.onIntent(SettingsIntent.SetVoiceSpeed(1.2f))
        dispatcher.scheduler.advanceUntilIdle()
        val french = profiles.getById(preferences.get().activeVoiceProfileId!!)!!

        vm.onIntent(SettingsIntent.SelectNarrationLanguage(ContentLanguage.ENGLISH))
        vm.onIntent(SettingsIntent.SetDefaultTtsEngine(TtsEngineId.EDGE_TTS))
        dispatcher.scheduler.advanceUntilIdle()
        vm.onIntent(SettingsIntent.SetVoiceSpeed(1.5f))
        dispatcher.scheduler.advanceUntilIdle()

        val prefs = preferences.get()
        val english = profiles.getById(prefs.englishVoiceProfileId!!)!!
        assertEquals(TtsEngineId.EDGE_TTS, english.engine)
        assertEquals("en-US-AvaNeural", english.voice)
        assertEquals(1.5f, english.speed)
        assertEquals(french, profiles.getById(prefs.activeVoiceProfileId!!))
        assertEquals(TtsEngineId.SHERPA_ONNX, prefs.defaultTtsEngine)
    }

    @Test
    fun `en anglais le telechargement porte sur la voix anglaise`() = runTest {
        val scheduler = FakeVoiceModelDownloadScheduler()
        val vm = viewModel(
            voiceModelDownloadService = FakeVoiceModelDownloadService(emptyList(), installed = false),
            voiceModelDownloadScheduler = scheduler,
        )
        dispatcher.scheduler.advanceUntilIdle()

        vm.onIntent(SettingsIntent.SelectNarrationLanguage(ContentLanguage.ENGLISH))
        vm.onIntent(SettingsIntent.StartVoiceDownload)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(ContentLanguage.ENGLISH, scheduler.lastLanguage)
    }
}
