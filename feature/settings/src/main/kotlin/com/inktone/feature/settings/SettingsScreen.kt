package com.inktone.feature.settings

import com.inktone.domain.model.voiceProfileIdFor
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.core.designsystem.InkToneSectionHeader
import android.os.Build
import androidx.annotation.StringRes
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSegmentedControl
import com.inktone.core.designsystem.InkToneSlider

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.R as UiR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.durationText
import com.inktone.core.ui.fileSizeText
import com.inktone.core.ui.multiplierText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.AppTheme
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.PronunciationRule
import com.inktone.domain.model.ReadingTheme
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.model.availableVoicesFor
import com.inktone.domain.model.isSystemVoice
import com.inktone.domain.model.voiceLabel

/**
 * Écran Réglages (Tâche 8.1).
 *
 * Cinq sections (audit UI P1-12) : Narration (règles de prononciation
 * comprises, en une ligne vers leur écran) · Apparence (profil
 * Accessibilité compris) · Habitudes de lecture · Données · Confidentialité.
 * Lignes en `ListItem` M3 : hauteurs et marges de 16 dp fixées par le
 * composant, plus par chaque ligne maison.
 *
 * Palier B — carte Données : `BackupManager` vit dans `:data`, invisible
 * depuis `feature/settings` (Blueprint §12.4 — feature ne dépend que de
 * domain/core). L'export/import lui-même (choix SAF + appel à
 * `BackupManager`) est donc piloté par l'appelant (module `app`) via
 * [onExportData]/[onImportData]/[dataOperationResult] ; tout le reste de
 * la carte (dossier des modèles, cache, réinitialisation des préférences)
 * ne touche que `Context`/`domain` et reste géré par [SettingsViewModel].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    watchedFolderViewModel: WatchedFolderViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    dataOperationResult: DataOperationResult? = null,
    onDismissDataOperationResult: () -> Unit = {},
    onExportData: () -> Unit = {},
    onImportData: () -> Unit = {},
    onOpenPronunciationRules: () -> Unit = {},
    onOpenThemes: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val watchedFolder by watchedFolderViewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            SettingsContent(
                preferences = state.preferences,
                voiceProfiles = state.voiceProfiles,
                pronunciationRules = state.pronunciationRules,
                cacheSizeBytes = state.cacheSizeBytes,
                voiceDownloadProgress = state.voiceDownloadProgress,
                narrationLanguage = state.narrationLanguage,
                alignmentInstalled = state.alignmentInstalled,
                isPreviewing = state.isPreviewing,
                previewError = state.previewError,
                pitchEngines = state.pitchEngines,
                availableEngines = state.availableEngines,
                coverRegeneration = state.coverRegeneration,
                coverStatus = state.coverStatus,
                watchedFolder = watchedFolder,
                onWatchedFolderIntent = watchedFolderViewModel::onIntent,
                onIntent = viewModel::onIntent,
                dataOperationResult = dataOperationResult,
                onDismissDataOperationResult = onDismissDataOperationResult,
                onExportData = onExportData,
                onImportData = onImportData,
                onOpenPronunciationRules = onOpenPronunciationRules,
                onOpenThemes = onOpenThemes,
            )
        }
    }
}

/**
 * Composable sans état (Tâche 9.1) — séparée de [SettingsScreen] pour
 * rester testable via `createAndroidComposeRule` sans dépendre de Hilt
 * ni de `hiltViewModel()` (audit d'accessibilité, Tâche 9.1.1/9.1.2/9.1.4).
 */
