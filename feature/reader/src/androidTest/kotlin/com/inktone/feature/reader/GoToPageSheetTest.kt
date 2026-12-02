package com.inktone.feature.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.model.FixedPageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GoToPageSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var target: Int? = null
    private val rendered = mutableListOf<Int>()

    private fun content() {
        composeTestRule.setContent {
            GoToPageSheet(
                currentPageIndex = 40,
                pageCount = 100,
                pageSize = { FixedPageSize(100, 141) },
                renderRegion = { page, _, _ -> rendered += page; true },
                pageColors = { PdfPageColors(filter = null, paper = Color.White, ink = Color.Black) },
                accentColor = Color.Blue,
                onGo = { target = it },
                onDismiss = {},
            )
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun la_bande_montre_la_page_courante_et_ses_voisines() {
        content()
        composeTestRule.onNodeWithContentDescription("Page 41").assertExists()
        assertTrue("vignettes rendues autour de la page courante : $rendered", 40 in rendered && rendered.all { it in 30..60 })
    }

    @Test
    fun un_appui_sur_une_vignette_y_conduit() {
        content()
        composeTestRule.onNodeWithContentDescription("Page 42").performClick()
        assertEquals(41, target)
    }

    @Test
    fun le_numero_saisi_y_conduit() {
        content()
        composeTestRule.onNode(hasSetTextAction()).performTextReplacement("87")
        composeTestRule.onNodeWithText("Aller").performClick()
        assertEquals(86, target)
    }
}
