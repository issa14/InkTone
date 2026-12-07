package com.inktone.feature.reader

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.designsystem.R as DesignR
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

// Libellé du bouton de narration lu dans les ressources : le test suit la langue du téléphone.
private val listenLabel: String
    get() = InstrumentationRegistry.getInstrumentation().targetContext.getString(DesignR.string.common_listen)

/**
 * Tâche 3b.7, test 4 — chaque action du panneau émet son intent, aucune n'a de callback
 * vide : les cinq icônes de la rangée, puis les entrées du menu « Plus » (minuteur, voix,
 * mode). La Luminosité est dans le panneau Apparence (audit UI P1-6), la recherche dans
 * la barre du haut ; la navigation par chapitre passe par le Sommaire ou la pilule de
 * narration.
 */
class UnifiedControlPanelTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun toutes_les_actions_du_panneau_emettent_leur_intent() {
        val clicked = mutableSetOf<String>()

        composeTestRule.setContent {
            UnifiedControlPanel(
                isPlaying = false,
                sleepTimerActive = false,
                readingMode = ReadingMode.PAGED,
                onPlayPause = { clicked += "PlayPause" },
                onSleepTimerClick = { clicked += "Minuteur" },
                onBookmarksClick = { clicked += "Marque-pages" },
                onTocClick = { clicked += "Sommaire" },
                onAaClick = { clicked += "Apparence" },
                onTtsClick = { clicked += "Haut-parleur" },
                onReadingModeClick = { clicked += "Mode" },
            )
        }

        for (action in listOf(text(R.string.reader_contents), text(R.string.reader_bookmarks), listenLabel, text(R.string.reader_appearance))) {
            composeTestRule.onNodeWithContentDescription(action).performClick()
        }
        // Chaque entrée du menu le referme : on le rouvre avant chacune.
        for (entry in listOf(R.string.reader_sleep_timer, R.string.reader_voice_and_speed, R.string.reader_switch_to_scroll).map(::text)) {
            composeTestRule.onNodeWithContentDescription(text(R.string.reader_more_options)).performClick()
            composeTestRule.onNodeWithText(entry).performClick()
        }

        assertEquals(
            setOf("Sommaire", "Marque-pages", "PlayPause", "Apparence", "Minuteur", "Haut-parleur", "Mode"),
            clicked,
        )
    }

    @Test
    fun un_minuteur_arme_reste_signale_sur_le_bouton_plus() {
        composeTestRule.setContent {
            UnifiedControlPanel(
                isPlaying = false,
                sleepTimerActive = true,
                onPlayPause = {},
                onSleepTimerClick = {},
                onBookmarksClick = {},
                onTocClick = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.reader_more_options_timer_on)).performClick()
        composeTestRule.onNodeWithText(text(R.string.reader_sleep_timer_on)).assertExists()
    }

    @Test
    fun ni_navigation_chapitre_ni_luminosite_dans_le_panneau() {
        composeTestRule.setContent {
            UnifiedControlPanel(
                isPlaying = false,
                sleepTimerActive = false,
                onPlayPause = {},
                onSleepTimerClick = {},
                onBookmarksClick = {},
                onTocClick = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.appearance_brightness)).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_previous_chapter)).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(text(DesignR.string.common_next_chapter)).assertDoesNotExist()
    }

    /** Audit UI P0-8 : TalkBack annonce les icônes du panneau comme des boutons. */
    @Test
    fun les_actions_secondaires_sont_annoncees_comme_boutons() {
        composeTestRule.setContent {
            UnifiedControlPanel(
                isPlaying = false,
                sleepTimerActive = false,
                onPlayPause = {},
                onSleepTimerClick = {},
                onBookmarksClick = {},
                onTocClick = {},
            )
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.reader_bookmarks))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }
}
