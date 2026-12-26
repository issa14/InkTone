package com.inktone.infrastructure.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Ajoute la table virtuelle FTS4 `sentence_fts` (Tâche 7.3.1, Blueprint
 * §6.9) — première migration réelle de ce projet (K4, Blueprint §14.5) :
 * aucun `fallbackToDestructiveMigration`, cette migration doit accompagner
 * `InkToneDatabase.version = 2` dans le même commit, avec son test
 * (`DatabaseMigrationTest`).
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS sentence_fts USING fts4(
                publicationId, chapterIndex, resourceHref, charOffset, text
            )
            """.trimIndent(),
        )
    }
}

/** Tache 8.0 : UserPreferences etendu (FontFamily, reduceMotion). */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN fontFamily TEXT NOT NULL DEFAULT 'DEFAULT'")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN reduceMotion INTEGER NOT NULL DEFAULT 0")
    }
}

/** Tache 8.3 : regles de prononciation personnalisees. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS pronunciation_rules (
                id TEXT NOT NULL PRIMARY KEY,
                originalText TEXT NOT NULL,
                replacementText TEXT NOT NULL,
                isRegex INTEGER NOT NULL,
                isEnabled INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }
}

/** Tache 9bis.5 : couleur dynamique et reglette de lecture (reglages). */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN dynamicColorEnabled INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN readingRulerEnabled INTEGER NOT NULL DEFAULT 0")
    }
}

/** Tache 1.4 (Partie 1) : objectif de lecture quotidien. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN dailyGoalMinutes INTEGER NOT NULL DEFAULT 20")
    }
}

/** A.5 : profil vocal actif. */
val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN activeVoiceProfileId TEXT DEFAULT NULL")
    }
}

/** D.4 : compteur de mots lus pour les statistiques WPM. */
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reading_sessions ADD COLUMN wordsRead INTEGER NOT NULL DEFAULT 0")
    }
}

/** B.1 : persistance du mode de lecture (SCROLL / PAGED). */
val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN readingMode TEXT NOT NULL DEFAULT 'SCROLL'")
    }
}

/** D.3 : gain audio et respect du fontScale système. */
val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN audioGain REAL NOT NULL DEFAULT 1.0")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN useSystemFontScale INTEGER NOT NULL DEFAULT 0")
    }
}

/** Lot 2b.1 : épinglage d'une publication (remontée en tête de la bibliothèque). */
val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
    }
}

/** 3d.2/3d.3/3d.5 : interligne, luminosité du lecteur, rappel de repos oculaire. */
val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN lineHeightMultiplier REAL NOT NULL DEFAULT 1.4")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN readerBrightness REAL DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN eyeRestReminderEnabled INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN eyeRestReminderIntervalMinutes INTEGER NOT NULL DEFAULT 60")
    }
}

/**
 * Lot 4.2/4.3/4.4 : extrait de texte persisté et épinglage sur les
 * marque-pages et annotations, plus la vue UNION `library_items` qui
 * fusionne les deux sources pour la vue globale « Marque-pages et
 * notes » (recherche/tri entièrement SQL, tâche 4.4).
 */
val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE bookmarks ADD COLUMN excerpt TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE bookmarks ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE annotations ADD COLUMN excerpt TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE annotations ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
        db.execSQL("DROP VIEW IF EXISTS `library_items`")
        // Le texte SQL ci-dessous doit être byte pour byte celui que Room
        // génère depuis LibraryItemView (@DatabaseView) : la validation de
        // migration (MigrationTestHelper) compare le SQL normalisé de la
        // vue trouvée en base à celui attendu par le schéma exporté — un
        // simple écart d'indentation ou de saut de ligne fait échouer
        // runMigrationsAndValidate. Ne pas reformater sans reexporter le
        // schéma et comparer.
        db.execSQL(
            "CREATE VIEW `library_items` AS SELECT\n" +
                "            'bookmark' AS type,\n" +
                "            b.id AS id,\n" +
                "            b.publicationId AS publicationId,\n" +
                "            p.title AS publicationTitle,\n" +
                "            b.resourceHref AS resourceHref,\n" +
                "            b.chapterIndex AS chapterIndex,\n" +
                "            b.paragraphIndex AS paragraphIndex,\n" +
                "            b.charOffset AS charOffset,\n" +
                "            NULL AS endResourceHref,\n" +
                "            NULL AS endChapterIndex,\n" +
                "            NULL AS endParagraphIndex,\n" +
                "            NULL AS endCharOffset,\n" +
                "            NULL AS color,\n" +
                "            b.excerpt AS excerpt,\n" +
                "            b.note AS note,\n" +
                "            b.isPinned AS isPinned,\n" +
                "            b.createdAt AS createdAt\n" +
                "        FROM bookmarks b LEFT JOIN publications p ON p.id = b.publicationId\n" +
                "        UNION ALL\n" +
                "        SELECT\n" +
                "            'annotation' AS type,\n" +
                "            a.id AS id,\n" +
                "            a.publicationId AS publicationId,\n" +
                "            p.title AS publicationTitle,\n" +
                "            a.startResourceHref AS resourceHref,\n" +
                "            a.startChapterIndex AS chapterIndex,\n" +
                "            a.startParagraphIndex AS paragraphIndex,\n" +
                "            a.startCharOffset AS charOffset,\n" +
                "            a.endResourceHref AS endResourceHref,\n" +
                "            a.endChapterIndex AS endChapterIndex,\n" +
                "            a.endParagraphIndex AS endParagraphIndex,\n" +
                "            a.endCharOffset AS endCharOffset,\n" +
                "            a.color AS color,\n" +
                "            a.excerpt AS excerpt,\n" +
                "            a.content AS note,\n" +
                "            a.isPinned AS isPinned,\n" +
                "            a.createdAt AS createdAt\n" +
                "        FROM annotations a LEFT JOIN publications p ON p.id = a.publicationId",
        )
    }
}

/** Lot 5 : table des résultats d'import par session. */
val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS import_results (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                session_id TEXT NOT NULL,
                file_name TEXT NOT NULL,
                result_type TEXT NOT NULL,
                message TEXT,
                existing_publication_id TEXT
            )
            """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_import_results_session_id ON import_results (session_id)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_import_results_session_id_file_name ON import_results (session_id, file_name)")
    }
}

