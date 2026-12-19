package com.inktone.domain.model

import org.junit.Test

class UserPreferencesTest {

    @Test(expected = IllegalArgumentException::class)
    fun letterSpacingEm_hors_bornes_est_rejete() {
        UserPreferences(letterSpacingEm = 0.25f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fontWeightStep_hors_bornes_est_rejete() {
        UserPreferences(fontWeightStep = 3)
    }
}
