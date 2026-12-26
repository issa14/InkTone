package com.inktone.data.mapper

import com.inktone.domain.model.AccessibilityPresetBackup
import com.inktone.domain.model.AppTheme
import com.inktone.domain.model.DarkModePresetBackup
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.DictionaryChoice
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.infrastructure.database.entity.UserPreferencesEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Lot 22, tâche 12 — couleurs de surlignage récentes : un aller-retour
 * doit préserver l'ordre (la plus récente en tête), et une valeur CSV
 * corrompue ou d'une version future (nom d'enum inconnu) ne doit jamais
 * faire planter la restauration des préférences (constat 11).
 */
class UserPreferencesMapperTest {

    @Test
    fun `un aller-retour preserve l'ordre des couleurs recentes`() {
        val original = UserPreferences(
            recentAnnotationColors = listOf(AnnotationColor.BLUE, AnnotationColor.YELLOW),
        )

        val roundTripped = original.toEntity().toDomain()

        assertEquals(listOf(AnnotationColor.BLUE, AnnotationColor.YELLOW), roundTripped.recentAnnotationColors)
    }

    @Test
    fun `aucune couleur recente se traduit en liste vide`() {
        val roundTripped = UserPreferences().toEntity().toDomain()
        assertEquals(emptyList<AnnotationColor>(), roundTripped.recentAnnotationColors)
    }

    @Test
    fun `un nom d'enum inconnu est ignore plutot que de faire planter la lecture`() {
        val entity = UserPreferencesEntity(
            theme = "papier-clair", fontSize = 18, defaultTtsEngine = "SHERPA_ONNX",
            recentAnnotationColors = "YELLOW,VALEUR_FUTURE_INCONNUE,BLUE",
        )

        val domain = entity.toDomain()

        assertEquals(listOf(AnnotationColor.YELLOW, AnnotationColor.BLUE), domain.recentAnnotationColors)
    }

    /** Audit UX A11 : l'état d'avant un préréglage survit à l'enregistrement. */
    @Test
    fun `l'etat d'avant les prereglages fait l'aller-retour`() {
        val original = UserPreferences(
            darkModePresetBackup = DarkModePresetBackup("sepia_vintage", AppTheme.LIGHT),
            accessibilityPresetBackup = AccessibilityPresetBackup(
                fontSize = 21, theme = "sepia_vintage", fontFamily = FontFamily.SERIF,
                reduceMotion = false, readingRulerEnabled = false, libraryLayoutMode = "GRID_COMPACT",
            ),
        )

        assertEquals(original, original.toEntity().toDomain())
        assertEquals(UserPreferences(), UserPreferences().toEntity().toDomain())
    }

    @Test
    fun `les applications Definir et Demander a l'IA font l'aller-retour`() {
        val original = UserPreferences(
            dictionaryChoices = mapOf(
                ContentLanguage.FRENCH to DictionaryChoice("livio.pack.lang.fr_FR/.DictionaryTextSelected", inBook = false),
                ContentLanguage.ENGLISH to DictionaryChoice("livio.pack.lang.en_US/.DictionaryTextSelected", inBook = true),
                ContentLanguage("de") to DictionaryChoice(null, inBook = true),
            ),
            assistantApp = "com.anthropic.claude/.deeplink.DeepLinkActivity",
        )

        val roundTripped = original.toEntity().toDomain()

        assertEquals(original.dictionaryChoices, roundTripped.dictionaryChoices)
        assertEquals(original.assistantApp, roundTripped.assistantApp)
    }

    @Test
    fun `une entree de dictionnaire illisible est ignoree`() {
        val entity = UserPreferencesEntity(
            theme = "papier-clair", fontSize = 18, defaultTtsEngine = "SHERPA_ONNX",
            dictionaryApps = "fr=livio.pack.lang.fr_FR/.DictionaryTextSelected;??=x/y;en=;sans-egal",
        )

        assertEquals(
            mapOf(ContentLanguage.FRENCH to DictionaryChoice("livio.pack.lang.fr_FR/.DictionaryTextSelected", inBook = false)),
            entity.toDomain().dictionaryChoices,
        )
    }
}
