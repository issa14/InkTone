package com.inktone.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.ui.R as UiR
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.StyledText
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int, vararg args: Any): String =
    InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

@RunWith(AndroidJUnit4::class)
class PdfTextFlowTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var page by mutableIntStateOf(0)
    private val requested = mutableListOf<IntRange>()

    // Hors composition : un état créé pendant la composition serait recréé à chaque passage.
    private val noBlock = mutableStateOf<Int?>(null)
    private val noRange = mutableStateOf<IntRange?>(null)

    /** Les pages 0 à 2 ont leur texte, les suivantes attendent d'être lues. */
    private var chapters by mutableStateOf(
        List(30) { index ->
            val text = if (index < 3) "Texte de la page ${index + 1}. ".repeat(20) else null
            Chapter(
                index = index, href = "page-$index", title = null,
                content = ChapterContent.Rich(
                    listOfNotNull(text?.let { BookBlock.ParagraphBlock(StyledText.plain(it), 0 until it.length) }),
                ),
            )
        },
    )

    private fun content() {
        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(300.dp).testTag(TAG)) {
                PdfTextFlow(
                    chapters = chapters,
                    textlessPages = emptySet(),
                    currentPageIndex = page,
                    initialPageOffset = 0f,
                    isPlaying = false,
                    narratedBlockIndex = noBlock,
                    textStyle = TextStyle(fontSize = 16.sp),
                    margin = 16.dp,
                    markerColor = Color.Gray,
                    highlightedRange = noRange,
                    narratedSentenceRange = noRange,
                    wordHighlightColor = Color.Yellow,
                    narrationColors = NarrationColors.None,
                    reduceMotion = true,
                    onPageIndexChanged = { page = it },
                    onPageOffsetChanged = {},
                    onPagesVisible = { requested += it },
                    onTap = {},
                    pageTurnRequests = emptyFlow(),
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun le_texte_des_pages_se_suit_sans_changement_de_chapitre() {
        content()
        composeTestRule.onNodeWithText("Texte de la page 1.", substring = true).assertExists()
        repeat(4) { composeTestRule.onNodeWithTag(TAG).performTouchInput { swipeUp() } }
        composeTestRule.waitForIdle()
        assertTrue("la page lue avance : $page", page >= 1)
        assertTrue("le texte des pages atteintes est demandé : $requested", requested.any { page in it })
    }

    @Test
    fun aller_a_une_page_y_conduit() {
        content()
        composeTestRule.runOnUiThread { page = 20 }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(text(UiR.string.format_position_page, 21)).assertExists()
    }

    private companion object {
        const val TAG = "texte"
    }
}
