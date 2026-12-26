package com.inktone.domain.model

import com.inktone.domain.valueobject.ContentLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryLookupFormsTest {

    private fun french(term: String) = dictionaryLookupForms(term, ContentLanguage.FRENCH)
    private fun english(term: String) = dictionaryLookupForms(term, ContentLanguage.ENGLISH)

    @Test
    fun `le mot tel quel passe avant ses autres formes`() {
        assertEquals("Marches", french("Marches").first())
        assertTrue(french("Marches").indexOf("marches") < french("Marches").indexOf("marche"))
    }

    @Test
    fun `la ponctuation autour du mot est ignoree`() {
        assertEquals(listOf("soir"), french("« soir, »").take(1))
    }

    @Test
    fun `une elision typographique est retiree`() {
        assertTrue("arbre" in french("l’arbre"))
        assertTrue("il" in french("Lorsqu'il"))
    }

    @Test
    fun `aujourd hui n est pas pris pour une elision`() {
        val forms = french("aujourd’hui")
        assertTrue("aujourd'hui" in forms)
        assertTrue("aujourd’hui" in forms)
        assertFalse("hui" in forms)
    }

    @Test
    fun `une majuscule accentuee est essayee en minuscule`() {
        assertTrue("élan" in french("Élan"))
    }

    @Test
    fun `les pluriels francais retombent sur le singulier`() {
        assertTrue("cheval" in french("chevaux"))
        assertTrue("jeu" in french("jeux"))
        assertTrue("grand" in french("grandes"))
    }

    @Test
    fun `les pluriels et possessifs anglais retombent sur la forme simple`() {
        assertTrue("story" in english("stories"))
        assertTrue("dog" in english("dog’s"))
        assertFalse("glas" in english("glass"))
    }

    @Test
    fun `une selection sans lettre ne donne rien`() {
        assertEquals(emptyList<String>(), french(" … "))
    }

    @Test
    fun `le mot nu perd son elision et sa ponctuation, pas sa forme`() {
        assertEquals("arbres", bareDictionaryWord("« l’arbres,", ContentLanguage.FRENCH))
        assertEquals("cat", bareDictionaryWord("cat’s", ContentLanguage.ENGLISH))
    }
}