@Composable
internal fun SettingsContent(
    preferences: UserPreferences,
    voiceProfiles: List<VoiceProfile> = emptyList(),
    pronunciationRules: List<PronunciationRule> = emptyList(),
    cacheSizeBytes: Long = 0L,
    voiceDownloadProgress: com.inktone.domain.service.VoiceDownloadProgress? = null,
    narrationLanguage: ContentLanguage = ContentLanguage.FRENCH,
    alignmentInstalled: Boolean = false,
    isPreviewing: Boolean = false,
    previewError: UiText? = null,
    pitchEngines: Set<TtsEngineId> = emptySet(),
    availableEngines: List<TtsEngineId> = emptyList(),
    coverRegeneration: CoverProgress? = null,
    coverStatus: UiText? = null,
    watchedFolder: WatchedFolderUiState = WatchedFolderUiState(),
    onWatchedFolderIntent: (WatchedFolderIntent) -> Unit = {},
    onIntent: (SettingsIntent) -> Unit,
    dataOperationResult: DataOperationResult? = null,
    onDismissDataOperationResult: () -> Unit = {},
    onExportData: () -> Unit = {},
    onImportData: () -> Unit = {},
    onOpenPronunciationRules: () -> Unit = {},
    onOpenThemes: () -> Unit = {},
) {
    val scrollState = rememberScrollState()
    val resources = LocalContext.current.resources
    Column(
        modifier = Modifier
            .padding(horizontal = InkToneSpacing.lg)
            .verticalScroll(scrollState)
            // Dans le défilement : la dernière section remonte au-dessus de la barre d'onglets.
            .padding(bottom = LocalBottomBarInset.current),
    ) {

        // Reflète l'état réel : il se désactive dès qu'un des réglages du profil change.
        val isAccessibilityPresetActive = preferences.fontFamily == FontFamily.OPEN_DYSLEXIC &&
            preferences.fontSize == 24 &&
            preferences.theme == ReadingTheme.PAPIER_CLAIR.id &&
            preferences.reduceMotion &&
            preferences.libraryLayoutMode == "LIST"

        // ── Narration ──
        var showEnginePicker by remember { mutableStateOf(false) }
        var showVoicePicker by remember { mutableStateOf(false) }

        // Profil qui lit les livres de la langue choisie : même résolution que le Lecteur.
        val activeVoiceProfile = voiceProfiles.find { it.id == preferences.voiceProfileIdFor(narrationLanguage) }
            ?: VoiceProfile.defaultFor(preferences, narrationLanguage)
        val activeVoiceName = voiceName(activeVoiceProfile.voice)
        val activeSpeed = activeVoiceProfile.speed
        val activePitch = activeVoiceProfile.pitch
        val selectedEngine = activeVoiceProfile.engine
        val naturalVoiceMissing = isNaturalVoiceMissing(selectedEngine, voiceDownloadProgress)

        SectionGroup(stringResource(R.string.settings_narration)) {
            // Lot Lecture anglaise : chaque langue a sa voix ; les lignes suivantes règlent celle choisie ici.
            InkToneSegmentedControl(
                options = ContentLanguage.SUPPORTED,
                selected = narrationLanguage,
                onSelect = { onIntent(SettingsIntent.SelectNarrationLanguage(it)) },
                optionLabel = { stringResource(narrationLanguageLabel(it)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
            )
            SettingRow(
                label = stringResource(R.string.settings_voice_type),
                value = stringResource(ttsEngineLabel(if (naturalVoiceMissing) TtsEngineId.ANDROID_NATIVE else selectedEngine)),
                onClick = { showEnginePicker = true },
            )
            // Lot 14 — signaler les capacités du moteur sélectionné (§8.10) :
            // jamais un changement silencieux. Edge (cloud) porte
            // l'avertissement réseau ; les moteurs locaux sont explicites.
            Text(
                text = when {
                    naturalVoiceMissing -> stringResource(R.string.settings_natural_voice_missing)
                    else -> ttsEngineDescription(selectedEngine)?.let { stringResource(it) }.orEmpty()
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg),
            )
            // Passage du cycle au dialogue : avec plusieurs profils, cycler devient impraticable.
            SettingRow(
                label = stringResource(R.string.settings_voice),
                value = if (naturalVoiceMissing) stringResource(R.string.settings_voice_not_installed, activeVoiceName) else activeVoiceName,
                onClick = { showVoicePicker = true },
            )
            // Lot 20 — voix neuronale RESTAURÉE : le téléchargement est
            // désormais réellement exploitable (extraction tar.bz2 +
            // modèle CTC câblés, AUDIT_CONSOLIDATION_V1.md B2 corrigé).
            // La voix du système reste le repli tant que le modèle n'est
            // pas installé (FallbackTtsEngine) — jamais bloquant.
            VoiceDownloadRow(
                language = narrationLanguage,
                alignmentInstalled = alignmentInstalled,
                progress = voiceDownloadProgress,
                onStart = { onIntent(SettingsIntent.StartVoiceDownload) },
                onStartOnMobileData = { onIntent(SettingsIntent.StartVoiceDownloadOnMobileData) },
                onCancel = { onIntent(SettingsIntent.CancelVoiceDownload) },
                onPause = { onIntent(SettingsIntent.PauseVoiceDownload) },
            )
            // Lot 6 — vitesse : même cible VoiceProfile.speed que le panneau Voix du lecteur (Tâche 3d).
            InkToneSlider(
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
                label = stringResource(R.string.settings_speech_rate),
                value = activeSpeed.coerceIn(VoiceProfile.SPEED_RANGE),
                range = VoiceProfile.SPEED_RANGE,
                displayFormatter = { multiplierText(it).resolve(resources) },
                onValueChange = { onIntent(SettingsIntent.SetVoiceSpeed(it)) },
            )
            // Audit UX A15 — curseur « Gain audio » retiré : aucun moteur ni
            // lecteur audio ne lisait `audioGain`. Un gain au-delà de 1,0×
            // demande une amplification PCM avec limiteur, à concevoir à part.
            // Audit UX A16 — intonation proposée seulement pour un moteur qui
            // l'applique réellement (TtsCapabilities.pitchControl : voix
            // système et Edge). Sherpa-ONNX (VITS) ne règle que la durée.
            if (selectedEngine in pitchEngines) {
                InkToneSlider(
                    modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
                    label = stringResource(R.string.settings_pitch),
                    value = activePitch.coerceIn(VoiceProfile.PITCH_RANGE),
                    range = VoiceProfile.PITCH_RANGE,
                    displayFormatter = { multiplierText(it).resolve(resources) },
                    onValueChange = { onIntent(SettingsIntent.SetVoicePitch(it)) },
                )
            }
            // Une ligne vers l'écran dédié plutôt qu'une carte de plus (audit UI P1-12).
            SettingRow(
                label = stringResource(R.string.settings_pronunciation_rules),
                value = pronunciationRuleCountText(pronunciationRules.size).resolve(),
                onClick = onOpenPronunciationRules,
            )
            // Lot 6 — Écouter un extrait. Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md,
            // B1) : RÉ-IMPLÉMENTÉ — le bouton avait été retiré (l'intent était
            // un no-op) puis recâblé sur une vraie synthèse + lecture
            // (SettingsViewModel.togglePreview). Spec UX (l.507) : bouton
            // plein largeur en bas de carte, icône + libellé.
            OutlinedButton(
                onClick = { onIntent(SettingsIntent.PlayPreview) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
            ) {
                AppIcon(
                    if (isPreviewing) AppSymbol.Pause else AppSymbol.Play,
                    contentDescription = null,
                )
                Spacer(Modifier.width(InkToneSpacing.sm))
                Text(stringResource(if (isPreviewing) R.string.settings_stop_preview else R.string.settings_play_preview))
            }
            if (previewError != null) {
                Text(
                    text = previewError.resolve(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = InkToneSpacing.lg),
                )
            }
        }

        // ── Apparence ──
        var showAppThemePicker by remember { mutableStateOf(false) }

        SectionGroup(stringResource(R.string.settings_appearance)) {
            // Synchronisation et Catalogues vivent dans l'onglet Plus (Lot Navigation basse, D7).
            DestinationRow(stringResource(R.string.settings_themes), AppSymbol.Theme, onOpenThemes)
            // ─ Apparence ─
            // Lot 6 — thème système de l'app (SYSTEM/LIGHT/DARK).
            // Ne pas confondre avec preferences.theme (ReadingTheme de lecture).
            SettingRow(
                label = stringResource(R.string.settings_app_theme),
                value = stringResource(appThemeLabel(preferences.appTheme)),
                onClick = { showAppThemePicker = true },
            )
            // Tâche 9bis.1.2/9bis.5 — consommé par AppThemeViewModel (module app, MainActivity),
            // pas par SettingsViewModel lui-même : InkToneTheme s'applique avant tout hiltViewModel()
            // scope à une destination de navigation.
            // Les couleurs dynamiques n'existent qu'à partir d'Android 12
            // (InkToneTheme les ignore en dessous) : l'interrupteur n'y
            // aurait aucun effet.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ToggleSetting(
                    label = stringResource(R.string.settings_dynamic_colors),
                    description = stringResource(R.string.settings_dynamic_colors_detail),
                    checked = preferences.dynamicColorEnabled,
                    onCheckedChange = { onIntent(SettingsIntent.SetDynamicColorEnabled(it)) },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = InkToneSpacing.lg))

            // ─ Accessibilité ─
            ToggleSetting(
                label = stringResource(R.string.settings_accessibility_profile),
                description = stringResource(R.string.settings_accessibility_profile_detail),
                checked = isAccessibilityPresetActive,
                onCheckedChange = { onIntent(SettingsIntent.SetAccessibilityPreset(it)) },
            )
            ToggleSetting(
                label = stringResource(R.string.settings_reduce_motion),
                checked = preferences.reduceMotion,
                onCheckedChange = { onIntent(SettingsIntent.SetReduceMotion(it)) },
            )
            // Audit UX A2 — interrupteur « Police adaptée au système » retiré :
            // la valeur n'était lue nulle part. Tous les textes (interface et
            // lecture, en sp) suivent déjà l'échelle de police du système.

        }

        // ── Habitudes de lecture ──
        var showGoalPicker by remember { mutableStateOf(false) }

        SectionGroup(stringResource(R.string.settings_reading_habits)) {
            SettingRow(
                label = stringResource(R.string.settings_daily_goal),
                value = durationText(preferences.dailyGoalMinutes.toLong()).resolve(),
                onClick = { showGoalPicker = true },
            )
            // Le repos oculaire se règle au seul Lecteur, panneau Minuteur, là
            // où l'on en a besoin : deux endroits, deux libellés (audit UI P2-16).
        }

        SectionGroup(stringResource(R.string.settings_library)) {
            WatchedFolderRow(watchedFolder, onWatchedFolderIntent)
            ToggleSetting(
                label = stringResource(R.string.settings_online_metadata),
                description = stringResource(R.string.settings_online_metadata_detail),
                checked = preferences.onlineMetadataEnabled,
                onCheckedChange = { onIntent(SettingsIntent.SetOnlineMetadataEnabled(it)) },
            )
        }

        // ── Données ──
        var showImportWarning by remember { mutableStateOf(false) }
        var showClearCacheConfirm by remember { mutableStateOf(false) }
        var showResetConfirm by remember { mutableStateOf(false) }
        var showRestoreCoversConfirm by remember { mutableStateOf(false) }

        SectionGroup(stringResource(R.string.settings_data)) {
            // Action directe, sans confirmation — n'écrase rien de local.
            ActionRow(
                icon = AppSymbol.Upload,
                title = stringResource(R.string.settings_export_data),
                subtitle = stringResource(R.string.settings_export_data_detail),
                onClick = onExportData,
            )
            // Avertissement préalable — l'import écrase la configuration courante.
            ActionRow(
                icon = AppSymbol.Download,
                title = stringResource(R.string.settings_import_backup),
                subtitle = stringResource(R.string.settings_import_backup_detail),
                onClick = { showImportWarning = true },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = InkToneSpacing.lg))

            // Taille réelle calculée (Context.cacheDir), pas estimée ; même forme que les lignes voisines.
            ActionRow(
                icon = AppSymbol.DeleteSweep,
                title = stringResource(R.string.settings_clear_cache),
                subtitle = if (cacheSizeBytes > 0) {
                    stringResource(R.string.settings_cache_used, fileSizeText(cacheSizeBytes).resolve())
                } else {
                    stringResource(R.string.settings_cache_empty)
                },
                onClick = { if (cacheSizeBytes > 0) showClearCacheConfirm = true },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = InkToneSpacing.lg))

            // Maintenance des couvertures : opérations rares, rangées ici plutôt
            // qu'au même rang qu'« Importer » dans la Bibliothèque (P1-17).
            ActionRow(
                icon = AppSymbol.Refresh,
                title = stringResource(R.string.settings_reextract_covers),
                subtitle = coverRegeneration?.let { stringResource(R.string.settings_covers_progress, it.processed, it.total) }
                    ?: coverStatus?.resolve()
                    ?: stringResource(R.string.settings_reextract_covers_detail),
                onClick = { if (coverRegeneration == null) onIntent(SettingsIntent.RegenerateCovers) },
            )
            ActionRow(
                icon = AppSymbol.CoverOnly,
                title = stringResource(R.string.settings_use_gradients),
                subtitle = stringResource(R.string.settings_use_gradients_detail),
                onClick = { showRestoreCoversConfirm = true },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = InkToneSpacing.lg))

            // Couleur d'alerte + icône triangle : signale le côté destructif.
            ActionRow(
                icon = AppSymbol.WarningAmber,
                title = stringResource(R.string.settings_reset),
                subtitle = stringResource(R.string.settings_reset_detail),
                tint = MaterialTheme.colorScheme.error,
                onClick = { showResetConfirm = true },
            )
        }

        SectionGroup(stringResource(R.string.settings_privacy)) {
            // Audit UX A1 — ligne « Langue de l'interface » retirée : aucune
            // traduction n'existe (libellés français en dur), et la valeur
            // choisie devenait la langue des profils vocaux créés ensuite.
            // Elle reviendra avec l'internationalisation.
            // Lot 10, Tâche 10.5 — formulation honnête exigée par ADR-014
            // (« avec une explication honnête de son contenu »). Seul
            // point de consentement restant depuis le retrait de l'étape
            // d'onboarding CrashConsent (Tâche 10.3) : cette description
            // doit porter l'explication à elle seule.
            ToggleSetting(
                label = stringResource(R.string.settings_crash_reports),
                description = stringResource(R.string.settings_crash_reports_detail),
                checked = preferences.crashReportingEnabled,
                onCheckedChange = { onIntent(SettingsIntent.SetCrashReportingEnabled(it)) },
            )
        }



        // ── Dialogues ──────────────────────────────────────────────────────────
        if (showEnginePicker) {
            PickerDialog(
                title = stringResource(R.string.settings_voice_type),
                options = availableEngines,
                selected = selectedEngine,
                label = { stringResource(ttsEngineLabel(it)) },
                onSelect = { onIntent(SettingsIntent.SetDefaultTtsEngine(it)); showEnginePicker = false },
                onDismiss = { showEnginePicker = false },
            )
        }
        if (showVoicePicker) {
            // Lot 14 — liste les VOIX du moteur sélectionné (pas les profils).
            val engineVoices = availableVoicesFor(selectedEngine, narrationLanguage)
            PickerDialog(
                title = stringResource(R.string.settings_voice),
                options = engineVoices,
                selected = activeVoiceProfile.voice,
                label = { voiceName(it) },
                onSelect = { onIntent(SettingsIntent.SetActiveVoiceProfileVoice(it)); showVoicePicker = false },
                onDismiss = { showVoicePicker = false },
            )
        }
        if (showAppThemePicker) {
            PickerDialog(
                title = stringResource(R.string.settings_app_theme),
                options = AppTheme.entries.toList(),
                selected = preferences.appTheme,
                label = { stringResource(appThemeLabel(it)) },
                onSelect = { onIntent(SettingsIntent.SetAppTheme(it)); showAppThemePicker = false },
                onDismiss = { showAppThemePicker = false },
            )
        }
        if (showGoalPicker) {
            GoalPickerDialog(
                current = preferences.dailyGoalMinutes,
                onConfirm = { onIntent(SettingsIntent.SetDailyGoalMinutes(it)); showGoalPicker = false },
                onDismiss = { showGoalPicker = false },
            )
        }
        if (showImportWarning) {
            ConfirmDialog(
                title = stringResource(R.string.settings_import_backup),
                // Décrit ce que fait réellement BackupManager.importFrom : il
                // n'efface rien. Signets, notes, surlignages et statistiques
                // absents sont ajoutés, ceux déjà présents conservés ; les
                // positions, règles et thèmes du fichier écrasent les leurs.
                message = stringResource(R.string.settings_import_backup_message),
                confirmLabel = stringResource(R.string.settings_import),
                onConfirm = { showImportWarning = false; onImportData() },
                onDismiss = { showImportWarning = false },
            )
        }
        if (showClearCacheConfirm) {
            ConfirmDialog(
                title = stringResource(R.string.settings_clear_cache),
                message = stringResource(R.string.settings_clear_cache_message, fileSizeText(cacheSizeBytes).resolve()),
                confirmLabel = stringResource(R.string.settings_clear),
                destructive = true,
                onConfirm = { showClearCacheConfirm = false; onIntent(SettingsIntent.ClearCache) },
                onDismiss = { showClearCacheConfirm = false },
            )
        }
        if (showRestoreCoversConfirm) {
            ConfirmDialog(
                title = stringResource(R.string.settings_replace_covers_title),
                message = stringResource(R.string.settings_replace_covers_message),
                confirmLabel = stringResource(R.string.settings_replace),
                destructive = true,
                onConfirm = { showRestoreCoversConfirm = false; onIntent(SettingsIntent.RestoreDefaultCovers) },
                onDismiss = { showRestoreCoversConfirm = false },
            )
        }
        if (showResetConfirm) {
            ConfirmDialog(
                title = stringResource(R.string.settings_reset),
                message = stringResource(R.string.settings_reset_message),
                confirmLabel = stringResource(R.string.settings_reset_confirm),
                destructive = true,
                onConfirm = { showResetConfirm = false; onIntent(SettingsIntent.ResetPreferences) },
                onDismiss = { showResetConfirm = false },
            )
        }
        dataOperationResult?.let { result ->
            val (title, message) = dataOperationResultText(result)
            AlertDialog(
                onDismissRequest = onDismissDataOperationResult,
                title = { Text(stringResource(title)) },
                text = { Text(message.resolve()) },
                confirmButton = { TextButton(onClick = onDismissDataOperationResult) { Text(stringResource(R.string.settings_ok)) } },
            )
        }
    }
}

