package com.inktone.infrastructure.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Ligne unique — id toujours 0. Choix délibéré de rester sur Room plutôt
 * que d'introduire DataStore comme seconde techno de persistance sans ADR. */
@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey val id: Int = 0,
    val theme: String,
    val fontSize: Int,
    val defaultTtsEngine: String,
    // Plus lue depuis le retrait de Crashlytics (ADR-036) : garder la colonne évite de
    // reconstruire la table, SQLite ne supprimant une colonne qu'à partir d'Android 14.
    val crashReportingEnabled: Boolean = false,
    // Plus lue : l'interface suit la langue du téléphone. Garder la colonne évite
    // de reconstruire la table (Lot Interface anglaise, critique du plan, point 7).
    val language: String = "fr",
    val fontFamily: String = "DEFAULT",
    val reduceMotion: Boolean = false,
    val dynamicColorEnabled: Boolean = false,
    val readingRulerEnabled: Boolean = false,
    val dailyGoalMinutes: Int = 20, // Tache 1.4 (Partie 1)
    val activeVoiceProfileId: String? = null, // A.5
    val englishVoiceProfileId: String? = null, // Lot Lecture anglaise
    val readingMode: String = "PAGED", // B.1 ; audit UX 1
    val audioGain: Float = 1.0f, // D.3
    val useSystemFontScale: Boolean = false, // D.3
    val lineHeightMultiplier: Float = 1.4f, // 3d.2
    val readerBrightness: Float? = null, // 3d.3
    val eyeRestReminderEnabled: Boolean = false, // 3d.5, opt-in (audit UX A5)
    val eyeRestReminderIntervalMinutes: Int = 60, // 3d.5
    val appTheme: String = "SYSTEM", // Lot 6 — thème système de l'app
    val libraryLayoutMode: String = "GRID_DETAILED", // Lot 6 — disposition biblio, pilotée par le préréglage d'accessibilité
    val hasSeenOnboarding: Boolean = false, // Lot 10 — pilote le startDestination
    val hasPromptedVoiceDownload: Boolean = false, // Lot 10 — proposition proactive au premier usage TTS
    val hasPromptedEnglishVoiceDownload: Boolean = false, // Lot Lecture anglaise
    val deviceId: String? = null, // Lot 11 — identité d'appareil stable
    val deviceDisplayName: String? = null, // Lot 11
    val syncProvider: String? = null, // Lot 11 — null = aucun compte lié (Unconfigured)
    val syncAccountLabel: String? = null, // Lot 11
    val syncLinkedAt: Long? = null, // Lot 11
    val syncLastSyncAt: Long? = null, // Lot 11
    val syncLastAutoSyncFailed: Boolean = false, // Lot 11 — pilote la bannière persistante du Dashboard
    val syncLastFailureReason: String? = null, // cause du dernier échec (MIGRATION_59_60)
    val syncAutoEnabled: Boolean = false, // Lot 11, tâche 11.8
    val syncWifiOnly: Boolean = false, // Lot 11, tâche 11.8
    // P4 (plan polissage Pareto) — confort de lecture visuelle (MIGRATION_26_27)
    val readerMarginStep: Int = 1,
    val paragraphSpacingStep: Int = 1,
    val textJustified: Boolean = false,
    val keepScreenOn: Boolean = false,
    // Lot 21, tâche 9 — auto-scroll visuel (MIGRATION_27_28). 0 = désactivé.
    val autoScrollSpeed: Int = 0,
    // Lot 22, tâche 12 — couleurs de surlignage récentes (MIGRATION_29_30),
    // CSV de couleurs ARGB hex (`#AARRGGBB`, réécrit depuis les noms
    // d'enum hérités par MIGRATION_30_31, Lot 23), la plus récente en premier.
    val recentAnnotationColors: String = "",
    // Audit UX A11 (MIGRATION_35_36) — état d'avant chaque préréglage,
    // encodé par DarkModePresetBackup / AccessibilityPresetBackup ; nul = préréglage inactif.
    val darkModePresetBackup: String? = null,
    val accessibilityPresetBackup: String? = null,
    // Audit UX D75 (MIGRATION_36_37) — touches de volume = tourner la page, opt-in.
    val volumeKeysTurnPages: Boolean = false,
    // Audit UI P2-4 (MIGRATION_41_42) — heure dans la ligne de statut, affichée par défaut.
    val statusLineShowsClock: Boolean = true,
    // MIGRATION_55_56 — dictionnaire par langue (`fr=paquet/classe;en=…`) et application d'IA.
    val dictionaryApps: String = "",
    val assistantApp: String? = null,
    // MIGRATION_66_67 — espacement des lettres (en em) et graisse du texte (0..2).
    val letterSpacingEm: Float = 0f,
    val fontWeightStep: Int = 0,
    // MIGRATION_67_68 — thème de lecture suivant le mode sombre du système.
    val readingThemeFollowsSystem: Boolean = false,
    val darkReadingTheme: String = "obsidienne",
    // MIGRATION_68_69 — identifiant de la police importée sélectionnée (null = police intégrée).
    val customFontId: String? = null,
    // MIGRATION_69_70 — zones d'appui du mode pages (nom d'un `PageTapZones`).
    val pageTapZones: String = "EDGES",
    // MIGRATION_70_71 — luminosité réglée par glissement au bord gauche, opt-in.
    val brightnessSwipeEnabled: Boolean = false,
    // MIGRATION_71_72 — orientation de lecture (nom d'un `ReaderOrientation`).
    val readerOrientation: String = "SYSTEM",
    // MIGRATION_72_73 — niveau de batterie dans la ligne de statut, affiché par défaut.
    val statusLineShowsBattery: Boolean = true,
    // MIGRATION_76_77 — fiches cherchées sur Open Library, coupées par défaut (ADR-010).
    val onlineMetadataEnabled: Boolean = false,
)