/** Lot 6 : thème système de l'application (SYSTEM/LIGHT/DARK). */
val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN appTheme TEXT NOT NULL DEFAULT 'SYSTEM'")
    }
}

/** Lot 6 : disposition de la bibliothèque (LIST/GRID_COVERS), pilotée par le préréglage d'accessibilité. */
val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN libraryLayoutMode TEXT NOT NULL DEFAULT 'GRID_COVERS'")
    }
}

/**
 * Lot Statistiques Palier 1 : séparation des métriques de durée
 * (visuelle / TTS) dans `reading_sessions`. L'ancien champ
 * `durationMs` est conservé pour compatibilité ascendante mais
 * n'est plus alimenté par le nouveau code — les projections SQL
 * calculent le total à la volée (`visualDurationMs + ttsDurationMs`).
 * Les sessions existantes migrent leur `durationMs` vers
 * `visualDurationMs` (valeur par défaut raisonnable pour des données
 * préexistantes qui ne distinguaient pas les deux modes).
 */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reading_sessions ADD COLUMN visualDurationMs INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE reading_sessions ADD COLUMN ttsDurationMs INTEGER NOT NULL DEFAULT 0")
        // Peupler les nouvelles colonnes depuis l'ancien champ pour les
        // sessions préexistantes (valeur par défaut = mode visuel).
        db.execSQL("UPDATE reading_sessions SET visualDurationMs = durationMs WHERE mode != 'AUDIO' AND durationMs > 0")
        db.execSQL("UPDATE reading_sessions SET ttsDurationMs = durationMs WHERE mode = 'AUDIO' AND durationMs > 0")
    }
}

/**
 * Audit Lot Statistiques : index sur `startedAt` pour les agrégations
 * temporelles (daily stats, heatmap) + correction des sessions AUDIO
 * qui avaient été migrées vers `visualDurationMs` par erreur (16→17
 * ne tenait pas compte de la colonne `mode`).
 */
val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_sessions_startedAt ON reading_sessions (startedAt)")
        db.execSQL("UPDATE reading_sessions SET ttsDurationMs = visualDurationMs, visualDurationMs = 0 WHERE mode = 'AUDIO' AND visualDurationMs > 0 AND ttsDurationMs = 0")
    }
}

/**
 * Lot 9 : ouvre `ReadingTheme` (enum fermé LIGHT/DARK/SEPIA/SYSTEM → modèle
 * à thèmes personnalisés). Deux responsabilités dans la même migration,
 * jamais séparées :
 *
 * 1. Table `custom_themes` — les thèmes créés depuis le Studio.
 * 2. Réécriture des valeurs héritées de `user_preferences.theme` et
 *    `reading_states.overrideTheme` : les anciens noms d'enum
 *    (`LIGHT`/`DARK`/`SEPIA`/`SYSTEM`) ne correspondent plus à aucun id
 *    du nouveau catalogue. Sans cette réécriture, `UserPreferencesMapper`
 *    planterait au premier lancement post-mise à jour (K4 — aucune
 *    migration manquante silencieuse). `SYSTEM` n'a jamais été un choix
 *    réel de thème de lecture (AppTheme le porte séparément depuis le lot
 *    6) : replié sur Papier Clair comme les autres valeurs orphelines,
 *    par défensive plutôt que par correspondance sémantique.
 *    `overrideTheme` reste NULL quand il l'était déjà (aucune surcharge).
 */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS custom_themes (
                id TEXT NOT NULL PRIMARY KEY,
                displayName TEXT NOT NULL,
                backgroundColorHex TEXT NOT NULL,
                textColorHex TEXT NOT NULL,
                accentColorHex TEXT NOT NULL,
                highlightColorHex TEXT NOT NULL,
                fontFamily TEXT NOT NULL
            )
            """.trimIndent(),
        )

        db.execSQL("UPDATE user_preferences SET theme = 'papier_clair' WHERE theme = 'LIGHT'")
        db.execSQL("UPDATE user_preferences SET theme = 'obsidienne' WHERE theme = 'DARK'")
        db.execSQL("UPDATE user_preferences SET theme = 'sepia_vintage' WHERE theme = 'SEPIA'")
        db.execSQL("UPDATE user_preferences SET theme = 'papier_clair' WHERE theme = 'SYSTEM'")

        db.execSQL("UPDATE reading_states SET overrideTheme = 'papier_clair' WHERE overrideTheme = 'LIGHT'")
        db.execSQL("UPDATE reading_states SET overrideTheme = 'obsidienne' WHERE overrideTheme = 'DARK'")
        db.execSQL("UPDATE reading_states SET overrideTheme = 'sepia_vintage' WHERE overrideTheme = 'SEPIA'")
        db.execSQL("UPDATE reading_states SET overrideTheme = 'papier_clair' WHERE overrideTheme = 'SYSTEM'")
    }
}

/**
 * Lot 10 : indicateur "onboarding vu", pilote le `startDestination`
 * (Onboarding au premier lancement, Bibliothèque ensuite).
 *
 * `DEFAULT 1` ici est délibérément l'inverse du défaut Kotlin de
 * `UserPreferencesEntity.hasSeenOnboarding` (`false`) : cette migration
 * ne s'applique qu'à des lignes déjà existantes en base, c'est-à-dire des
 * utilisateurs qui utilisaient déjà l'app avant ce lot — leur faire
 * revoir l'onboarding après une simple mise à jour serait un défaut, pas
 * une fonctionnalité. Une installation neuve n'a AUCUNE ligne
 * `user_preferences` avant le premier `update()` (voir
 * `RoomPreferencesRepository.get()`) : elle ne passe jamais par cette
 * migration, et reçoit le défaut Kotlin `false` en mémoire tant qu'aucune
 * ligne n'est écrite — c'est ce qui déclenche l'onboarding au tout
 * premier lancement.
 */
val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN hasSeenOnboarding INTEGER NOT NULL DEFAULT 1")
    }
}

/**
 * Lot 10 — retour Issa (vérification device) : proposition proactive de
 * la voix neuronale au premier usage réel du TTS (`ReaderViewModel
 * .playCurrentSentence`). `DEFAULT 0` ici (contrairement à
 * `hasSeenOnboarding`) : contrairement à l'onboarding, il n'y a aucune
 * raison de priver les utilisateurs déjà en base de cette proposition —
 * elle ne leur a jamais été faite non plus.
 */
val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN hasPromptedVoiceDownload INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Lot 11, tâche 11.2 — identité d'appareil (utilisée par la flotte,
 * palier C, et la détection de conflits, palier D) et état du compte de
 * synchronisation unique (exclusivité mutuelle Drive/WebDAV). Toutes les
 * colonnes sont nullables ou à défaut neutre : une ligne existante se
 * retrouve simplement non configurée (`syncProvider IS NULL`), jamais en
 * échec.
 */
val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN deviceId TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN deviceDisplayName TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN syncProvider TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN syncAccountLabel TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN syncLinkedAt INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN syncLastSyncAt INTEGER DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN syncLastAutoSyncFailed INTEGER NOT NULL DEFAULT 0")
    }
}

/** Lot 11, tâche 11.8 — synchro automatique en arrière-plan et sa contrainte Wi-Fi uniquement, toutes deux désactivées par défaut. */
val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN syncAutoEnabled INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN syncWifiOnly INTEGER NOT NULL DEFAULT 0")
    }
}

/** Lot 11, tâche 11.10 — file des conflits de position en attente d'arbitrage, au plus un par publication. */
val MIGRATION_23_24 = object : Migration(23, 24) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `pending_conflicts` (
                `publicationId` TEXT NOT NULL,
                `bookTitle` TEXT NOT NULL,
                `localResourceHref` TEXT NOT NULL,
                `localChapterIndex` INTEGER NOT NULL,
                `localParagraphIndex` INTEGER,
                `localCharOffset` INTEGER NOT NULL,
                `localDeviceLabel` TEXT NOT NULL,
                `localAt` INTEGER NOT NULL,
                `localChapterCount` INTEGER NOT NULL,
                `remoteResourceHref` TEXT NOT NULL,
                `remoteChapterIndex` INTEGER NOT NULL,
                `remoteParagraphIndex` INTEGER,
                `remoteCharOffset` INTEGER NOT NULL,
                `remoteDeviceLabel` TEXT NOT NULL,
                `remoteAt` INTEGER NOT NULL,
                `remoteChapterCount` INTEGER NOT NULL,
                PRIMARY KEY(`publicationId`)
            )
            """.trimIndent(),
        )
    }
}