/** Lot 6, Palier B — les résultats doivent remonter, jamais être jetés (même défaut corrigé au lot 5). */
internal fun dataOperationResultText(result: DataOperationResult): Pair<Int, UiText> = when (result) {
    is DataOperationResult.ExportSuccess -> R.string.settings_export_done to UiText(R.string.settings_export_done_message)
    is DataOperationResult.ExportFailed -> R.string.settings_export_failed to UiText(R.string.settings_export_failed_message)
    is DataOperationResult.ImportSuccess -> {
        val restored = UiText.Plural(R.plurals.settings_items_restored, result.restored)
        val message = if (result.skippedOrphans > 0) {
            UiText(R.string.settings_sentences, restored, UiText.Plural(R.plurals.settings_items_orphaned, result.skippedOrphans))
        } else {
            restored
        }
        R.string.settings_import_done to message
    }
    is DataOperationResult.ImportFailed -> R.string.settings_import_failed to UiText(
        when (result.reason) {
            BackupImportFailure.UNREADABLE -> R.string.settings_import_failed_unreadable
            BackupImportFailure.PASSWORD_REQUIRED -> R.string.settings_import_failed_password_required
            BackupImportFailure.WRONG_PASSWORD -> R.string.settings_import_failed_wrong_password
            BackupImportFailure.INVALID -> R.string.settings_import_failed_invalid
        },
    )
}


