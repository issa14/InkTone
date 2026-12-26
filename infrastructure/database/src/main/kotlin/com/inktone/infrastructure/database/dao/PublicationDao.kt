package com.inktone.infrastructure.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.inktone.infrastructure.database.entity.PublicationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PublicationDao {
    @Query("SELECT * FROM publications ORDER BY lastOpened DESC")
    fun observeAll(): Flow<List<PublicationEntity>>

    /**
     * Filtre structurel (Tâche 6.5) — `mode` reçoit le nom de [FilterMode]
     * (`FAVORITES`, `SERIES`, `UNREAD`) ; `GENRE`, `BY_AUTHOR`, `IN_PROGRESS` et
     * `READ` ne passent pas par cette requête : listes sérialisées en colonne
     * ou progression calculée, filtrées côté Kotlin par `RoomPublicationRepository`
     * (audit UX B2). Jointure `reading_states` unique (§6.5.3) : pas une requête
     * par publication pour connaître son état de lecture.
     */
    @Query(
        """
        SELECT p.* FROM publications p
        LEFT JOIN reading_states rs ON p.id = rs.publicationId
        WHERE
            (:mode != 'FAVORITES' OR p.isFavorite = 1)
            AND (:mode != 'SERIES' OR p.seriesNormalizedKey = :value)
            AND (:mode != 'UNREAD' OR (rs.publicationId IS NULL AND p.finishedAt IS NULL))
        ORDER BY p.lastOpened DESC
        """,
    )
    fun observeFiltered(mode: String, value: String?): Flow<List<PublicationEntity>>

    @Query("SELECT * FROM publications WHERE id = :id")
    suspend fun getById(id: String): PublicationEntity?

    @Query("SELECT * FROM publications WHERE fileHash = :hash LIMIT 1")
    suspend fun getByFileHash(hash: String): PublicationEntity?

    /** Tomes d'une série, par clé calculée : leurs genres servent aux tomes qui n'en ont pas. */
    @Query("SELECT * FROM publications WHERE seriesNormalizedKey = :key")
    suspend fun getBySeriesKey(key: String): List<PublicationEntity>

    /**
     * `@Insert` sans `onConflict` = `OnConflictStrategy.ABORT` (défaut
     * Room) — délibéré, pas un oubli. `REPLACE` faisait un DELETE+INSERT
     * réel sur conflit d'id, qui cascadait silencieusement vers
     * `ReadingState`/`Bookmark`/`Annotation` (`ON DELETE CASCADE`) —
     * découvert Tâche 7.1 via `bootstrapAndOpenFixture` (scaffolding qui
     * réinsère le même id à chaque lancement). `ImportPublicationUseCase`
     * (Tâche 6.1) vérifie déjà les doublons par hash AVANT d'appeler cette
     * méthode : `REPLACE` n'était donc jamais censé se déclencher en usage
     * réel — juste un filet qui masquait un vrai bug de perte de données
     * au lieu de le faire échouer bruyamment. Un futur besoin de
     * « réimporter en gardant le même id » sera une méthode dédiée
     * (ex. `upsertPreservingChildren()`), jamais un `insert()` ambigu.
     */
    @Insert
    suspend fun insert(entity: PublicationEntity)

    @Update
    suspend fun update(entity: PublicationEntity)

    @Query("DELETE FROM publications WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE publications SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE publications SET isPinned = :isPinned WHERE id = :id")
    suspend fun setPinned(id: String, isPinned: Boolean)

    @Query("UPDATE publications SET language = :language WHERE id = :id")
    suspend fun setLanguage(id: String, language: String)

    @Query("UPDATE publications SET lastOpened = :lastOpened WHERE id = :id")
    suspend fun setLastOpened(id: String, lastOpened: Long)

    /** Longueurs de chapitres, CSV d'entiers (voir `PublicationEntity.chapterLengths`). */
    @Query("UPDATE publications SET chapterLengths = :chapterLengths WHERE id = :id")
    suspend fun setChapterLengths(id: String, chapterLengths: String)

    /** Nombre de chapitres et leurs longueurs, écrits ensemble : l'un ne va pas sans l'autre (audit UX D1, D4). */
    @Query("UPDATE publications SET chapterCount = :chapterCount, chapterLengths = :chapterLengths WHERE id = :id")
    suspend fun setChapterStructure(id: String, chapterCount: Int, chapterLengths: String)

    // ───── Lot 19 : couvertures ─────

    @Query("UPDATE publications SET coverUri = :coverUri WHERE id = :id")
    suspend fun setCoverUri(id: String, coverUri: String?)

    @Query("UPDATE publications SET coverUri = :coverUri, coverAspectRatio = :aspectRatio, hasChosenCover = :chosen WHERE id = :id")
    suspend fun setCover(id: String, coverUri: String?, aspectRatio: Float?, chosen: Boolean)

    @Query("UPDATE publications SET description = :description WHERE id = :id")
    suspend fun setDescription(id: String, description: String)

    @Query("UPDATE publications SET subjects = :subjects WHERE id = :id")
    suspend fun setSubjects(id: String, subjects: List<String>)

    @Query("UPDATE publications SET coverAspectRatio = :aspectRatio WHERE id = :id")
    suspend fun setCoverAspectRatio(id: String, aspectRatio: Float?)

    /** Pose la date de fin si elle manque ; une date déjà posée n'est jamais réécrite. */
    @Query("UPDATE publications SET finishedAt = :finishedAt WHERE id = :id AND finishedAt IS NULL")
    suspend fun setFinishedAtIfAbsent(id: String, finishedAt: Long)

    @Query("UPDATE publications SET finishedAt = NULL WHERE id = :id")
    suspend fun clearFinishedAt(id: String)

    @Query("UPDATE publications SET cropsPdfMargins = :cropsMargins WHERE id = :id")
    suspend fun setCropsPdfMargins(id: String, cropsMargins: Boolean)

    @Query("UPDATE publications SET showsPdfSpreads = :showsSpreads WHERE id = :id")
    suspend fun setShowsPdfSpreads(id: String, showsSpreads: Boolean)

    @Query("UPDATE publications SET readsRightToLeft = :rightToLeft WHERE id = :id")
    suspend fun setReadsRightToLeft(id: String, rightToLeft: Boolean)

    @Query("UPDATE publications SET pdfLayout = :layout WHERE id = :id")
    suspend fun setPdfLayout(id: String, layout: String)

    @Query("UPDATE publications SET locatorAnchorVersion = :version WHERE id = :id")
    suspend fun setLocatorAnchorVersion(id: String, version: Int)

    @Query("UPDATE publications SET searchIndexVersion = :version WHERE id = :id")
    suspend fun setSearchIndexVersion(id: String, version: Int)

    @Query("UPDATE publications SET refreshFailedFor = :versions WHERE id = :id")
    suspend fun setRefreshFailedFor(id: String, versions: String?)

    /**
     * Forme dérivée d'une série (clé de regroupement, nom affiché, statut, provenance, tome
     * calculé, version). Jamais le nom brut ni `seriesIndex` : ils restent la donnée d'origine.
     */
    @Query(
        """
        UPDATE publications
        SET seriesNormalizedKey = :normalizedKey, seriesDisplayName = :displayName,
            seriesStatus = :status, seriesSource = :source, seriesDerivedIndex = :derivedIndex,
            seriesDerivedVersion = :version
        WHERE id = :id AND seriesManualOverride = 0
        """,
    )
    suspend fun setDerivedSeries(
        id: String,
        normalizedKey: String?,
        displayName: String?,
        status: String?,
        source: String?,
        derivedIndex: Float?,
        version: Int,
    )

    /** Avance la version de dérivation sans toucher aux valeurs (surcharge manuelle). */
    @Query("UPDATE publications SET seriesDerivedVersion = :version WHERE id = :id")
    suspend fun setSeriesDerivedVersion(id: String, version: Int)

    /** Surcharge manuelle : le nom saisi devient la donnée brute, la dérivation suit, et prime. */
    @Query(
        """
        UPDATE publications
        SET seriesName = :seriesName, seriesIndex = :seriesIndex, seriesNormalizedKey = :normalizedKey,
            seriesDisplayName = :displayName, seriesStatus = :status, seriesSource = 'MANUAL',
            seriesDerivedIndex = NULL, seriesDerivedVersion = :version, seriesManualOverride = 1
        WHERE id = :id
        """,
    )
    suspend fun overrideSeries(
        id: String,
        seriesName: String?,
        seriesIndex: Float?,
        normalizedKey: String?,
        displayName: String?,
        status: String?,
        version: Int,
    )

    /** Sommaire rangé par position, en JSON (voir `PublicationEntity.chapterHeadings`). */
    @Query("UPDATE publications SET chapterHeadings = :chapterHeadings WHERE id = :id")
    suspend fun setChapterHeadings(id: String, chapterHeadings: String)

    /** Sommaires enregistrés, sans le reste des livres : de quoi nommer les passages de l'onglet Notes. */
    @Query("SELECT id, chapterHeadings FROM publications WHERE chapterHeadings IS NOT NULL")
    fun observeChapterHeadings(): Flow<List<PublicationChapterHeadings>>

    @Query("UPDATE publications SET fileUri = :fileUri WHERE id = :id")
    suspend fun setFileUri(id: String, fileUri: String)

    @Query("UPDATE publications SET coverUri = NULL, coverAspectRatio = NULL, hasChosenCover = 0")
    suspend fun resetAllCovers()

    // ───── Audit fix : COUNT pour le dashboard (pas .first().size) ─────

    @Query(
        """
        SELECT COUNT(*) FROM publications p
        LEFT JOIN reading_states rs ON p.id = rs.publicationId
        WHERE
            (:mode != 'FAVORITES' OR p.isFavorite = 1)
            AND (:mode != 'SERIES' OR p.seriesNormalizedKey = :value)
            AND (:mode != 'UNREAD' OR (rs.publicationId IS NULL AND p.finishedAt IS NULL))
        """
    )
    suspend fun countFiltered(mode: String, value: String? = null): Int
}

/** Ligne de [PublicationDao.observeChapterHeadings] : le sommaire d'un livre, en JSON. */
data class PublicationChapterHeadings(val id: String, val chapterHeadings: String)
