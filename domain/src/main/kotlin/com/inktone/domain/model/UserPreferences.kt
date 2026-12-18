package com.inktone.domain.model

import com.inktone.domain.valueobject.ContentLanguage

/**
 * Préférences globales — une seule instance par application. Toute
 * surcharge par publication vit dans [ReadingOverrides] et prime sur ces
 * valeurs (Blueprint §3.3).
 */
data class UserPreferences(
    // Lot 9 — id d'un ReadingTheme (intégré ou personnalisé), plus un enum
    // fermé. Défaut : Papier Clair (voir ReadingTheme.DEFAULT).
    val theme: String = ReadingTheme.DEFAULT.id,
    /** Bascule automatiquement sur [darkReadingTheme] quand le mode sombre du système est actif. */
    val readingThemeFollowsSystem: Boolean = false,
    /** Thème utilisé en mode sombre lorsque [readingThemeFollowsSystem] est activé. */
    val darkReadingTheme: String = ReadingTheme.OBSIDIENNE.id,
    val fontSize: Int = 18,
    // Moteur neuronal par défaut ; les voix Sherpa-ONNX et leur modèle
    // d'alignement sont téléchargés à la demande. Le repli sur la voix du
    // système garantit le premier usage avant leur installation.
    val defaultTtsEngine: TtsEngineId = TtsEngineId.SHERPA_ONNX,
    val crashReportingEnabled: Boolean = false,
    val fontFamily: FontFamily = FontFamily.DEFAULT,
    /** Identifiant d'une police importée (TTF/OTF) ; `null` = utilise [fontFamily]. */
    val customFontId: String? = null,
    val reduceMotion: Boolean = false,
    // Tache 9bis.1.2 — s'applique uniquement au chrome de l'app
    // (InkToneTheme), jamais aux ReadingTheme de lecture.
    val dynamicColorEnabled: Boolean = false,
    // Lot 6 — thème système de l'app (Système/Clair/Sombre), distinct du thème de lecture.
    val appTheme: AppTheme = AppTheme.SYSTEM,
    // Tache 9bis.3.6 — reglage seul pour l'instant, ReaderScreen ne
    // consomme pas encore ce champ (voir TODO sur ReadingRuler.kt).
    val readingRulerEnabled: Boolean = false,
    // Tache 1.4 (Partie 1) — objectif de lecture quotidien, valeur par
    // defaut alignee sur la cible UX (Lot 7, tache 7.1), modifiable dans
    // les reglages (Partie 4).
    val dailyGoalMinutes: Int = 30,
    // A.5 — profil vocal actif. null = utiliser la voix par defaut
    // correspondant au moteur TTS selectionne.
    val activeVoiceProfileId: String? = null,
    // Lot Lecture anglaise — profil vocal des livres anglais ; activeVoiceProfileId reste
    // celui des livres français et des langues non prises en charge.
    val englishVoiceProfileId: String? = null,
    // B.1 — mode de lecture (SCROLL ou PAGED), persisté pour reprise. Pages par défaut :
    // un appui au bord tourne la page, comme sur une liseuse (audit UX 1).
    val readingMode: String = "PAGED",
    // D.3 — gain audio (1.0× = normal, jusqu'à 4.0×)
    val audioGain: Float = 1.0f,
    // D.3 — respecter le fontScale système Android au lieu du fontSize interne
    val useSystemFontScale: Boolean = false,
    // 3d.2 — multiplicateur d'interligne (1.0 = pas d'espacement supplémentaire),
    // combiné à fontSize pour rester en sp cohérent avec PaginationStyleKey.
    val lineHeightMultiplier: Float = 1.4f,
    // 3d.3 — luminosité de l'écran de lecture seulement (WindowManager.LayoutParams.screenBrightness).
    // null = valeur système, sinon 0.01..1.0.
    val readerBrightness: Float? = null,
    // 3d.5 — rappel de repos oculaire, indépendant du minuteur de sommeil TTS.
    // Désactivé par défaut (opt-in, décision A5 de l'audit UX) : une
    // interruption non demandée gêne la lecture immersive. Les installations
    // existantes gardent la valeur qu'elles ont enregistrée.
    val eyeRestReminderEnabled: Boolean = false,
    val eyeRestReminderIntervalMinutes: Int = 60,
    // Lot 6 — disposition de la bibliothèque ("LIST", "GRID_COVERS" ou
    // "GRID_DETAILED"), persistée pour que le préréglage d'accessibilité
    // (Tâche 8.4) puisse la piloter. Stockée en String (comme readingMode) :
    // LibraryLayoutMode vit dans feature/library, hors de portée du domaine.
    val libraryLayoutMode: String = "GRID_DETAILED",
    // Lot 10 — indicateur "onboarding vu", pilote le startDestination
    // (Onboarding au premier lancement, Bibliothèque ensuite).
    val hasSeenOnboarding: Boolean = false,
    // Lot 10 — retour Issa (vérification device) : le retrait de l'étape
    // d'onboarding VoiceDownload avait laissé aucun point de proposition
    // proactive au premier usage réel du TTS (la Réglages seule exige une
    // découverte active). true dès la première proposition faite, jamais
    // reproposé ensuite — ReaderViewModel.playCurrentSentence.
    val hasPromptedVoiceDownload: Boolean = false,
    // Lot Lecture anglaise — même proposition pour la voix anglaise, au premier livre anglais lu
    // avec la voix naturelle alors qu'elle n'est pas installée.
    val hasPromptedEnglishVoiceDownload: Boolean = false,
    // Lot 11, tâche 11.2 — identité d'appareil stable, générée au premier
    // accès (voir DeviceIdentityRepository) : sert à la fois à la flotte
    // d'appareils (palier C) et à la détection de conflits (palier D).
    val deviceId: String? = null,
    val deviceDisplayName: String? = null,
    // Lot 11, tâche 11.2 — compte de synchronisation unique (exclusivité
    // mutuelle Drive/WebDAV) : `syncProvider == null` matérialise l'état
    // Unconfigured. `syncLastAutoSyncFailed` pilote la bannière persistante
    // du Dashboard (une synchro automatique en échec, palier C).
    val syncProvider: String? = null,
    val syncAccountLabel: String? = null,
    val syncLinkedAt: Long? = null,
    val syncLastSyncAt: Long? = null,
    val syncLastAutoSyncFailed: Boolean = false,
    /** Nom d'un `SyncFailureReason` : cause du dernier échec (MIGRATION_59_60). */
    val syncLastFailureReason: String? = null,
    // Lot 11, tâche 11.8 — synchro automatique en arrière-plan (WorkManager)
    // et sa contrainte réseau. `syncWifiOnly` n'a d'effet que si
    // `syncAutoEnabled` est vrai (même patron que
    // eyeRestReminderEnabled/eyeRestReminderIntervalMinutes) : grisé côté
    // UI, et sans effet côté planification si l'auto-sync est éteinte.
    val syncAutoEnabled: Boolean = false,
    val syncWifiOnly: Boolean = false,
    // P4 (plan polissage Pareto) — confort de lecture visuelle. Le panneau
    // n'exposait que la taille et l'interligne ; ces quatre réglages sont le
    // minimum qu'offre tout lecteur sérieux.
    //
    // Les marges et l'espacement de paragraphe sont des CRANS (0..2) et non
    // des valeurs en dp : l'utilisateur choisit un confort, pas une mesure,
    // et une valeur libre exposerait des combinaisons illisibles (marge de
    // 60 dp sur un écran de 5 pouces). La conversion en dp appartient à la
    // couche de rendu, seule à connaître la densité de l'écran.
    val readerMarginStep: Int = MARGIN_STEP_DEFAULT,
    val paragraphSpacingStep: Int = PARAGRAPH_SPACING_STEP_DEFAULT,
    /** Espacement des lettres en em (`0.0f` = défaut de la police, jusqu'à `0.15f`). */
    val letterSpacingEm: Float = LETTER_SPACING_DEFAULT,
    /** Cran de graisse du texte (`0..2` : normal, moyen, semi-gras). */
    val fontWeightStep: Int = FONT_WEIGHT_STEP_DEFAULT,
    /**
     * Texte justifié. Emporte la césure avec lui, sans réglage séparé :
     * justifier sans césurer creuse des « rivières » blanches dans un texte
     * français (mots longs, peu de coupures naturelles). Les proposer
     * séparément laisserait choisir la seule combinaison qui dégrade la
     * lecture.
     */
    val textJustified: Boolean = false,
    /** Empêche l'écran de s'éteindre pendant la lecture visuelle. */
    val keepScreenOn: Boolean = false,
    /**
     * Lot 21, tâche 9 — auto-scroll visuel en mode SCROLL. `0` =
     * désactivé, `1..3` = crans de vitesse croissants (le mapping en
     * dp/s appartient au rendu, seul à connaître la densité). Désactivé
     * de fait quand `reduceMotion` est actif : le rendu ne démarre
     * jamais l'auto-scroll dans ce cas.
     */
    val autoScrollSpeed: Int = 0,
    /**
     * Lot 22, tâche 12 — couleurs de surlignage récemment utilisées, la
     * plus récente en tête, proposées en tête du sélecteur de couleur
     * (`AnnotationColorPicker`, feature/reader). Sans doublon par
     * construction (voir `withRecentColor`, feature/reader).
     */
    val recentAnnotationColors: List<AnnotationColor> = emptyList(),
    /** État d'avant le préréglage Mode sombre ; `null` quand il n'est pas actif (audit UX A11). */
    val darkModePresetBackup: DarkModePresetBackup? = null,
    /** Les touches de volume tournent la page ou font défiler le texte ; désactivé par défaut (audit UX D75). */
    val volumeKeysTurnPages: Boolean = false,
    /** Disposition des zones d'appui qui tournent la page en mode pages. */
    val pageTapZones: PageTapZones = PageTapZones.EDGES,
    /**
     * Un glissement vertical au bord gauche règle la luminosité. Désactivé par défaut : en
     * défilement, il prend ce bord au défilement du texte.
     */
    val brightnessSwipeEnabled: Boolean = false,
    /** Orientation imposée à l'écran pendant la lecture ; [ReaderOrientation.SYSTEM] suit le téléphone. */
    val readerOrientation: ReaderOrientation = ReaderOrientation.SYSTEM,
    /** État d'avant le préréglage Accessibilité ; `null` quand il n'est pas actif (audit UX A11). */
    val accessibilityPresetBackup: AccessibilityPresetBackup? = null,
    /** L'heure s'affiche dans la ligne de statut du Lecteur ; activé par défaut (audit UI P2-4). */
    val statusLineShowsClock: Boolean = true,
    /** Le niveau de batterie s'affiche dans la ligne de statut, masquée en mode immersif ; activé par défaut. */
    val statusLineShowsBattery: Boolean = true,
    /** Recherche de fiches sur Open Library, coupée par défaut : rien ne part sans accord (ADR-010). */
    val onlineMetadataEnabled: Boolean = false,
    /**
     * Application dictionnaire choisie pour chaque langue de livre, désignée par son
     * composant Android aplati (`paquet/classe`) : un dictionnaire ne sert qu'une langue.
     */
    val dictionaryApps: Map<ContentLanguage, String> = emptyMap(),
    /** Application d'IA choisie pour « Demander à l'IA », même désignation ; `null` : pas encore choisie. */
    val assistantApp: String? = null,
) {
    init {
        require(theme.isNotBlank()) { "theme ne peut pas être vide" }
        require(darkReadingTheme.isNotBlank()) { "darkReadingTheme ne peut pas être vide" }
        require(fontSize > 0) { "fontSize doit être strictement positif" }
        require(customFontId == null || customFontId.isNotBlank()) { "customFontId doit être non vide ou null" }
        require(lineHeightMultiplier > 0f) { "lineHeightMultiplier doit être strictement positif" }
        require(readerMarginStep in MARGIN_STEP_RANGE) {
            "readerMarginStep doit être dans $MARGIN_STEP_RANGE"
        }
        require(paragraphSpacingStep in PARAGRAPH_SPACING_STEP_RANGE) {
            "paragraphSpacingStep doit être dans $PARAGRAPH_SPACING_STEP_RANGE"
        }
        require(letterSpacingEm in LETTER_SPACING_RANGE) {
            "letterSpacingEm doit être dans $LETTER_SPACING_RANGE"
        }
        require(fontWeightStep in FONT_WEIGHT_STEP_RANGE) {
            "fontWeightStep doit être dans $FONT_WEIGHT_STEP_RANGE"
        }
        require(autoScrollSpeed in AUTO_SCROLL_SPEED_RANGE) {
            "autoScrollSpeed doit être dans $AUTO_SCROLL_SPEED_RANGE"
        }
        require(readerBrightness == null || readerBrightness in 0.01f..1.0f) {
            "readerBrightness doit être compris entre 0.01 et 1.0, ou null"
        }
        require(dictionaryApps.values.none { it.isBlank() }) { "dictionaryApps ne peut contenir de composant vide" }
        require(assistantApp == null || assistantApp.isNotBlank()) { "assistantApp doit être non vide ou null" }
        require(eyeRestReminderIntervalMinutes > 0) { "eyeRestReminderIntervalMinutes doit être strictement positif" }
        require((syncProvider == null) == (syncAccountLabel == null && syncLinkedAt == null)) {
            "syncProvider, syncAccountLabel et syncLinkedAt doivent être renseignés ensemble ou tous absents"
        }
    }

    /**
     * Valeurs par défaut de tous les RÉGLAGES, en conservant ce qui n'en est
     * pas — « Réinitialiser les paramètres » (écran Réglages).
     *
     * Cette ligne de préférences porte aussi de l'état : le parcours déjà
     * effectué (onboarding vu, voix déjà proposée), l'identité de l'appareil,
     * le compte de synchronisation et ses options (configurés depuis l'écran
     * Synchronisation, pas depuis Réglages), et l'historique des couleurs
     * d'annotation. Les remettre à zéro renvoyait l'utilisateur à l'écran
     * de bienvenue, déconnectait la synchronisation et donnait à l'appareil
     * une nouvelle identité — rien de ce qu'annonce le dialogue de
     * confirmation.
     */
    fun withSettingsReset(): UserPreferences = UserPreferences(
        hasSeenOnboarding = hasSeenOnboarding,
        hasPromptedVoiceDownload = hasPromptedVoiceDownload,
        hasPromptedEnglishVoiceDownload = hasPromptedEnglishVoiceDownload,
        deviceId = deviceId,
        deviceDisplayName = deviceDisplayName,
        syncProvider = syncProvider,
        syncAccountLabel = syncAccountLabel,
        syncLinkedAt = syncLinkedAt,
        syncLastSyncAt = syncLastSyncAt,
        syncLastAutoSyncFailed = syncLastAutoSyncFailed,
        syncLastFailureReason = syncLastFailureReason,
        syncAutoEnabled = syncAutoEnabled,
        syncWifiOnly = syncWifiOnly,
        recentAnnotationColors = recentAnnotationColors,
    )

    companion object {
        /** Crans de marge latérale : 0 étroite, 1 normale, 2 large. */
        val MARGIN_STEP_RANGE = 0..2
        const val MARGIN_STEP_DEFAULT = 1

        /** Crans d'espacement entre paragraphes : 0 serré, 1 normal, 2 aéré. */
        val PARAGRAPH_SPACING_STEP_RANGE = 0..2
        const val PARAGRAPH_SPACING_STEP_DEFAULT = 1

        /** Espacement des lettres en em : 0 = défaut, jusqu'à +0.15 em. */
        val LETTER_SPACING_RANGE = 0f..0.15f
        const val LETTER_SPACING_DEFAULT = 0f

        /** Crans de graisse du texte : 0 normale, 1 moyenne, 2 semi-grasse. */
        val FONT_WEIGHT_STEP_RANGE = 0..2
        const val FONT_WEIGHT_STEP_DEFAULT = 0

        /** Crans de vitesse d'auto-scroll : 0 désactivé, 1 lente, 2 moyenne, 3 rapide. */
        val AUTO_SCROLL_SPEED_RANGE = 0..3

        /** Intervalle du rappel de repos oculaire, le même aux Réglages et au Lecteur (audit UX B9). */
        val EYE_REST_INTERVAL_RANGE = 15..120
        const val EYE_REST_INTERVAL_STEP = 15
    }
}