// ─── Composants partagés ────────────────────────────────────────────────────

/**
 * Refonte Material 3 — titre de section externe en `titleSmall`/couleur
 * primaire, sentence case (plus d'ALL_CAPS) ; `InkToneCard` pour la
 * hiérarchie de surface standard M3. Le padding horizontal vit désormais
 * sur chaque ligne interactive (20dp), pas sur ce conteneur — ce qui
 * permet aux `HorizontalDivider` internes de courir bord à bord sous le
 * padding des lignes.
 */
@Composable
private fun SectionGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = InkToneSpacing.sm)) {
        InkToneSectionHeader(title)
        InkToneCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(vertical = InkToneSpacing.sm), content = content)
        }
    }
}

/** Fond de la carte sous chaque ligne : `ListItem` peindrait sinon sa propre surface. */
@Composable
private fun settingsItemColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

/** Ligne qui ouvre un autre écran : icône de l'écran, chevron de navigation. */
@Composable
private fun DestinationRow(label: String, symbol: AppSymbol, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { AppIcon(symbol, contentDescription = null) },
        trailingContent = { AppIcon(AppSymbol.ChevronRight, contentDescription = null) },
        colors = settingsItemColors(),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/** Réglage à choix : la valeur courante en sous-titre, le choix dans un dialogue. */
@Composable
private fun SettingRow(label: String, value: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(value) },
        colors = settingsItemColors(),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * Ligne d'action avec icône, titre et sous-texte optionnel (carte Données).
 * `tint` : `colorScheme.error` pour une action destructive.
 */
@Composable
internal fun ActionRow(
    icon: AppSymbol,
    title: String,
    subtitle: String? = null,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title, color = tint) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { AppIcon(icon, contentDescription = null, tint = tint) },
        colors = settingsItemColors(),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * Lot 10 / Lot 20 — téléchargement de la voix neuronale (siwis ou kristin,
 * ADR-031 et ADR-030, + modèle CTC d'alignement). RESTAURÉ au Lot 20 : le téléchargement est
 * désormais réellement exploitable (extraction tar.bz2 + modèle CTC
 * câblés — AUDIT_CONSOLIDATION_V1.md B2 corrigé), l'état « installée »
 * n'est affiché que si les modèles sont réellement prêts.
 *
 * Retour Issa (vérification device) : confirmation avant de lancer (nom
 * du moteur/voix + taille annoncés, pas de démarrage automatique au
 * clic), annulation possible en cours de route, progression affichée en
 * Mo plutôt qu'en octets bruts.
 */
@Composable
private fun VoiceDownloadRow(
    language: ContentLanguage,
    alignmentInstalled: Boolean,
    progress: com.inktone.domain.service.VoiceDownloadProgress?,
    onStart: () -> Unit,
    onStartOnMobileData: () -> Unit,
    onCancel: () -> Unit,
    onPause: () -> Unit,
) {
    var showConfirmDialog by remember { mutableStateOf(false) }
    val english = language == ContentLanguage.ENGLISH
    // La voix seule (67 Mo, siwis comme kristin) si l'alignement est déjà là, sinon avec lui (102 Mo).
    val size = stringResource(R.string.settings_size_megabytes, if (alignmentInstalled) 67 else 169)

    Column(Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm)) {
        Text(
            when (progress) {
                is com.inktone.domain.service.VoiceDownloadProgress.InProgress ->
                    stringResource(
                        R.string.settings_download_progress,
                        megabytesText(progress.bytesDownloaded),
                        megabytesText(progress.totalBytes),
                    )
                is com.inktone.domain.service.VoiceDownloadProgress.Paused ->
                    stringResource(
                        R.string.settings_download_paused,
                        megabytesText(progress.bytesDownloaded),
                        megabytesText(progress.totalBytes),
                    )
                com.inktone.domain.service.VoiceDownloadProgress.WaitingForUnmeteredNetwork ->
                    stringResource(R.string.settings_download_waiting_wifi)
                com.inktone.domain.service.VoiceDownloadProgress.Installing ->
                    stringResource(R.string.settings_download_installing)
                is com.inktone.domain.service.VoiceDownloadProgress.Failed -> stringResource(R.string.settings_download_failed)
                com.inktone.domain.service.VoiceDownloadProgress.Complete ->
                    stringResource(if (english) R.string.settings_english_voice_installed else R.string.settings_natural_voice_installed)
                null -> stringResource(if (english) R.string.settings_english_voice_offer else R.string.settings_natural_voice_offer, size)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(InkToneSpacing.sm))
        // Lot 20 — une fois installée, plus de bouton : re-télécharger une
        // voix déjà prête n'a pas de sens (le flux émettrait Complete
        // immédiatement de toute façon).
        when (progress) {
            com.inktone.domain.service.VoiceDownloadProgress.WaitingForUnmeteredNetwork ->
                Column {
                    OutlinedButton(onClick = onStartOnMobileData) {
                        Text(stringResource(R.string.settings_download_on_mobile_data, size))
                    }
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.settings_cancel_download))
                    }
                }
            is com.inktone.domain.service.VoiceDownloadProgress.InProgress ->
                Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm)) {
                    OutlinedButton(onClick = onPause) {
                        Text(stringResource(R.string.settings_pause_download))
                    }
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.settings_cancel_download))
                    }
                }
            // La reprise repart des octets reçus, sans redemander l'accord déjà donné.
            is com.inktone.domain.service.VoiceDownloadProgress.Paused ->
                Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm)) {
                    OutlinedButton(onClick = onStart) {
                        Text(stringResource(R.string.settings_resume_download))
                    }
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.settings_cancel_download))
                    }
                }
            // Plusieurs minutes sans progression mesurable : la barre dit que le travail avance.
            com.inktone.domain.service.VoiceDownloadProgress.Installing ->
                Column {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(InkToneSpacing.sm))
                    OutlinedButton(onClick = onCancel) {
                        Text(stringResource(R.string.settings_cancel_download))
                    }
                }
            com.inktone.domain.service.VoiceDownloadProgress.Complete -> Unit
            // null (jamais lancé) ou Failed (réessayer) : bouton de téléchargement.
            null, is com.inktone.domain.service.VoiceDownloadProgress.Failed ->
                OutlinedButton(onClick = { showConfirmDialog = true }) {
                    AppIcon(AppSymbol.Download, contentDescription = null)
                    Spacer(Modifier.width(InkToneSpacing.sm))
                    Text(stringResource(if (english) R.string.settings_download_english_voice else R.string.settings_download_natural_voice))
                }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            title = {
                Text(stringResource(if (english) R.string.settings_download_english_voice_title else R.string.settings_download_natural_voice_title))
            },
            text = { Text(stringResource(R.string.settings_download_voice_message, size)) },
            confirmButton = {
                TextButton(onClick = { showConfirmDialog = false; onStart() }) { Text(stringResource(R.string.settings_download)) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) { Text(stringResource(DesignR.string.common_cancel)) }
            },
        )
    }
}

