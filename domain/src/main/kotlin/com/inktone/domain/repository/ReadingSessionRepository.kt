package com.inktone.domain.repository

import com.inktone.domain.model.BookReadingTime
import com.inktone.domain.model.DailyBookReadingTime

import com.inktone.domain.model.DailyReadingStats
import com.inktone.domain.model.GlobalReadingStats
import com.inktone.domain.model.ReadingSession

/**
 * Dépôt des sessions de lecture (Lot Statistiques Palier 1).
 *
 * Les méthodes d'agrégation (`getTotalStats`, `getDailyStatsSince`,
 * `getDistinctReadingDays`, `getReadingTimeByPublicationBetween`) utilisent des
 * projections SQL natives — aucun chargement d'entités complètes
 * suivi d'une somme en mémoire.
 */
interface ReadingSessionRepository {
    suspend fun insert(session: ReadingSession)
    suspend fun getAllForPublication(publicationId: String): List<ReadingSession>
    suspend fun getAll(): List<ReadingSession>
    suspend fun getTotalDurationForDate(date: String): Long

    // Lot Statistiques Palier 1 — agrégations SQL-first
    suspend fun getTotalStats(): GlobalReadingStats
    suspend fun getDailyStatsSince(sinceTimestamp: Long): List<DailyReadingStats>
    suspend fun getDistinctReadingDays(): List<String>
    suspend fun getLastReadPublicationId(): String?
    suspend fun getByPublicationId(bookId: String): List<ReadingSession>

    // ───── Audit fix : requêtes ciblées (pas getAll) ─────
    suspend fun getRecentSessionsWithWords(limit: Int = 30): List<ReadingSession>
    suspend fun getDistinctPublicationIds(): List<String>

    // ───── Statistiques d'une période civile : [from] inclus, [until] exclu, en ms ─────

    /** Minutes lues et écoutées par jour, jour d'une séance = jour de son début, heure locale. */
    suspend fun getDailyStatsBetween(from: Long, until: Long): List<DailyReadingStats>

    /**
     * Temps par livre dans la période, en une requête groupée (K8), limité aux livres
     * encore en bibliothèque qui atteignent [minDurationMs], du plus lu au moins lu.
     */
    suspend fun getReadingTimeByPublicationBetween(from: Long, until: Long, minDurationMs: Long): List<BookReadingTime>

    /** Séances qui portent des mots lus à l'écran, même filtre que [getRecentSessionsWithWords]. */
    suspend fun getSessionsWithWordsBetween(from: Long, until: Long): List<ReadingSession>

    /**
     * Temps par jour et par livre, en une requête groupée (K8), limité aux livres encore
     * en bibliothèque qui atteignent [minDurationMs] ce jour-là ; par jour, du plus lu au moins lu.
     */
    suspend fun getReadingTimeByDayAndPublicationBetween(from: Long, until: Long, minDurationMs: Long): List<DailyBookReadingTime>

    /** Fin (ou, à défaut, début) de la dernière séance de chaque livre, en une requête groupée. */
    suspend fun getLastSessionEndByPublication(): Map<String, Long>
}
