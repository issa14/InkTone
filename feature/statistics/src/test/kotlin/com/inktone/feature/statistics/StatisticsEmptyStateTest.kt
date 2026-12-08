package com.inktone.feature.statistics

import com.inktone.domain.usecase.CurrentBookState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatisticsEmptyStateTest {

    private fun kpi(visual: Long = 0L, tts: Long = 0L, finished: Int = 0, todayMinutes: Long = 0L) = KpiState(
        totalVisualMinutes = visual, totalTtsMinutes = tts, booksFinished = finished,
        todayReadingMinutes = todayMinutes,
    )

    @Test
    fun `un compte neuf est vide`() {
        assertTrue(isStatisticsEmpty(kpi(), currentBook = null))
    }

    @Test
    fun `la moindre lecture rend les statistiques non vides`() {
        assertFalse(isStatisticsEmpty(kpi(visual = 5L), null))
        assertFalse(isStatisticsEmpty(kpi(tts = 60L), null))
        assertFalse(isStatisticsEmpty(kpi(finished = 1), null))
        assertFalse(isStatisticsEmpty(kpi(todayMinutes = 3L), null))
        assertFalse(
            isStatisticsEmpty(
                kpi(),
                CurrentBookState(id = "b", title = "T", coverUri = null, progressPercent = 0.1f),
            ),
        )
    }
}
