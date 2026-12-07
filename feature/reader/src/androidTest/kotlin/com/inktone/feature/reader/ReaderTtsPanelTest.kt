package com.inktone.feature.reader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.R as UiR
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import java.util.Locale
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

// Libellé du bouton de narration lu dans les ressources : le test suit la langue du téléphone.
private val listenLabel: String
    get() = InstrumentationRegistry.getInstrumentation().targetContext.getString(DesignR.string.common_listen)

/**
 * 3d.6, test 3 — le bouton Stop du panneau Voix n'existe plus (retiré en
 * 3d.1 : `pausePlayback()` coupe déjà entièrement l'audio, aucune
 * différence de comportement possible avec Pause tant que
 * `ReaderViewModel` n'utilise pas `AudioPlaybackService`/Media3). Le test
 * constate son absence, pas son équivalence à Pause — exactement la
 * consigne du doc du lot 3d, tâche 3d.6.
 */
class ReaderTtsPanelTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val activeProfile = VoiceProfile(id = "vp-1", engine = TtsEngineId.SHERPA_ONNX, voice = "siwis", language = "fr-FR", speed = 1.6f)

    @Test
    fun aucun_bouton_arreter_dans_le_panneau_voix() {
        composeTestRule.setContent {
            ReaderTtsPanel(
                activeVoiceProfile = activeProfile,
                onSpeedChange = {},
                onOpenVoiceSettings = {},
                onOpenPronunciationRules = {},
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("Arrêter").assertDoesNotExist()
    }

    @Test
    fun le_curseur_de_vitesse_n_affiche_plus_la_valeur_decorative_1_0x() {
        composeTestRule.setContent {
            ReaderTtsPanel(
                activeVoiceProfile = activeProfile,
                onSpeedChange = {},
                onOpenVoiceSettings = {},
                onOpenPronunciationRules = {},
                onDismiss = {},
            )
        }

        // Antipattern d'origine : le curseur affichait 1.0x en dur, quel
        // que soit le profil actif. Le profil de ce test a speed=1.6f.
        composeTestRule.onNode(hasText("1.0", substring = true)).assertDoesNotExist()
        composeTestRule.onNode(hasText(text(R.string.reader_speed), substring = true)).assertIsDisplayed()
    }

    @Test
    fun le_nom_de_voix_affiche_suit_le_format_cible() {
        composeTestRule.setContent {
            ReaderTtsPanel(
                activeVoiceProfile = activeProfile,
                onSpeedChange = {},
                onOpenVoiceSettings = {},
                onOpenPronunciationRules = {},
                onDismiss = {},
            )
        }

        // Prénom seul, moteur et langue dessous : le suffixe « (FR) » doublait la langue.
        composeTestRule.onNodeWithText("Siwis").assertIsDisplayed()
        val locale = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration.locales[0]
        val french = Locale.FRENCH.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
        composeTestRule.onNodeWithText("${text(UiR.string.voice_type_natural)} · $french").assertIsDisplayed()
    }

    @Test
    fun le_lien_vers_les_reglages_remplace_le_choix_de_profils() {
        // Décision D74 : la voix se choisit dans les Réglages ; le panneau ne
        // liste plus des enregistrements de profil.
        var opened = false
        composeTestRule.setContent {
            ReaderTtsPanel(
                activeVoiceProfile = activeProfile,
                onSpeedChange = {},
                onOpenVoiceSettings = { opened = true },
                onOpenPronunciationRules = {},
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Siwis").performClick()
        org.junit.Assert.assertTrue(opened)
    }

    /** Audit UI P1-6 : la pilule et le panneau unifié portent déjà ces commandes. */
    @Test
    fun ni_lecture_ni_navigation_par_phrase_dans_le_panneau_voix() {
        composeTestRule.setContent {
            ReaderTtsPanel(
                activeVoiceProfile = activeProfile,
                onSpeedChange = {},
                onOpenVoiceSettings = {},
                onOpenPronunciationRules = {},
                onDismiss = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(listenLabel).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_previous_sentence)).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_next_sentence)).assertDoesNotExist()
    }
}
