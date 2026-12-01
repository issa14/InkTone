package com.inktone.core.designsystem

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelativeTimeTest {

    private val now = Instant.parse("2026-12-01T15:00:00Z").toEpochMilli()

    private fun ago(minutes: Long) =
        formatRelativeTime(now - minutes * 60_000, now, ZoneOffset.UTC).replace(NARROW_NBSP, ' ')

    @Test
    fun chaque_palier_est_en_francais() {
        assertEquals("à l'instant", ago(0))
        assertEquals("il y a 59 min", ago(59))
        assertEquals("il y a 1 h", ago(60))
        assertEquals("il y a 23 h", ago(24 * 60 - 1))
        assertEquals("il y a 1 jour", ago(24 * 60))
        assertEquals("il y a 6 jours", ago(6 * 24 * 60))
    }

    @Test
    fun au_dela_d_une_semaine_la_date() {
        val label = ago(7 * 24 * 60)
        assertTrue(label, label.startsWith("le 24 nov") && label.endsWith("2026"))
    }

    @Test
    fun une_horloge_reculee_ne_donne_pas_de_duree_negative() {
        assertEquals("à l'instant", ago(-30))
    }
}
