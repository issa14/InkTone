package com.inktone.feature.library

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ScrollToTopOnNewQueryTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf("" to (0 until 300).toList())
    private lateinit var grid: LazyGridState

    private fun showGrid() = StateRestorationTester(composeTestRule).apply {
        setContent {
            val (query, books) = shown
            grid = rememberLazyGridState()
            ScrollToTopOnNewQuery(query) { grid.requestScrollToItem(0) }
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.height(400.dp), grid) {
                items(books, key = { it }) { Text("$it", Modifier.height(100.dp)) }
            }
        }
    }

    private fun scrollTo(index: Int) {
        composeTestRule.runOnIdle { runBlocking { grid.scrollToItem(index) } }
        composeTestRule.waitForIdle()
    }

    private fun firstVisible() = composeTestRule.runOnIdle { grid.firstVisibleItemIndex }

    @Test
    fun les_premiers_resultats_sont_visibles_depuis_le_milieu_de_la_bibliotheque() {
        showGrid()
        scrollTo(150)

        // Le livre affiché en tête reste parmi les résultats, loin derrière les premiers.
        composeTestRule.runOnIdle { shown = "a" to (0 until 300 step 2).toList() }

        assertEquals(0, firstVisible())
    }

    @Test
    fun la_position_reste_quand_la_requete_ne_change_pas() {
        val restoration = showGrid()
        composeTestRule.runOnIdle { shown = "a" to (0 until 300 step 2).toList() }
        scrollTo(60)

        composeTestRule.runOnIdle { shown = "a" to (0 until 300 step 2).toList().dropLast(1) }
        assertEquals(60, firstVisible())

        restoration.emulateSavedInstanceStateRestore()
        assertEquals("au retour d'un livre", 60, firstVisible())
    }
}
