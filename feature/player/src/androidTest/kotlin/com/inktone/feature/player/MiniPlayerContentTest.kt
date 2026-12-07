package com.inktone.feature.player

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.designsystem.R as DesignR
import com.inktone.domain.service.PlaybackSessionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Libellés du bouton de narration lus dans les ressources : le test suit la langue du téléphone.
private val listenLabel: String
    get() = InstrumentationRegistry.getInstrumentation().targetContext.getString(DesignR.string.common_listen)
private val pauseLabel: String
    get() = InstrumentationRegistry.getInstrumentation().targetContext.getString(DesignR.string.common_pause)
private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

/**
 * Comportement du mini-lecteur (P2). Il remplace `PlayerAccessibilityTest`,
 * qui testait un écran jamais atteignable (`PlayerScreen` n'était référencé
 * par aucune route).
 */
class MiniPlayerContentTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val playing = MiniPlayerUiState(
        sessionState = PlaybackSessionState.PLAYING,
        isPlaying = true,
        title = "Les Misérables",
        author = "Victor Hugo",
        publicationId = "pub-1",
    )

    @Test
    fun affiche_le_livre_narre_et_ses_commandes_pendant_la_lecture() {
        composeTestRule.setContent {
            MaterialTheme { MiniPlayerContent(state = playing, onIntent = {}, onOpenReader = {}) }
        }

        composeTestRule.onNodeWithText("Les Misérables").assertIsDisplayed()
        composeTestRule.onNodeWithText("Victor Hugo").assertIsDisplayed()
        // Toutes les commandes portent une description accessible.
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_previous_sentence)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(pauseLabel).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_next_sentence)).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_stop_narration)).assertIsDisplayed()
    }

    @Test
    fun reste_affiche_en_pause_avec_le_bouton_de_reprise() {
        // La pause est l'état où la barre est la plus utile : la masquer
        // priverait du seul moyen de reprendre sans rouvrir le Lecteur.
        composeTestRule.setContent {
            MaterialTheme {
                MiniPlayerContent(
                    state = playing.copy(sessionState = PlaybackSessionState.PAUSED, isPlaying = false),
                    onIntent = {},
                    onOpenReader = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(listenLabel).assertIsDisplayed()
    }

    @Test
    fun ramene_au_livre_reellement_narre_et_non_au_dernier_ouvert() {
        var opened: String? = null
        composeTestRule.setContent {
            MaterialTheme {
                MiniPlayerContent(state = playing, onIntent = {}, onOpenReader = { opened = it })
            }
        }

        // Le texte lui-même, pas la rangée qui le fusionne : au centre de la rangée,
        // sur un écran étroit, se trouve le bouton « Phrase précédente ».
        composeTestRule.onNodeWithText("Les Misérables", useUnmergedTree = true).performClick()
        assertEquals("pub-1", opened)
    }

    @Test
    fun emet_les_commandes_de_session_attendues() {
        val intents = mutableListOf<MiniPlayerIntent>()
        composeTestRule.setContent {
            MaterialTheme {
                MiniPlayerContent(state = playing, onIntent = { intents += it }, onOpenReader = {})
            }
        }

        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_previous_sentence)).performClick()
        composeTestRule.onNodeWithContentDescription(pauseLabel).performClick()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_next_sentence)).performClick()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_stop_narration)).performClick()

        assertEquals(
            listOf(
                MiniPlayerIntent.PreviousSentence,
                MiniPlayerIntent.PlayPause,
                MiniPlayerIntent.NextSentence,
                MiniPlayerIntent.Stop,
            ),
            intents,
        )
    }
}
