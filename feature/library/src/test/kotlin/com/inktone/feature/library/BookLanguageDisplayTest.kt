package com.inktone.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test

class BookLanguageDisplayTest {

    @Test
    fun `une langue prise en charge est affichee par son nom`() {
        assertEquals("Anglais", languageForDisplay("en-GB"))
        assertEquals("Français", languageForDisplay("fre"))
    }

    @Test
    fun `sans langue declaree le livre est lu en francais par defaut`() {
        assertEquals("Français (par défaut)", languageForDisplay(null))
        assertEquals("Français (par défaut)", languageForDisplay("und"))
    }

    @Test
    fun `une langue non prise en charge dit dans quelle langue le livre est lu`() {
        assertEquals("Allemand, lu en français", languageForDisplay("de"))
    }
}