/**
 * Lot 12, tâche 12.5 — comptage de pages pour un format paginé (PDF).
 * Colonne nullable à défaut neutre : une ligne existante (EPUB/TXT) se
 * retrouve simplement à `pageCount IS NULL`, jamais en échec.
 */
val MIGRATION_24_25 = object : Migration(24, 25) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN pageCount INTEGER DEFAULT NULL")
    }
}

/**
 * Lot 13, tâche 13.1 — table des catalogues OPDS (Volet 1, ADR-023).
 * Aucune colonne d'identifiants ici : les credentials Basic Auth vivent
 * chiffrés dans `SecureOpdsCredentialsStore`, jamais en clair en base.
 */
val MIGRATION_25_26 = object : Migration(25, 26) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `opds_catalogs` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `rootUrl` TEXT NOT NULL,
                `searchTemplateUrl` TEXT,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
    }
}

/**
 * P4 (plan polissage Pareto) — réglages de confort de lecture visuelle : marges
 * latérales, espacement de paragraphe, justification, écran maintenu allumé.
 *
 * Toutes les colonnes ont un défaut neutre reproduisant le rendu d'avant la
 * migration (marge et espacement au cran médian, pas de justification, écran
 * non forcé) : une bibliothèque existante s'ouvre exactement comme avant, sans
 * que l'utilisateur constate un changement qu'il n'a pas demandé.
 */
val MIGRATION_26_27 = object : Migration(26, 27) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN readerMarginStep INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN paragraphSpacingStep INTEGER NOT NULL DEFAULT 1")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN textJustified INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN keepScreenOn INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Lot 21, tâche 9 — auto-scroll visuel en mode SCROLL (vitesse réglable).
 * Colonne additive avec défaut neutre `0` = désactivé : une bibliothèque
 * existante ne défile jamais d'elle-même tant que l'utilisateur n'a pas
 * réglé une vitesse — aucun changement de comportement après la mise à
 * jour (même discipline que MIGRATION_26_27).
 */
val MIGRATION_27_28 = object : Migration(27, 28) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN autoScrollSpeed INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Lot 22, tâche 10 — type d'annotation (surligné / souligné / barré).
 * Défaut `HIGHLIGHT` : toute annotation existante est un surlignage, aucune
 * perte — le rendu des annotations d'avant la migration est strictement
 * identique après elle.
 */
val MIGRATION_28_29 = object : Migration(28, 29) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE annotations ADD COLUMN kind TEXT NOT NULL DEFAULT 'HIGHLIGHT'")
    }
}

/**
 * Lot 22, tâche 12 — couleurs de surlignage récemment utilisées, proposées
 * en tête du sélecteur. Défaut `''` (CSV vide) : une bibliothèque
 * existante ne propose aucune couleur récente tant que l'utilisateur n'a
 * pas surligné après la mise à jour, même discipline que MIGRATION_27_28.
 */
val MIGRATION_29_30 = object : Migration(29, 30) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN recentAnnotationColors TEXT NOT NULL DEFAULT ''")
    }
}

