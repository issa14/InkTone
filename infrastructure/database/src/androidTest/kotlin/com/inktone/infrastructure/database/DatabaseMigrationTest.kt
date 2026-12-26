package com.inktone.infrastructure.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Harnais de migration (Blueprint §14.5, acquis K4). `le_schema_v1_...`
 * couvre encore la version 1 (jamais retiré — une régression sur v1 doit
 * continuer à échouer même après l'ajout de v2). `MIGRATION_1_2` (Tâche
 * 7.3.1, ajout de `sentence_fts`) est la première migration réelle de ce
 * projet : gabarit à copier pour CHAQUE migration future (créer à N-1,
 * insérer des données représentatives, `runMigrationsAndValidate` vers N,
 * vérifier que les données survivent). Ne jamais ajouter une version de
 * schéma sans le test correspondant dans le même commit.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        InkToneDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun le_schema_v1_exporte_se_cree_et_s_ouvre_sans_erreur() {
        // Valide que le schéma exporté (schemas/.../1.json, committé)
        // correspond exactement à InkToneDatabase — toute divergence fait
        // échouer ce test immédiatement.
        helper.createDatabase(TEST_DB_NAME, 1).apply { close() }
    }

    @Test
    fun migration_1_vers_2_conserve_les_donnees_et_ajoute_sentence_fts() {
        val v1 = helper.createDatabase(TEST_DB_NAME, 1)

        v1.execSQL(
            """
            INSERT INTO publications (
                id, title, subtitle, authors, publisher, language, description, coverUri,
                format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex,
                isFavorite, subjects, isDrmProtected, importDate, lastOpened
            ) VALUES (
                'pub-1', 'Titre representatif', NULL, '', NULL, NULL, NULL, NULL,
                'EPUB', 'content://x/1', 'hash-1', 1000, 3, NULL, NULL,
                0, '', 0, 0, NULL
            )
            """.trimIndent(),
        )
        v1.execSQL(
            """
            INSERT INTO reading_states (
                publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset,
                lastReadAt, voiceProfileId, overrideTheme, overrideFontSize
            ) VALUES ('pub-1', 'ch1.xhtml', 0, NULL, 42, 0, NULL, NULL, NULL)
            """.trimIndent(),
        )
        v1.close()

        val v2 = helper.runMigrationsAndValidate(TEST_DB_NAME, 2, true, MIGRATION_1_2)

        v2.query("SELECT title FROM publications WHERE id = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Titre representatif", cursor.getString(0))
        }
        v2.query("SELECT charOffset FROM reading_states WHERE publicationId = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(42, cursor.getInt(0))
        }

        // La table FTS existe et accepte une insertion — pas seulement
        // "la migration ne plante pas", la table doit etre reellement
        // utilisable derriere.
        v2.execSQL(
            "INSERT INTO sentence_fts (publicationId, chapterIndex, resourceHref, charOffset, text) " +
                "VALUES ('pub-1', 0, 'ch1.xhtml', 0, 'Phrase de test migree')",
        )
        v2.query("SELECT count(*) FROM sentence_fts").use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
        v2.close()
    }

    @Test
    fun migration_2_vers_3_conserve_les_donnees_et_ajoute_fontFamily_reduceMotion() {
        val v2 = helper.createDatabase(TEST_DB_NAME, 2)
        v2.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr')
            """.trimIndent(),
        )
        v2.close()

        val v3 = helper.runMigrationsAndValidate(TEST_DB_NAME, 3, true, MIGRATION_2_3)

        v3.query("SELECT fontFamily, reduceMotion FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("DEFAULT", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
        v3.close()
    }

    @Test
    fun migration_3_vers_4_cree_la_table_pronunciation_rules_utilisable() {
        val v3 = helper.createDatabase(TEST_DB_NAME, 3)
        v3.close()

        val v4 = helper.runMigrationsAndValidate(TEST_DB_NAME, 4, true, MIGRATION_2_3, MIGRATION_3_4)

        v4.execSQL(
            "INSERT INTO pronunciation_rules (id, originalText, replacementText, isRegex, isEnabled) " +
                "VALUES ('r1', 'Dr.', 'Docteur', 0, 1)",
        )
        v4.query("SELECT replacementText FROM pronunciation_rules WHERE id = 'r1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Docteur", cursor.getString(0))
        }
        v4.close()
    }

    @Test
    fun migration_4_vers_5_conserve_les_donnees_et_ajoute_dynamicColorEnabled_readingRulerEnabled() {
        val v4 = helper.createDatabase(TEST_DB_NAME, 4)
        v4.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0)
            """.trimIndent(),
        )
        v4.close()

        val v5 = helper.runMigrationsAndValidate(TEST_DB_NAME, 5, true, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

        v5.query("SELECT dynamicColorEnabled, readingRulerEnabled FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
            assertEquals(0, cursor.getInt(1))
        }
        v5.close()
    }

    @Test
    fun migration_5_vers_6_conserve_les_donnees_et_ajoute_dailyGoalMinutes() {
        val v5 = helper.createDatabase(TEST_DB_NAME, 5)
        v5.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0)
            """.trimIndent(),
        )
        v5.close()

        val v6 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 6, true,
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
        )

        v6.query("SELECT dailyGoalMinutes FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(20, cursor.getInt(0)) // valeur par defaut
        }
        v6.close()
    }

    @Test
    fun migration_6_vers_7_conserve_les_donnees_et_ajoute_activeVoiceProfileId() {
        val v6 = helper.createDatabase(TEST_DB_NAME, 6)
        v6.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20)
            """.trimIndent(),
        )
        v6.close()

        val v7 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 7, true,
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
        )

        v7.query("SELECT activeVoiceProfileId FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(null, cursor.getString(0)) // null par defaut
        }
        v7.close()
    }

    @Test
    fun migration_7_vers_8_ajoute_wordsRead_aux_reading_sessions() {
        val v7 = helper.createDatabase(TEST_DB_NAME, 7)
        v7.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isDrmProtected, importDate)
            VALUES ('pub-d4', 'Test', '', 'EPUB', '/test.epub', 'hash-d4', 1024, 1, '', 0, 0, 0)
            """.trimIndent(),
        )
        v7.execSQL(
            """
            INSERT INTO reading_sessions (id, publicationId, startedAt, mode, sentencesRead, durationMs)
            VALUES ('s1', 'pub-d4', 0, 'SCROLL', 10, 60000)
            """.trimIndent(),
        )
        v7.close()

        val v8 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 8, true,
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
        )

        v8.query("SELECT wordsRead FROM reading_sessions WHERE id = 's1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0)) // valeur par defaut
        }
        v8.close()
    }

    @Test
    fun migration_8_vers_9_ajoute_readingMode_aux_user_preferences() {
        val v8 = helper.createDatabase(TEST_DB_NAME, 8)
        v8.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isDrmProtected, importDate)
            VALUES ('pub-b1', 'Test B1', '', 'EPUB', '/test-b1.epub', 'hash-b1', 1024, 1, '', 0, 0, 0)
            """.trimIndent(),
        )
        v8.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL)
            """.trimIndent(),
        )
        v8.close()

        val v9 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 9, true,
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
        )

        v9.query("SELECT readingMode FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("SCROLL", cursor.getString(0)) // valeur par defaut
        }
        v9.close()
    }
    @Test
    fun migration_9_vers_10_ajoute_audioGain_et_useSystemFontScale() {
        val v9 = helper.createDatabase(TEST_DB_NAME, 9)
        v9.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL')
            """.trimIndent(),
        )
        v9.close()

        val v10 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 10, true,
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10,
        )
        v10.query("SELECT audioGain, useSystemFontScale FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(1.0f, cursor.getFloat(0))
            assertEquals(0, cursor.getInt(1))
        }
        v10.close()
    }
    @Test
    fun migration_10_vers_11_conserve_les_donnees_et_ajoute_isPinned() {
        val v10 = helper.createDatabase(TEST_DB_NAME, 10)
        v10.execSQL(
            """
            INSERT INTO publications (
                id, title, subtitle, authors, publisher, language, description, coverUri,
                format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex,
                isFavorite, subjects, isDrmProtected, importDate, lastOpened
            ) VALUES (
                'pub-2b1', 'Titre epinglable', NULL, '', NULL, NULL, NULL, NULL,
                'EPUB', 'content://x/2b1', 'hash-2b1', 1000, 3, NULL, NULL,
                0, '', 0, 0, NULL
            )
            """.trimIndent(),
        )
        v10.close()

        val v11 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 11, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
            MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
        )

        v11.query("SELECT title, isPinned FROM publications WHERE id = 'pub-2b1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Titre epinglable", cursor.getString(0))
            assertEquals(0, cursor.getInt(1)) // valeur par defaut : pas epingle
        }
        v11.execSQL("UPDATE publications SET isPinned = 1 WHERE id = 'pub-2b1'")
        v11.query("SELECT isPinned FROM publications WHERE id = 'pub-2b1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        v11.close()
    }

    @Test
    fun migration_11_vers_12_conserve_les_donnees_et_ajoute_interligne_luminosite_repos_oculaire() {
        val v11 = helper.createDatabase(TEST_DB_NAME, 11)
        v11.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0)
            """.trimIndent(),
        )
        v11.close()

        val v12 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 12, true,
            MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12,
        )

        v12.query(
            "SELECT lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes FROM user_preferences WHERE id = 0",
        ).use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(1.4f, cursor.getFloat(0))
            assertEquals(true, cursor.isNull(1)) // luminosité : valeur système par défaut
            assertEquals(1, cursor.getInt(2))
            assertEquals(60, cursor.getInt(3))
        }
        v12.execSQL("UPDATE user_preferences SET readerBrightness = 0.5 WHERE id = 0")
        v12.query("SELECT readerBrightness FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(0.5f, cursor.getFloat(0))
        }
        v12.close()
    }

    @Test
    fun migration_12_vers_13_conserve_les_donnees_ajoute_extrait_epinglage_et_la_vue_library_items() {
        val v12 = helper.createDatabase(TEST_DB_NAME, 12)
        v12.execSQL(
            """
            INSERT INTO publications (
                id, title, subtitle, authors, publisher, language, description, coverUri,
                format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex,
                isFavorite, isPinned, subjects, isDrmProtected, importDate, lastOpened
            ) VALUES (
                'pub-l4', 'Titre avant lot 4', NULL, '', NULL, NULL, NULL, NULL,
                'EPUB', 'content://x/l4', 'hash-l4', 1000, 3, NULL, NULL,
                0, 0, '', 0, 0, NULL
            )
            """.trimIndent(),
        )
        v12.execSQL(
            """
            INSERT INTO bookmarks (id, publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset, title, note, createdAt)
            VALUES ('bm-l4', 'pub-l4', 'ch1.xhtml', 0, NULL, 10, NULL, NULL, 100)
            """.trimIndent(),
        )
        v12.execSQL(
            """
            INSERT INTO annotations (
                id, publicationId, startResourceHref, startChapterIndex, startParagraphIndex, startCharOffset,
                endResourceHref, endChapterIndex, endParagraphIndex, endCharOffset, color, content, createdAt, updatedAt
            ) VALUES (
                'an-l4', 'pub-l4', 'ch1.xhtml', 0, NULL, 20, 'ch1.xhtml', 0, NULL, 40, 'YELLOW', NULL, 200, 200
            )
            """.trimIndent(),
        )
        v12.close()

        val v13 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 13, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
        )

        // Les enregistrements pré-existants (avant ce lot) n'ont pas d'extrait,
        // et ne sont pas épinglés par défaut — tâche 4.2/4.3.
        v13.query("SELECT excerpt, isPinned FROM bookmarks WHERE id = 'bm-l4'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(true, cursor.isNull(0))
            assertEquals(0, cursor.getInt(1))
        }
        v13.query("SELECT excerpt, isPinned FROM annotations WHERE id = 'an-l4'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(true, cursor.isNull(0))
            assertEquals(0, cursor.getInt(1))
        }

        // La vue library_items existe, est utilisable, et résout le titre par jointure.
        v13.query("SELECT type, publicationTitle, note FROM library_items ORDER BY type").use { cursor ->
            assertEquals(2, cursor.count)
            assertEquals(true, cursor.moveToFirst())
            assertEquals("annotation", cursor.getString(0))
            assertEquals("Titre avant lot 4", cursor.getString(1))
            assertEquals(true, cursor.moveToNext())
            assertEquals("bookmark", cursor.getString(0))
            assertEquals("Titre avant lot 4", cursor.getString(1))
        }

        v13.execSQL("UPDATE bookmarks SET isPinned = 1 WHERE id = 'bm-l4'")
        v13.query("SELECT isPinned FROM library_items WHERE id = 'bm-l4'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        v13.close()
    }

    @Test
    fun migration_12_vers_13_le_renommage_dune_publication_se_reflete_dans_library_items_sans_redemarrage() {
        val v12 = helper.createDatabase(TEST_DB_NAME, 12)
        v12.execSQL(
            """
            INSERT INTO publications (
                id, title, subtitle, authors, publisher, language, description, coverUri,
                format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex,
                isFavorite, isPinned, subjects, isDrmProtected, importDate, lastOpened
            ) VALUES (
                'pub-rename', 'Ancien titre', NULL, '', NULL, NULL, NULL, NULL,
                'EPUB', 'content://x/rename', 'hash-rename', 1000, 3, NULL, NULL,
                0, 0, '', 0, 0, NULL
            )
            """.trimIndent(),
        )
        v12.execSQL(
            """
            INSERT INTO bookmarks (id, publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset, title, note, createdAt)
            VALUES ('bm-rename', 'pub-rename', 'ch1.xhtml', 0, NULL, 10, NULL, NULL, 100)
            """.trimIndent(),
        )
        v12.close()

        val v13 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 13, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
        )

        v13.execSQL("UPDATE publications SET title = 'Nouveau titre' WHERE id = 'pub-rename'")
        v13.query("SELECT publicationTitle FROM library_items WHERE id = 'bm-rename'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Nouveau titre", cursor.getString(0))
        }
        v13.close()
    }

    @Test
    fun migration_13_vers_14_cree_la_table_import_results_utilisable() {
        val v13 = helper.createDatabase(TEST_DB_NAME, 13)
        v13.close()

        val v14 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 14, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14,
        )

        v14.execSQL(
            "INSERT INTO import_results (session_id, file_name, result_type, message, existing_publication_id) " +
                "VALUES ('s1', 'test.epub', 'success', NULL, NULL)",
        )
        v14.execSQL(
            "INSERT INTO import_results (session_id, file_name, result_type, message, existing_publication_id) " +
                "VALUES ('s1', 'corrompu.epub', 'corrupted', 'Fichier illisible', NULL)",
        )
        v14.execSQL(
            "INSERT INTO import_results (session_id, file_name, result_type, message, existing_publication_id) " +
                "VALUES ('s2', 'autre.epub', 'duplicate', NULL, 'pub-123')",
        )

        // Tri : échecs d'abord, puis doublons, puis succès
        v14.query(
            "SELECT file_name, result_type FROM import_results WHERE session_id = 's1' " +
                "ORDER BY CASE WHEN result_type IN ('corrupted','drm_protected','unsupported_format') THEN 0 WHEN result_type='duplicate' THEN 1 ELSE 2 END, file_name ASC",
        ).use { cursor ->
            assertEquals(2, cursor.count)
            assertEquals(true, cursor.moveToFirst())
            assertEquals("corrompu.epub", cursor.getString(0))
            assertEquals("corrupted", cursor.getString(1))
            assertEquals(true, cursor.moveToNext())
            assertEquals("test.epub", cursor.getString(0))
        }

        v14.query("SELECT existing_publication_id FROM import_results WHERE session_id = 's2'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("pub-123", cursor.getString(0))
        }

        // DELETE ALL purge toutes les sessions
        v14.execSQL("DELETE FROM import_results")
        v14.query("SELECT count(*) FROM import_results").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
        v14.close()
    }

    @Test
    fun migration_14_vers_15_conserve_les_donnees_et_ajoute_appTheme() {
        val v14 = helper.createDatabase(TEST_DB_NAME, 14)
        v14.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 1.4, NULL, 1, 60)
            """.trimIndent(),
        )
        v14.close()

        val v15 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 15, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15,
        )

        v15.query("SELECT appTheme FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("SYSTEM", cursor.getString(0)) // valeur par defaut
        }
        v15.execSQL("UPDATE user_preferences SET appTheme = 'DARK' WHERE id = 0")
        v15.query("SELECT appTheme FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("DARK", cursor.getString(0))
        }
        v15.close()
    }

    @Test
    fun migration_15_vers_16_conserve_les_donnees_et_ajoute_libraryLayoutMode() {
        val v15 = helper.createDatabase(TEST_DB_NAME, 15)
        v15.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 1.4, NULL, 1, 60)
            """.trimIndent(),
        )
        v15.close()

        val v16 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 16, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
        )

        v16.query("SELECT libraryLayoutMode FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("GRID_COVERS", cursor.getString(0)) // valeur par defaut
        }
        v16.execSQL("UPDATE user_preferences SET libraryLayoutMode = 'LIST' WHERE id = 0")
        v16.query("SELECT libraryLayoutMode FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("LIST", cursor.getString(0))
        }
        v16.close()
    }

    @Test
    fun migration_16_vers_17_ajoute_visualDurationMs_et_ttsDurationMs_et_migre_les_donnees() {
        val v16 = helper.createDatabase(TEST_DB_NAME, 16)
        v16.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate)
            VALUES ('pub-stats', 'Stats Book', '', 'EPUB', '/stats.epub', 'hash-stats', 1024, 1, '', 0, 0, 0, 0)
            """.trimIndent(),
        )
        // Session sans mots lus (pre-D.4, durationMs seul)
        v16.execSQL(
            """
            INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead)
            VALUES ('s1', 'pub-stats', 1000000, 1005000, 'VISUAL', 0, 5000, 0)
            """.trimIndent(),
        )
        // Session avec mots lus (post-D.4)
        v16.execSQL(
            """
            INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead)
            VALUES ('s2', 'pub-stats', 2000000, 2003000, 'AUDIO', 10, 3000, 100)
            """.trimIndent(),
        )
        v16.close()

        val v17 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 17, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17,
        )

        // Les nouvelles colonnes existent et sont peuplées depuis durationMs
        v17.query(
            "SELECT id, durationMs, visualDurationMs, ttsDurationMs FROM reading_sessions ORDER BY id",
        ).use { cursor ->
            assertEquals(2, cursor.count)

            // s1 : durationMs = 5000, migré vers visualDurationMs
            assertEquals(true, cursor.moveToFirst())
            assertEquals("s1", cursor.getString(0))
            assertEquals(5000, cursor.getInt(1))
            assertEquals(5000, cursor.getInt(2))
            assertEquals(0, cursor.getInt(3))

            // s2 : durationMs = 3000, migré vers ttsDurationMs (mode AUDIO)
            // — Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, R4) : ce test
            // attendait l'ANCIEN comportement (AUDIO → visualDurationMs),
            // contredit par la migration corrigée (AUDIO → ttsDurationMs,
            // complétée par MIGRATION_17_18). Mis en cohérence avec le
            // code : c'est ce que MIGRATION_16_17 exécute réellement.
            assertEquals(true, cursor.moveToNext())
            assertEquals("s2", cursor.getString(0))
            assertEquals(3000, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
            assertEquals(3000, cursor.getInt(3))
        }

        // La table est encore utilisable : insertion avec les nouveaux champs
        v17.execSQL(
            "INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead, visualDurationMs, ttsDurationMs) " +
                "VALUES ('s3', 'pub-stats', 3000000, 3004000, 'AUDIO', 0, 4000, 0, 0, 4000)",
        )
        v17.query("SELECT visualDurationMs, ttsDurationMs FROM reading_sessions WHERE id = 's3'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
            assertEquals(4000, cursor.getInt(1))
        }
        v17.close()
    }

    /**
     * Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, R4) : cette migration
     * n'avait PAS de test dédié — seule transition de 16→18 non couverte
     * par un MigrationTestHelper (violation K4, Blueprint §14.5). Elle
     * corrige les sessions AUDIO que 16→17 avait migrées vers
     * `visualDurationMs` par erreur (le UPDATE de 16→17 ignorait la
     * colonne `mode`) et ajoute l'index d'agrégation temporelle.
     */
    @Test
    fun migration_17_vers_18_cree_l_index_startedAt_et_corrige_les_sessions_audio() {
        val v17 = helper.createDatabase(TEST_DB_NAME, 17)
        v17.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate)
            VALUES ('pub-stats', 'Stats Book', '', 'EPUB', '/stats.epub', 'hash-stats', 1024, 1, '', 0, 0, 0, 0)
            """.trimIndent(),
        )
        // Session AUDIO migrée par erreur vers visualDurationMs par 16→17
        // (le cas que 17→18 doit corriger) : visualDurationMs peuplé,
        // ttsDurationMs à 0, mode AUDIO.
        v17.execSQL(
            """
            INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead, visualDurationMs, ttsDurationMs)
            VALUES ('s-audio-errone', 'pub-stats', 2000000, 2003000, 'AUDIO', 10, 3000, 100, 3000, 0)
            """.trimIndent(),
        )
        // Session VISUAL normale : doit rester inchangée.
        v17.execSQL(
            """
            INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead, visualDurationMs, ttsDurationMs)
            VALUES ('s-visual', 'pub-stats', 1000000, 1005000, 'VISUAL', 0, 5000, 0, 5000, 0)
            """.trimIndent(),
        )
        // Session AUDIO déjà correcte (ttsDurationMs peuplé) : ne doit
        // PAS être touchée (garde WHERE ttsDurationMs = 0).
        v17.execSQL(
            """
            INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead, visualDurationMs, ttsDurationMs)
            VALUES ('s-audio-ok', 'pub-stats', 3000000, 3004000, 'AUDIO', 5, 2000, 50, 0, 2000)
            """.trimIndent(),
        )
        v17.close()

        val v18 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 18, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18,
        )

        // L'index d'agrégation temporelle existe réellement.
        v18.query(
            "SELECT name FROM sqlite_master WHERE type = 'index' AND name = 'index_reading_sessions_startedAt'",
        ).use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("index_reading_sessions_startedAt", cursor.getString(0))
        }

        // s-audio-errone : corrigée — les durées basculent vers ttsDurationMs.
        v18.query(
            "SELECT id, visualDurationMs, ttsDurationMs FROM reading_sessions ORDER BY id",
        ).use { cursor ->
            assertEquals(3, cursor.count)

            assertEquals(true, cursor.moveToFirst())
            assertEquals("s-audio-errone", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
            assertEquals(3000, cursor.getInt(2))

            assertEquals(true, cursor.moveToNext())
            assertEquals("s-audio-ok", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
            assertEquals(2000, cursor.getInt(2))

            // s-visual : intacte.
            assertEquals(true, cursor.moveToNext())
            assertEquals("s-visual", cursor.getString(0))
            assertEquals(5000, cursor.getInt(1))
            assertEquals(0, cursor.getInt(2))
        }
        v18.close()
    }

    /**
     * Lot 9 — le point le plus a risque de la migration : une base reelle
     * peut porter n'importe laquelle des quatre valeurs historiques de
     * l'ancien enum (LIGHT/DARK/SEPIA/SYSTEM) sur `user_preferences.theme`
     * ET sur `reading_states.overrideTheme` (qui peut aussi etre NULL, cas
     * "pas de surcharge" a preserver tel quel). Sans cette migration,
     * UserPreferencesMapper/ReadingStateMapper planteraient au premier
     * lancement post-mise a jour (K4) : ce test le prouve pour les quatre
     * valeurs, pas seulement une.
     */
    @Test
    fun migration_18_vers_19_reecrit_les_valeurs_heritees_de_theme_et_cree_custom_themes() {
        val v18 = helper.createDatabase(TEST_DB_NAME, 18)
        v18.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes)
            VALUES (0, 'DARK', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.4, NULL, 1, 60)
            """.trimIndent(),
        )
        v18.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate)
            VALUES ('pub-1', 'Livre 1', '', 'EPUB', '/1.epub', 'hash-1', 1024, 1, '', 0, 0, 0, 0)
            """.trimIndent(),
        )
        v18.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate)
            VALUES ('pub-2', 'Livre 2', '', 'EPUB', '/2.epub', 'hash-2', 1024, 1, '', 0, 0, 0, 0)
            """.trimIndent(),
        )
        // Les quatre valeurs historiques possibles + le cas NULL (aucune surcharge, doit le rester).
        v18.execSQL(
            "INSERT INTO reading_states (publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset, lastReadAt, voiceProfileId, overrideTheme, overrideFontSize) " +
                "VALUES ('pub-1', 'ch1.xhtml', 0, NULL, 0, 0, NULL, 'SEPIA', NULL)",
        )
        v18.execSQL(
            "INSERT INTO reading_states (publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset, lastReadAt, voiceProfileId, overrideTheme, overrideFontSize) " +
                "VALUES ('pub-2', 'ch1.xhtml', 0, NULL, 0, 0, NULL, NULL, 20)",
        )
        v18.close()

        val v19 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 19, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
        )

        // DARK -> obsidienne, sans perte du reste de la ligne.
        v19.query("SELECT theme, fontSize FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("obsidienne", cursor.getString(0))
            assertEquals(18, cursor.getInt(1))
        }

        // SEPIA -> sepia_vintage sur la surcharge par publication.
        v19.query("SELECT overrideTheme FROM reading_states WHERE publicationId = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("sepia_vintage", cursor.getString(0))
        }

        // NULL reste NULL : "pas de surcharge" n'est jamais transformé en une valeur réelle.
        v19.query("SELECT overrideTheme, overrideFontSize FROM reading_states WHERE publicationId = 'pub-2'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(null, cursor.getString(0))
            assertEquals(20, cursor.getInt(1))
        }

        // La table custom_themes existe et est utilisable.
        v19.execSQL(
            "INSERT INTO custom_themes (id, displayName, backgroundColorHex, textColorHex, accentColorHex, highlightColorHex, fontFamily) " +
                "VALUES ('mon-theme', 'Mon thème', '#112233', '#FFFFFF', '#AABBCC', '#DDEEFF', 'DEFAULT')",
        )
        v19.query("SELECT displayName FROM custom_themes WHERE id = 'mon-theme'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Mon thème", cursor.getString(0))
        }
        v19.close()
    }

    @Test
    fun migration_18_vers_19_reecrit_LIGHT_et_SYSTEM_vers_papier_clair() {
        val v18 = helper.createDatabase(TEST_DB_NAME, 18)
        v18.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes)
            VALUES (0, 'SYSTEM', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.4, NULL, 1, 60)
            """.trimIndent(),
        )
        v18.close()

        val v19 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 19, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
        )

        // SYSTEM n'a jamais ete un vrai choix de theme de lecture (AppTheme
        // le porte separement depuis le lot 6) : replie sur Papier Clair,
        // comme LIGHT.
        v19.query("SELECT theme FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("papier_clair", cursor.getString(0))
        }
        v19.close()
    }

    /**
     * Lot 10 — les utilisateurs déjà en base avant ce lot ne doivent
     * jamais revoir l'onboarding après une simple mise à jour
     * (`DEFAULT 1` côté SQL, inverse du défaut Kotlin `false`).
     */
    @Test
    fun migration_19_vers_20_replie_les_lignes_existantes_sur_onboarding_deja_vu() {
        val v19 = helper.createDatabase(TEST_DB_NAME, 19)
        v19.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes)
            VALUES (0, 'papier_clair', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.4, NULL, 1, 60)
            """.trimIndent(),
        )
        v19.close()

        val v20 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 20, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20,
        )

        v20.query("SELECT hasSeenOnboarding, theme FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0)) // deja vu, pas un nouvel utilisateur
            assertEquals("papier_clair", cursor.getString(1)) // aucune perte de donnees
        }
        v20.close()
    }

    @Test
    fun migration_20_vers_21_ajoute_hasPromptedVoiceDownload() {
        val v20 = helper.createDatabase(TEST_DB_NAME, 20)
        v20.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, hasSeenOnboarding)
            VALUES (0, 'papier_clair', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.4, NULL, 1, 60, 1)
            """.trimIndent(),
        )
        v20.close()

        val v21 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 21, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21,
        )

        v21.query("SELECT hasPromptedVoiceDownload FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        v21.close()
    }

    @Test
    fun migration_21_vers_22_conserve_les_donnees_et_ajoute_l_identite_d_appareil_et_l_etat_de_synchronisation() {
        val v21 = helper.createDatabase(TEST_DB_NAME, 21)
        v21.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, hasSeenOnboarding, hasPromptedVoiceDownload)
            VALUES (0, 'papier_clair', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.4, NULL, 1, 60, 1, 1)
            """.trimIndent(),
        )
        v21.close()

        val v22 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 22, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22,
        )

        v22.query(
            "SELECT theme, deviceId, syncProvider, syncLastAutoSyncFailed FROM user_preferences WHERE id = 0",
        ).use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("papier_clair", cursor.getString(0)) // aucune perte de donnees
            assertEquals(true, cursor.isNull(1)) // deviceId : pas encore genere
            assertEquals(true, cursor.isNull(2)) // syncProvider NULL == Unconfigured
            assertEquals(0, cursor.getInt(3)) // pas d echec par defaut
        }
        v22.close()
    }

    @Test
    fun migration_22_vers_23_conserve_les_donnees_et_ajoute_syncAutoEnabled_syncWifiOnly() {
        val v22 = helper.createDatabase(TEST_DB_NAME, 22)
        v22.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed)
            VALUES (0, 'papier_clair', 18, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.4, NULL, 1, 60, 1, 1, 0)
            """.trimIndent(),
        )
        v22.close()

        val v23 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 23, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23,
        )

        v23.query("SELECT theme, syncAutoEnabled, syncWifiOnly FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("papier_clair", cursor.getString(0)) // aucune perte de donnees
            assertEquals(0, cursor.getInt(1)) // desactive par defaut
            assertEquals(0, cursor.getInt(2)) // desactive par defaut
        }
        v23.close()
    }

    @Test
    fun migration_23_vers_24_cree_la_table_pending_conflicts_utilisable() {
        helper.createDatabase(TEST_DB_NAME, 23).close()

        val v24 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 24, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
        )

        v24.execSQL(
            """
            INSERT INTO pending_conflicts (publicationId, bookTitle, localResourceHref, localChapterIndex, localParagraphIndex, localCharOffset, localDeviceLabel, localAt, localChapterCount, remoteResourceHref, remoteChapterIndex, remoteParagraphIndex, remoteCharOffset, remoteDeviceLabel, remoteAt, remoteChapterCount)
            VALUES ('pub-1', 'Le Grand Livre', 'ch1.xhtml', 1, NULL, 0, 'Cet appareil', 50, 20, 'ch8.xhtml', 8, NULL, 0, 'Tablette B', 200, 20)
            """.trimIndent(),
        )
        v24.query("SELECT bookTitle, localChapterIndex, remoteChapterIndex FROM pending_conflicts WHERE publicationId = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Le Grand Livre", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
            assertEquals(8, cursor.getInt(2))
        }
        v24.close()
    }

    @Test
    fun migration_24_vers_25_conserve_les_donnees_et_ajoute_pageCount() {
        val v24 = helper.createDatabase(TEST_DB_NAME, 24)
        v24.execSQL(
            """
            INSERT INTO publications (id, title, subtitle, authors, publisher, language, description, coverUri, format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, lastOpened)
            VALUES ('pub-1', 'Les Miserables', NULL, '', NULL, 'fr', NULL, NULL, 'EPUB', 'content://pub-1', 'hash1', 1000, 20, NULL, NULL, 0, 0, '', 0, 500, NULL)
            """.trimIndent(),
        )
        v24.close()

        val v25 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 25, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
        )

        v25.query("SELECT title, chapterCount, pageCount FROM publications WHERE id = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Les Miserables", cursor.getString(0)) // aucune perte de donnees
            assertEquals(20, cursor.getInt(1))
            assertEquals(true, cursor.isNull(2)) // pageCount absent avant, NULL apres
        }
        v25.close()
    }

    @Test
    fun migration_25_vers_26_cree_la_table_opds_catalogs_utilisable() {
        val v25 = helper.createDatabase(TEST_DB_NAME, 25)
        v25.close()

        val v26 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 26, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26,
        )

        v26.execSQL(
            """
            INSERT INTO opds_catalogs (id, name, rootUrl, searchTemplateUrl, createdAt)
            VALUES ('cat-1', 'Gutenberg', 'https://www.gutenberg.org/ebooks.opds', NULL, 100)
            """.trimIndent(),
        )
        v26.query("SELECT name, rootUrl, searchTemplateUrl FROM opds_catalogs WHERE id = 'cat-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Gutenberg", cursor.getString(0))
            assertEquals("https://www.gutenberg.org/ebooks.opds", cursor.getString(1))
            assertEquals(true, cursor.isNull(2)) // searchTemplateUrl absent par défaut
        }
        v26.close()
    }

    @Test
    fun migration_26_vers_27_ajoute_les_reglages_de_confort_sans_toucher_aux_preferences_existantes() {
        val v26 = helper.createDatabase(TEST_DB_NAME, 26)
        // Préférences déjà personnalisées par l'utilisateur : la migration ne
        // doit en modifier aucune, et les nouveaux réglages doivent arriver
        // sur un défaut qui reproduit le rendu d'avant.
        v26.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly)
            VALUES (0, 'obsidienne', 22, 'SHERPA_ONNX', 0, 'fr', 'SERIF', 0, 1, 0, 20, NULL, 'PAGED', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.6, NULL, 1, 60, 1, 1, 0, 0, 0)
            """.trimIndent(),
        )
        v26.close()

        val v27 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 27, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27,
        )

        v27.query(
            "SELECT theme, fontSize, lineHeightMultiplier, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn FROM user_preferences WHERE id = 0",
        ).use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            // Aucune perte : les réglages existants traversent la migration.
            assertEquals("obsidienne", cursor.getString(0))
            assertEquals(22, cursor.getInt(1))
            assertEquals(1.6f, cursor.getFloat(2), 0.001f)
            // Défauts neutres : le rendu reste identique tant que l'utilisateur
            // n'a rien changé.
            assertEquals(1, cursor.getInt(3))
            assertEquals(1, cursor.getInt(4))
            assertEquals(0, cursor.getInt(5))
            assertEquals(0, cursor.getInt(6))
        }
        v27.close()
    }

    // Lot 21, tâche 9 — auto-scroll visuel (MIGRATION_27_28), même gabarit
    // que migration_26_vers_27 : les préférences existantes survivent, la
    // nouvelle colonne arrive sur un défaut neutre (0 = désactivé).
    @Test
    fun migration_27_vers_28_ajoute_l_auto_scroll_desactive_par_defaut() {
        val v27 = helper.createDatabase(TEST_DB_NAME, 27)
        v27.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn)
            VALUES (0, 'obsidienne', 22, 'SHERPA_ONNX', 0, 'fr', 'SERIF', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.6, NULL, 1, 60, 1, 1, 0, 0, 0, 1, 1, 0, 0)
            """.trimIndent(),
        )
        v27.close()

        val v28 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 28, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28,
        )

        v28.query(
            "SELECT theme, fontSize, lineHeightMultiplier, autoScrollSpeed FROM user_preferences WHERE id = 0",
        ).use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            // Aucune perte : les réglages existants traversent la migration.
            assertEquals("obsidienne", cursor.getString(0))
            assertEquals(22, cursor.getInt(1))
            assertEquals(1.6f, cursor.getFloat(2), 0.001f)
            // Auto-scroll désactivé par défaut : aucun changement de comportement.
            assertEquals(0, cursor.getInt(3))
        }
        v28.close()
    }

    // Lot 22, tâche 10 — type d'annotation (MIGRATION_28_29). Toute
    // annotation existante devient un surlignage (défaut HIGHLIGHT) : aucune
    // perte, le rendu d'avant la migration est strictement identique après.
    @Test
    fun migration_28_vers_29_ajoute_le_type_d_annotation_surligne_par_defaut() {
        val v28 = helper.createDatabase(TEST_DB_NAME, 28)
        v28.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500)
            """.trimIndent(),
        )
        v28.execSQL(
            """
            INSERT INTO annotations (
                id, publicationId, startResourceHref, startChapterIndex, startParagraphIndex, startCharOffset,
                endResourceHref, endChapterIndex, endParagraphIndex, endCharOffset, color, content, excerpt, isPinned, createdAt, updatedAt
            ) VALUES (
                'an-1', 'pub-1', 'ch1.xhtml', 0, NULL, 20, 'ch1.xhtml', 0, NULL, 40, 'YELLOW', NULL, NULL, 0, 200, 200
            )
            """.trimIndent(),
        )
        v28.close()

        val v29 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 29, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29,
        )

        v29.query("SELECT color, kind, content FROM annotations WHERE id = 'an-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("YELLOW", cursor.getString(0)) // aucune perte
            assertEquals("HIGHLIGHT", cursor.getString(1)) // défaut = surlignage
            assertEquals(true, cursor.isNull(2))
        }
        v29.close()
    }

    // Lot 22, tâche 12 — couleurs de surlignage récentes (MIGRATION_29_30).
    // Défaut CSV vide : une bibliothèque existante ne propose aucune
    // couleur récente tant que l'utilisateur n'a pas surligné après la
    // mise à jour, aucune perte des réglages existants.
    @Test
    fun migration_29_vers_30_ajoute_recentAnnotationColors_vide_par_defaut() {
        val v29 = helper.createDatabase(TEST_DB_NAME, 29)
        v29.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed)
            VALUES (0, 'obsidienne', 22, 'SHERPA_ONNX', 0, 'fr', 'SERIF', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.6, NULL, 1, 60, 1, 1, 0, 0, 0, 1, 1, 0, 0, 2)
            """.trimIndent(),
        )
        v29.close()

        val v30 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 30, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30,
        )

        v30.query("SELECT theme, autoScrollSpeed, recentAnnotationColors FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("obsidienne", cursor.getString(0)) // aucune perte
            assertEquals(2, cursor.getInt(1)) // aucune perte
            assertEquals("", cursor.getString(2)) // défaut = aucune couleur récente
        }
        v30.close()
    }

    // Lot 23, Palier A — AnnotationColor devient une couleur ARGB libre
    // (MIGRATION_30_31). Aucune annotation existante ne doit changer de
    // couleur visuellement : chaque nom d'enum hérité doit se réécrire vers
    // exactement le même hex qu'utilisait `AnnotationColor.toComposeColor()`
    // avant ce Lot.
    @Test
    fun migration_30_vers_31_reecrit_les_noms_d_enum_herites_vers_leur_hex_exact() {
        val v30 = helper.createDatabase(TEST_DB_NAME, 30)
        v30.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500)
            """.trimIndent(),
        )
        v30.execSQL(
            """
            INSERT INTO annotations (
                id, publicationId, startResourceHref, startChapterIndex, startParagraphIndex, startCharOffset,
                endResourceHref, endChapterIndex, endParagraphIndex, endCharOffset, color, kind, content, excerpt, isPinned, createdAt, updatedAt
            ) VALUES (
                'an-1', 'pub-1', 'ch1.xhtml', 0, NULL, 20, 'ch1.xhtml', 0, NULL, 40, 'YELLOW', 'HIGHLIGHT', NULL, NULL, 0, 200, 200
            )
            """.trimIndent(),
        )
        v30.execSQL(
            """
            INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, appTheme, libraryLayoutMode, lineHeightMultiplier, readerBrightness, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors)
            VALUES (0, 'obsidienne', 22, 'SHERPA_ONNX', 0, 'fr', 'SERIF', 0, 1, 0, 20, NULL, 'SCROLL', 1.0, 0, 'SYSTEM', 'GRID_COVERS', 1.6, NULL, 1, 60, 1, 1, 0, 0, 0, 1, 1, 0, 0, 0, 'BLUE,YELLOW')
            """.trimIndent(),
        )
        v30.close()

        val v31 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 31, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
        )

        v31.query("SELECT color FROM annotations WHERE id = 'an-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("#FFFFF59D", cursor.getString(0))
        }
        v31.query("SELECT recentAnnotationColors FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("#FF90CAF9,#FFFFF59D", cursor.getString(0))
        }
        v31.close()
    }

    // Voix Edge Vivienne renommée vers son nom officiel (MIGRATION_31_32) :
    // seul le nom de voix change ; vitesse, hauteur et autres profils intacts.
    @Test
    fun migration_31_vers_32_renomme_la_voix_vivienne_et_conserve_le_reste() {
        val v31 = helper.createDatabase(TEST_DB_NAME, 31)
        v31.execSQL(
            "INSERT INTO voice_profiles (id, engine, voice, language, speed, pitch, volume, style) " +
                "VALUES ('vp-settings-default', 'EDGE_TTS', 'fr-FR-VivienneNeural', 'fr', 1.25, 0.9, 1.0, NULL)",
        )
        v31.execSQL(
            "INSERT INTO voice_profiles (id, engine, voice, language, speed, pitch, volume, style) " +
                "VALUES ('vp-henri', 'EDGE_TTS', 'fr-FR-HenriNeural', 'fr', 1.0, 1.0, 1.0, NULL)",
        )
        v31.execSQL(
            "INSERT INTO voice_profiles (id, engine, voice, language, speed, pitch, volume, style) " +
                "VALUES ('vp-sherpa', 'SHERPA_ONNX', 'jessica', 'fr', 1.0, 1.0, 1.0, NULL)",
        )
        v31.close()

        val v32 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 32, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32,
        )

        v32.query("SELECT voice, speed, pitch FROM voice_profiles WHERE id = 'vp-settings-default'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("fr-FR-VivienneMultilingualNeural", cursor.getString(0))
            assertEquals(1.25, cursor.getDouble(1), 0.0001)
            assertEquals(0.9, cursor.getDouble(2), 0.0001)
        }
        v32.query("SELECT voice FROM voice_profiles WHERE id = 'vp-henri'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("fr-FR-HenriNeural", cursor.getString(0))
        }
        v32.query("SELECT voice FROM voice_profiles WHERE id = 'vp-sherpa'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("jessica", cursor.getString(0))
        }
        v32.close()
    }

    // Longueurs de chapitres (MIGRATION_32_33) : colonne ajoutée à NULL pour
    // un livre existant (progression inconnue jusqu'au rattrapage), toutes
    // les autres colonnes intactes, et la colonne accepte ensuite un CSV.
    @Test
    fun migration_32_vers_33_ajoute_chapterLengths_a_null_et_conserve_la_publication() {
        val v32 = helper.createDatabase(TEST_DB_NAME, 32)
        v32.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 1, 0, 0, 500, 900)
            """.trimIndent(),
        )
        v32.close()

        val v33 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 33, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33,
        )

        v33.query("SELECT chapterLengths, title, chapterCount, isFavorite, lastOpened FROM publications WHERE id = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(true, cursor.isNull(0))
            assertEquals("Titre", cursor.getString(1))
            assertEquals(3, cursor.getInt(2))
            assertEquals(1, cursor.getInt(3))
            assertEquals(900L, cursor.getLong(4))
        }
        v33.execSQL("UPDATE publications SET chapterLengths = '0,1520,8840' WHERE id = 'pub-1'")
        v33.query("SELECT chapterLengths FROM publications WHERE id = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("0,1520,8840", cursor.getString(0))
        }
        v33.close()
    }

    // Historique de lecture conservé (MIGRATION_33_34, audit UX D27) : la
    // table est recréée sans clé étrangère, ses lignes et index conservés,
    // et une session survit désormais au retrait de son livre.
    @Test
    fun migration_33_vers_34_conserve_les_sessions_et_retire_la_cascade() {
        val v33 = helper.createDatabase(TEST_DB_NAME, 33)
        v33.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500, 900)
            """.trimIndent(),
        )
        v33.execSQL(
            "INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead, visualDurationMs, ttsDurationMs) " +
                "VALUES ('s-1', 'pub-1', 1000, 61000, 'VISUAL', 4, 0, 120, 60000, 0)",
        )
        v33.close()

        val v34 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 34, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34,
        )

        v34.query("SELECT publicationId, wordsRead, visualDurationMs FROM reading_sessions WHERE id = 's-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("pub-1", cursor.getString(0))
            assertEquals(120, cursor.getInt(1))
            assertEquals(60000L, cursor.getLong(2))
        }
        v34.execSQL("PRAGMA foreign_keys = ON")
        v34.execSQL("DELETE FROM publications WHERE id = 'pub-1'")
        v34.query("SELECT COUNT(*) FROM reading_sessions").use { cursor ->
            cursor.moveToFirst()
            assertEquals("la session survit au retrait du livre", 1, cursor.getInt(0))
        }
        v34.close()
    }

    // Défilement dans la page PDF (MIGRATION_34_35, audit UX D18) : la
    // position existante est conservée, sans défilement, et la colonne
    // accepte ensuite une valeur.
    @Test
    fun migration_34_vers_35_ajoute_le_defilement_de_page_sans_toucher_la_position() {
        val v34 = helper.createDatabase(TEST_DB_NAME, 34)
        v34.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened)
            VALUES ('pub-1', 'Titre', '', 'PDF', 'content://pub-1', 'hash1', 1000, 12, '', 0, 0, 0, 500, 900)
            """.trimIndent(),
        )
        v34.execSQL(
            "INSERT INTO reading_states (publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset, lastReadAt, voiceProfileId, overrideTheme, overrideFontSize) " +
                "VALUES ('pub-1', 'page-7', 7, NULL, 0, 1000, NULL, NULL, NULL)",
        )
        v34.close()

        val v35 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 35, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35,
        )

        v35.query("SELECT chapterIndex, pageOffsetY FROM reading_states WHERE publicationId = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(7, cursor.getInt(0))
            assertEquals(true, cursor.isNull(1))
        }
        v35.execSQL("UPDATE reading_states SET pageOffsetY = 0.5 WHERE publicationId = 'pub-1'")
        v35.query("SELECT pageOffsetY FROM reading_states WHERE publicationId = 'pub-1'").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0.5f, cursor.getFloat(0), 0f)
        }
        v35.close()
    }

    // État d'avant chaque préréglage (MIGRATION_35_36, audit UX A11) : les
    // préférences existantes sont conservées, sans préréglage actif.
    @Test
    fun migration_35_vers_36_ajoute_l_etat_d_avant_les_prereglages_sans_toucher_aux_preferences() {
        val v35 = helper.createDatabase(TEST_DB_NAME, 35)
        v35.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, " +
                "fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, readingMode, " +
                "audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, " +
                "appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, " +
                "syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, " +
                "autoScrollSpeed, recentAnnotationColors) " +
                "VALUES (0, 'sepia_vintage', 21, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'SCROLL', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, '')",
        )
        v35.close()

        val v36 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 36, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36,
        )

        v36.query("SELECT theme, fontSize, darkModePresetBackup, accessibilityPresetBackup FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("sepia_vintage", cursor.getString(0))
            assertEquals(21, cursor.getInt(1))
            assertEquals(true, cursor.isNull(2))
            assertEquals(true, cursor.isNull(3))
        }
        v36.execSQL("UPDATE user_preferences SET darkModePresetBackup = 'papier_clair|LIGHT' WHERE id = 0")
        v36.query("SELECT darkModePresetBackup FROM user_preferences WHERE id = 0").use { cursor ->
            cursor.moveToFirst()
            assertEquals("papier_clair|LIGHT", cursor.getString(0))
        }
        v36.close()
    }

    // Touches de volume pour tourner la page (MIGRATION_36_37, audit UX D75) :
    // désactivées pour les préférences existantes.
    @Test
    fun migration_36_vers_37_ajoute_les_touches_de_volume_desactivees() {
        val v36 = helper.createDatabase(TEST_DB_NAME, 36)
        v36.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors) " +
                "VALUES (0, 'sepia_vintage', 21, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'SCROLL', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, '')",
        )
        v36.close()

        val v37 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 37, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
        )

        v37.query("SELECT theme, volumeKeysTurnPages FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("sepia_vintage", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
        }
        v37.close()
    }

    // Contexte textuel des positions et version d'ancrage (MIGRATION_37_38, ADR-027) :
    // les positions existantes sont conservées, sans contexte, et les livres
    // n'ont encore aucune version d'ancrage.
    @Test
    fun migration_37_vers_38_ajoute_le_contexte_textuel_sans_toucher_aux_positions() {
        val v37 = helper.createDatabase(TEST_DB_NAME, 37)
        v37.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500, 900)
            """.trimIndent(),
        )
        v37.execSQL(
            "INSERT INTO reading_states (publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset, lastReadAt, voiceProfileId, overrideTheme, overrideFontSize) " +
                "VALUES ('pub-1', 'ch2.xhtml', 2, NULL, 123, 1000, NULL, NULL, NULL)",
        )
        v37.close()

        val v38 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 38, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38,
        )

        v38.query("SELECT charOffset, textBefore, textAfter FROM reading_states WHERE publicationId = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals(123, cursor.getInt(0))
            assertEquals(true, cursor.isNull(1))
            assertEquals(true, cursor.isNull(2))
        }
        v38.query("SELECT locatorAnchorVersion FROM publications WHERE id = 'pub-1'").use { cursor ->
            cursor.moveToFirst()
            assertEquals(0, cursor.getInt(0))
        }
        // Les colonnes des signets et des bornes d'annotation existent.
        v38.query("SELECT textBefore, textAfter FROM bookmarks").use { it.count }
        v38.query("SELECT startTextBefore, startTextAfter, endTextBefore, endTextAfter FROM annotations").use { it.count }
        v38.close()
    }

    @Test
    fun migration_38_vers_39_ajoute_updatedAt_aux_signets_et_la_table_des_tombes() {
        val v38 = helper.createDatabase(TEST_DB_NAME, 38)
        v38.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened, locatorAnchorVersion)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500, 900, 0)
            """.trimIndent(),
        )
        v38.execSQL(
            "INSERT INTO bookmarks (id, publicationId, resourceHref, chapterIndex, paragraphIndex, charOffset, title, note, excerpt, isPinned, createdAt) " +
                "VALUES ('bm-1', 'pub-1', 'ch1.xhtml', 1, NULL, 42, 'Titre', 'ma note', NULL, 0, 7000)",
        )
        v38.close()

        val v39 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 39, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39,
        )

        // Le signet existant garde ses données ; sa dernière modification vaut sa création.
        v39.query("SELECT note, createdAt, updatedAt FROM bookmarks WHERE id = 'bm-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("ma note", cursor.getString(0))
            assertEquals(7000L, cursor.getLong(1))
            assertEquals(7000L, cursor.getLong(2))
        }
        // La table des tombes existe, vide, et accepte une écriture.
        v39.query("SELECT count(*) FROM sync_tombstones").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        v39.execSQL("INSERT INTO sync_tombstones (id, kind, deletedAt) VALUES ('bm-9', 'BOOKMARK', 8000)")
        v39.query("SELECT kind, deletedAt FROM sync_tombstones WHERE id = 'bm-9'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("BOOKMARK", cursor.getString(0))
            assertEquals(8000L, cursor.getLong(1))
        }
        v39.close()
    }

    @Test
    fun migration_39_vers_40_cree_le_nouvel_index_sans_toucher_a_l_ancien() {
        val v39 = helper.createDatabase(TEST_DB_NAME, 39)
        v39.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened, locatorAnchorVersion)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500, 900, 0)
            """.trimIndent(),
        )
        v39.execSQL(
            "INSERT INTO sentence_fts (publicationId, chapterIndex, resourceHref, charOffset, text) " +
                "VALUES ('pub-1', 0, 'ch1.xhtml', 0, 'Un Élève brillant.')",
        )
        v39.close()

        // validateDroppedTables = false : l'ancienne table n'est PAS supprimée par la migration (2 Go),
        // Fts4TablePurger la vide par lots ensuite.
        val v40 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 40, false,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40,
        )

        // Le livre existant est déclaré à réindexer ; le nouvel index démarre vide.
        v40.query("SELECT searchIndexVersion FROM publications WHERE id = 'pub-1'").use {
            it.moveToFirst(); assertEquals(0, it.getInt(0))
        }
        v40.query("SELECT count(*) FROM sentence_search").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        v40.execSQL(
            "INSERT INTO sentence_search (publicationId, chapterIndex, resourceHref, charOffset, text) " +
                "VALUES ('pub-1', 0, 'ch1.xhtml', 0, 'Un Élève brillant.')",
        )
        v40.query("SELECT count(*) FROM sentence_search WHERE text MATCH 'eleve'").use {
            it.moveToFirst(); assertEquals(1, it.getInt(0))
        }
        // L'ancien index est encore là, intact, jusqu'à son nettoyage.
        v40.query("SELECT count(*) FROM sentence_fts").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }

        assertEquals(true, Fts4TablePurger.purge(v40, "sentence_fts"))
        v40.query("SELECT count(*) FROM sqlite_master WHERE name LIKE 'sentence_fts%'").use {
            it.moveToFirst(); assertEquals("l'ancien index et ses tables auxiliaires sont supprimés", 0, it.getInt(0))
        }
        v40.close()
    }

    @Test
    fun migration_40_vers_41_garde_les_mots_des_fragments_sans_narration() {
        val v40 = helper.createDatabase(TEST_DB_NAME, 40)
        v40.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened, locatorAnchorVersion, searchIndexVersion)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500, 900, 0, 0)
            """.trimIndent(),
        )
        v40.execSQL(
            "INSERT INTO reading_sessions (id, publicationId, startedAt, endedAt, mode, sentencesRead, durationMs, wordsRead, visualDurationMs, ttsDurationMs) " +
                "VALUES ('pur', 'pub-1', 0, 100, 'VISUAL', 5, 120000, 600, 120000, 0), " +
                "('mixte', 'pub-1', 0, 100, 'VISUAL', 5, 180000, 900, 120000, 60000)",
        )
        v40.close()

        val v41 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 41, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41,
        )

        v41.query("SELECT id, visualWordsRead FROM reading_sessions ORDER BY id").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("mixte", cursor.getString(0)); assertEquals(0, cursor.getInt(1))
            assertEquals(true, cursor.moveToNext())
            assertEquals("pur", cursor.getString(0)); assertEquals(600, cursor.getInt(1))
        }
        v41.close()
    }

    // Heure de la ligne de statut (MIGRATION_41_42, audit UI P2-4) : affichée
    // pour les préférences existantes, sans toucher aux autres réglages.
    @Test
    fun migration_41_vers_42_garde_l_heure_affichee_dans_la_ligne_de_statut() {
        val v41 = helper.createDatabase(TEST_DB_NAME, 41)
        v41.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors, volumeKeysTurnPages) " +
                "VALUES (0, 'sepia_vintage', 21, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'SCROLL', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, '', 1)",
        )
        v41.close()

        val v42 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 42, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42,
        )

        v42.query("SELECT theme, volumeKeysTurnPages, statusLineShowsClock FROM user_preferences WHERE id = 0").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("sepia_vintage", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
            assertEquals(1, cursor.getInt(2))
        }
        v42.close()
    }

    // Échec du rafraîchissement de fond (MIGRATION_42_43, lot Stockage allégé A.2) :
    // aucun livre existant n'est marqué en échec, le reste de la ligne est intact.
    @Test
    fun migration_42_vers_43_ne_marque_aucun_livre_en_echec() {
        val v42 = helper.createDatabase(TEST_DB_NAME, 42)
        v42.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened, locatorAnchorVersion, searchIndexVersion)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 3, '', 0, 0, 0, 500, 900, 12, 1)
            """.trimIndent(),
        )
        v42.close()

        val v43 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 43, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
        )

        v43.query("SELECT title, locatorAnchorVersion, searchIndexVersion, refreshFailedFor FROM publications WHERE id = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Titre", cursor.getString(0))
            assertEquals(12, cursor.getInt(1))
            assertEquals(1, cursor.getInt(2))
            assertEquals(true, cursor.isNull(3))
        }
        v43.close()
    }

    // Index de recherche allégé (MIGRATION_43_44, lot Stockage allégé) : la nouvelle table est créée
    // vide, l'ancienne et ses phrases restent intactes, et l'état de reconstruction pointe sur elles.
    @Test
    fun migration_43_vers_44_cree_l_index_allege_et_planifie_sa_reconstruction() {
        val v43 = helper.createDatabase(TEST_DB_NAME, 43)
        repeat(3) { i ->
            v43.execSQL(
                "INSERT INTO sentence_search (publicationId, chapterIndex, resourceHref, charOffset, text) VALUES (?, ?, ?, ?, ?)",
                arrayOf("pub-1", 0, "ch.xhtml", i, "Une élève lit la phrase $i."),
            )
        }
        v43.close()

        // validateDroppedTables = false : l'ancienne table reste en place, et avec elle l'état de la
        // reconstruction ; SearchIndexRebuilder les supprime une fois la copie faite.
        val v44 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 44, false,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43, MIGRATION_43_44,
        )

        v44.query("SELECT count(*) FROM sentence_index").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        v44.query("SELECT count(*) FROM sentence_search WHERE text MATCH 'eleve'").use { it.moveToFirst(); assertEquals(3, it.getInt(0)) }
        v44.query("SELECT lastCopiedDocid, maxDocid FROM search_index_rebuild WHERE id = 0").use {
            assertEquals(true, it.moveToFirst())
            assertEquals(0L, it.getLong(0))
            assertEquals(3L, it.getLong(1))
        }
        v44.close()
    }

    // Sommaire persisté (MIGRATION_44_45) : la colonne arrive vide, le livre est intact.
    @Test
    fun migration_44_vers_45_ajoute_le_sommaire_vide_sans_toucher_aux_livres() {
        val v44 = helper.createDatabase(TEST_DB_NAME, 44)
        v44.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, chapterLengths, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened, locatorAnchorVersion, searchIndexVersion)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 2, '10,20', '', 0, 0, 0, 500, 900, 12, 3)
            """.trimIndent(),
        )
        v44.close()

        val v45 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 45, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45,
        )

        v45.query("SELECT title, chapterLengths, searchIndexVersion, chapterHeadings FROM publications WHERE id = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Titre", cursor.getString(0))
            assertEquals("10,20", cursor.getString(1))
            assertEquals(3, cursor.getInt(2))
            assertEquals(true, cursor.isNull(3))
        }
        v45.close()
    }

    // Date de fin de lecture (MIGRATION_45_46) : la colonne arrive vide, le livre est intact ; le
    // rattrapage de fond date ensuite les livres déjà terminés.
    @Test
    fun migration_45_vers_46_ajoute_la_date_de_fin_vide_sans_toucher_aux_livres() {
        val v45 = helper.createDatabase(TEST_DB_NAME, 45)
        v45.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, chapterLengths, subjects, isFavorite, isPinned, isDrmProtected, importDate, lastOpened, locatorAnchorVersion, searchIndexVersion, chapterHeadings)
            VALUES ('pub-1', 'Titre', '', 'EPUB', 'content://pub-1', 'hash1', 1000, 2, '10,20', '', 0, 0, 0, 500, 900, 12, 3, '[]')
            """.trimIndent(),
        )
        v45.close()

        val v46 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 46, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46,
        )

        v46.query("SELECT title, chapterLengths, lastOpened, chapterHeadings, finishedAt FROM publications WHERE id = 'pub-1'").use { cursor ->
            assertEquals(true, cursor.moveToFirst())
            assertEquals("Titre", cursor.getString(0))
            assertEquals("10,20", cursor.getString(1))
            assertEquals(900L, cursor.getLong(2))
            assertEquals("[]", cursor.getString(3))
            assertEquals(true, cursor.isNull(4))
        }
        v46.close()
    }

    // Règles de prononciation (MIGRATION_46_47) : un motif \bX\b de texte simple devient la
    // règle littérale X en mot entier ; un vrai motif et une règle littérale restent tels quels.
    @Test
    fun migration_46_vers_47_reconvertit_les_motifs_de_mot_entier_en_regles_simples() {
        val v46 = helper.createDatabase(TEST_DB_NAME, 46)
        v46.execSQL(
            """
            INSERT INTO pronunciation_rules (id, originalText, replacementText, isRegex, isEnabled) VALUES
            ('mot', '\bGu\b', 'Gou', 1, 1),
            ('expression', '\bpetit frère\b', 'cadet', 1, 0),
            ('motif', '\b[Hh]a(?: [Hh]a)+\b', 'Ah, ah, ah', 1, 1),
            ('litteral', 'Dr.', 'Docteur', 0, 1)
            """.trimIndent(),
        )
        v46.close()

        val v47 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 47, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47,
        )

        val rows = mutableMapOf<String, List<Any?>>()
        v47.query("SELECT id, originalText, replacementText, isRegex, isEnabled, wholeWord, label FROM pronunciation_rules").use { c ->
            while (c.moveToNext()) {
                rows[c.getString(0)] = listOf(c.getString(1), c.getString(2), c.getInt(3), c.getInt(4), c.getInt(5), c.getString(6))
            }
        }
        assertEquals(listOf("Gu", "Gou", 0, 1, 1, null), rows["mot"])
        assertEquals(listOf("petit frère", "cadet", 0, 0, 1, null), rows["expression"])
        assertEquals(listOf("\\b[Hh]a(?: [Hh]a)+\\b", "Ah, ah, ah", 1, 1, 0, null), rows["motif"])
        assertEquals(listOf("Dr.", "Docteur", 0, 1, 0, null), rows["litteral"])
        v47.close()
    }

    // Marges des PDF (MIGRATION_47_48) : un livre existant garde ses marges, le réglage reste modifiable.
    @Test
    fun migration_47_vers_48_garde_les_marges_des_livres_existants() {
        val v47 = helper.createDatabase(TEST_DB_NAME, 47)
        v47.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, pageCount,
                seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, lastOpened,
                locatorAnchorVersion, searchIndexVersion)
            VALUES ('pdf', 'Un PDF', '[]', 'PDF', 'content://pdf', 'hash', 10, 3, 3, NULL, NULL, 0, 0, '[]', 0, 0, NULL, 1, 1)
            """.trimIndent(),
        )
        v47.close()

        val v48 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 48, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48,
        )

        v48.query("SELECT cropsPdfMargins FROM publications WHERE id = 'pdf'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        v48.execSQL("UPDATE publications SET cropsPdfMargins = 1 WHERE id = 'pdf'")
        v48.query("SELECT cropsPdfMargins FROM publications WHERE id = 'pdf'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        v48.close()
    }

    // Disposition des PDF (MIGRATION_48_49) : un livre existant reste en page à page.
    @Test
    fun migration_48_vers_49_garde_les_pdf_en_page_a_page() {
        val v48 = helper.createDatabase(TEST_DB_NAME, 48)
        v48.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, pageCount,
                seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, lastOpened,
                locatorAnchorVersion, searchIndexVersion, cropsPdfMargins)
            VALUES ('pdf', 'Un PDF', '[]', 'PDF', 'content://pdf', 'hash', 10, 3, 3, NULL, NULL, 0, 0, '[]', 0, 0, NULL, 1, 1, 1)
            """.trimIndent(),
        )
        v48.close()

        val v49 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 49, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
        )

        v49.query("SELECT pdfLayout, cropsPdfMargins FROM publications WHERE id = 'pdf'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("PAGED", c.getString(0))
            assertEquals(1, c.getInt(1))
        }
        v49.close()
    }

    // Double page des PDF (MIGRATION_49_50) : désactivée pour les livres existants.
    @Test
    fun migration_49_vers_50_laisse_la_double_page_desactivee() {
        val v49 = helper.createDatabase(TEST_DB_NAME, 49)
        v49.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, pageCount,
                seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, lastOpened,
                locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout)
            VALUES ('pdf', 'Un PDF', '[]', 'PDF', 'content://pdf', 'hash', 10, 3, 3, NULL, NULL, 0, 0, '[]', 0, 0, NULL, 1, 1, 1, 'CONTINUOUS')
            """.trimIndent(),
        )
        v49.close()

        val v50 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 50, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50,
        )

        v50.query("SELECT showsPdfSpreads, pdfLayout, cropsPdfMargins FROM publications WHERE id = 'pdf'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertEquals("CONTINUOUS", c.getString(1))
            assertEquals(1, c.getInt(2))
        }
        v50.close()
    }

    // Voix Edge France ramenées à celles que le service lit (MIGRATION_50_51) :
    // seul le nom de voix change ; vitesse, hauteur et autres voix intactes.
    @Test
    fun migration_50_vers_51_renomme_les_voix_edge_france_et_conserve_le_reste() {
        val v50 = helper.createDatabase(TEST_DB_NAME, 50)
        listOf(
            "vp-vivienne" to "fr-FR-VivienneMultilingualNeural",
            "vp-denise" to "fr-FR-DeniseNeural",
            "vp-henri" to "fr-FR-HenriNeural",
            "vp-remy" to "fr-FR-RemyMultilingualNeural",
            "vp-yves" to "fr-FR-YvesNeural",
            "vp-ariane" to "fr-CH-ArianeNeural",
        ).forEach { (id, voice) ->
            v50.execSQL(
                "INSERT INTO voice_profiles (id, engine, voice, language, speed, pitch, volume, style) " +
                    "VALUES ('$id', 'EDGE_TTS', '$voice', 'fr', 1.25, 0.9, 1.0, NULL)",
            )
        }
        v50.close()

        val v51 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 51, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50, MIGRATION_50_51,
        )

        val voices = mutableMapOf<String, String>()
        v51.query("SELECT id, voice, speed, pitch FROM voice_profiles").use { c ->
            while (c.moveToNext()) {
                voices[c.getString(0)] = c.getString(1)
                assertEquals(1.25, c.getDouble(2), 0.0001)
                assertEquals(0.9, c.getDouble(3), 0.0001)
            }
        }
        assertEquals(
            mapOf(
                "vp-vivienne" to "fr-FR-DeniseNeural",
                "vp-denise" to "fr-FR-DeniseNeural",
                "vp-henri" to "fr-FR-RemyMultilingualNeural",
                "vp-remy" to "fr-FR-RemyMultilingualNeural",
                "vp-yves" to "fr-FR-RemyMultilingualNeural",
                "vp-ariane" to "fr-CH-ArianeNeural",
            ),
            voices,
        )
        v51.close()
    }

    // Plages de docid de l'index de recherche (MIGRATION_51_52) : relevées pour les lignes
    // existantes, livres entrelacés compris ; effacer un livre par ses plages laisse les autres.
    @Test
    fun migration_51_vers_52_releve_les_plages_de_l_index_par_livre() {
        val v51 = helper.createDatabase(TEST_DB_NAME, 51)
        listOf("pub-a", "pub-a", "pub-b", "pub-a", "pub-b", "pub-b").forEachIndexed { i, id ->
            v51.execSQL(
                "INSERT INTO sentence_index (publicationId, chapterIndex, resourceHref, charOffset, text) VALUES (?, 0, 'c.xhtml', ?, 'Phrase')",
                arrayOf<Any>(id, i),
            )
        }
        v51.close()

        val v52 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 52, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50, MIGRATION_50_51, MIGRATION_51_52,
        )

        val ranges = mutableListOf<Triple<Long, Long, String>>()
        v52.query("SELECT firstDocid, lastDocid, publicationId FROM sentence_index_range ORDER BY firstDocid").use { c ->
            while (c.moveToNext()) ranges += Triple(c.getLong(0), c.getLong(1), c.getString(2))
        }
        assertEquals(
            listOf(Triple(1L, 2L, "pub-a"), Triple(3L, 3L, "pub-b"), Triple(4L, 4L, "pub-a"), Triple(5L, 6L, "pub-b")),
            ranges,
        )
        v52.close()
    }

    // Profil vocal des livres anglais (MIGRATION_52_53) : absent au départ, le profil
    // français et les autres réglages restent intacts.
    @Test
    fun migration_52_vers_53_ajoute_le_profil_vocal_anglais_sans_toucher_au_profil_francais() {
        val v52 = helper.createDatabase(TEST_DB_NAME, 52)
        v52.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors, volumeKeysTurnPages, statusLineShowsClock) " +
                "VALUES (0, 'sepia_vintage', 21, 'EDGE_TTS', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'vp-denise', 'SCROLL', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 0, 0, 0, 0, 0, 1, 1, 0, 0, 0, '', 1, 1)",
        )
        v52.close()

        val v53 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 53, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50, MIGRATION_50_51, MIGRATION_51_52, MIGRATION_52_53,
        )

        v53.query("SELECT activeVoiceProfileId, englishVoiceProfileId, defaultTtsEngine, fontSize FROM user_preferences").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("vp-denise", c.getString(0))
            assertTrue(c.isNull(1))
            assertEquals("EDGE_TTS", c.getString(2))
            assertEquals(21, c.getInt(3))
        }
        v53.close()
    }

    // Proposition de la voix anglaise (MIGRATION_53_54) : jamais faite, les autres réglages intacts.
    @Test
    fun migration_53_vers_54_n_a_pas_encore_propose_la_voix_anglaise() {
        val v53 = helper.createDatabase(TEST_DB_NAME, 53)
        v53.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, englishVoiceProfileId, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors, volumeKeysTurnPages, statusLineShowsClock) " +
                "VALUES (0, 'sepia_vintage', 21, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'vp-default', 'vp-default-en', 'SCROLL', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 1, 1, 0, 0, 0, 1, 1, 0, 0, 0, '', 1, 1)",
        )
        v53.close()

        val v54 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 54, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50, MIGRATION_50_51, MIGRATION_51_52, MIGRATION_52_53, MIGRATION_53_54,
        )

        v54.query("SELECT hasPromptedEnglishVoiceDownload, hasPromptedVoiceDownload, englishVoiceProfileId FROM user_preferences").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertEquals(1, c.getInt(1))
            assertEquals("vp-default-en", c.getString(2))
        }
        v54.close()
    }

    // siwis remplace upmc (MIGRATION_54_55) : profils Jessica et Pierre sur siwis, les
    // autres intacts, proposition de la voix française réarmée.
    @Test
    fun migration_54_vers_55_bascule_jessica_et_pierre_sur_siwis() {
        val v54 = helper.createDatabase(TEST_DB_NAME, 54)
        v54.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, englishVoiceProfileId, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, hasPromptedEnglishVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors, volumeKeysTurnPages, statusLineShowsClock) " +
                "VALUES (0, 'sepia_vintage', 21, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'vp-jessica', 'vp-kristin', 'SCROLL', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 1, 1, 1, 0, 0, 0, 1, 1, 0, 0, 0, '', 1, 1)",
        )
        listOf(
            "('vp-jessica', 'SHERPA_ONNX', 'jessica', 'fr-FR', 1.6, 1.0, 1.0, NULL)",
            "('vp-pierre', 'SHERPA_ONNX', 'pierre', 'fr-FR', 1.0, 1.0, 1.0, NULL)",
            "('vp-kristin', 'SHERPA_ONNX', 'kristin', 'en-US', 1.0, 1.0, 1.0, NULL)",
            "('vp-denise', 'EDGE_TTS', 'fr-FR-DeniseNeural', 'fr-FR', 1.0, 1.0, 1.0, NULL)",
        ).forEach {
            v54.execSQL("INSERT INTO voice_profiles (id, engine, voice, language, speed, pitch, volume, style) VALUES $it")
        }
        v54.close()

        val v55 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 55, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50, MIGRATION_50_51, MIGRATION_51_52, MIGRATION_52_53, MIGRATION_53_54, MIGRATION_54_55,
        )

        v55.query("SELECT id, voice, speed FROM voice_profiles ORDER BY id").use { c ->
            val rows = buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getString(1), c.getFloat(2))) }
            assertEquals(
                listOf(
                    Triple("vp-denise", "fr-FR-DeniseNeural", 1.0f),
                    Triple("vp-jessica", "siwis", 1.6f),
                    Triple("vp-kristin", "kristin", 1.0f),
                    Triple("vp-pierre", "siwis", 1.0f),
                ),
                rows,
            )
        }
        v55.query("SELECT hasPromptedVoiceDownload, hasPromptedEnglishVoiceDownload, activeVoiceProfileId FROM user_preferences").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
            assertEquals(1, c.getInt(1))
            assertEquals("vp-jessica", c.getString(2))
        }
        v55.close()
    }

    // Applications de « Définir » et « Demander à l'IA » (MIGRATION_55_56) : aucune choisie
    // après migration, les préférences existantes intactes.
    @Test
    fun migration_55_vers_56_ajoute_les_applications_sans_choix() {
        val v55 = helper.createDatabase(TEST_DB_NAME, 55)
        v55.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, activeVoiceProfileId, englishVoiceProfileId, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, hasPromptedEnglishVoiceDownload, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors, volumeKeysTurnPages, statusLineShowsClock) " +
                "VALUES (0, 'sepia_vintage', 21, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'vp-jessica', NULL, 'PAGED', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 1, 1, 0, 0, 0, 0, 1, 1, 0, 0, 0, '#FFFFEB3B', 1, 0)",
        )
        v55.close()

        val v56 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 56, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50, MIGRATION_50_51, MIGRATION_51_52, MIGRATION_52_53, MIGRATION_53_54, MIGRATION_54_55,
            MIGRATION_55_56,
        )

        v56.query("SELECT dictionaryApps, assistantApp, theme, readingMode, recentAnnotationColors, statusLineShowsClock FROM user_preferences").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("", c.getString(0))
            assertTrue(c.isNull(1))
            assertEquals("sepia_vintage", c.getString(2))
            assertEquals("PAGED", c.getString(3))
            assertEquals("#FFFFEB3B", c.getString(4))
            assertEquals(0, c.getInt(5))
        }
        v56.close()
    }

    @Test
    fun migration_56_vers_57_cree_free_notes_et_met_a_jour_library_items() {
        val v56 = helper.createDatabase(TEST_DB_NAME, 56)
        v56.close()

        val v57 = helper.runMigrationsAndValidate(
            TEST_DB_NAME, 57, true,
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7,
            MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19,
            MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24, MIGRATION_24_25,
            MIGRATION_25_26, MIGRATION_26_27, MIGRATION_27_28, MIGRATION_28_29, MIGRATION_29_30, MIGRATION_30_31,
            MIGRATION_31_32, MIGRATION_32_33, MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37,
            MIGRATION_37_38, MIGRATION_38_39, MIGRATION_39_40, MIGRATION_40_41, MIGRATION_41_42, MIGRATION_42_43,
            MIGRATION_43_44, MIGRATION_44_45, MIGRATION_45_46, MIGRATION_46_47, MIGRATION_47_48, MIGRATION_48_49,
            MIGRATION_49_50, MIGRATION_50_51, MIGRATION_51_52, MIGRATION_52_53, MIGRATION_53_54, MIGRATION_54_55,
            MIGRATION_55_56, MIGRATION_56_57,
        )

        v57.execSQL(
            "INSERT INTO free_notes (id, title, content, publicationId, color, isPinned, createdAt, updatedAt) " +
                "VALUES ('fn-1', 'Idée', 'Contenu libre', NULL, '#FFFFF59D', 1, 1000, 1000)",
        )
        v57.query("SELECT type, id, excerpt, note, isPinned FROM library_items WHERE id = 'fn-1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("free_note", c.getString(0))
            assertEquals("fn-1", c.getString(1))
            assertEquals("Idée", c.getString(2))
            assertEquals("Contenu libre", c.getString(3))
            assertEquals(1, c.getInt(4))
        }
        v57.close()
    }

    @Test
    fun migration_57_vers_58_date_une_note_libre_par_sa_derniere_modification() {
        val v57 = helper.createDatabase(TEST_DB_NAME, 57)
        v57.execSQL(
            "INSERT INTO free_notes (id, title, content, publicationId, color, isPinned, createdAt, updatedAt) " +
                "VALUES ('fn-1', 'Idée', 'Contenu', NULL, NULL, 0, 1000, 5000)",
        )
        v57.close()

        val v58 = helper.runMigrationsAndValidate(TEST_DB_NAME, 58, true, MIGRATION_57_58)

        v58.query("SELECT createdAt, activityAt FROM library_items WHERE id = 'fn-1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1000L, c.getLong(0))
            assertEquals(5000L, c.getLong(1))
        }
        v58.close()
    }

    @Test
    fun migration_58_vers_59_fait_des_catalogues_existants_des_flux_opds() {
        val v58 = helper.createDatabase(TEST_DB_NAME, 58)
        v58.execSQL(
            "INSERT INTO opds_catalogs (id, name, rootUrl, searchTemplateUrl, createdAt) " +
                "VALUES ('cat-1', 'Gutenberg', 'https://gutenberg.org/opds', 'https://gutenberg.org/s?q={searchTerms}', 1000)",
        )
        v58.close()

        val v59 = helper.runMigrationsAndValidate(TEST_DB_NAME, 59, true, MIGRATION_58_59)

        v59.query("SELECT kind, name, searchTemplateUrl FROM opds_catalogs WHERE id = 'cat-1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("OPDS", c.getString(0))
            assertEquals("Gutenberg", c.getString(1))
            assertEquals("https://gutenberg.org/s?q={searchTerms}", c.getString(2))
        }
        v59.close()
    }

    @Test
    fun migration_59_vers_60_garde_l_echec_de_synchronisation_sans_cause_connue() {
        val v59 = helper.createDatabase(TEST_DB_NAME, 59)
        v59.execSQL(
            "INSERT INTO user_preferences (id, theme, fontSize, defaultTtsEngine, crashReportingEnabled, language, fontFamily, reduceMotion, dynamicColorEnabled, readingRulerEnabled, dailyGoalMinutes, readingMode, audioGain, useSystemFontScale, lineHeightMultiplier, eyeRestReminderEnabled, eyeRestReminderIntervalMinutes, appTheme, libraryLayoutMode, hasSeenOnboarding, hasPromptedVoiceDownload, hasPromptedEnglishVoiceDownload, syncProvider, syncLastAutoSyncFailed, syncAutoEnabled, syncWifiOnly, readerMarginStep, paragraphSpacingStep, textJustified, keepScreenOn, autoScrollSpeed, recentAnnotationColors, volumeKeysTurnPages, statusLineShowsClock, dictionaryApps) " +
                "VALUES (1, 'sepia_vintage', 21, 'SHERPA_ONNX', 0, 'fr', 'DEFAULT', 0, 0, 0, 30, 'PAGED', 1.0, 0, 1.4, 0, 60, " +
                "'SYSTEM', 'GRID_DETAILED', 1, 1, 0, 'GOOGLE_DRIVE', 1, 0, 0, 1, 1, 0, 0, 0, '#FFFFEB3B', 1, 0, '')",
        )
        v59.close()

        val v60 = helper.runMigrationsAndValidate(TEST_DB_NAME, 60, true, MIGRATION_59_60)

        v60.query("SELECT syncProvider, syncLastAutoSyncFailed, syncLastFailureReason FROM user_preferences WHERE id = 1").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("GOOGLE_DRIVE", c.getString(0))
            assertEquals(1, c.getInt(1))
            assertTrue(c.isNull(2))
        }
        v60.close()
    }

    @Test
    fun migration_60_vers_61_preserve_les_notes_et_initialise_les_citations() {
        val v60 = helper.createDatabase(TEST_DB_NAME, 60)
        v60.execSQL(
            """
            INSERT INTO free_notes (id, title, content, publicationId, color, isPinned, createdAt, updatedAt)
            VALUES ('note-1', 'Carnet', '> « Passage »', NULL, NULL, 0, 100, 200)
            """.trimIndent(),
        )
        v60.close()

        val v61 = helper.runMigrationsAndValidate(TEST_DB_NAME, 61, true, MIGRATION_60_61)

        v61.query("SELECT title, content, citationsJson FROM free_notes WHERE id = 'note-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Carnet", cursor.getString(0))
            assertEquals("> « Passage »", cursor.getString(1))
            assertEquals("[]", cursor.getString(2))
        }
        v61.close()
    }

    @Test
    fun migration_61_vers_62_ajoute_la_date_d_edition_des_metadonnees() {
        val v61 = helper.createDatabase(TEST_DB_NAME, 61)
        v61.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads)
            VALUES ('book-1', 'Titre', 'Auteur', 'EPUB', 'content://fake', 'hash-1', 100, 1, 0, 0, '[]', 0, 0, 0, 0, 0, 'PAGED', 0)
            """.trimIndent(),
        )
        v61.close()

        val v62 = helper.runMigrationsAndValidate(TEST_DB_NAME, 62, true, MIGRATION_61_62)

        v62.query("SELECT title, authors, metadataUpdatedAt FROM publications WHERE id = 'book-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Titre", cursor.getString(0))
            assertEquals("Auteur", cursor.getString(1))
            assertTrue(cursor.isNull(2))
        }
        v62.close()
    }

    @Test
    fun migration_62_vers_63_ajoute_la_forme_derivee_des_series_sans_toucher_au_brut() {
        val v62 = helper.createDatabase(TEST_DB_NAME, 62)
        v62.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads)
            VALUES ('book-1', 'Titre', 'Auteur', 'EPUB', 'content://fake', 'hash-1', 100, 1, 'Les Immortels 02', 2.0, 0, 0, '[]', 0, 0, 0, 0, 0, 'PAGED', 0)
            """.trimIndent(),
        )
        v62.close()

        val v63 = helper.runMigrationsAndValidate(TEST_DB_NAME, 63, true, MIGRATION_62_63)

        v63.query(
            "SELECT seriesName, seriesIndex, seriesNormalizedKey, seriesDisplayName, seriesStatus, seriesDerivedVersion, seriesManualOverride FROM publications WHERE id = 'book-1'",
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            // La donnée d'origine survit intacte à la migration.
            assertEquals("Les Immortels 02", cursor.getString(0))
            assertEquals(2.0f, cursor.getFloat(1))
            // Les colonnes dérivées naissent vides : le backfill les remplit, une fois.
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
            assertTrue(cursor.isNull(4))
            assertEquals(0, cursor.getInt(5))
            assertEquals(0, cursor.getInt(6))
        }
        v63.close()
    }

    /** L'index du filtre `SERIES` existe : sans lui, la requête balaierait 480+ livres. */
    @Test
    fun migration_62_vers_63_cree_l_index_de_la_cle_de_serie() {
        val v62 = helper.createDatabase(TEST_DB_NAME, 62)
        v62.close()

        val v63 = helper.runMigrationsAndValidate(TEST_DB_NAME, 63, true, MIGRATION_62_63)

        v63.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'publications'").use { cursor ->
            val names = buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            assertTrue("index_publications_seriesNormalizedKey attendu, vu $names", names.any { it.contains("seriesNormalizedKey") })
        }
        v63.close()
    }

    /**
     * Le tome calculé quitte `seriesIndex` : la migration efface l'index écrit par l'ancien
     * backfill sur un livre sans nom de série, et étiquette les surcharges manuelles.
     */
    @Test
    fun migration_63_vers_64_separe_le_tome_derive_et_marque_la_surcharge() {
        val v63 = helper.createDatabase(TEST_DB_NAME, 63)
        v63.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion)
            VALUES ('book-1', 'Titre déduit', 'Auteur', 'EPUB', 'content://fake/1', 'hash-1', 100, 1, NULL, 4.0, 0, 0, '[]', 0, 0, 0, 0, 0, 'PAGED', 0, 0, 0)
            """.trimIndent(),
        )
        v63.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion)
            VALUES ('book-2', 'Les Immortels 02', 'Auteur', 'EPUB', 'content://fake/2', 'hash-2', 100, 1, 'Les Immortels 02', 2.0, 0, 0, '[]', 0, 0, 0, 0, 0, 'PAGED', 0, 0, 0)
            """.trimIndent(),
        )
        v63.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, seriesName, seriesIndex, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion)
            VALUES ('book-3', 'Titre', 'Auteur', 'EPUB', 'content://fake/3', 'hash-3', 100, 1, 'Ma Saga', 3.0, 0, 0, '[]', 0, 0, 0, 0, 0, 'PAGED', 0, 1, 0)
            """.trimIndent(),
        )
        v63.close()

        val v64 = helper.runMigrationsAndValidate(TEST_DB_NAME, 64, true, MIGRATION_63_64)

        v64.query("SELECT id, seriesIndex, seriesSource, seriesDerivedIndex FROM publications ORDER BY id").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("book-1", cursor.getString(0))
            assertTrue("l'index extrait de book-1 doit être effacé", cursor.isNull(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.isNull(3))
            assertTrue(cursor.moveToNext())
            assertEquals(2.0f, cursor.getFloat(1))
            assertTrue(cursor.isNull(2))
            assertTrue(cursor.moveToNext())
            assertEquals(3.0f, cursor.getFloat(1))
            assertEquals("MANUAL", cursor.getString(2))
            assertTrue(cursor.isNull(3))
        }
        v64.close()
    }

    /** Le format de couverture arrive inconnu : la passe de fond le mesurera. */
    @Test
    fun migration_64_vers_65_ajoute_le_format_de_couverture_inconnu() {
        val v64 = helper.createDatabase(TEST_DB_NAME, 64)
        v64.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, coverUri, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion)
            VALUES ('book-1', 'Titre', 'Auteur', 'EPUB', 'content://fake/1', 'hash-1', 100, 1, '/covers/1.jpg', 0, 0, '[]', 0, 0, 0, 0, 0, 'PAGED', 0, 0, 0)
            """.trimIndent(),
        )
        v64.close()

        val v65 = helper.runMigrationsAndValidate(TEST_DB_NAME, 65, true, MIGRATION_64_65)

        v65.query("SELECT coverUri, coverAspectRatio FROM publications").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("/covers/1.jpg", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
        v65.close()
    }

    /** Les livres existants arrivent sans étiquette, jamais modifiées. */
    @Test
    fun migration_65_vers_66_ajoute_des_etiquettes_vides() {
        val v65 = helper.createDatabase(TEST_DB_NAME, 65)
        v65.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion)
            VALUES ('book-1', 'Titre', 'Auteur', 'EPUB', 'content://fake/1', 'hash-1', 100, 1, 1, 0, 'Fantasy', 0, 0, 0, 0, 0, 'PAGED', 0, 0, 0)
            """.trimIndent(),
        )
        v65.close()

        val v66 = helper.runMigrationsAndValidate(TEST_DB_NAME, 66, true, MIGRATION_65_66)

        v66.query("SELECT tags, tagsUpdatedAt, isFavorite, subjects FROM publications").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("", cursor.getString(0))
            assertTrue(cursor.isNull(1))
            assertEquals(1, cursor.getInt(2))
            assertEquals("Fantasy", cursor.getString(3))
        }
        v66.close()
    }

    /** Les préférences existantes gardent l'espacement des lettres à 0 et la graisse normale. */
    @Test
    fun migration_66_vers_67_ajoute_espacement_lettres_et_graisse() {
        val v66 = helper.createDatabase(TEST_DB_NAME, 66)
        insertMinimalPreferences(v66)
        v66.close()

        val v67 = helper.runMigrationsAndValidate(TEST_DB_NAME, 67, true, MIGRATION_66_67)

        v67.query("SELECT letterSpacingEm, fontWeightStep FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0.0f, cursor.getFloat(0), 0.0001f)
            assertEquals(0, cursor.getInt(1))
        }
        v67.close()
    }

    /** Les préférences existantes gardent le thème fixe et Obsidienne comme thème sombre par défaut. */
    @Test
    fun migration_67_vers_68_ajoute_theme_mode_sombre_systeme() {
        val v67 = helper.createDatabase(TEST_DB_NAME, 67)
        insertMinimalPreferences(v67)
        v67.close()

        val v68 = helper.runMigrationsAndValidate(TEST_DB_NAME, 68, true, MIGRATION_67_68)

        v68.query("SELECT readingThemeFollowsSystem, darkReadingTheme FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
            assertEquals("obsidienne", cursor.getString(1))
        }
        v68.close()
    }

    /** Les préférences existantes gardent `customFontId` à NULL. */
    @Test
    fun migration_68_vers_69_ajoute_police_importee() {
        val v68 = helper.createDatabase(TEST_DB_NAME, 68)
        insertMinimalPreferences(v68)
        v68.close()

        val v69 = helper.runMigrationsAndValidate(TEST_DB_NAME, 69, true, MIGRATION_68_69)

        v69.query("SELECT customFontId FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
        }
        v69.close()
    }

    /** Les préférences existantes gardent les zones d'appui aux bords. */
    @Test
    fun migration_69_vers_70_ajoute_zones_appui() {
        val v69 = helper.createDatabase(TEST_DB_NAME, 69)
        insertMinimalPreferences(v69)
        v69.close()

        val v70 = helper.runMigrationsAndValidate(TEST_DB_NAME, 70, true, MIGRATION_69_70)

        v70.query("SELECT pageTapZones FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("EDGES", cursor.getString(0))
        }
        v70.close()
    }

    /** Les préférences existantes laissent le glissement de luminosité désactivé. */
    @Test
    fun migration_70_vers_71_ajoute_glissement_luminosite() {
        val v70 = helper.createDatabase(TEST_DB_NAME, 70)
        insertMinimalPreferences(v70)
        v70.close()

        val v71 = helper.runMigrationsAndValidate(TEST_DB_NAME, 71, true, MIGRATION_70_71)

        v71.query("SELECT brightnessSwipeEnabled FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        v71.close()
    }

    /** Les préférences existantes suivent l'orientation du téléphone. */
    @Test
    fun migration_71_vers_72_ajoute_orientation_lecture() {
        val v71 = helper.createDatabase(TEST_DB_NAME, 71)
        insertMinimalPreferences(v71)
        v71.close()

        val v72 = helper.runMigrationsAndValidate(TEST_DB_NAME, 72, true, MIGRATION_71_72)

        v72.query("SELECT readerOrientation FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("SYSTEM", cursor.getString(0))
        }
        v72.close()
    }

    /** Les préférences existantes affichent la batterie, comme l'heure. */
    @Test
    fun migration_72_vers_73_ajoute_batterie_ligne_statut() {
        val v72 = helper.createDatabase(TEST_DB_NAME, 72)
        insertMinimalPreferences(v72)
        v72.close()

        val v73 = helper.runMigrationsAndValidate(TEST_DB_NAME, 73, true, MIGRATION_72_73)

        v73.query("SELECT statusLineShowsBattery FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        v73.close()
    }

    /** Un livre existant n'a pas de genres choisis : il garde ceux déduits de ses sujets. */
    @Test
    fun migration_73_vers_74_ajoute_genres_choisis() {
        val v73 = helper.createDatabase(TEST_DB_NAME, 73)
        v73.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion, tags)
            VALUES ('book-1', 'Titre', 'Auteur', 'EPUB', 'content://fake/1', 'hash-1', 100, 1, 0, 0, 'Fantasy', 0, 0, 0, 0, 0, 'PAGED', 0, 0, 0, 'Lu')
            """.trimIndent(),
        )
        v73.close()

        val v74 = helper.runMigrationsAndValidate(TEST_DB_NAME, 74, true, MIGRATION_73_74)

        v74.query("SELECT chosenGenres, genresUpdatedAt, subjects, tags FROM publications").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertTrue(cursor.isNull(0))
            assertTrue(cursor.isNull(1))
            assertEquals("Fantasy", cursor.getString(2))
            assertEquals("Lu", cursor.getString(3))
        }
        v74.close()
    }

    /** Les couvertures existantes viennent du livre : aucune n'est marquée comme choisie. */
    @Test
    fun migration_74_vers_75_ajoute_couverture_choisie() {
        val v74 = helper.createDatabase(TEST_DB_NAME, 74)
        v74.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion, tags, coverUri)
            VALUES ('book-1', 'Titre', 'Auteur', 'EPUB', 'content://fake/1', 'hash-1', 100, 1, 0, 0, '', 0, 0, 0, 0, 0, 'PAGED', 0, 0, 0, '', '/covers/1.jpg')
            """.trimIndent(),
        )
        v74.close()

        val v75 = helper.runMigrationsAndValidate(TEST_DB_NAME, 75, true, MIGRATION_74_75)

        v75.query("SELECT hasChosenCover, coverUri FROM publications").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
            assertEquals("/covers/1.jpg", cursor.getString(1))
        }
        v75.close()
    }

    /** Les métadonnées en ligne restent coupées après la mise à jour : aucun envoi sans accord (ADR-010). */
    @Test
    fun migration_76_vers_77_ajoute_metadonnees_en_ligne_coupees() {
        val v76 = helper.createDatabase(TEST_DB_NAME, 76)
        insertMinimalPreferences(v76)
        v76.close()

        val v77 = helper.runMigrationsAndValidate(TEST_DB_NAME, 77, true, MIGRATION_76_77)

        v77.query("SELECT onlineMetadataEnabled FROM user_preferences WHERE id = 0").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        v77.close()
    }

    /** Un livre déjà importé garde son sens de lecture : aucun ne se retourne à la mise à jour. */
    @Test
    fun migration_77_vers_78_ajoute_sens_de_lecture() {
        val v77 = helper.createDatabase(TEST_DB_NAME, 77)
        v77.execSQL(
            """
            INSERT INTO publications (id, title, authors, format, fileUri, fileHash, fileSize, chapterCount, isFavorite, isPinned, subjects, isDrmProtected, importDate, locatorAnchorVersion, searchIndexVersion, cropsPdfMargins, pdfLayout, showsPdfSpreads, seriesManualOverride, seriesDerivedVersion, tags, hasChosenCover)
            VALUES ('book-1', 'Titre', 'Auteur', 'PDF', 'content://fake/1', 'hash-1', 100, 1, 0, 0, '', 0, 0, 0, 0, 0, 'PAGED', 1, 0, 0, '', 0)
            """.trimIndent(),
        )
        v77.close()

        val v78 = helper.runMigrationsAndValidate(TEST_DB_NAME, 78, true, MIGRATION_77_78)

        v78.query("SELECT readsRightToLeft, showsPdfSpreads FROM publications").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
            assertEquals(1, cursor.getInt(1))
        }
        v78.close()
    }

    /** Le carnet naît vide, et un mot y survit à la suppression de son livre. */
    @Test
    fun migration_78_vers_79_ajoute_carnet_de_vocabulaire() {
        helper.createDatabase(TEST_DB_NAME, 78).close()

        val v79 = helper.runMigrationsAndValidate(TEST_DB_NAME, 79, true, MIGRATION_78_79)

        v79.execSQL("INSERT INTO vocabulary_words (headword, definition, publicationId, lookedUpAt) VALUES ('phare', 'Tour', 'livre-absent', 1)")
        v79.query("SELECT headword, sentence FROM vocabulary_words").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("phare", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
        v79.close()
    }

    /** Un mot retenu avant les révisions est gardé, à réviser dès maintenant. */
    @Test
    fun migration_79_vers_80_ajoute_revision_du_vocabulaire() {
        val v79 = helper.createDatabase(TEST_DB_NAME, 79)
        v79.execSQL("INSERT INTO vocabulary_words (headword, definition, lookedUpAt) VALUES ('phare', 'Tour', 1)")
        v79.close()

        val v80 = helper.runMigrationsAndValidate(TEST_DB_NAME, 80, true, MIGRATION_79_80)

        v80.query("SELECT definition, reviewStreak, nextReviewAt FROM vocabulary_words WHERE headword = 'phare'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Tour", cursor.getString(0))
            assertEquals(0, cursor.getInt(1))
            assertEquals(0L, cursor.getLong(2))
        }
        v80.close()
    }

    /** Les tables du dossier surveillé naissent vides : rien n'est surveillé sans choix du lecteur. */
    @Test
    fun migration_75_vers_76_ajoute_dossier_surveille() {
        helper.createDatabase(TEST_DB_NAME, 75).close()

        val v76 = helper.runMigrationsAndValidate(TEST_DB_NAME, 76, true, MIGRATION_75_76)

        v76.query("SELECT COUNT(*) FROM watched_folder").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        v76.execSQL("INSERT INTO watched_folder_documents (uri, size, lastModified) VALUES ('content://tree/a.epub', 10, 1)")
        v76.query("SELECT size FROM watched_folder_documents").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(10, cursor.getInt(0))
        }
        v76.close()
    }

    /**
     * Ligne de préférences valide pour le schéma de [db] : chaque colonne obligatoire sans défaut
     * reçoit une valeur neutre. Une liste écrite à la main se périme à chaque colonne ajoutée.
     */
    private fun insertMinimalPreferences(db: SupportSQLiteDatabase) {
        val required = mutableListOf<Pair<String, String>>()
        db.query("PRAGMA table_info(user_preferences)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            val type = cursor.getColumnIndexOrThrow("type")
            val notNull = cursor.getColumnIndexOrThrow("notnull")
            val default = cursor.getColumnIndexOrThrow("dflt_value")
            while (cursor.moveToNext()) {
                if (cursor.getInt(notNull) == 1 && cursor.isNull(default)) {
                    required += cursor.getString(name) to cursor.getString(type)
                }
            }
        }
        val values = required.map { (column, type) ->
            when {
                column == "id" -> "0"
                type.equals("TEXT", ignoreCase = true) -> "''"
                else -> "0"
            }
        }
        db.execSQL(
            "INSERT INTO user_preferences (${required.joinToString { it.first }}) VALUES (${values.joinToString()})",
        )
    }

    companion object {
        private const val TEST_DB_NAME = "migration-test"
    }
}
