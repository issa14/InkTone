package com.inktone.feature.reader

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Doigt vers caractère sur un texte justifié : un point dessiné sur un caractère
 * désigne ce caractère, jusqu'en fin de ligne. `getOffsetForPosition` y visait un
 * mot plus loin (appui long sur « perdue » qui sélectionnait « et »).
 */
@RunWith(AndroidJUnit4::class)
class JustifiedCaretTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val text = "— Si la situation est perdue et qu’elle l’a toujours été, pourquoi ai-je sacrifié " +
        "deux cents chevaliers ? À quoi cela rime-t-il que nous ayons franchi les montagnes ? " +
        "Il fronça les sourcils, une dangereuse lueur dansant dans ses yeux."

    private val readerStyle = TextStyle(
        fontSize = 18.sp, textAlign = TextAlign.Justify, hyphens = Hyphens.Auto,
        lineBreak = LineBreak.Paragraph, localeList = LocaleList("fr"), textIndent = TextIndent(firstLine = 24.sp),
    )

    @Test
    fun chaque_caractere_dessine_designe_ce_caractere() {
        val layout = layoutOf(readerStyle)
        for (line in 0 until layout.lineCount) {
            val middle = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2
            for (offset in layout.getLineStart(line) until layout.getLineEnd(line, visibleEnd = true)) {
                val left = layout.justifiedHorizontal(offset, line)
                val right = layout.justifiedHorizontal(offset + 1, line)
                if (right <= left) continue
                assertEquals("ligne $line", offset, layout.justifiedCharAt(Offset((left + right) / 2, middle)))
                assertEquals("ligne $line", offset, layout.justifiedCaretAt(Offset(left + 0.5f, middle)))
            }
        }
    }

    @Test
    fun sans_justification_le_doigt_rejoint_getOffsetForPosition() {
        val layout = layoutOf(readerStyle.copy(textAlign = TextAlign.Start))
        for (line in 0 until layout.lineCount) {
            val middle = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2
            for (offset in layout.getLineStart(line) until layout.getLineEnd(line, visibleEnd = true)) {
                val x = layout.getHorizontalPosition(offset, true) + 0.5f
                assertEquals(layout.getOffsetForPosition(Offset(x, middle)), layout.justifiedCaretAt(Offset(x, middle)))
            }
        }
    }

    private fun layoutOf(style: TextStyle): TextLayoutResult {
        var layout: TextLayoutResult? = null
        composeTestRule.setContent {
            BasicText(text, style = style, modifier = Modifier.width(300.dp), onTextLayout = { layout = it })
        }
        composeTestRule.waitForIdle()
        return checkNotNull(layout)
    }
}