/**
 * Lot 23, Palier A — `AnnotationColor` passe d'un enum fermé à 5 valeurs à
 * une couleur ARGB libre (décision 6). La colonne `annotations.color` reste
 * `TEXT`, mais son contenu passe d'un nom d'enum (`"YELLOW"`) à un hex
 * `#AARRGGBB` — mêmes teintes exactes que l'ancien enum
 * (`AnnotationColor.toComposeColor()` avant ce Lot) : **aucune annotation
 * existante ne change de couleur visuellement**. `recentAnnotationColors`
 * (Lot 22, tâche 12) subit la même réécriture, entrée par entrée dans son
 * CSV.
 */
val MIGRATION_30_31 = object : Migration(30, 31) {
    private val legacyColorHex = mapOf(
        "YELLOW" to "#FFFFF59D",
        "GREEN" to "#FFA5D6A7",
        "BLUE" to "#FF90CAF9",
        "PINK" to "#FFF48FB1",
        "ORANGE" to "#FFFFCC80",
    )

    override fun migrate(db: SupportSQLiteDatabase) {
        legacyColorHex.forEach { (legacyName, hex) ->
            db.execSQL("UPDATE annotations SET color = '$hex' WHERE color = '$legacyName'")
        }
        db.query("SELECT id, recentAnnotationColors FROM user_preferences").use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getInt(0)
                val csv = cursor.getString(1).orEmpty()
                if (csv.isBlank()) continue
                val migratedCsv = csv.split(",").joinToString(",") { legacyOrHex -> legacyColorHex[legacyOrHex] ?: legacyOrHex }
                db.execSQL(
                    "UPDATE user_preferences SET recentAnnotationColors = ? WHERE id = ?",
                    arrayOf(migratedCsv, id),
                )
            }
        }
    }
}

/**
 * Voix Edge TTS : `fr-FR-VivienneNeural` n'existe plus au catalogue du
 * service, qui publie `fr-FR-VivienneMultilingualNeural` (l'ancien nom n'est
 * plus qu'un alias toléré, révocable sans préavis). Les profils vocaux
 * enregistrés sont réécrits vers le nom officiel : aucune autre colonne ne
 * change, réglages de vitesse et de hauteur conservés.
 */
val MIGRATION_31_32 = object : Migration(31, 32) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "UPDATE voice_profiles SET voice = 'fr-FR-VivienneMultilingualNeural' " +
                "WHERE voice = 'fr-FR-VivienneNeural'",
        )
    }
}

/**
 * Progression de lecture : longueur de chaque chapitre, calculée sur le
 * livre entier (`ChapterLengths`). Colonne nullable SANS valeur reconstruite
 * ici : la longueur dépend de l'analyse du texte des chapitres, que seule la
 * couche parseur sait produire — les livres déjà importés restent à NULL
 * (progression « inconnue », jamais un chiffre faux) jusqu'à leur rattrapage
 * en tâche de fond par `BackfillChapterLengthsUseCase`. Aucune autre colonne
 * ni table ne change.
 */
val MIGRATION_32_33 = object : Migration(32, 33) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN chapterLengths TEXT DEFAULT NULL")
    }
}

/**
 * Retire la clé étrangère `reading_sessions.publicationId → publications`
 * (audit UX D27) : supprimer un livre effaçait en cascade son temps de
 * lecture. SQLite ne sait pas retirer une contrainte : la table est recréée
 * à l'identique sans elle, données et index conservés.
 */