/** Nombre de règles de prononciation, sous la ligne qui ouvre leur écran. */
internal fun pronunciationRuleCountText(count: Int): UiText = when (count) {
    0 -> UiText(R.string.settings_no_rule)
    else -> UiText.Plural(R.plurals.settings_rules, count)
}

/** Retour Issa : Mo lisibles plutôt que des octets bruts ("345566/132111222"). */
@Composable
private fun megabytesText(bytes: Long): String = stringResource(R.string.settings_size_megabytes_decimal, bytes / 1_000_000.0)

/**
 * Ligne entière basculable (rôle Switch, libellé fusionné) plutôt que le
 * seul Switch : TalkBack annonce « Rapports de plantage, interrupteur ».
 */
@Composable
private fun ToggleSetting(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, description: String? = null) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = description?.let { { Text(it) } },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.scale(SETTINGS_SWITCH_SCALE),
            )
        },
        colors = settingsItemColors(),
        modifier = Modifier.toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Switch),
    )
}

internal const val SETTINGS_SWITCH_SCALE = 0.75f

/**
 * Lot 6, Palier B — dialogue de confirmation générique pour les actions
 * destructives (import, vidage du cache, réinitialisation). `destructive`
 * colore le bouton de confirmation en `colorScheme.error`.
 */
