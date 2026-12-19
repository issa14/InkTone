package com.inktone.feature.settings

import com.inktone.core.ui.UiText
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.AppTheme
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.PronunciationRule
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.VoiceDownloadProgress

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    // A.5 — profils vocaux disponibles pour le picker
    val voiceProfiles: List<VoiceProfile> = emptyList(),
    // Lot 6, Palier B — carte Prononciation inline (remplace l'écran séparé
    // dans les Réglages ; le lien depuis le panneau Voix du lecteur reste
    // sur PronunciationRulesRoute, préservé séparément).
    val pronunciationRules: List<PronunciationRule> = emptyList(),
    // Lot 6, Palier B — carte Données. Calculée localement (Context.cacheDir),
    // aucun module externe requis.
    val cacheSizeBytes: Long = 0L,
    val isClearingCache: Boolean = false,
    // Lot 10 — point de besoin réel du téléchargement de voix neuronale
    // (Tâche 10.3), retiré de l'onboarding : accessible ici, dans la
    // carte Lecture, à côté du sélecteur de voix.
    val voiceDownloads: Map<ContentLanguage, VoiceDownloadProgress> = emptyMap(),
    // Modèle d'alignement déjà sur le disque : la voix à télécharger ne pèse que son modèle.
    val alignmentInstalled: Boolean = false,
    // Lot Lecture anglaise — langue dont la carte Narration règle la voix.
    val narrationLanguage: ContentLanguage = ContentLanguage.FRENCH,
    // Audit v1.0.0 (B1) — lecture d'extrait : vrai pendant la synthèse +
    // lecture de la phrase d'exemple ; `previewError` porte un échec
    // éventuel (jamais un échec silencieux).
    val isPreviewing: Boolean = false,
    val previewError: UiText? = null,
    // Moteurs qui appliquent réellement l'intonation (TtsCapabilities
    // .pitchControl) : le curseur ne s'affiche que pour eux.
    val pitchEngines: Set<TtsEngineId> = emptySet(),
    // Moteurs embarqués dans cette variante (Edge absent de `play`, ADR-035) : seuls proposés au choix.
    val availableEngines: List<TtsEngineId> = emptyList(),
    // Maintenance des couvertures (audit UI P1-17, venue de la Bibliothèque) :
    // progression pendant la reconstruction, puis bilan de la dernière opération.
    val coverRegeneration: CoverProgress? = null,
    val coverStatus: UiText? = null,
) {
    /** Téléchargement de la voix de la langue affichée. */
    val voiceDownloadProgress: VoiceDownloadProgress? get() = voiceDownloads[narrationLanguage]
}

/** Avancement de la reconstruction des couvertures. */
data class CoverProgress(val processed: Int, val total: Int)

/**
 * Lot 6, Palier B — résultat d'une opération de sauvegarde/restauration,
 * à afficher explicitement (jamais jeté — c'est le défaut corrigé au lot 5
 * pour l'import de livres). `BackupManager` (module `data`) n'est pas
 * visible depuis `feature/settings` (Blueprint §12.4) : le module `app`
 * traduit `ImportBackupResult` vers ce type avant de le faire redescendre.
 */
sealed interface DataOperationResult {
    data object ExportSuccess : DataOperationResult
    data object ExportFailed : DataOperationResult
    data class ImportSuccess(val restored: Int, val skippedOrphans: Int) : DataOperationResult
    data class ImportFailed(val reason: BackupImportFailure) : DataOperationResult
}

/** Motif d'échec d'un import de sauvegarde ; l'écran en choisit le texte. */
enum class BackupImportFailure { UNREADABLE, PASSWORD_REQUIRED, WRONG_PASSWORD, INVALID }