val MIGRATION_33_34 = object : Migration(33, 34) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `reading_sessions_new` (`id` TEXT NOT NULL, `publicationId` TEXT NOT NULL, " +
                "`startedAt` INTEGER NOT NULL, `endedAt` INTEGER, `mode` TEXT NOT NULL, `sentencesRead` INTEGER NOT NULL, " +
                "`durationMs` INTEGER NOT NULL, `wordsRead` INTEGER NOT NULL, `visualDurationMs` INTEGER NOT NULL, " +
                "`ttsDurationMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "INSERT INTO `reading_sessions_new` (`id`, `publicationId`, `startedAt`, `endedAt`, `mode`, `sentencesRead`, " +
                "`durationMs`, `wordsRead`, `visualDurationMs`, `ttsDurationMs`) SELECT `id`, `publicationId`, `startedAt`, " +
                "`endedAt`, `mode`, `sentencesRead`, `durationMs`, `wordsRead`, `visualDurationMs`, `ttsDurationMs` " +
                "FROM `reading_sessions`",
        )
        db.execSQL("DROP TABLE `reading_sessions`")
        db.execSQL("ALTER TABLE `reading_sessions_new` RENAME TO `reading_sessions`")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_publicationId` ON `reading_sessions` (`publicationId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_reading_sessions_startedAt` ON `reading_sessions` (`startedAt`)")
    }
}

/**
 * Enregistre le défilement vertical dans la page d'un PDF (audit UX D18) :
 * `Locator.pageOffsetY` était calculé puis perdu à l'écriture, et le Lecteur
 * et la Bibliothèque ne calculaient pas la même progression.
 */
val MIGRATION_34_35 = object : Migration(34, 35) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reading_states ADD COLUMN pageOffsetY REAL DEFAULT NULL")
    }
}

/**
 * Mémorise l'état d'avant chaque préréglage (audit UX A11) : désactiver
 * « Mode sombre » ou « Accessibilité » remettait les valeurs par défaut, pas
 * les réglages que l'utilisateur avait avant de l'essayer.
 */
val MIGRATION_35_36 = object : Migration(35, 36) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN darkModePresetBackup TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN accessibilityPresetBackup TEXT DEFAULT NULL")
    }
}

/** Réglage des touches de volume pour tourner la page (audit UX D75), désactivé par défaut. */
val MIGRATION_36_37 = object : Migration(36, 37) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN volumeKeysTurnPages INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Contexte textuel des positions et version d'ancrage des livres (ADR-027) : de
 * quoi retrouver un signet ou un surlignage quand le texte extrait d'un chapitre
 * change. Colonnes nulles, rattrapées en tâche de fond.
 */
val MIGRATION_37_38 = object : Migration(37, 38) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reading_states ADD COLUMN textBefore TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE reading_states ADD COLUMN textAfter TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE bookmarks ADD COLUMN textBefore TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE bookmarks ADD COLUMN textAfter TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE annotations ADD COLUMN startTextBefore TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE annotations ADD COLUMN startTextAfter TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE annotations ADD COLUMN endTextBefore TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE annotations ADD COLUMN endTextAfter TEXT DEFAULT NULL")
        db.execSQL("ALTER TABLE publications ADD COLUMN locatorAnchorVersion INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Audit UX D61 : `updatedAt` des signets (départage deux versions à la synchronisation) et table des
 * tombes de suppression. Opérations instantanées : une colonne ajoutée sans réécriture, une table vide.
 */
val MIGRATION_38_39 = object : Migration(38, 39) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE bookmarks ADD COLUMN updatedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE bookmarks SET updatedAt = createdAt")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sync_tombstones (
                id TEXT NOT NULL,
                kind TEXT NOT NULL,
                deletedAt INTEGER NOT NULL,
                PRIMARY KEY(id)
            )
            """.trimIndent(),
        )
    }
}

/**
 * Audit UX D8, D11 : l'index plein texte passe au tokeniseur `unicode61` (insensible aux accents et à la
 * casse), dans une NOUVELLE table `sentence_search`. L'ancienne `sentence_fts` n'est pas supprimée ici :
 * la libérer en une transaction (2 Go) épuise la mémoire de SQLite et fait planter l'application.
 * [Fts4TablePurger] la vide par petits lots en tâche de fond. Un index est une donnée dérivée :
 * la nouvelle table démarre vide, et la régénération des pré-analyses
 * ([com.inktone.domain.usecase.RefreshTextDerivedDataUseCase]) la remplit livre par livre.
 */
val MIGRATION_39_40 = object : Migration(39, 40) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // 0 = index à refaire : tous les livres existants sont réindexés en tâche de fond (audit UX D11).
        db.execSQL("ALTER TABLE publications ADD COLUMN searchIndexVersion INTEGER NOT NULL DEFAULT 0")
        db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS sentence_search USING FTS4(
                publicationId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, resourceHref TEXT NOT NULL,
                charOffset INTEGER NOT NULL, text TEXT NOT NULL, tokenize=unicode61
            )
            """.trimIndent(),
        )
    }
}

/**
 * Audit UX D29 (c) : `visualWordsRead`, la part des mots lue à l'écran, hors narration, base de la vitesse
 * de lecture. Un fragment sans narration était lu à l'écran : il garde tous ses mots ; un fragment
 * narré ou mixte, dont la part visuelle est inconnue, repart à 0.
 */
val MIGRATION_40_41 = object : Migration(40, 41) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE reading_sessions ADD COLUMN visualWordsRead INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE reading_sessions SET visualWordsRead = wordsRead WHERE ttsDurationMs = 0")
    }
}

/** Heure de la ligne de statut du Lecteur (audit UI P2-4) : affichée pour les préférences existantes, comme avant. */
val MIGRATION_41_42 = object : Migration(41, 42) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN statusLineShowsClock INTEGER NOT NULL DEFAULT 1")
    }
}

// Échec du rafraîchissement de fond mémorisé par versions (lot Stockage allégé, A.2) :
// un livre en échec n'est plus retenté à chaque démarrage.
val MIGRATION_42_43 = object : Migration(42, 43) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN refreshFailedFor TEXT")
    }
}

/**
 * Lot Stockage allégé : l'index de recherche n'indexe plus que le texte des phrases (4,2 Go → ≈ 1,35 Go
 * mesurés sur 538 livres) et fusionne ses segments au fil des insertions (`automerge`).
 *
 * La migration ne copie rien : recopier 5 millions de lignes ici bloquerait l'ouverture de l'app
 * plusieurs minutes, et supprimer l'ancienne table d'un bloc ferait planter SQLite. Elle crée la
 * nouvelle table vide et, si l'ancienne existe, l'état de la reconstruction que
 * [SearchIndexRebuilder] mène ensuite en arrière-plan, par lots reprenables.
 */
val MIGRATION_43_44 = object : Migration(43, 44) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE VIRTUAL TABLE IF NOT EXISTS `sentence_index` USING FTS4(`publicationId` TEXT NOT NULL, " +
                "`chapterIndex` INTEGER NOT NULL, `resourceHref` TEXT NOT NULL, `charOffset` INTEGER NOT NULL, " +
                "`text` TEXT NOT NULL, tokenize=unicode61, notindexed=`publicationId`, notindexed=`chapterIndex`, " +
                "notindexed=`resourceHref`, notindexed=`charOffset`)",
        )
        SearchIndexRebuilder.enableAutomerge(db)
        SearchIndexRebuilder.scheduleRebuild(db)
    }
}

/**
 * Sommaire de chaque livre persisté, rangé par position : l'onglet Notes nomme un passage par le
 * titre de son chapitre au lieu du rang de son fichier. NULL à la migration : le rattrapage de
 * fond ([com.inktone.domain.usecase.BackfillChapterHeadingsUseCase]) le calcule livre par livre.
 */
val MIGRATION_44_45 = object : Migration(44, 45) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN chapterHeadings TEXT")
    }
}

/**
 * Date de fin de lecture de chaque livre, pour compter les livres terminés d'une période. NULL à la
 * migration : « terminé » dépend de la progression, que SQL ne calcule pas ; le rattrapage de fond
 * ([com.inktone.domain.usecase.BackfillFinishedDatesUseCase]) date les livres déjà terminés.
 */
val MIGRATION_45_46 = object : Migration(45, 46) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN finishedAt INTEGER")
    }
}

/**
 * Règles de prononciation : option « mot entier » et nom affiché. Un motif `\bX\b` dont X est
 * un simple texte devient la règle littérale X en mot entier : même effet, lisible à l'écran.
 */
val MIGRATION_46_47 = object : Migration(46, 47) {
    private val wordBoundedLiteral = Regex("""^\\b([^\\^$.|?*+()\[\]{}]+)\\b$""")

    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pronunciation_rules ADD COLUMN wholeWord INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE pronunciation_rules ADD COLUMN label TEXT")
        val conversions = mutableListOf<Pair<String, String>>()
        db.query("SELECT id, originalText FROM pronunciation_rules WHERE isRegex = 1").use { cursor ->
            while (cursor.moveToNext()) {
                val literal = wordBoundedLiteral.matchEntire(cursor.getString(1))?.groupValues?.get(1)
                if (literal != null) conversions += cursor.getString(0) to literal
            }
        }
        conversions.forEach { (id, literal) ->
            db.execSQL(
                "UPDATE pronunciation_rules SET originalText = ?, isRegex = 0, wholeWord = 1 WHERE id = ?",
                arrayOf(literal, id),
            )
        }
    }
}

/** PDF affiché sans ses marges blanches, réglage propre à chaque livre (lot PDF premium, 3.4). */
val MIGRATION_47_48 = object : Migration(47, 48) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN cropsPdfMargins INTEGER NOT NULL DEFAULT 0")
    }
}

/** Disposition des pages d'un PDF, page à page ou continue, propre à chaque livre (lot PDF premium, 3.3). */
val MIGRATION_48_49 = object : Migration(48, 49) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN pdfLayout TEXT NOT NULL DEFAULT 'PAGED'")
    }
}

/** Double page d'un PDF en paysage, propre à chaque livre (lot PDF premium, 3.6). */
val MIGRATION_49_50 = object : Migration(49, 50) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE publications ADD COLUMN showsPdfSpreads INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Voix Edge France : le point d'accès ne rend plus que Denise et Rémy, et lit Vivienne et
 * Henri avec elles. Les profils prennent le nom de la voix réellement entendue ; vitesse
 * et hauteur conservées. Yvette et Yves : noms publiés, posés par une version de test.
 */
val MIGRATION_50_51 = object : Migration(50, 51) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "UPDATE voice_profiles SET voice = 'fr-FR-DeniseNeural' WHERE voice IN " +
                "('fr-FR-VivienneNeural', 'fr-FR-VivienneMultilingualNeural', 'fr-FR-EloiseNeural', 'fr-FR-YvetteNeural')",
        )
        db.execSQL(
            "UPDATE voice_profiles SET voice = 'fr-FR-RemyMultilingualNeural' WHERE voice IN " +
                "('fr-FR-HenriNeural', 'fr-FR-YvesNeural')",
        )
    }
}

/**
 * Plages de `docid` de chaque livre dans l'index de recherche : effacer les phrases d'un livre
 * parcourait tout l'index (1,4 Go mesurés), `publicationId` n'y étant pas indexé. Les plages des
 * lignes existantes sont relevées ici, en une lecture de l'index.
 */
val MIGRATION_51_52 = object : Migration(51, 52) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sentence_index_range` (`firstDocid` INTEGER NOT NULL, " +
                "`lastDocid` INTEGER NOT NULL, `publicationId` TEXT NOT NULL, PRIMARY KEY(`firstDocid`))",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sentence_index_range_publicationId` ON `sentence_index_range` (`publicationId`)",
        )
        SentenceIndexRanges.recordAfter(db, 0)
    }
}

/** Profil vocal des livres anglais (Lot Lecture anglaise) ; le profil actif reste celui du français. */
val MIGRATION_52_53 = object : Migration(52, 53) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN englishVoiceProfileId TEXT DEFAULT NULL")
    }
}

/** Proposition de la voix anglaise dans le Lecteur, jamais faite jusqu'ici (Lot Lecture anglaise). */
val MIGRATION_53_54 = object : Migration(53, 54) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN hasPromptedEnglishVoiceDownload INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * ADR-031 : siwis remplace upmc. Les profils Jessica et Pierre passent à siwis, et la
 * proposition de la voix française est réarmée : l'installation d'upmc n'est plus prête.
 */
val MIGRATION_54_55 = object : Migration(54, 55) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE voice_profiles SET voice = 'siwis' WHERE engine = 'SHERPA_ONNX' AND voice IN ('jessica', 'pierre')")
        db.execSQL("UPDATE user_preferences SET hasPromptedVoiceDownload = 0")
    }
}

/** Applications choisies pour « Définir » (une par langue de livre) et « Demander à l'IA ». */
val MIGRATION_55_56 = object : Migration(55, 56) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN dictionaryApps TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE user_preferences ADD COLUMN assistantApp TEXT DEFAULT NULL")
    }
}

/** Notes libres indépendantes ou rattachées à un livre (table `free_notes` + vue `library_items`). */
val MIGRATION_56_57 = object : Migration(56, 57) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `free_notes` (" +
                "`id` TEXT NOT NULL, `title` TEXT, `content` TEXT NOT NULL, " +
                "`publicationId` TEXT, `color` TEXT, `isPinned` INTEGER NOT NULL DEFAULT 0, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`publicationId`) REFERENCES `publications`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL" +
                ")",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_free_notes_publicationId` ON `free_notes` (`publicationId`)",
        )
        db.execSQL("DROP VIEW IF EXISTS `library_items`")
        // Room compare le SQL de la vue octet pour octet avec le schéma exporté
        // (indentation de @DatabaseView comprise) : on rétablit les 8 espaces
        // de marge que trimIndent retire, sauf sur la première ligne.
        db.execSQL(
            """
            CREATE VIEW `library_items` AS SELECT
                'bookmark' AS type,
                b.id AS id,
                b.publicationId AS publicationId,
                p.title AS publicationTitle,
                b.resourceHref AS resourceHref,
                b.chapterIndex AS chapterIndex,
                b.paragraphIndex AS paragraphIndex,
                b.charOffset AS charOffset,
                NULL AS endResourceHref,
                NULL AS endChapterIndex,
                NULL AS endParagraphIndex,
                NULL AS endCharOffset,
                NULL AS color,
                b.excerpt AS excerpt,
                b.note AS note,
                b.isPinned AS isPinned,
                b.createdAt AS createdAt
            FROM bookmarks b LEFT JOIN publications p ON p.id = b.publicationId
            UNION ALL
            SELECT
                'annotation' AS type,
                a.id AS id,
                a.publicationId AS publicationId,
                p.title AS publicationTitle,
                a.startResourceHref AS resourceHref,
                a.startChapterIndex AS chapterIndex,
                a.startParagraphIndex AS paragraphIndex,
                a.startCharOffset AS charOffset,
                a.endResourceHref AS endResourceHref,
                a.endChapterIndex AS endChapterIndex,
                a.endParagraphIndex AS endParagraphIndex,
                a.endCharOffset AS endCharOffset,
                a.color AS color,
                a.excerpt AS excerpt,
                a.content AS note,
                a.isPinned AS isPinned,
                a.createdAt AS createdAt
            FROM annotations a LEFT JOIN publications p ON p.id = a.publicationId
            UNION ALL
            SELECT
                'free_note' AS type,
                f.id AS id,
                f.publicationId AS publicationId,
                p.title AS publicationTitle,
                NULL AS resourceHref,
                NULL AS chapterIndex,
                NULL AS paragraphIndex,
                NULL AS charOffset,
                NULL AS endResourceHref,
                NULL AS endChapterIndex,
                NULL AS endParagraphIndex,
                NULL AS endCharOffset,
                f.color AS color,
                f.title AS excerpt,
                f.content AS note,
                f.isPinned AS isPinned,
                f.createdAt AS createdAt
            FROM free_notes f LEFT JOIN publications p ON p.id = f.publicationId
            """.trimIndent().replace("\n", "\n        "),
        )
    }
}

