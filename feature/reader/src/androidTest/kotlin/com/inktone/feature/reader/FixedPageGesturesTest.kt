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
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.model.FixedPageSize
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
    private var isReady by mutableStateOf(true)
    private var taps by mutableIntStateOf(0)
    private var offset by mutableStateOf<Float?>(null)
    private val renderedWidths = mutableListOf<Int>()
    private val turns = MutableSharedFlow<Int>(extraBufferCapacity = 8)

    private fun content() {
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(300.dp).testTag(TAG)) {
                FixedPageContent(
                    pageCount = 3,
                    currentPageIndex = page,
                    onPageIndexChanged = { page = it },
                    onPageOffsetChanged = { offset = it },
                    pageSize = { FixedPageSize(100, 100) },
                    renderRegion = { _, region, target ->
                        renderedWidths += region.pageWidthPx
                        repeat(region.byteCount / 4) { target.put(RED) }
                        true
                    },
                    pageColors = { PdfPageColors(filter = null, paper = Color.White, ink = Color.Black) },
                    reduceMotion = true,
                    isRenderReady = isReady,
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
        assertTrue("le zoom demande un rendu HD", renderedWidths.distinct().size > 1)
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
        assertTrue(renderedWidths.distinct().size > 1)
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

    /** Cas réel : le document s'ouvre après la première composition. */
    @Test
    fun une_page_composee_avant_l_ouverture_du_document_reste_zoomable() {
        isReady = false
        content()
        composeTestRule.runOnUiThread { isReady = true }
        settle()
        assertEquals("la page entiere est rendue", 1, renderedWidths.distinct().size)
        composeTestRule.onNodeWithTag(TAG).performTouchInput { doubleClick() }
        settle()
        assertTrue("le zoom demande un rendu HD", renderedWidths.distinct().size > 1)
    }

    @Test
    fun la_page_rendue_puis_son_detail_sont_affiches() {
        isReady = false
        content()
        composeTestRule.runOnUiThread { isReady = true }
        settle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) { centerColor() == Color.Red }
        composeTestRule.onNodeWithTag(TAG).performTouchInput { doubleClick() }
        settle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) { centerColor() == Color.Red }
    }

    /** Page dont l'encre occupe le carré central (25 % à 75 %) : rognée, elle ne garde que lui, marge comprise. */
    @Test
    fun les_marges_rognees_ne_rendent_que_le_contenu() {
        val pageRegions = mutableListOf<com.inktone.domain.model.FixedPageRegion>()
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(300.dp).testTag(TAG)) {
                FixedPageContent(
                    pageCount = 3,
                    currentPageIndex = 0,
                    onPageIndexChanged = {},
                    onPageOffsetChanged = {},
                    pageSize = { FixedPageSize(100, 100) },
                    renderRegion = { _, region, target ->
                        if (region.pageWidthPx != 160) pageRegions += region
                        for (y in region.top until region.top + region.heightPx) {
                            for (x in region.left until region.left + region.widthPx) {
                                val inside = x * 4 in region.pageWidthPx until region.pageWidthPx * 3 &&
                                    y * 4 in region.pageHeightPx until region.pageHeightPx * 3
                                target.put(if (inside) RED else WHITE)
                            }
                        }
                        true
                    },
                    pageColors = { PdfPageColors(filter = null, paper = Color.White, ink = Color.Black) },
                    reduceMotion = true,
                    isRenderReady = true,
                    cropsMargins = true,
                )
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) { pageRegions.isNotEmpty() }
        val region = pageRegions.first()
        // Partie gardée : 54 % de la page (25 % à 75 %, plus 2 % de chaque côté), affichée à pleine largeur.
        assertEquals(0.54f, region.widthPx.toFloat() / region.pageWidthPx, 0.01f)
        assertEquals(0.23f, region.left.toFloat() / region.pageWidthPx, 0.01f)
        assertEquals(region.pageHeightPx, region.pageWidthPx)
    }

    @Test
    fun un_appui_sur_un_lien_le_suit_ailleurs_il_montre_le_bandeau() {
        var followed: com.inktone.domain.model.FixedPageLink? = null
        val link = com.inktone.domain.model.FixedPageLink(0.4f, 0.4f, 0.6f, 0.6f, targetPage = 2)
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(300.dp).testTag(TAG)) {
                FixedPageContent(
                    pageCount = 3,
                    currentPageIndex = 0,
                    onPageIndexChanged = {},
                    onPageOffsetChanged = {},
                    pageSize = { FixedPageSize(100, 100) },
                    renderRegion = { _, _, _ -> true },
                    pageColors = { PdfPageColors(filter = null, paper = Color.White, ink = Color.Black) },
                    reduceMotion = true,
                    isRenderReady = true,
                    onTap = { taps++ },
                    pageLinks = { if (it == 0) listOf(link) else emptyList() },
                    onLinkTapped = { followed = it },
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(TAG).performTouchInput { click(center) }
        settle()
        assertEquals(link, followed)
        assertEquals(0, taps)
        composeTestRule.onNodeWithTag(TAG).performTouchInput { click(Offset(10f, 10f)) }
        settle()
        assertEquals(1, taps)
    }

    private fun centerColor(): Color {
        val image = composeTestRule.onNodeWithTag(TAG).captureToImage()
        return image.toPixelMap()[image.width / 2, image.height / 2]
    }

    private companion object {
        const val TAG = "page"
        val RED = byteArrayOf(-1, 0, 0, -1)
        val WHITE = byteArrayOf(-1, -1, -1, -1)
    }
}
