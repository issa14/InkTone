package com.inktone.core.testing.fake

import com.inktone.domain.model.DailyReadingStats
import com.inktone.domain.model.GlobalReadingStats
import com.inktone.domain.model.BookReadingTime
import com.inktone.domain.model.DailyBookReadingTime
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.repository.ReadingSessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FakeReadingSessionRepository : ReadingSessionRepository {
    private val state = MutableStateFlow<List<ReadingSession>>(emptyList())

    override suspend fun insert(session: ReadingSession) {
        state.value = state.value + session
    }

    override suspend fun getAllForPublication(publicationId: String): List<ReadingSession> =
        state.value.filter { it.publicationId == publicationId }

    override suspend fun getAll(): List<ReadingSession> = state.value

    override suspend fun getTotalDurationForDate(date: String): Long {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        return state.value
            .filter { session ->
                val sessionDate = dateFormat.format(Date(session.startedAt))
                sessionDate == date
            }
            .sumOf { it.durationMs }
    }

    // Lot Statistiques Palier 1 — stubs pour les nouvelles méthodes d'agrégation
    override suspend fun getTotalStats(): GlobalReadingStats {
        val sessions = getAll()
        return GlobalReadingStats(
            totalVisualMs = sessions.sumOf { it.visualDurationMs },
            totalTtsMs = sessions.sumOf { it.ttsDurationMs },
            booksInteracted = sessions.map { it.publicationId }.distinct().size,
            totalWordsRead = sessions.sumOf { it.wordsRead.toLong() },
        )
    }

    override suspend fun getDailyStatsSince(sinceTimestamp: Long): List<DailyReadingStats> =
        getAll()
            .filter { it.startedAt >= sinceTimestamp }
            .groupBy {
                SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(it.startedAt))
            }
            .map { (date, sessions) ->
                DailyReadingStats(
                    date = date,
                    visualMs = sessions.sumOf { it.visualDurationMs },
                    ttsMs = sessions.sumOf { it.ttsDurationMs },
                )
            }
            .sortedBy { it.date }

    override suspend fun getDistinctReadingDays(): List<String> =
        getAll()
            .map { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(it.startedAt)) }
            .distinct()
            .sortedDescending()

    override suspend fun getLastReadPublicationId(): String? =
        getAll().maxByOrNull { it.endedAt ?: 0L }?.publicationId

    override suspend fun getByPublicationId(bookId: String): List<ReadingSession> =
        getAll().filter { it.publicationId == bookId }

    // ───── Audit fix : requêtes ciblées ─────
    /** Miroir exact du filtre SQL de `ReadingSessionDao` : fragments à dominante visuelle. */
    override suspend fun getRecentSessionsWithWords(limit: Int): List<ReadingSession> =
        getAll()
            .filter { it.visualWordsRead > 0 && it.visualDurationMs > 0 }
            .sortedByDescending { it.startedAt }
            .take(limit)

    override suspend fun getDistinctPublicationIds(): List<String> =
        getAll().map { it.publicationId }.distinct()

    override suspend fun getDailyStatsBetween(from: Long, until: Long): List<DailyReadingStats> =
        getAll().filter { it.startedAt in from until until }
            .groupBy { dayOf(it.startedAt) }
            .map { (date, sessions) -> DailyReadingStats(date, sessions.sumOf { it.visualDurationMs }, sessions.sumOf { it.ttsDurationMs }) }
            .sortedBy { it.date }

    /** Miroir de la requête groupée : sans livre en bibliothèque à vérifier, le faux n'en connaît pas. */
    override suspend fun getReadingTimeByPublicationBetween(from: Long, until: Long, minDurationMs: Long): List<BookReadingTime> =
        getAll().filter { it.startedAt in from until until }
            .groupBy { it.publicationId }
            .map { (id, sessions) -> BookReadingTime(id, sessions.sumOf { it.durationMs }) }
            .filter { it.durationMs >= minDurationMs }
            .sortedByDescending { it.durationMs }

    override suspend fun getSessionsWithWordsBetween(from: Long, until: Long): List<ReadingSession> =
        getAll().filter { it.visualWordsRead > 0 && it.visualDurationMs > 0 && it.startedAt in from until until }

    /** Miroir de la requête groupée par jour et par livre. */
    override suspend fun getReadingTimeByDayAndPublicationBetween(from: Long, until: Long, minDurationMs: Long): List<DailyBookReadingTime> =
        getAll().filter { it.startedAt in from until until }
            .groupBy { dayOf(it.startedAt) to it.publicationId }
            .map { (key, sessions) -> DailyBookReadingTime(key.first, key.second, sessions.sumOf { it.durationMs }) }
            .filter { it.durationMs >= minDurationMs }
            .sortedWith(compareBy<DailyBookReadingTime> { it.date }.thenByDescending { it.durationMs })

    override suspend fun getLastSessionEndByPublication(): Map<String, Long> =
        getAll().groupBy { it.publicationId }.mapValues { (_, sessions) -> sessions.maxOf { it.endedAt ?: it.startedAt } }

    private fun dayOf(millis: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(millis))
}