/** Date d'activité de la vue `library_items` : une note libre se trie et se date par sa dernière modification. */
val MIGRATION_57_58 = object : Migration(57, 58) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP VIEW IF EXISTS `library_items`")
        // Room compare le SQL de la vue octet pour octet avec le schéma exporté
        // (indentation de @DatabaseView comprise) : on rétablit les 8 espaces
        // de marge que trimIndent retire, sauf sur la première ligne.
        db.execSQL(
            """
            CREATE VIEW `library_items` AS SELECT
                'bookmark' AS type,
                b.id AS id,
                b.publicationId AS publicationId,
                p.title AS publicationTitle,
                b.resourceHref AS resourceHref,
                b.chapterIndex AS chapterIndex,
                b.paragraphIndex AS paragraphIndex,
                b.charOffset AS charOffset,
                NULL AS endResourceHref,
                NULL AS endChapterIndex,
                NULL AS endParagraphIndex,
                NULL AS endCharOffset,
                NULL AS color,
                b.excerpt AS excerpt,
                b.note AS note,
                b.isPinned AS isPinned,
                b.createdAt AS createdAt,
                b.createdAt AS activityAt
            FROM bookmarks b LEFT JOIN publications p ON p.id = b.publicationId
            UNION ALL
            SELECT
                'annotation' AS type,
                a.id AS id,
                a.publicationId AS publicationId,
                p.title AS publicationTitle,
                a.startResourceHref AS resourceHref,
                a.startChapterIndex AS chapterIndex,
                a.startParagraphIndex AS paragraphIndex,
                a.startCharOffset AS charOffset,
                a.endResourceHref AS endResourceHref,
                a.endChapterIndex AS endChapterIndex,
                a.endParagraphIndex AS endParagraphIndex,
                a.endCharOffset AS endCharOffset,
                a.color AS color,
                a.excerpt AS excerpt,
                a.content AS note,
                a.isPinned AS isPinned,
                a.createdAt AS createdAt,
                a.createdAt AS activityAt
            FROM annotations a LEFT JOIN publications p ON p.id = a.publicationId
            UNION ALL
            SELECT
                'free_note' AS type,
                f.id AS id,
                f.publicationId AS publicationId,
                p.title AS publicationTitle,
                NULL AS resourceHref,
                NULL AS chapterIndex,
                NULL AS paragraphIndex,
                NULL AS charOffset,
                NULL AS endResourceHref,
                NULL AS endChapterIndex,
                NULL AS endParagraphIndex,
                NULL AS endCharOffset,
                f.color AS color,
                f.title AS excerpt,
                f.content AS note,
                f.isPinned AS isPinned,
                f.createdAt AS createdAt,
                f.updatedAt AS activityAt
            FROM free_notes f LEFT JOIN publications p ON p.id = f.publicationId
            """.trimIndent().replace("\n", "\n        "),
        )
    }
}

