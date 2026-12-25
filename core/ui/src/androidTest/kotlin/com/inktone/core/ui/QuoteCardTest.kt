package com.inktone.core.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Les images restent dans le cache de l'APK de test, pour les regarder après coup. */
@RunWith(AndroidJUnit4::class)
class QuoteCardTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val sentence = "Il faisait nuit quand la caravane atteignit enfin les premières maisons du village. "

    private fun render(name: String, sentences: Int, note: String? = null): QuoteCards {
        val passage = (1..sentences).joinToString("") { "$it. $sentence" + if (it % 4 == 0) "\n\n" else "" }
        val content = QuoteCardContent(passage, "Titre du livre", "Une autrice", coverUri = null, note = note)
        return renderQuoteCards(context, content, QuoteCardStyle.LIGHT, includeNote = note != null).also { cards ->
            cards.pages.forEachIndexed { index, image ->
                File(context.cacheDir, "$name-${index + 1}.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }

    @Test
    fun unPassageCourtGardeLeFormat4sur5() {
        assertEquals(listOf(QUOTE_CARD_HEIGHT), render("court", 2).pages.map { it.height })
    }

    @Test
    fun unPassageMoyenAllongeUneSeuleCarte() {
        val pages = render("moyen", 9, note = "Une note assez courte.").pages

        assertEquals(1, pages.size)
        assertTrue(pages.single().height in QUOTE_CARD_HEIGHT + 1..QUOTE_CARD_MAX_HEIGHT)
    }

    @Test
    fun unPassageLongPasseSurPlusieursCartes() {
        val cards = render("long", 40, note = "Une note assez courte.")

        assertTrue(cards.pages.size > 1)
        assertTrue(cards.pages.all { it.height == QUOTE_CARD_MAX_HEIGHT })
        assertEquals(false, cards.truncated)
    }

    @Test
    fun unPassageDemesureEstCoupeEtLeDit() {
        val cards = render("demesure", 300)

        assertEquals(QUOTE_MAX_PAGES, cards.pages.size)
        assertTrue(cards.truncated)
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
    fun lesCartesSEnregistrentDansLaGalerie() {
        val saved = saveToGallery(context, render("galerie", 2).pages)

        assertNotNull(saved)
        // L'image de test ne reste pas dans la galerie de l'appareil.
        saved!!.forEach { assertEquals(1, context.contentResolver.delete(it, null, null)) }
    }
}
