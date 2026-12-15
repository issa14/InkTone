package com.inktone.infrastructure.parser

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Les expressions régulières du CSS passent ici par le moteur ICU d'Android, plus strict que celui
 * de la JVM des tests unitaires : une accolade ou un crochet fermant non échappé y est une erreur.
 */
@RunWith(AndroidJUnit4::class)
class CssStylingOnDeviceTest {

    @Test
    fun une_feuille_complete_se_compile_sur_android() {
        val css = """
            /* commentaire */
            @font-face { font-family: "Livre"; src: url("fonts/livre.woff") format("woff"); }
            p[lang="fr"] { font-style: italic }
            p:not(.x) { font-weight: bold }
            .c[data-a] span { font-weight: bold }
        """.trimIndent()

        val sheet = StyleSheet.parse(css)

        assertEquals(listOf("livre"), sheet.fontFaces.map { it.family.lowercase() })
        val paragraph = Jsoup.parse("<p lang=\"fr\">x</p>").body().child(0)
        val effect = sheet.effectFor(paragraph)
        assertEquals(true, effect.italic)
        assertEquals(true, effect.bold)
        assertTrue(sheet.fontFaces.single().src.endsWith("livre.woff"))
    }
}
