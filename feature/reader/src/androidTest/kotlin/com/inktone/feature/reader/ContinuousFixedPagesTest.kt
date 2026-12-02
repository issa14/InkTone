package com.inktone.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.model.FixedPageSize
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pages carrées dans un viewport carré : une page et un intervalle par écran. */
@RunWith(AndroidJUnit4::class)
class ContinuousFixedPagesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var page by mutableIntStateOf(0)
    private val reported = mutableListOf<Int>()
    private val offsets = mutableListOf<Float>()
    private val renderedWidths = mutableListOf<Int>()
    private val turns = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    private fun content() {
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(300.dp).testTag(TAG)) {
                FixedPageContent(
                    pageCount = 20,
                    currentPageIndex = page,
                    onPageIndexChanged = { reported += it; page = it },
                    onPageOffsetChanged = { offsets += it },
                    pageSize = { FixedPageSize(100, 100) },
                    renderRegion = { _, region, _ -> renderedWidths += region.pageWidthPx; true },
                    pageColors = { PdfPageColors(filter = null, paper = Color.White, ink = Color.Black) },
                    reduceMotion = true,
                    isRenderReady = true,
                    continuous = true,
                    pageTurnRequests = turns,
                )
            }
        }
        settle()
    }

    private fun settle() {
        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.waitForIdle()
    }

    @Test
    fun le_defilement_vertical_traverse_les_pages_et_les_remonte() {
        content()
        repeat(3) { composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeUp() } }
        settle()
        assertTrue("page atteinte : $reported", page >= 2)
        assertEquals("pages remontées dans l'ordre", reported.sorted(), reported)
        assertTrue(offsets.isNotEmpty())
    }

    @Test
    fun un_glissement_horizontal_ne_change_pas_de_page() {
        content()
        composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        settle()
        assertEquals(0, page)
    }

    @Test
    fun le_zoom_rend_la_partie_visible_nette_et_survit_au_defilement() {
        content()
        val base = renderedWidths.distinct().single()
        composeTestRule.onNodeWithTag(TAG).performTouchInput { doubleClick() }
        settle()
        assertTrue(renderedWidths.any { it > base })
        renderedWidths.clear()
        repeat(4) { composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeUp() } }
        settle()
        assertTrue("la page suivante est rendue zoomée : $renderedWidths", renderedWidths.any { it > base })
    }

    @Test
    fun une_touche_de_volume_avance_presque_d_un_ecran() {
        content()
        // 90 % d'écran : le tiers haut, où l'on lit, passe sur la page suivante.
        composeTestRule.runOnUiThread { turns.tryEmit(1) }
        settle()
        assertEquals(1, page)
        composeTestRule.runOnUiThread { turns.tryEmit(-1) }
        settle()
        assertEquals(0, page)
    }

    @Test
    fun aller_a_une_page_y_conduit() {
        content()
        composeTestRule.runOnUiThread { page = 12 }
        settle()
        assertEquals(12, page)
        assertTrue("la page imposée n'est pas renvoyée au Lecteur : $reported", reported.isEmpty())
    }

    private companion object {
        const val TAG = "document"
    }
}
