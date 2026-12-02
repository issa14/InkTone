package com.inktone.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.model.FixedPageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageSpreadsContentTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var page by mutableIntStateOf(0)
    private val reported = mutableListOf<Int>()
    private val rendered = mutableSetOf<Int>()

    private fun content(width: Dp, height: Dp) {
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(width, height).testTag(TAG)) {
                FixedPageContent(
                    pageCount = 9,
                    currentPageIndex = page,
                    onPageIndexChanged = { reported += it; page = it },
                    onPageOffsetChanged = {},
                    pageSize = { FixedPageSize(100, 141) },
                    renderRegion = { index, region, _ -> if (region.pageWidthPx > 50) rendered += index; true },
                    pageColors = { PdfPageColors(filter = null, paper = Color.White, ink = Color.Black) },
                    reduceMotion = true,
                    isRenderReady = true,
                    spreads = true,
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
    fun en_paysage_la_couverture_est_seule_puis_les_pages_vont_deux_a_deux() {
        content(600.dp, 300.dp)
        composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        settle()
        assertEquals(listOf(1), reported)
        assertTrue("les deux pages de la planche sont rendues : $rendered", rendered.containsAll(listOf(1, 2)))
        composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        settle()
        assertEquals(listOf(1, 3), reported)
    }

    @Test
    fun la_page_de_droite_imposee_n_est_pas_renvoyee_au_lecteur() {
        content(600.dp, 300.dp)
        composeTestRule.runOnUiThread { page = 4 }
        settle()
        assertTrue("planche 3-4 rendue : $rendered", 4 in rendered && 3 in rendered)
        assertTrue("rien renvoyé : $reported", reported.isEmpty())
    }

    @Test
    fun en_portrait_une_page_a_la_fois() {
        content(300.dp, 600.dp)
        composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        settle()
        composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        settle()
        assertEquals(listOf(1, 2), reported)
    }

    private companion object {
        const val TAG = "planches"
    }
}
