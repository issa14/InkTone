package com.inktone.feature.reader.rendering

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.StyledText
import com.inktone.feature.reader.NarrationColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Surlignage de narration : le mot est repeint à sa place, sans toucher aux autres. */
class BookBlockItemNarrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val text = "Le siège de Digne. Il vint."
    private val word = mutableStateOf<IntRange?>(null)
    private val sentence = mutableStateOf<IntRange?>(null)
    private val colors = NarrationColors(
        text = Color.Black, word = Color.Red, wordPill = Color.Transparent, sentence = Color.Transparent, readScrim = Color.White,
    )

    private fun setContent(reduceMotion: Boolean) {
        composeRule.setContent {
            Box(Modifier.testTag("bloc").width(320.dp).background(Color.White)) {
                BookBlockItem(
                    block = paragraph(text),
                    baseTextStyle = TextStyle(fontSize = 20.sp, color = Color.Black),
                    highlightedRange = word,
                    wordHighlightColor = Color.Green,
                    narratedSentenceRange = sentence,
                    narrationColors = colors,
                    reduceMotion = reduceMotion,
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun count(predicate: (Color) -> Boolean): Int {
        composeRule.waitForIdle()
        val pixels = composeRule.onNodeWithTag("bloc").captureToImage().toPixelMap()
        var total = 0
        for (y in 0 until pixels.height) for (x in 0 until pixels.width) if (predicate(pixels[x, y])) total++
        return total
    }

    private fun red() = count { it.red > 0.8f && it.green < 0.3f && it.blue < 0.3f }
    private fun reddish() = count { it.red > it.green + 0.15f && it.red > it.blue + 0.15f }
    private fun green() = count { it.green > 0.8f && it.red < 0.3f && it.blue < 0.3f }
    private fun dark() = count { it.red < 0.3f && it.green < 0.3f && it.blue < 0.3f }

    @Test
    fun le_mot_prononce_prend_la_couleur_de_narration_et_les_autres_restent() {
        setContent(reduceMotion = true)
        val darkBefore = dark()
        assertEquals(0, reddish())
        composeRule.runOnIdle { sentence.value = 0..17; word.value = 3..7 }
        assertTrue(red() > 0)
        assertTrue(dark() in 1 until darkBefore)
    }

    @Test
    fun la_traine_s_eteint_et_rend_le_texte_a_l_identique() {
        setContent(reduceMotion = false)
        val darkBefore = dark()
        composeRule.runOnIdle { sentence.value = 0..17; word.value = 3..7 }
        assertTrue(red() > 0)
        composeRule.runOnIdle { word.value = null; sentence.value = null }
        assertEquals(0, reddish())
        assertEquals(darkBefore, dark())
    }

    @Test
    fun sans_repere_par_mot_la_phrase_est_surlignee_d_un_bloc() {
        setContent(reduceMotion = true)
        composeRule.runOnIdle { sentence.value = 0..17; word.value = 0..17 }
        assertTrue(green() > 0)
        assertEquals(0, red())
    }

    @Test
    fun la_phrase_lue_est_voilee() {
        setContent(reduceMotion = true)
        val darkBefore = dark()
        composeRule.runOnIdle { sentence.value = 19..26 }
        assertTrue(dark() in 1 until darkBefore)
    }

    private fun paragraph(text: String) = BookBlock.ParagraphBlock(
        richText = StyledText.plain(text),
        globalOffsetRange = 0 until text.length,
    )
}
