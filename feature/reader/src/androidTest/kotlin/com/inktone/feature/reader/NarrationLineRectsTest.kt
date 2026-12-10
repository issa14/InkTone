package com.inktone.feature.reader

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ParagraphIntrinsics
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Surlignage de la narration sur un texte justifié : les rectangles suivent les
 * espaces élargis, sinon la teinte de la phrase et la pastille du mot dérivent vers
 * la gauche au fil de la ligne.
 */
@RunWith(AndroidJUnit4::class)
class NarrationLineRectsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val text = "Il va falloir le reconnaître, réapprendre à y respirer, à y faire mon travail " +
        "d’homme au milieu des hommes. En serai-je capable ? Je suis arrivé hier soir par le jet."

    @Test
    fun justification_seule() = check(TextStyle(fontSize = 18.sp, textAlign = TextAlign.Justify))

    @Test
    fun avec_cesure() = check(TextStyle(fontSize = 18.sp, textAlign = TextAlign.Justify, hyphens = Hyphens.Auto, localeList = LocaleList("fr")))

    @Test
    fun avec_coupure_paragraphe() = check(TextStyle(fontSize = 18.sp, textAlign = TextAlign.Justify, lineBreak = LineBreak.Paragraph))

    @Test
    fun avec_retrait() = check(TextStyle(fontSize = 18.sp, textAlign = TextAlign.Justify, textIndent = TextIndent(firstLine = 24.sp)))

    @Test
    fun style_du_lecteur() = check(
        TextStyle(
            fontSize = 18.sp, textAlign = TextAlign.Justify, hyphens = Hyphens.Auto,
            lineBreak = LineBreak.Paragraph, localeList = LocaleList("fr"), textIndent = TextIndent(firstLine = 24.sp),
        ),
    )

    /** Ligne finie par une césure : sa fin n'est pas le bord gauche de la ligne suivante. */
    @Test
    fun une_ligne_coupee_par_une_cesure_garde_toute_sa_largeur() {
        val hyphenated = "Le Dr Simon en avait la nostalgie. Il n’aurait pas dû être là. Il achevait un séjour de " +
            "trois ans, presque ininterrompu, dans les différentes bases françaises de l’Antarctique, et il était plus que fatigué."
        var layout: TextLayoutResult? = null
        composeTestRule.setContent {
            BasicText(
                hyphenated,
                style = TextStyle(
                    fontSize = 18.sp, textAlign = TextAlign.Justify, hyphens = Hyphens.Auto,
                    lineBreak = LineBreak.Paragraph, localeList = LocaleList("fr"),
                ),
                modifier = Modifier.width(250.dp),
                onTextLayout = { layout = it },
            )
        }
        composeTestRule.waitForIdle()
        val result = checkNotNull(layout)
        val cut = (0 until result.lineCount - 1).first { line ->
            val end = result.getLineEnd(line)
            hyphenated[end - 1].isLetter() && hyphenated[end].isLetter()
        }
        val line = result.getLineStart(cut) until result.getLineEnd(cut)
        val rect = lineRects(result, hyphenated.indices, line).single()
        assertEquals(0f, rect.left, 2f)
        // Bord droit, moins le trait de césure dessiné après le dernier caractère.
        assertTrue("fin de ligne : ${rect.right}", rect.right > result.size.width * 0.9f)
    }

    private fun check(style: TextStyle) {
        var layout: TextLayoutResult? = null
        composeTestRule.setContent {
            BasicText(
                text,
                style = style,
                modifier = Modifier.width(280.dp),
                onTextLayout = { layout = it },
            )
        }
        composeTestRule.waitForIdle()
        val result = checkNotNull(layout)
        assert(result.lineCount >= 3)

        // Première ligne, justifiée : son dernier caractère touche le bord droit, ou le
        // trait d'union quand une césure la coupe (le retrait coupe « ré-apprendre »).
        val firstLine = 0 until result.getLineEnd(0, visibleEnd = true)
        val end = result.getLineEnd(0)
        val hyphenated = text[end - 1].isLetter() && text[end].isLetter()
        val rightEdge = result.size.width - if (hyphenated) result.naturalWidth("-") else 0f
        val lineRect = lineRects(result, text.indices, firstLine).single()
        assertEquals("fin de la ligne justifiée", rightEdge, lineRect.right, 2f)

        // Son dernier mot, collé au bord droit, garde sa largeur naturelle.
        val lastWordStart = text.lastIndexOf(' ', firstLine.last) + 1
        val word = lastWordStart..firstLine.last
        val wordRect = lineRects(result, text.indices, word).single()
        assertEquals(rightEdge, wordRect.right, 2f)
        assertEquals(result.naturalWidth(text.substring(word.first, word.last + 1)), wordRect.width, 2f)

        // Dernière ligne, non justifiée : positions inchangées.
        val last = result.lineCount - 1
        val lastLine = result.getLineStart(last) until result.getLineEnd(last, visibleEnd = true)
        val lastRect = lineRects(result, text.indices, lastLine).single()
        assertEquals(result.getHorizontalPosition(lastLine.last + 1, true), lastRect.right, 0.5f)
    }

    /** Largeur de [string] dans le style de ce layout, sans justification. */
    private fun TextLayoutResult.naturalWidth(string: String): Float = ParagraphIntrinsics(
        text = string,
        style = layoutInput.style.copy(textAlign = TextAlign.Start, textIndent = null),
        density = layoutInput.density,
        fontFamilyResolver = layoutInput.fontFamilyResolver,
    ).maxIntrinsicWidth
}
