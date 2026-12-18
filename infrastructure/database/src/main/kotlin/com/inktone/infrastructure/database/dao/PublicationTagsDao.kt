package com.inktone.infrastructure.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.inktone.infrastructure.database.entity.PublicationEntity

/**
 * Étiquettes et genres choisis des livres. Renommer une étiquette réécrit tous ses livres : une seule transaction,
 * pour que la bibliothèque ne voie jamais un renommage à moitié fait ni ne se recalcule par livre.
 */
@Dao
abstract class PublicationTagsDao {
    @Query("SELECT * FROM publications WHERE id = :id")
    protected abstract suspend fun getById(id: String): PublicationEntity?

    @Update
    protected abstract suspend fun update(entity: PublicationEntity)

    /**
     * Lecture-modification-écriture de l'entité entière : la liste passe par son convertisseur,
     * ce qu'une liste liée dans un `@Query` ne garantit pas (Room l'y déplierait en `IN`).
     */
    @Transaction
    open suspend fun setTags(tagsById: Map<String, List<String>>, updatedAt: Long) {
        tagsById.forEach { (id, tags) ->
            val current = getById(id) ?: return@forEach
            update(current.copy(tags = tags, tagsUpdatedAt = updatedAt))
        }
    }

    /** Genres choisis, sérialisés ([PublicationEntity.chosenGenres]) ; `null` rend la déduction. */
    @Transaction
    open suspend fun setChosenGenres(genresById: Map<String, String?>, updatedAt: Long) {
        genresById.forEach { (id, genres) ->
            val current = getById(id) ?: return@forEach
            update(current.copy(chosenGenres = genres, genresUpdatedAt = updatedAt))
        }
    }
}