sealed interface SettingsIntent {
    // Lot 9 — id d'un ReadingTheme (intégré ou personnalisé), plus un enum fermé.
    data class SetTheme(val themeId: String) : SettingsIntent
    data class SetFontSize(val fontSize: Int) : SettingsIntent
    data class SetFontFamily(val fontFamily: FontFamily) : SettingsIntent
    /** Langue dont la carte Narration règle la voix (Lot Lecture anglaise). */
    data class SelectNarrationLanguage(val language: ContentLanguage) : SettingsIntent
    data class SetDefaultTtsEngine(val engine: TtsEngineId) : SettingsIntent
    data class SetActiveVoiceProfileVoice(val voice: String) : SettingsIntent
    data class SetCrashReportingEnabled(val enabled: Boolean) : SettingsIntent
    data class SetReduceMotion(val enabled: Boolean) : SettingsIntent
    data class SetDynamicColorEnabled(val enabled: Boolean) : SettingsIntent
    data class SetReadingRulerEnabled(val enabled: Boolean) : SettingsIntent
    data class SetOnlineMetadataEnabled(val enabled: Boolean) : SettingsIntent
    // A.5 — selection du profil vocal actif
    data class SetActiveVoiceProfile(val profileId: String?) : SettingsIntent
    // Lot 6 — vitesse d'élocution — écrit dans VoiceProfile.speed (même cible que le panneau lecteur)
    data class SetVoiceSpeed(val speed: Float) : SettingsIntent
    // Intonation — écrit dans VoiceProfile.pitch ; proposée seulement pour un
    // moteur qui l'applique (SettingsUiState.pitchEngines).
    data class SetVoicePitch(val pitch: Float) : SettingsIntent
    // Lot 6 — thème système de l'app (distinct du thème de lecture ReadingTheme)
    data class SetAppTheme(val appTheme: AppTheme) : SettingsIntent
    // Lot 6 — objectif quotidien (10–120 min)
    data class SetDailyGoalMinutes(val minutes: Int) : SettingsIntent
    // Lot 6 — préréglage Accessibilité (réversible, retour à l'état d'avant)
    data class SetAccessibilityPreset(val enabled: Boolean) : SettingsIntent
    // Lot 6 — écouter un extrait. Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md,
    // B1) : RÉ-IMPLÉMENTÉ — le bouton avait été retiré parce que l'intent
    // était un no-op ; il est désormais câblé sur une vraie synthèse +
    // lecture d'une phrase d'exemple (SettingsViewModel.togglePreview).
    object PlayPreview : SettingsIntent
    /** Fait entendre [text] avec la voix active, ou arrête la lecture en cours (fiche d'une règle). */
    data class PlayPronunciation(val text: String) : SettingsIntent
    /** Arrête l'écoute en cours, s'il y en a une. */
    object StopPreview : SettingsIntent
    // Lot 10 — téléchargement de la voix neuronale par défaut, point de
    // besoin réel après le retrait de l'étape d'onboarding (Tâche 10.3).
    object StartVoiceDownload : SettingsIntent
    /** Accord explicite pour télécharger la voix sur réseau mobile, sans attendre le Wi-Fi. */
    object StartVoiceDownloadOnMobileData : SettingsIntent
    // Retour Issa (vérification device) : le téléchargement doit pouvoir
    // être annulé en cours de route, pas seulement lancé.
    object CancelVoiceDownload : SettingsIntent
    /** Arrête le téléchargement en gardant ce qui est reçu ; `StartVoiceDownload` le reprend. */
    object PauseVoiceDownload : SettingsIntent
    // Conservé pour compatibilité — remplacé fonctionnellement par SetAccessibilityPreset
    object ApplyAccessibilityPreset : SettingsIntent

    // Lot 6, Palier B — carte Données
    /** Recalcule la taille réelle du cache (Context.cacheDir) — appelé à l'ouverture de la carte. */
    object RefreshCacheSize : SettingsIntent
    /** Vide effectivement le cache — n'est envoyé qu'après confirmation explicite côté UI. */
    object ClearCache : SettingsIntent
    /** Réinitialise UserPreferences aux valeurs par défaut — n'est envoyé qu'après confirmation explicite côté UI. */
    object ResetPreferences : SettingsIntent
    object RegenerateCovers : SettingsIntent
    object RestoreDefaultCovers : SettingsIntent

    // Lot 6, Palier B — carte Prononciation inline
    /** `id` null = nouvelle règle, non-null = édition d'une règle existante. */
    data class SavePronunciationRule(
        val id: String?,
        val originalText: String,
        val replacementText: String,
        val isRegex: Boolean,
        val wholeWord: Boolean = false,
        /** Nom d'une règle avancée ; vide ou `null` = afficher le motif. */
        val label: String? = null,
    ) : SettingsIntent
    data class TogglePronunciationRule(val rule: PronunciationRule) : SettingsIntent
    data class DeletePronunciationRule(val id: String) : SettingsIntent
}
