package com.inktone.infrastructure.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.inktone.infrastructure.database.entity.ReadingSessionEntity
import com.inktone.infrastructure.database.projection.DailyStatsProjection
import com.inktone.infrastructure.database.projection.BookDurationProjection
import com.inktone.infrastructure.database.projection.DailyBookDurationProjection
import com.inktone.infrastructure.database.projection.LastSessionEndProjection
import com.inktone.infrastructure.database.projection.TotalStatsProjection

/**
 * DAO SQL-first pour les statistiques de lecture (Lot Statistiques Palier 1).
 *
 * Toutes les agrégations se font ici — aucun `.sumOf {}` ni `.groupBy {}`
 * en Kotlin pour l'historique complet. Les fonctions `date()` et `strftime()`
 * de SQLite utilisent `startedAt / 1000` (conversion ms → secondes Unix)
 * avec le modificateur `localtime` pour le fuseau horaire de l'utilisateur.
 */
@Dao
interface ReadingSessionDao {

    // ───── KPIs Globaux ─────

    @Query("""
        SELECT
            SUM(visualDurationMs) as totalVisualMs,
            SUM(ttsDurationMs) as totalTtsMs,
            COUNT(DISTINCT publicationId) as booksInteracted,
            COALESCE(SUM(wordsRead), 0) as totalWordsRead
        FROM reading_sessions
    """)
    suspend fun getTotalStats(): TotalStatsProjection

    // ───── Histogramme quotidien ─────

    @Query("""
        SELECT 
            date(startedAt / 1000, 'unixepoch', 'localtime') as date,
            SUM(visualDurationMs) as visualMs,
            SUM(ttsDurationMs) as ttsMs
        FROM reading_sessions
        WHERE startedAt >= :sinceTimestamp
        GROUP BY date
        ORDER BY date ASC
    """)
    suspend fun getDailyStatsSince(sinceTimestamp: Long): List<DailyStatsProjection>

    // ───── Streak : dates distinctes triées décroissantes ─────

    @Query("""
        SELECT DISTINCT date(startedAt / 1000, 'unixepoch', 'localtime') 
        FROM reading_sessions 
        ORDER BY 1 DESC
    """)
    suspend fun getDistinctReadingDays(): List<String>

    // ───── Livre en cours (Section 3) — dernière publication lue ─────

    @Query("""
        SELECT publicationId
        FROM reading_sessions
        WHERE publicationId IN (SELECT id FROM publications)
        ORDER BY endedAt DESC
        LIMIT 1
    """)
    suspend fun getLastReadPublicationId(): String?

    // ───── Détail par livre (Section 4) — sessions d'une publication ─────

    @Query("SELECT * FROM reading_sessions WHERE publicationId = :bookId ORDER BY startedAt DESC")
    suspend fun getByPublicationId(bookId: String): List<ReadingSessionEntity>

    // ───── Audit fix : sessions récentes avec mots pour WPM (pas getAll) ─────

    /**
     * Sessions servant au calcul de la vitesse de lecture.
     *
     * Seuls les mots lus à l'écran (`visualWordsRead`) comptent, rapportés au temps
     * visuel : la vitesse d'un fragment narré est celle du synthétiseur, réglée par
     * l'utilisateur dans les préférences de voix. Un fragment mixte garde sa part
     * visuelle (audit UX D29 c).
     * Ne pas retirer ce filtre sans retirer le KPI qu'il rend honnête.
     */
    @Query("""
        SELECT * FROM reading_sessions
        WHERE visualWordsRead > 0 AND visualDurationMs > 0
        ORDER BY startedAt DESC
        LIMIT :limit
    """)
    suspend fun getRecentSessionsWithWords(limit: Int = 30): List<ReadingSessionEntity>

    // ───── Statistiques d'une période civile : [from] inclus, [until] exclu ─────

    @Query("""
        SELECT
            date(startedAt / 1000, 'unixepoch', 'localtime') as date,
            SUM(visualDurationMs) as visualMs,
            SUM(ttsDurationMs) as ttsMs
        FROM reading_sessions
        WHERE startedAt >= :from AND startedAt < :until
        GROUP BY date
        ORDER BY date ASC
    """)
    suspend fun getDailyStatsBetween(from: Long, until: Long): List<DailyStatsProjection>

    /**
     * Une requête pour tous les livres de la période (K8), seuil appliqué par la base.
     * La somme est répétée en clair : dans HAVING et ORDER BY, `durationMs` désignerait
     * la colonne de la table, pas l'alias.
     */
    @Query("""
        SELECT publicationId, SUM(visualDurationMs + ttsDurationMs) as durationMs
        FROM reading_sessions
        WHERE startedAt >= :from AND startedAt < :until
            AND publicationId IN (SELECT id FROM publications)
        GROUP BY publicationId
        HAVING SUM(visualDurationMs + ttsDurationMs) >= :minDurationMs
        ORDER BY SUM(visualDurationMs + ttsDurationMs) DESC
    """)
    suspend fun getReadingTimeByPublicationBetween(from: Long, until: Long, minDurationMs: Long): List<BookDurationProjection>

    /** Même filtre que [getRecentSessionsWithWords], borné à la période. */
    @Query("""
        SELECT * FROM reading_sessions
        WHERE visualWordsRead > 0 AND visualDurationMs > 0
            AND startedAt >= :from AND startedAt < :until
    """)
    suspend fun getSessionsWithWordsBetween(from: Long, until: Long): List<ReadingSessionEntity>

    /** Journal de lecture : une requête pour tous les jours et livres (K8), seuil par jour appliqué par la base. */
    @Query("""
        SELECT
            date(startedAt / 1000, 'unixepoch', 'localtime') as date,
            publicationId,
            SUM(visualDurationMs + ttsDurationMs) as durationMs
        FROM reading_sessions
        WHERE startedAt >= :from AND startedAt < :until
            AND publicationId IN (SELECT id FROM publications)
        GROUP BY date, publicationId
        HAVING SUM(visualDurationMs + ttsDurationMs) >= :minDurationMs
        ORDER BY date ASC, SUM(visualDurationMs + ttsDurationMs) DESC
    """)
    suspend fun getReadingTimeByDayAndPublicationBetween(from: Long, until: Long, minDurationMs: Long): List<DailyBookDurationProjection>

    /** Fin de la dernière séance de chaque livre ; une séance non close compte par son début. */
    @Query("""
        SELECT publicationId, MAX(COALESCE(endedAt, startedAt)) as lastEndedAt
        FROM reading_sessions
        GROUP BY publicationId
    """)
    suspend fun getLastSessionEndByPublication(): List<LastSessionEndProjection>

    // ───── Audit fix : publicationIds distincts pour le sélecteur ─────

    @Query("SELECT DISTINCT publicationId FROM reading_sessions")
    suspend fun getDistinctPublicationIds(): List<String>

    // ───── Méthodes existantes conservées pour compatibilité ─────

    @Insert
    suspend fun insert(entity: ReadingSessionEntity)

    @Query("SELECT * FROM reading_sessions WHERE publicationId = :publicationId")
    suspend fun getAllForPublication(publicationId: String): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions")
    suspend fun getAll(): List<ReadingSessionEntity>

    @Query("""
        SELECT COALESCE(SUM(visualDurationMs + ttsDurationMs), 0) 
        FROM reading_sessions 
        WHERE date(startedAt / 1000, 'unixepoch', 'localtime') = :date
    """)
    suspend fun getTotalDurationForDate(date: String): Long
}