@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmLabel,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) } },
    )
}

/**
 * Lot 6 — Dialog de sélection générique.
 * Correction (audit initial) : "Annuler" est dans dismissButton, pas confirmButton.
 * La sélection au clic est défendable ; le libellé dans le mauvais slot ne l'était pas.
 */

/** Lot 14 — libellé lisible du moteur TTS (jamais `enum.name` brut, K12 : pas d'emoji). */
@StringRes
private fun ttsEngineLabel(engine: TtsEngineId): Int = when (engine) {
    TtsEngineId.SHERPA_ONNX -> UiR.string.voice_type_natural
    TtsEngineId.ANDROID_NATIVE -> UiR.string.voice_type_device
    TtsEngineId.EDGE_TTS -> UiR.string.voice_type_online
    TtsEngineId.PIPER -> R.string.settings_engine_piper
}

/**
 * Voix naturelle choisie mais pas installée : la voix du système lit à sa place
 * (FallbackTtsEngine), et les Réglages le disent plutôt que d'afficher la préférence.
 */
internal fun isNaturalVoiceMissing(selected: TtsEngineId, progress: com.inktone.domain.service.VoiceDownloadProgress?): Boolean =
    selected == TtsEngineId.SHERPA_ONNX && progress != com.inktone.domain.service.VoiceDownloadProgress.Complete