/** Nature d'un catalogue en ligne : les catalogues existants sont des flux OPDS. */
val MIGRATION_58_59 = object : Migration(58, 59) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `opds_catalogs` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'OPDS'")
    }
}

/** Cause du dernier échec de synchronisation, pour dire quoi faire (se reconnecter, réseau, quota). */
val MIGRATION_59_60 = object : Migration(59, 60) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `syncLastFailureReason` TEXT")
    }
}

/** Garde le Locator des passages cités dans les notes libres. */
val MIGRATION_60_61 = object : Migration(60, 61) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `free_notes` ADD COLUMN `citationsJson` TEXT NOT NULL DEFAULT '[]'")
    }
}

/** Date de la dernière édition du titre ou des auteurs, arbitre de leur propagation entre appareils. */
val MIGRATION_61_62 = object : Migration(61, 62) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `metadataUpdatedAt` INTEGER")
    }
}

/**
 * Forme dérivée des séries (regroupement, nom affiché, statut) et surcharge manuelle.
 *
 * Les colonnes naissent vides et `seriesDerivedVersion` à 0 : la passe globale des séries
 * (`RecomputeSeriesUseCase`) les remplit en tâche de fond, sans jamais toucher au brut.
 * `seriesName`/`seriesIndex` ne sont pas modifiées : la donnée d'origine reste intacte.
 * L'index sur `seriesNormalizedKey` porte le filtre `SERIES` (une seule requête, K8).
 */
