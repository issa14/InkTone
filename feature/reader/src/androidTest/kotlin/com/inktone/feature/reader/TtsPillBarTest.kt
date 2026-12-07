package com.inktone.feature.reader

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.designsystem.R as DesignR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

// Libellés du bouton de narration lus dans les ressources : le test suit la langue du téléphone.
private val listenLabel: String
    get() = InstrumentationRegistry.getInstrumentation().targetContext.getString(DesignR.string.common_listen)
private val pauseLabel: String
    get() = InstrumentationRegistry.getInstrumentation().targetContext.getString(DesignR.string.common_pause)

/**
 * Tâche 3e.4 — les 5 contrôles de la barre pilule (palier A) émettent
 * chacun leur intent (aucun callback vide), les contrôles de chapitre
 * sont désactivés aux extrémités du livre plutôt que masqués (palier A),
 * le bouton replié met en pause (palier B, révisé au tour utilisateur), et le
 * balayage vers le bas émet exactement l'intent décidé — une pause, pas
 * un arrêt réel (palier C, voir KDoc de TtsPillBarCollapsed).
 */
class TtsPillBarTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun les_cinq_controles_emettent_leur_intent() {
        val clicked = mutableSetOf<String>()

        composeTestRule.setContent {
            TtsPillBar(
                isPlaying = false,
                isAudioActive = false,
                hasPreviousChapter = true,
                hasNextChapter = true,
                onPreviousChapter = { clicked += "ChapitrePrecedent" },
                onPreviousSentence = { clicked += "PhrasePrecedente" },
                onPlayPause = { clicked += "PlayPause" },
                onNextSentence = { clicked += "PhraseSuivante" },
                onNextChapter = { clicked += "ChapitreSuivant" },
                onSwipeDown = { clicked += "SwipeDown" },
            )
        }

        val expectedActions = listOf(
            text(DesignR.string.common_previous_chapter), text(DesignR.string.common_previous_sentence), listenLabel,
            text(DesignR.string.common_next_sentence), text(DesignR.string.common_next_chapter),
        )
        for (action in expectedActions) {
            composeTestRule.onNodeWithContentDescription(action).performClick()
        }

        val expectedIntents = setOf(
            "ChapitrePrecedent", "PhrasePrecedente", "PlayPause", "PhraseSuivante", "ChapitreSuivant",
        )
        assertEquals(expectedIntents, clicked)
    }

    @Test
    fun le_bouton_central_reflete_l_etat_de_lecture() {
        composeTestRule.setContent {
            TtsPillBar(
                isPlaying = true,
                isAudioActive = true,
                hasPreviousChapter = true,
                hasNextChapter = true,
                onPreviousChapter = {},
                onPreviousSentence = {},
                onPlayPause = {},
                onNextSentence = {},
                onNextChapter = {},
                onSwipeDown = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(pauseLabel).assertExists()
        composeTestRule.onNodeWithContentDescription(listenLabel).assertDoesNotExist()
    }

    @Test
    fun les_controles_de_chapitre_sont_desactives_mais_presents_aux_extremites() {
        val clicked = mutableSetOf<String>()

        composeTestRule.setContent {
            TtsPillBar(
                isPlaying = false,
                isAudioActive = false,
                hasPreviousChapter = false,
                hasNextChapter = false,
                onPreviousChapter = { clicked += "ChapitrePrecedent" },
                onPreviousSentence = {},
                onPlayPause = {},
                onNextSentence = {},
                onNextChapter = { clicked += "ChapitreSuivant" },
                onSwipeDown = {},
            )
        }

        // Présents (pas masqués) mais désactivés : un clic ne déclenche rien.
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_previous_chapter)).assertExists().assertIsNotEnabled()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_next_chapter)).assertExists().assertIsNotEnabled()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_previous_chapter)).performClick()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_next_chapter)).performClick()

        assertEquals(emptySet<String>(), clicked)
    }

    @Test
    fun le_balayage_vers_le_bas_sur_la_barre_deployee_emet_un_seul_intent() {
        var swipeCount = 0

        composeTestRule.setContent {
            TtsPillBar(
                isPlaying = true,
                isAudioActive = true,
                hasPreviousChapter = true,
                hasNextChapter = true,
                onPreviousChapter = {},
                onPreviousSentence = {},
                onPlayPause = {},
                onNextSentence = {},
                onNextChapter = {},
                onSwipeDown = { swipeCount++ },
            )
        }

        composeTestRule.onNodeWithTag("TtsPillBar").performTouchInput { swipeDown() }
        assertEquals(1, swipeCount)
    }

    @Test
    fun le_bouton_replie_met_en_pause() {
        var pauseCount = 0

        composeTestRule.setContent {
            TtsPillBarCollapsed(onPause = { pauseCount++ })
        }

        composeTestRule.onNodeWithContentDescription(pauseLabel).performClick()
        assertEquals(1, pauseCount)
    }

    @Test
    fun le_balayage_vers_le_bas_sur_le_bouton_replie_met_aussi_en_pause() {
        var pauseCount = 0

        composeTestRule.setContent {
            TtsPillBarCollapsed(onPause = { pauseCount++ })
        }

        // Le doigt dépasse le bouton (56 dp) : borné au bouton, le geste n'atteint pas 48 dp au-delà du seuil de glissement.
        composeTestRule.onNodeWithTag("TtsPillBarCollapsed").performTouchInput {
            swipeDown(startY = top, endY = bottom + 100.dp.toPx())
        }
        assertEquals(1, pauseCount)
    }
}
