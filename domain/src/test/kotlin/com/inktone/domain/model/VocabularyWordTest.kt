package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabularyWordTest {

    private fun entry(definition: String, isHtml: Boolean = false) = DictionaryEntry("phare", "Dico", definition, isHtml)

    @Test
    fun `une definition html se lit en une ligne de texte simple`() {
        val excerpt = entry("<b>phare</b><br><i>n. m.</i> <a href=\"bword://tour\">Tour</a>, <b>lanterne</b>; &amp; feu,&nbsp;l&#233;gendaire.\n<ol><li>Projecteur</li></ol>", isHtml = true)
            .definitionExcerpt()
        assertEquals("n. m. Tour, lanterne; & feu, légendaire. Projecteur", excerpt)
    }

    @Test
    fun `une definition en texte simple garde ses signes`() {
        assertEquals("a < b &amp; c", entry("a < b &amp; c").definitionExcerpt())
    }

    @Test
    fun `une longue definition s arrete entre deux mots`() {
        val excerpt = entry("lumière ".repeat(100)).definitionExcerpt(maxLength = 30)
        assertEquals("lumière lumière lumière…", excerpt)
        assertTrue(excerpt.length <= 31)
    }

    @Test
    fun `la prononciation en tete s efface et les sens se separent`() {
        val excerpt = entry("\\faʁ\\\n<p><b>Nom</b></p><ol><li>Tour.</li><li>Projecteur.</li></ol>", isHtml = true).definitionExcerpt()
        assertEquals("Nom Tour. · Projecteur.", excerpt)

        val english = entry("UK: /wɒz/ · US: /wʌz/\n<p><b>Verb</b></p><ol><li>To be.</li><ol><li>Synonym: exist</li></ol><li>To live.</li></ol>", isHtml = true)
        assertEquals("Verb To be. · Synonym: exist · To live.", english.definitionExcerpt())
    }
}
