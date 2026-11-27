package com.inktone.domain.usecase

import com.inktone.domain.model.DailyReadingStats
import com.inktone.domain.model.ReadingPeriod
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.endMillis
import com.inktone.domain.model.startMillis
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/**
 * Temps minimum passé sur un livre dans une période pour qu'il compte comme lu.
 * Un seuil en temps plutôt qu'en pourcentage : 1 % d'une intégrale représente
 * des heures, 1 % d'une nouvelle une minute. On écarte le livre ouvert pour y
 * jeter un œil, quelle que soit sa taille.
 */
val BOOK_READ_MIN_DURATION_MS: Long = TimeUnit.MINUTES.toMillis(15)

/** Livre lu dans une période, avec le temps qui y a été passé. */
data class BookReadInPeriod(
    val publicationId: String,
    val title: String,
    val coverUri: String?,
    val durationMs: Long,
)

/**
 * Statistiques d'une période civile.
 *
 * @property averageWpm vitesse des séances de lecture visuelle de la période,
 *   `null` sans aucune séance mesurable — jamais un zéro qui se lirait comme une mesure.
 * @property booksRead livres lus, du plus lu au moins lu.
 * @property dailyStats une entrée par jour portant une séance, jours sans lecture absents.
 * @property monthlyTotalsMs pour une année, douze totaux de janvier à décembre ; vide pour un mois.
 */
data class PeriodStatistics(
    val period: ReadingPeriod,
    val visualMs: Long,
    val ttsMs: Long,
    val averageWpm: Int?,
    val booksRead: List<BookReadInPeriod>,
    val dailyStats: List<DailyReadingStats>,
    val monthlyTotalsMs: List<Long>,
)

/**
 * Statistiques d'un mois ou d'une année civile (lot Statistiques du lecteur, palier B).
 * Les bornes sont prises à minuit, heure locale de [clock] ; une séance appartient au
 * jour de son début, comme dans le reste des statistiques.
 */
class GetPeriodStatisticsUseCase(
    private val readingSessionRepository: ReadingSessionRepository,
    private val publicationRepository: PublicationRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    suspend operator fun invoke(period: ReadingPeriod): PeriodStatistics = withContext(Dispatchers.Default) {
        coroutineScope {
            val from = period.startMillis(clock.zone)
            val until = period.endMillis(clock.zone)
            val dailyDeferred = async { readingSessionRepository.getDailyStatsBetween(from, until) }
            val timesDeferred = async {
                readingSessionRepository.getReadingTimeByPublicationBetween(from, until, BOOK_READ_MIN_DURATION_MS)
            }
            val sessionsDeferred = async { readingSessionRepository.getSessionsWithWordsBetween(from, until) }

            val daily = dailyDeferred.await()
            val times = timesDeferred.await()
            val sessions = sessionsDeferred.await()

            // Une seule lecture de la bibliothèque pour tous les livres lus, jamais une par livre (K8).
            val publications = if (times.isEmpty()) {
                emptyMap()
            } else {
                publicationRepository.observeAll().first().associateBy { it.id }
            }
            val booksRead = times.mapNotNull { time ->
                publications[time.publicationId]?.let { publication ->
                    BookReadInPeriod(
                        publicationId = publication.id,
                        title = publication.title.cleanedForDisplay(),
                        coverUri = publication.coverUri,
                        durationMs = time.durationMs,
                    )
                }
            }.sortedByDescending { it.durationMs }

            val visualMinutes = sessions.sumOf { it.visualDurationMs } / 60_000.0
            val averageWpm = if (visualMinutes > 0) (sessions.sumOf { it.visualWordsRead } / visualMinutes).toInt() else null

            PeriodStatistics(
                period = period,
                visualMs = daily.sumOf { it.visualMs },
                ttsMs = daily.sumOf { it.ttsMs },
                averageWpm = averageWpm,
                booksRead = booksRead,
                dailyStats = daily,
                monthlyTotalsMs = if (period is ReadingPeriod.Year) monthlyTotals(period.year, daily) else emptyList(),
            )
        }
    }

    private fun monthlyTotals(year: Int, daily: List<DailyReadingStats>): List<Long> {
        val byMonth = daily.groupBy { YearMonth.from(LocalDate.parse(it.date)) }
        return (1..12).map { month ->
            byMonth[YearMonth.of(year, month)].orEmpty().sumOf { it.visualMs + it.ttsMs }
        }
    }
}