val MIGRATION_62_63 = object : Migration(62, 63) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `seriesNormalizedKey` TEXT")
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `seriesDisplayName` TEXT")
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `seriesStatus` TEXT")
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `seriesDerivedVersion` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `seriesManualOverride` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_publications_seriesNormalizedKey` ON `publications` (`seriesNormalizedKey`)")
    }
}

/**
 * Provenance de la série et tome calculé, séparés de la donnée du fichier.
 *
 * `seriesIndex` redevient strictement l'index du fichier : les valeurs que l'ancien backfill y
 * avait écrites par extraction sont reconnaissables à `seriesName IS NULL` et sont effacées.
 * Le tome calculé vit désormais dans `seriesDerivedIndex`. Une surcharge manuelle est étiquetée
 * `MANUAL` d'emblée, pour qu'aucune passe ne la confonde avec une déduction.
 */
val MIGRATION_63_64 = object : Migration(63, 64) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `seriesSource` TEXT")
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `seriesDerivedIndex` REAL")
        db.execSQL("UPDATE `publications` SET `seriesIndex` = NULL WHERE `seriesName` IS NULL")
        db.execSQL("UPDATE `publications` SET `seriesSource` = 'MANUAL' WHERE `seriesManualOverride` = 1")
    }
}

/**
 * Format de la couverture (largeur / hauteur), pour l'afficher entière sans attendre l'image.
 * NULL pour les livres existants : la passe de fond le mesure une fois sur le fichier enregistré.
 */
val MIGRATION_64_65 = object : Migration(64, 65) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `coverAspectRatio` REAL")
    }
}

/**
 * Étiquettes du lecteur, sérialisées comme les auteurs (séparateur U+001F, chaîne vide = aucune),
 * et date de leur dernière modification, arbitre de leur propagation entre appareils.
 */
val MIGRATION_65_66 = object : Migration(65, 66) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `tags` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `tagsUpdatedAt` INTEGER")
    }
}

/** Espacement des lettres et graisse du texte dans les préférences de lecture. */
val MIGRATION_66_67 = object : Migration(66, 67) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `letterSpacingEm` REAL NOT NULL DEFAULT 0.0")
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `fontWeightStep` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Suivi du mode sombre du système par le thème de lecture. */
val MIGRATION_67_68 = object : Migration(67, 68) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `readingThemeFollowsSystem` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `darkReadingTheme` TEXT NOT NULL DEFAULT 'obsidienne'")
    }
}

/** Police importée sélectionnée par le lecteur. */
val MIGRATION_68_69 = object : Migration(68, 69) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `customFontId` TEXT DEFAULT NULL")
    }
}

/** Zones d'appui qui tournent la page. */
val MIGRATION_69_70 = object : Migration(69, 70) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `pageTapZones` TEXT NOT NULL DEFAULT 'EDGES'")
    }
}

/** Luminosité réglée par glissement au bord de l'écran. */
val MIGRATION_70_71 = object : Migration(70, 71) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `brightnessSwipeEnabled` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Orientation de l'écran verrouillée pendant la lecture. */
val MIGRATION_71_72 = object : Migration(71, 72) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `readerOrientation` TEXT NOT NULL DEFAULT 'SYSTEM'")
    }
}

/** Niveau de batterie dans la ligne de statut, affiché par défaut. */
val MIGRATION_72_73 = object : Migration(72, 73) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `statusLineShowsBattery` INTEGER NOT NULL DEFAULT 1")
    }
}

/** Genres choisis par le lecteur et date du dernier choix ; un livre existant garde ses genres déduits. */
val MIGRATION_73_74 = object : Migration(73, 74) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `chosenGenres` TEXT")
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `genresUpdatedAt` INTEGER")
    }
}

/** Couverture choisie par le lecteur ; les couvertures existantes viennent toutes du livre. */
val MIGRATION_74_75 = object : Migration(74, 75) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `hasChosenCover` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Dossier surveillé et fichiers déjà vus : vides, rien n'est surveillé avant un choix du lecteur. */
val MIGRATION_75_76 = object : Migration(75, 76) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `watched_folder` (`id` INTEGER NOT NULL, `treeUri` TEXT NOT NULL, " +
                "`name` TEXT, `lastScanAt` INTEGER, PRIMARY KEY(`id`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `watched_folder_documents` (`uri` TEXT NOT NULL, `size` INTEGER NOT NULL, " +
                "`lastModified` INTEGER NOT NULL, PRIMARY KEY(`uri`))",
        )
    }
}

/** Métadonnées en ligne, coupées par défaut : rien ne part sur le réseau sans accord du lecteur (ADR-010). */
val MIGRATION_76_77 = object : Migration(76, 77) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `user_preferences` ADD COLUMN `onlineMetadataEnabled` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Pages fixes tournées de droite à gauche (manga) ; les livres existants gardent leur sens. */
val MIGRATION_77_78 = object : Migration(77, 78) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `publications` ADD COLUMN `readsRightToLeft` INTEGER NOT NULL DEFAULT 0")
    }
}

/** Carnet de vocabulaire : les mots cherchés dans le dictionnaire hors ligne. */
val MIGRATION_78_79 = object : Migration(78, 79) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `vocabulary_words` (
                `headword` TEXT NOT NULL, `definition` TEXT NOT NULL, `sentence` TEXT, `bookTitle` TEXT,
                `publicationId` TEXT, `resourceHref` TEXT, `chapterIndex` INTEGER, `charOffset` INTEGER,
                `lookedUpAt` INTEGER NOT NULL, PRIMARY KEY(`headword`)
            )
            """.trimIndent(),
        )
    }
}

/** Rappels espacés du carnet : un mot déjà retenu n'a encore jamais été révisé. */
val MIGRATION_79_80 = object : Migration(79, 80) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `vocabulary_words` ADD COLUMN `reviewStreak` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `vocabulary_words` ADD COLUMN `nextReviewAt` INTEGER NOT NULL DEFAULT 0")
    }
}
