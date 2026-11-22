package com.inktone.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.inktone.core.designsystem.InkToneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class InkToneNavigationBarTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun chaque_onglet_est_annonce_par_son_libelle_et_l_onglet_actif_est_selectionne() {
        composeTestRule.setContent {
            MaterialTheme { InkToneNavigationBar(selected = TopLevelDestination.LIBRARY, onSelect = {}) }
        }

        TopLevelDestination.entries.forEach { tab ->
            val node = composeTestRule.onNodeWithText(tab.label)
            if (tab == TopLevelDestination.LIBRARY) node.assertIsSelected() else node.assertIsNotSelected()
        }
    }

    @Test
    fun toucher_un_onglet_transmet_sa_destination() {
        var selected: TopLevelDestination? = null
        composeTestRule.setContent {
            var current by remember { mutableStateOf(TopLevelDestination.LIBRARY) }
            MaterialTheme {
                InkToneNavigationBar(selected = current, onSelect = { current = it; selected = it })
            }
        }

        composeTestRule.onNodeWithText("Stats").performClick()

        assertEquals(TopLevelDestination.STATISTICS, selected)
        composeTestRule.onNodeWithText("Stats").assertIsSelected()
    }

    @Test
    fun aucun_libelle_n_est_tronque_a_la_police_systeme_maximale() {
        composeTestRule.setContent {
            val density = LocalDensity.current
            // 2,0 : échelle maximale d'Android 14.
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                // Typographie réelle de l'app : la largeur des libellés en dépend.
                InkToneTheme(useDynamicColor = false) {
                    InkToneNavigationBar(selected = TopLevelDestination.READING, onSelect = {})
                }
            }
        }

        TopLevelDestination.entries.forEach { tab ->
            val layouts = mutableListOf<TextLayoutResult>()
            composeTestRule.onNodeWithText(tab.label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            // Un mot plus large que l'onglet passe à la ligne en son milieu, et
            // `maxLines = 1` n'en garde que le début (« Lectur »).
            assertFalse(tab.label, layouts.single().multiParagraph.didExceedMaxLines)
        }
    }
}