/**
 * Famille de police persistée en préférence (`UserPreferences.fontFamily`)
 * : une valeur ajoutée ne se retire plus (Lot 21, décision 2 — les thèmes
 * et préréglages existants peuvent s'en servir, une valeur manquante à la
 * lecture d'une vieille préférence planterait la restauration).
 *
 * `SOURCE_SERIF` = Source Serif 4 (OFL), police de lecture française à
 * empattements (Lot 21, tâche 10).
 *
 * `PUBLISHER` = les polices intégrées au livre, là où son CSS les demande ; le reste du texte
 * garde la police du thème. Réglage du lecteur, jamais police d'un thème.
 */
enum class FontFamily { DEFAULT, OPEN_DYSLEXIC, SERIF, SANS_SERIF, SOURCE_SERIF, PUBLISHER }

/**
 * Zones d'appui qui tournent la page. [EDGES] : un bord étroit de chaque côté, le centre ouvre le
 * menu ; [WIDE_EDGES] : un tiers de chaque côté ; [ONE_HANDED] : une bande au début de la ligne
 * recule, le reste avance, le haut de l'écran ouvre le menu.
 */
enum class PageTapZones { EDGES, WIDE_EDGES, ONE_HANDED }

/** Orientation de l'écran pendant la lecture : celle du téléphone, ou verrouillée. */
enum class ReaderOrientation { SYSTEM, PORTRAIT, LANDSCAPE }

/** Profil vocal enregistré pour lire un livre en [language] ; `null` : profil par défaut de cette langue. */
fun UserPreferences.voiceProfileIdFor(language: ContentLanguage): String? =
    if (language == ContentLanguage.ENGLISH) englishVoiceProfileId else activeVoiceProfileId

/** Ces préférences, avec [id] comme profil vocal des livres en [language]. */
fun UserPreferences.withVoiceProfileId(language: ContentLanguage, id: String): UserPreferences =
    if (language == ContentLanguage.ENGLISH) copy(englishVoiceProfileId = id) else copy(activeVoiceProfileId = id)
