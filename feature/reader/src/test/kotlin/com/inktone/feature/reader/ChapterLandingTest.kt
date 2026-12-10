package com.inktone.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterLandingTest {

    @Test
    fun `le chapitre suivant arrive sur la premiere page`() {
        assertEquals(0, initialPageForLanding(ChapterLandingPage.FIRST_PAGE, pageCount = 8, hasCompleteMeasurement = true))
    }

    @Test
    fun `le chapitre precedent attend sa mesure complete avant de choisir la derniere page`() {
        assertEquals(0, initialPageForLanding(ChapterLandingPage.LAST_PAGE, pageCount = 1, hasCompleteMeasurement = false))
        assertEquals(7, initialPageForLanding(ChapterLandingPage.LAST_PAGE, pageCount = 8, hasCompleteMeasurement = true))
    }
}