/** Lot 14 — description des capacités par moteur (§8.10 : signaler pertes/gains, jamais silencieux). */
@StringRes
private fun ttsEngineDescription(engine: TtsEngineId): Int? = when (engine) {
    TtsEngineId.SHERPA_ONNX -> R.string.settings_engine_natural_detail
    TtsEngineId.ANDROID_NATIVE -> R.string.settings_engine_device_detail
    // Confidentialité : dire où part le texte, pas seulement qu'il faut du réseau.
    TtsEngineId.EDGE_TTS -> R.string.settings_engine_online_detail
    TtsEngineId.PIPER -> null
}

@StringRes
private fun appThemeLabel(theme: AppTheme): Int = when (theme) {
    AppTheme.SYSTEM -> R.string.settings_app_theme_system
    AppTheme.LIGHT -> R.string.settings_app_theme_light
    AppTheme.DARK -> R.string.settings_app_theme_dark
}

/** Nom d'une voix ; seule la voix du téléphone se traduit, les autres sont des noms propres. */
@Composable
private fun voiceName(voice: String): String =
    if (isSystemVoice(voice)) stringResource(UiR.string.voice_system) else voiceLabel(voice)

@Composable
private fun <T> PickerDialog(
    title: String,
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // Groupe à choix unique : TalkBack dit « sélectionné » et « 1 sur 3 » (audit UI P2-13).
            Column(Modifier.selectableGroup()) {
                options.forEach { option ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = option == selected, role = Role.RadioButton, onClick = { onSelect(option) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), modifier = Modifier.padding(start = InkToneSpacing.sm))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) } },
    )
}

