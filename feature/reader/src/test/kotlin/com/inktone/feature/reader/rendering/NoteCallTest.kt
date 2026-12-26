package com.inktone.feature.reader.rendering

import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteCallTest {

    /** Un paragraphe dont le passage entre accolades est le lien. */
    private fun calls(text: String): Boolean {
        val start = text.indexOf('{')
        val end = text.indexOf('}') - 1
        val plain = text.replace("{", "").replace("}", "")
        // Coupé en deux plages, comme un lien dont une partie est en exposant.
        val cuts = if (end - start > 1) listOf(start to start + 1, start + 1 to end) else listOf(start to end)
        val spans = cuts.map { (from, to) -> Span(SpanStyles.REFERENCE, from, to, href = "#n") }
        val block = BookBlock.ParagraphBlock(StyledText(plain, spans), globalOffsetRange = plain.indices)
        return isNoteCall(Chapter(0, "c.xhtml", null, ChapterContent.Rich(listOf(block))), "#n")
    }

    @Test
    fun `un numero ou un signe au fil du texte appelle une note`() {
        listOf("Un mot{1}.", "Un mot {[12]} suivi", "Un mot{*}", "Un mot{†}", "Un mot ({a})", "Un mot {(iv)}", "Un mot {[note 3]}")
            .forEach { assertEquals(it, true, calls(it)) }
    }

    @Test
    fun `un renvoi ordinaire et le retour d'une note n'en sont pas`() {
        listOf("{1}. La note elle-même", "[{1}] La note", "Voir {le chapitre 2}", "{Chapitre 1}", "Voir la page {12 345}")
            .forEach { assertEquals(it, false, calls(it)) }
    }
}
