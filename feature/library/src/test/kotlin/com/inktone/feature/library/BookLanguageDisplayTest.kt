package com.inktone.feature.library

import com.inktone.core.ui.UiText
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class BookLanguageDisplayTest {

    @Test
    fun `une langue prise en charge est affichee par son nom dans la langue de l'interface`() {
        assertEquals(UiText.Verbatim("Anglais"), languageForDisplay("en-GB", Locale.FRENCH))
        assertEquals(UiText.Verbatim("Français"), languageForDisplay("fre", Locale.FRENCH))
        assertEquals(UiText.Verbatim("English"), languageForDisplay("en-GB", Locale.ENGLISH))
    }

    @Test
    fun `sans langue declaree le livre est lu en francais par defaut`() {
        assertEquals(UiText(R.string.book_language_default, "Français"), languageForDisplay(null, Locale.FRENCH))
        assertEquals(UiText(R.string.book_language_default, "French"), languageForDisplay("und", Locale.ENGLISH))
    }

    @Test
    fun `une langue non prise en charge dit dans quelle langue le livre est lu`() {
        assertEquals(UiText(R.string.book_language_read_in, "Allemand", "français"), languageForDisplay("de", Locale.FRENCH))
        assertEquals(UiText(R.string.book_language_read_in, "German", "French"), languageForDisplay("de", Locale.ENGLISH))
    }
}
