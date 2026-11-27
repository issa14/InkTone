package com.inktone.domain.usecase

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
import java.util.concurrent.TimeUnit

/**
 * Temps minimum passé sur un livre dans une journée pour qu'il figure à ce jour du
 * journal. Plus bas que le seuil d'une période ([BOOK_READ_MIN_DURATION_MS]) : sur une
 * journée, quelques pages comptent ; on n'écarte que le livre ouvert pour vérifier un passage.
 */
val JOURNAL_DAY_MIN_DURATION_MS: Long = TimeUnit.MINUTES.toMillis(5)

/** Livre lu un jour du journal, avec le temps qui y a été passé ce jour-là. */
data class JournalBook(
    val publicationId: String,
    val title: String,
    val coverUri: String?,
    val durationMs: Long,
)

/**
 * Journal de lecture d'une année civile.
 *
 * @property minutesByDate minutes lues et écoutées par jour, tous livres compris, pour
 *   l'objectif quotidien ; jours sans lecture absents.
 * @property booksByDate livres de chaque jour, du plus lu au moins lu ; jours sans livre
 *   au-dessus du seuil absents.
 */
data class ReadingJournal(
    val year: Int,
    val minutesByDate: Map<LocalDate, Long>,
    val booksByDate: Map<LocalDate, List<JournalBook>>,
)

/**
 * Journal de lecture d'une année (lot Statistiques du lecteur, palier D) : pour chaque jour,
 * les livres lus et le temps total. Bornes à minuit, heure locale de [clock] ; une séance
 * appartient au jour de son début.
 */
class GetReadingJournalUseCase(
    private val readingSessionRepository: ReadingSessionRepository,
    private val publicationRepository: PublicationRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    suspend operator fun invoke(year: Int): ReadingJournal = withContext(Dispatchers.Default) {
        coroutineScope {
            val period = ReadingPeriod.Year(year)
            val from = period.startMillis(clock.zone)
            val until = period.endMillis(clock.zone)
            val dailyDeferred = async { readingSessionRepository.getDailyStatsBetween(from, until) }
            val booksDeferred = async {
                readingSessionRepository.getReadingTimeByDayAndPublicationBetween(from, until, JOURNAL_DAY_MIN_DURATION_MS)
            }
            val daily = dailyDeferred.await()
            val dayBooks = booksDeferred.await()

            // Une seule lecture de la bibliothèque pour toute l'année, jamais une par livre (K8).
            val publications = if (dayBooks.isEmpty()) {
                emptyMap()
            } else {
                publicationRepository.observeAll().first().associateBy { it.id }
            }
            val booksByDate = dayBooks
                .groupBy { LocalDate.parse(it.date) }
                .mapValues { (_, times) ->
                    times.mapNotNull { time ->
                        publications[time.publicationId]?.let {
                            JournalBook(it.id, it.title.cleanedForDisplay(), it.coverUri, time.durationMs)
                        }
                    }.sortedByDescending { it.durationMs }
                }
                .filterValues { it.isNotEmpty() }

            ReadingJournal(
                year = year,
                minutesByDate = daily.associate { LocalDate.parse(it.date) to (it.visualMs + it.ttsMs) / 60_000L },
                booksByDate = booksByDate,
            )
        }
    }
}
