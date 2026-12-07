package com.inktone.core.ui

import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.designsystem.formatDurationMinutes
import com.inktone.core.designsystem.formatFileSize
import com.inktone.core.designsystem.formatMultiplier
import com.inktone.core.designsystem.formatPercent
import com.inktone.core.designsystem.formatRelativeTime
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalizedFormatsTest {

    private fun resources(tag: String): Resources {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
        return context.createConfigurationContext(config).resources
    }

    private val fr = resources("fr")
    private val en = resources("en-US")
    private val now = 1_764_000_000_000L // 24 novembre 2025, 16:00 UTC

    // Le passage aux ressources ne change rien à l'écran en français : même texte que l'ancien formateur.
    @Test
    fun le_francais_sort_a_l_identique_des_anciens_formateurs() {
        listOf(0L, 5L, 45L, 59L, 60L, 65L, 120L, 605L).forEach {
            assertEquals("durée $it", formatDurationMinutes(it), durationText(it).resolve(fr))
        }
        listOf(0.75f, 1.0f, 1.5f, 2.25f).forEach { assertEquals(formatMultiplier(it), multiplierText(it).resolve(fr)) }
        listOf(0, 7, 42, 100).forEach { assertEquals(formatPercent(it), percentText(it).resolve(fr)) }
        listOf(0L, 512L, 12_288L, 191_889_408L, 1_707_000_000L).forEach {
            assertEquals("taille $it", formatFileSize(it), fileSizeText(it).resolve(fr))
        }
        listOf(0L, 1L, 30L, 60L, 23 * 60L, 24 * 60L, 3 * 24 * 60L, 6 * 24 * 60L, 30 * 24 * 60L).forEach { minutes ->
            val at = now - minutes * 60_000
            assertEquals(
                "il y a $minutes min",
                formatRelativeTime(at, now, ZoneOffset.UTC),
                relativeTimeText(at, now, ZoneOffset.UTC).resolve(fr),
            )
        }
        assertEquals("Page 31", positionText(isFixedPage = true, chapterIndex = 30).resolve(fr))
        assertEquals("Chapitre 3", positionText(isFixedPage = false, chapterIndex = 2).resolve(fr))
    }

    @Test
    fun l_anglais_suit_les_regles_du_glossaire() {
        assertEquals("45 min", durationText(45).resolve(en))
        assertEquals("1 h 05 min", durationText(65).resolve(en))
        assertEquals("42%", percentText(42).resolve(en))
        assertEquals("1.0×", multiplierText(1.0f).resolve(en))
        assertEquals("0.75×", multiplierText(0.75f).resolve(en))
        assertEquals("1.59 GB", fileSizeText(1_707_000_000L).resolve(en))
        assertEquals("183.0 MB", fileSizeText(191_889_408L).resolve(en))
        assertEquals("just now", relativeTimeText(now, now).resolve(en))
        assertEquals("1 day ago", relativeTimeText(now - 24 * 3_600_000L, now).resolve(en))
        assertEquals("3 days ago", relativeTimeText(now - 3 * 24 * 3_600_000L, now).resolve(en))
        assertEquals("on Oct 25, 2025", relativeTimeText(now - 30 * 24 * 3_600_000L, now, ZoneOffset.UTC).resolve(en))
        assertEquals("Page 31", positionText(isFixedPage = true, chapterIndex = 30).resolve(en))
        assertEquals("Chapter 3", positionText(isFixedPage = false, chapterIndex = 2).resolve(en))
    }
}
