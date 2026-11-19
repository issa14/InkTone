package com.inktone.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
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
}
