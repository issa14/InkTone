package com.inktone.feature.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.domain.model.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

/**
 * 3d.6, tests 5 et 6 — panneau TT reconstruit (3d.2) : plus de cartes de
 * thème (redondantes depuis la bascule cyclique du lot 3b), curseurs
 * continus (pas de paliers), aperçu du texte réellement en cours de
 * lecture.
 */
class ReaderSettingsPanelTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun plus_de_cartes_de_theme_dans_le_panneau_tt() {
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Extrait du chapitre en cours de lecture.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
            isTextJustified = false,
            keepScreenOn = false,
            autoScrollSpeed = 0,
            reduceMotion = false,
            isScrollMode = true,
            onMarginStepChange = {},
            onTextJustifiedChange = {},
            onKeepScreenOnChange = {},
            onAutoScrollSpeedChange = {},
            onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Clair").assertDoesNotExist()
        composeTestRule.onNodeWithText("Sombre").assertDoesNotExist()
        composeTestRule.onNodeWithText("Sépia").assertDoesNotExist()
    }

    @Test
    fun l_apercu_affiche_le_texte_reellement_en_cours_de_lecture() {
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Il était une fois, dans un royaume lointain.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
            isTextJustified = false,
            keepScreenOn = false,
            autoScrollSpeed = 0,
            reduceMotion = false,
            isScrollMode = true,
            onMarginStepChange = {},
            onTextJustifiedChange = {},
            onKeepScreenOnChange = {},
            onAutoScrollSpeedChange = {},
            onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Il était une fois, dans un royaume lointain.").assertIsDisplayed()
    }

    @Test
    fun les_deux_curseurs_sont_continus_sans_paliers() {
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Aperçu.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
            isTextJustified = false,
            keepScreenOn = false,
            autoScrollSpeed = 0,
            reduceMotion = false,
            isScrollMode = true,
            onMarginStepChange = {},
            onTextJustifiedChange = {},
            onKeepScreenOnChange = {},
            onAutoScrollSpeedChange = {},
            onDismiss = {},
            )
        }

        // Vérifie directement via le SemanticsProperties.ProgressBarRangeInfo
        // (steps) plutôt que de deviner un texte : steps = 0 signifie
        // "aucun palier", exactement ce que 3d.2 exige (avant : steps = 19).
        val nodes = composeTestRule.onAllNodes(SemanticsMatcher("has ProgressBarRangeInfo") { node ->
            node.config.contains(SemanticsProperties.ProgressBarRangeInfo)
        })
        nodes.fetchSemanticsNodes().forEach { node ->
            val rangeInfo = node.config[SemanticsProperties.ProgressBarRangeInfo]
            assertEquals("curseur continu attendu (steps=0)", 0, rangeInfo.steps)
        }
    }

    // ───── Lot 21, tâche 9 — auto-scroll visuel ─────

    @Test
    fun le_panneau_propose_les_crans_de_vitesse_d_auto_scroll() {
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Aperçu.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
                isTextJustified = false,
                keepScreenOn = false,
                autoScrollSpeed = 2,
                reduceMotion = false,
                isScrollMode = true,
                onMarginStepChange = {},
                onTextJustifiedChange = {},
                onKeepScreenOnChange = {},
                onAutoScrollSpeedChange = {},
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText(text(R.string.appearance_auto_scroll)).assertExists()
        // Valeur courante (autoScrollSpeed = 2 → « Moyenne ») affichée.
        composeTestRule.onNodeWithText(text(R.string.appearance_auto_scroll_medium)).assertExists()
        // Les autres options sont derrière le menu déroulant : on l'ouvre.
        // Le panneau défile ; le menu est en bas, hors de la zone visible.
        composeTestRule.onNodeWithText(text(R.string.appearance_auto_scroll)).performScrollTo().performClick()
        composeTestRule.onNodeWithText(text(R.string.appearance_auto_scroll_off)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.appearance_auto_scroll_slow)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.appearance_auto_scroll_fast)).assertExists()
    }

    // ───── Correctif Lot 21 — sélecteur de police, jusqu'ici inatteignable
    // (aucune UI ne dispatchait SettingsIntent.SetFontFamily) ─────

    @Test
    fun le_panneau_propose_un_selecteur_de_police() {
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Aperçu.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
                isTextJustified = false,
                keepScreenOn = false,
                currentFontFamily = FontFamily.DEFAULT,
                autoScrollSpeed = 0,
                reduceMotion = false,
                isScrollMode = true,
                onMarginStepChange = {},
                onTextJustifiedChange = {},
                onKeepScreenOnChange = {},
                onAutoScrollSpeedChange = {},
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText(text(R.string.appearance_font)).assertExists()
        // Valeur courante (DEFAULT → « Selon le thème ») affichée.
        composeTestRule.onNodeWithText(text(R.string.appearance_font_theme)).assertExists()
        // Les autres options sont derrière le menu déroulant : on l'ouvre.
        composeTestRule.onNodeWithText(text(R.string.appearance_font)).performScrollTo().performClick()
        composeTestRule.onNodeWithText(text(R.string.appearance_font_serif)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.appearance_font_sans)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.appearance_font_dyslexic)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.appearance_font_source_serif)).assertExists()
    }

    @Test
    fun choisir_une_police_declenche_le_callback() {
        var chosen: FontFamily? = null
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Aperçu.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
                isTextJustified = false,
                keepScreenOn = false,
                currentFontFamily = FontFamily.DEFAULT,
                autoScrollSpeed = 0,
                reduceMotion = false,
                isScrollMode = true,
                onMarginStepChange = {},
                onTextJustifiedChange = {},
                onKeepScreenOnChange = {},
                onAutoScrollSpeedChange = {},
                onFontFamilyChange = { chosen = it },
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText(text(R.string.appearance_font)).performScrollTo().performClick()
        composeTestRule.onNodeWithText(text(R.string.appearance_font_source_serif)).performClick()
        assertEquals(FontFamily.SOURCE_SERIF, chosen)
    }

    /**
     * Audit UX A8 : la taille et le thème réglés dans le Lecteur créaient une
     * surcharge du livre invisible et irréversible. L'interrupteur la rend
     * explicite et réversible.
     */
    @Test
    fun l_interrupteur_pour_ce_livre_uniquement_declenche_le_callback() {
        var bookSpecific: Boolean? = null
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Extrait.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
                isTextJustified = false,
                keepScreenOn = false,
                autoScrollSpeed = 0,
                reduceMotion = false,
                isScrollMode = true,
                onMarginStepChange = {},
                onTextJustifiedChange = {},
                onKeepScreenOnChange = {},
                onAutoScrollSpeedChange = {},
                isBookSpecific = false,
                onBookSpecificChange = { bookSpecific = it },
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText(text(R.string.appearance_book_specific_supporting)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.appearance_book_specific)).performClick()

        assertEquals(true, bookSpecific)
    }

    /** Audit UI P1-6 : la luminosité quitte le HUD pour ce panneau ; « Auto » rend la main au système. */
    @Test
    fun la_luminosite_se_regle_dans_le_panneau_et_auto_rend_la_main_au_systeme() {
        var brightness: Float? = 0.4f
        composeTestRule.setContent {
            ReaderSettingsPanel(
                currentFontSize = 18,
                currentLineHeightMultiplier = 1.4f,
                previewText = "Extrait du chapitre en cours de lecture.",
                previewTextColor = Color.Black,
                previewBackgroundColor = Color.White,
                onFontSizeChange = {},
                onLineHeightChange = {},
                currentMarginStep = 1,
                isTextJustified = false,
                keepScreenOn = false,
                autoScrollSpeed = 0,
                reduceMotion = false,
                isScrollMode = true,
                onMarginStepChange = {},
                onTextJustifiedChange = {},
                onKeepScreenOnChange = {},
                onAutoScrollSpeedChange = {},
                brightness = brightness,
                onBrightnessChange = { brightness = it },
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.appearance_brightness)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(text(R.string.brightness_system)).performClick()
        // L'écriture en base attend la fin du geste (BRIGHTNESS_PERSIST_DELAY_MS).
        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.waitForIdle()
        assertEquals(null, brightness)
    }
}
