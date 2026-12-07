package com.inktone.domain.valueobject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentLanguageTest {

    @Test
    fun `seule la langue principale compte, sans la casse ni la region`() {
        assertEquals(ContentLanguage.ENGLISH, ContentLanguage.parse("en-US"))
        assertEquals(ContentLanguage.ENGLISH, ContentLanguage.parse("EN"))
        assertEquals(ContentLanguage.FRENCH, ContentLanguage.parse(" fr_CA "))
    }

    @Test
    fun `les codes a trois lettres de dc language sont reconnus`() {
        assertEquals(ContentLanguage.ENGLISH, ContentLanguage.parse("eng"))
        assertEquals(ContentLanguage.FRENCH, ContentLanguage.parse("fre"))
        assertEquals(ContentLanguage.FRENCH, ContentLanguage.parse("fra"))
    }

    @Test
    fun `une langue vide, indeterminee ou illisible est inconnue`() {
        assertNull(ContentLanguage.parse(null))
        assertNull(ContentLanguage.parse(""))
        assertNull(ContentLanguage.parse("   "))
        assertNull(ContentLanguage.parse("und"))
        assertNull(ContentLanguage.parse("français"))
        assertNull(ContentLanguage.parse("e1"))
    }

    @Test
    fun `une langue lisible mais non prise en charge est reconnue sans etre prise en charge`() {
        val german = ContentLanguage.parse("de-DE")
        assertEquals(ContentLanguage("de"), german)
        assertFalse(german!!.isSupported)
        assertTrue(ContentLanguage.ENGLISH.isSupported)
    }

    @Test
    fun `un livre de langue inconnue ou non prise en charge est traite en francais`() {
        assertEquals(ContentLanguage.FRENCH, ContentLanguage.ofBook(null))
        assertEquals(ContentLanguage.FRENCH, ContentLanguage.ofBook("und"))
        assertEquals(ContentLanguage.FRENCH, ContentLanguage.ofBook("de"))
        assertEquals(ContentLanguage.ENGLISH, ContentLanguage.ofBook("en-GB"))
    }

    @Test
    fun `le code est un code ISO 639-1 en minuscules`() {
        assertThrows(IllegalArgumentException::class.java) { ContentLanguage("EN") }
        assertThrows(IllegalArgumentException::class.java) { ContentLanguage("eng") }
        assertThrows(IllegalArgumentException::class.java) { ContentLanguage("") }
    }
}
