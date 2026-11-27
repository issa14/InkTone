package com.inktone.domain.usecase

import com.inktone.domain.model.FilterMode
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.time.Clock
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Résultat brut du UseCase statistiques (Palier 2) — toutes les valeurs
 * sont au format brut (Long, Int, List). Le formatage en Strings
 * ("14h 32m", "+12%") est fait par le ViewModel sur Dispatchers.Default.
 */
data class StatisticsResult(
    val totalVisualMs: Long,
    val totalTtsMs: Long,
    val booksFinished: Int,
    val currentStreakDays: Int,
    val averageWpm: Int,
    val maxStreakDays: Int,
    val todayReadingMinutes: Long,
    val totalWordsRead: Long,
    val dailyStats: List<com.inktone.domain.model.DailyReadingStats>,
)

/**
 * Statistiques de lecture (Lot Statistiques Palier 1).
 *
 * Audit fix : plus aucun `getAll()` — toutes les métriques passent
 * par des requêtes SQL ciblées (LIMIT 30 pour le WPM, SUM pour
 * aujourd'hui, COUNT pour les livres finis). Les appels DAO
 * indépendants sont lancés en parallèle via `coroutineScope`.
 */
class GetStatisticsUseCase(
    private val readingSessionRepository: ReadingSessionRepository,
    private val publicationRepository: PublicationRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    /**
     * Intervalle de recalcul pendant que le flux est observé, `null` pour une seule
     * émission. Les statistiques n'étaient calculées qu'une fois à l'affichage : une
     * narration en cours ne les faisait pas évoluer (audit UX D34).
     */
    private val refreshIntervalMs: Long? = null,
    /**
     * Si fourni, un jour ne compte dans la série que si le temps lu atteint
     * l'objectif quotidien. Sans lui, tout jour portant une session compte : la
     * série se gagnait en cinq secondes d'écran (audit UX D32).
     */
    private val preferencesRepository: PreferencesRepository? = null,
) {
    /** Retourne un Flow pour intégration directe dans `combine()` — pas de `flow { emit() }` wrapper dans le ViewModel. */
    operator fun invoke(): Flow<StatisticsResult> = flow {
        while (true) {
            emit(compute())
            delay(refreshIntervalMs ?: break)
        }
    }.flowOn(Dispatchers.Default)

    private suspend fun compute(): StatisticsResult =
        coroutineScope {
            // Tache 7.4 — 60 jours pour permettre la comparaison mois courant / mois
            // precedent (30 vs 30) en plus de la comparaison semaine (7 vs 7).
            val sixtyDaysAgo = clock.millis() - TimeUnit.DAYS.toMillis(60)
            val totalsDeferred = async { readingSessionRepository.getTotalStats() }
            val finishedDeferred = async { publicationRepository.countFiltered(FilterMode.READ) }
            val distinctDaysDeferred = async { readingSessionRepository.getDistinctReadingDays() }
            val dailyStatsDeferred = async { readingSessionRepository.getDailyStatsSince(sixtyDaysAgo) }

            val totals = totalsDeferred.await()
            val finishedCount = finishedDeferred.await()
            val distinctDays = distinctDaysDeferred.await()
            val dailyStats = dailyStatsDeferred.await()

            val streakDays = preferencesRepository
                ?.let { prefs ->
                    val goalMs = prefs.get().dailyGoalMinutes * 60_000L
                    readingSessionRepository.getDailyStatsSince(0L)
                        .filter { it.visualMs + it.ttsMs >= goalMs }
                        .mapNotNull { parseDateToEpochDay(it.date) }
                }
                ?: distinctDays.mapNotNull { parseDateToEpochDay(it) }
            val today = LocalDate.now(clock).toEpochDay()
            val streak = computeStreak(streakDays, today)
            val maxStreak = computeMaxStreak(streakDays)

            // Le repository ne remonte que les fragments qui ont des mots lus à
            // l'écran (voir `ReadingSessionDao.getRecentSessionsWithWords`) : mots
            // visuels et temps visuel sont ceux du LECTEUR, sans mots narrés.
            val sessionsWithWords = readingSessionRepository.getRecentSessionsWithWords(30)
            val averageWpm = if (sessionsWithWords.isNotEmpty()) {
                val totalWords = sessionsWithWords.sumOf { it.visualWordsRead }
                val totalMinutes = sessionsWithWords.sumOf { it.visualDurationMs } / 60_000.0
                if (totalMinutes > 0) (totalWords / totalMinutes).toInt() else 0
            } else 0

            val todayKey = LocalDate.now(clock).toString()
            val todayReadingMinutes = dailyStats
                .firstOrNull { it.date == todayKey }
                ?.let { (it.visualMs + it.ttsMs) / 60_000L } ?: 0L

            StatisticsResult(
                totalVisualMs = totals.totalVisualMs,
                totalTtsMs = totals.totalTtsMs,
                booksFinished = finishedCount,
                currentStreakDays = streak,
                averageWpm = averageWpm,
                maxStreakDays = maxStreak,
                todayReadingMinutes = todayReadingMinutes,
                totalWordsRead = totals.totalWordsRead,
                dailyStats = dailyStats,
            )
        }

    // ───── Streak (sur des epochDays, pas des timestamps) ─────

    private fun computeStreak(epochDays: List<Long>, today: Long): Int {
        if (epochDays.isEmpty()) return 0
        val days = epochDays.sortedDescending()
        if (days.first() != today && days.first() != today - 1) return 0
        var streak = 1
        var expected = days.first() - 1
        for (day in days.drop(1)) {
            if (day == expected) { streak++; expected-- }
            else if (day < expected) break
        }
        return streak
    }

    private fun computeMaxStreak(epochDays: List<Long>): Int {
        if (epochDays.isEmpty()) return 0
        val days = epochDays.distinct().sorted()
        var maxStreak = 1
        var currentStreak = 1
        for (i in 1 until days.size) {
            if (days[i] == days[i - 1] + 1) { currentStreak++; maxStreak = maxOf(maxStreak, currentStreak) }
            else currentStreak = 1
        }
        return maxStreak
    }

    // ───── Helpers ─────

    private fun parseDateToEpochDay(date: String): Long? =
        runCatching { LocalDate.parse(date).toEpochDay() }.getOrNull()
}
