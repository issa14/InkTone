package com.inktone.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepFadeVolumeTest {

    @Test
    fun `le volume descend de un a zero sur la duree du fondu`() {
        assertEquals(1f, sleepFadeVolume(SLEEP_TIMER_FADE_MS), 0.0001f)
        assertEquals(0.25f, sleepFadeVolume(SLEEP_TIMER_FADE_MS / 2), 0.0001f)
        assertEquals(0f, sleepFadeVolume(0L), 0.0001f)
    }

    @Test
    fun `hors du fondu le volume reste plein`() {
        assertEquals(1f, sleepFadeVolume(SLEEP_TIMER_FADE_MS * 3), 0.0001f)
    }
}
