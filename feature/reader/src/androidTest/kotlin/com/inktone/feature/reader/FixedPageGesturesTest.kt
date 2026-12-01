package com.inktone.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.model.RenderedPage
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FixedPageGesturesTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var page by mutableIntStateOf(0)
    private var taps by mutableIntStateOf(0)
    private var offset by mutableStateOf<Float?>(null)
    private val detailWidths = mutableListOf<Int>()
    private val turns = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    private fun rendered(width: Int) = RenderedPage(width, width, IntArray(width * width) { -1 })

    private fun content() {
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(300.dp).testTag(TAG)) {
                FixedPageContent(
                    pageCount = 3,
                    currentPageIndex = page,
                    onPageIndexChanged = { page = it },
                    onPageOffsetChanged = { offset = it },
                    renderPage = { _, width -> rendered(width) },
                    renderDetail = { _, width -> detailWidths += width; rendered(width) },
                    pageColors = { PdfPageColors(filter = null, paper = Color.White, ink = Color.Black) },
                    reduceMotion = true,
                    isRenderReady = true,
                    onTap = { taps++ },
                    pageTurnRequests = turns,
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun settle() {
        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.waitForIdle()
    }

    @Test
    fun un_swipe_sans_zoom_change_de_page() {
        content()
        composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        settle()
        assertEquals(1, page)
        assertEquals(0, taps)
    }

    @Test
    fun un_appui_simple_remonte_un_double_appui_non() {
        content()
        composeTestRule.onNodeWithTag(TAG).performTouchInput { click() }
        settle()
        assertEquals(1, taps)
        composeTestRule.onNodeWithTag(TAG).performTouchInput { doubleClick() }
        settle()
        assertEquals(1, taps)
    }

    @Test
    fun page_zoomee_le_glissement_la_deplace_sans_changer_de_page() {
        content()
        val node = composeTestRule.onNodeWithTag(TAG)
        node.performTouchInput { doubleClick() }
        settle()
        assertTrue("le zoom demande un rendu HD", detailWidths.isNotEmpty())
        node.performTouchInput { down(center); moveBy(Offset(-viewConfiguration.touchSlop - 5f, 0f)); moveBy(Offset(-150f, 0f)); up() }
        settle()
        assertEquals(0, page)
    }

    @Test
    fun glisser_vers_le_haut_fait_progresser_dans_la_page() {
        content()
        val node = composeTestRule.onNodeWithTag(TAG)
        node.performTouchInput { doubleClick() }
        settle()
        val before = checkNotNull(offset)
        node.performTouchInput { down(center); moveBy(Offset(0f, -viewConfiguration.touchSlop - 5f)); moveBy(Offset(0f, -60f)); up() }
        settle()
        assertTrue("${offset} doit depasser $before", checkNotNull(offset) > before)
    }

    @Test
    fun un_pincement_zoome_et_ne_compte_pas_comme_un_appui() {
        content()
        composeTestRule.onNodeWithTag(TAG).performTouchInput {
            pinch(center - Offset(20f, 0f), center - Offset(200f, 0f), center + Offset(20f, 0f), center + Offset(200f, 0f))
        }
        settle()
        assertTrue(detailWidths.isNotEmpty())
        assertEquals(0, taps)
        assertEquals(0, page)
    }

    @Test
    fun une_touche_de_volume_tourne_la_page() {
        content()
        composeTestRule.runOnUiThread { turns.tryEmit(1) }
        settle()
        assertEquals(1, page)
        composeTestRule.runOnUiThread { turns.tryEmit(-1) }
        settle()
        assertEquals(0, page)
    }

    private companion object {
        const val TAG = "page"
    }
}