/**
 * Curseur de l'objectif quotidien : de 10 min à 6 h, par pas de 5 min, affiché en heures
 * au-delà d'une heure. Le plafond de 2 h excluait un lecteur assidu.
 */
@Composable
private fun GoalPickerDialog(
    current: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(current.coerceIn(GOAL_MIN_MINUTES, GOAL_MAX_MINUTES).toFloat()) }
    val resources = LocalContext.current.resources
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_daily_goal)) },
        text = {
            Column {
                InkToneSlider(
                    label = stringResource(R.string.settings_minutes_per_day),
                    value = value,
                    range = GOAL_MIN_MINUTES.toFloat()..GOAL_MAX_MINUTES.toFloat(),
                    onValueChange = { value = it },
                    steps = (GOAL_MAX_MINUTES - GOAL_MIN_MINUTES) / GOAL_STEP_MINUTES - 1,
                    displayFormatter = { durationText(it.roundToInt().toLong()).resolve(resources) },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(durationText(GOAL_MIN_MINUTES.toLong()).resolve(), style = MaterialTheme.typography.labelSmall)
                    Text(durationText(GOAL_MAX_MINUTES.toLong()).resolve(), style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(value.roundToInt()) }) { Text(stringResource(R.string.settings_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) } },
    )
}

private const val GOAL_MIN_MINUTES = 10
private const val GOAL_MAX_MINUTES = 6 * 60
private const val GOAL_STEP_MINUTES = 5

/** Libellé d'une langue dans le sélecteur de la carte Narration. */
@StringRes
internal fun narrationLanguageLabel(language: ContentLanguage): Int = when (language) {
    ContentLanguage.ENGLISH -> R.string.settings_language_english
    else -> R.string.settings_language_french
}
