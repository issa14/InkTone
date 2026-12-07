package com.inktone.feature.reader

import com.inktone.core.ui.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

/** Audit UI P2-11 : minutes seules, heures rondes, heures et minutes (format par langue dans les ressources). */
class EyeRestIntervalFormatTest {

    @Test
    fun minutes_heures_rondes_et_heures_et_minutes() {
        assertEquals(UiText(R.string.eye_rest_interval_minutes, 45), formatEyeRestInterval(45))
        assertEquals(UiText(R.string.eye_rest_interval_hours, 1), formatEyeRestInterval(60))
        assertEquals(UiText(R.string.eye_rest_interval_hours_minutes, 1, 30), formatEyeRestInterval(90))
        assertEquals(UiText(R.string.eye_rest_interval_hours_minutes, 2, 5), formatEyeRestInterval(125))
    }
}
