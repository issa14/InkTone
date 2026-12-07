package com.inktone.core.ui

import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.ui.test.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiTextTest {

    private fun resources(tag: String): Resources {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return context.createConfigurationContext(config).resources
    }

    @Test
    fun une_meme_valeur_se_resout_dans_chaque_langue() {
        val text = UiText(R.string.test_uitext_greeting, "Issa")
        assertEquals("Hello Issa", text.resolve(resources("en")))
        assertEquals("Bonjour Issa", text.resolve(resources("fr")))
    }

    @Test
    fun un_argument_traduisible_est_resolu_dans_la_meme_langue() {
        val text = UiText(R.string.test_uitext_greeting, UiText(R.string.test_uitext_noun))
        assertEquals("Bonjour livre", text.resolve(resources("fr")))
    }

    // Le français met 0 au singulier, l'anglais au pluriel : le choix vient de la langue, jamais du code.
    @Test
    fun le_pluriel_suit_les_regles_de_la_langue() {
        val none = UiText.Plural(R.plurals.test_uitext_books, 0)
        assertEquals("0 books", none.resolve(resources("en")))
        assertEquals("0 livre", none.resolve(resources("fr")))
        assertEquals("2 livres", UiText.Plural(R.plurals.test_uitext_books, 2).resolve(resources("fr")))
    }

    @Test
    fun un_texte_verbatim_n_est_jamais_traduit() {
        assertEquals("Les Misérables", UiText.Verbatim("Les Misérables").resolve(resources("en")))
    }
}
