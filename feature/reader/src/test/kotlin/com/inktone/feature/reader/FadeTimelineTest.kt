package com.inktone.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FadeTimelineTest {

    private val word = 0..4
    private val on = FadeTarget(1f, 100)

    private fun ms(value: Int) = value * 1_000_000L

    private fun FadeTimeline.at(nanos: Long): Map<IntRange, Float> =
        buildMap { this@at.forEach(nanos) { range, value -> put(range, value) } }

    @Test
    fun unePlageViseeMonteJusquASaCible() {
        val timeline = FadeTimeline()
        timeline.retarget(mapOf(word to on), 600, ms(0))
        assertTrue(timeline.at(ms(0)).isEmpty())
        assertEquals(0.5f, timeline.at(ms(50)).getValue(word), 0.01f)
        assertEquals(1f, timeline.at(ms(100)).getValue(word), 0f)
        assertFalse(timeline.isRunningAt(ms(100)))
    }

    @Test
    fun unePlageAbandonneeSEteintPuisDisparait() {
        val timeline = FadeTimeline()
        timeline.retarget(mapOf(word to on), 600, ms(0))
        timeline.retarget(emptyMap(), 600, ms(100))
        assertEquals(0.25f, timeline.at(ms(400)).getValue(word), 0.01f)
        timeline.retarget(emptyMap(), 600, ms(700))
        assertTrue(timeline.isEmpty)
    }

    @Test
    fun lExtinctionEnCoursNEstPasRelanceeParLeMotSuivant() {
        val timeline = FadeTimeline()
        timeline.retarget(mapOf(word to on), 600, ms(0))
        timeline.retarget(mapOf(6..8 to on), 600, ms(100))
        timeline.retarget(mapOf(10..12 to on), 600, ms(400))
        assertEquals(0.25f, timeline.at(ms(400)).getValue(word), 0.01f)
        assertFalse(word in timeline.at(ms(700)))
    }

    @Test
    fun leMotAnnonceAvecSaPonctuationGardeSaTeinte() {
        val timeline = FadeTimeline()
        timeline.retarget(mapOf(0..5 to FadeTarget(0.45f, 0)), 600, ms(0))
        timeline.retarget(mapOf(word to on), 600, ms(10))
        assertEquals(mapOf(word to 0.45f), timeline.at(ms(10)))
    }

    @Test
    fun mouvementReduit_lesValeursSontImmediates() {
        val timeline = FadeTimeline()
        timeline.retarget(mapOf(word to FadeTarget(1f, 0)), 0, ms(0))
        assertEquals(1f, timeline.at(ms(0)).getValue(word), 0f)
        assertFalse(timeline.isRunningAt(ms(0)))
        timeline.retarget(emptyMap(), 0, ms(10))
        assertTrue(timeline.isEmpty)
    }

    @Test
    fun lesDeuxMotsSuivantsSontAnnoncesSansPonctuation() {
        val text = "Digne, « vieillard » ; il occupait. Autre"
        val words = nextWordRanges(text, start = 5, endExclusive = 35, count = 2)
        assertEquals(listOf("vieillard", "il"), words.map { text.substring(it) })
    }

    @Test
    fun lAnnonceNeDepassePasLaPhrase() {
        val text = "Fin. Suite"
        assertTrue(nextWordRanges(text, start = 3, endExclusive = 4, count = 2).isEmpty())
    }
}
