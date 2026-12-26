package com.inktone.feature.reader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Mise en forme d'un article : le texte tel que l'affiche la feuille du dictionnaire. */
@RunWith(RobolectricTestRunner::class)
class DictionaryArticleTest {

    private fun lines(html: String) = AnnotatedString.fromHtml(withListMarkers(html)).text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    @Test
    fun `chaque sens porte son numero, une liste imbriquee des tirets`() {
        val article = "<div>/me.zɔ̃/<br>\n<div>noun</div><ol><li><ol><li><div>casa</div></li><li><div>hogar</div></li></ol></li>" +
            "<li><div>linaje</div></li></ol><div>Fin</div></div>"

        assertEquals(listOf("/me.zɔ̃/", "noun", "1. casa", "– hogar", "2. linaje", "Fin"), lines(article))
    }

    @Test
    fun `une liste a puces garde ses puces, un article sans liste ne change pas`() {
        assertEquals(listOf("• un", "• deux"), lines("<ul><li>un</li><li></li><li><b>deux</b></li></ul>"))
        assertEquals(listOf("nom", "1. un", "2. deux", "Suite"), lines("nom<ol><li>un</li><li>deux</li></ol>Suite"))
        assertEquals("<b>Mot</b> : sens.", withListMarkers("<b>Mot</b> : sens."))
        assertEquals("<li>seul</li>", withListMarkers("<li>seul</li>"))
    }

    @Test
    fun `les synonymes tiennent sur une ligne, les sens restent numerotes`() {
        val html = "<p><b>Verbe</b></p><ol><li>Reposer.</li></ol><p><b>Synonymes</b></p><ol><li>pioncer</li><li><i>ronfler</i></li></ol>"
        assertEquals("<p><b>Verbe</b></p><ol><li>Reposer.</li></ol><p><b>Synonymes</b><br>pioncer, <i>ronfler</i></p>", withInlineWordLists(html))
    }

    @Test
    fun `un article anglais numerote ses sens et puce ses nuances`() {
        val html = "<p><b>Noun</b></p><ol><li>A child.</li><ol style=\"list-style-type:lower-alpha\"><li>Synonym: child</li></ol><li>A young goat.</li></ol>" +
            "<p><b>Derived Term</b></p><ol><li>kiddo</li><li>kiddy</li></ol>"
        val text = withListMarkers(withInlineWordLists(html)).replace("<br>", "\n").replace(Regex("<[^>]+>"), "")
        assertEquals("Noun1. A child.\n– Synonym: child\n2. A young goat.\nDerived Term\nkiddo, kiddy", text)
    }
}
