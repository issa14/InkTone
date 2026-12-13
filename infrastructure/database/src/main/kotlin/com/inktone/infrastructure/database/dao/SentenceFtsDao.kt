package com.inktone.infrastructure.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.inktone.infrastructure.database.SentenceIndexRanges
import com.inktone.infrastructure.database.entity.SentenceFtsEntity
import com.inktone.infrastructure.database.entity.SentenceIndexRangeEntity

/**
 * Chaque écriture de l'index note les plages de `docid` de chaque livre ([SentenceIndexRangeEntity]) :
 * l'effacement d'un livre ne lit alors que ses lignes, pas tout l'index.
 */
@Dao
abstract class SentenceFtsDao {
    @Insert
    protected abstract suspend fun insertRows(entities: List<SentenceFtsEntity>): List<Long>

    @Insert
    protected abstract suspend fun insertRanges(ranges: List<SentenceIndexRangeEntity>)

    @Query("SELECT * FROM sentence_index_range WHERE publicationId = :publicationId")
    protected abstract suspend fun rangesOf(publicationId: String): List<SentenceIndexRangeEntity>

    @Query("DELETE FROM sentence_index WHERE docid BETWEEN :firstDocid AND :lastDocid")
    protected abstract suspend fun deleteRows(firstDocid: Long, lastDocid: Long)

    @Query("DELETE FROM sentence_index_range WHERE publicationId = :publicationId")
    protected abstract suspend fun deleteRanges(publicationId: String)

    @Transaction
    open suspend fun insertAll(entities: List<SentenceFtsEntity>) {
        val docids = insertRows(entities)
        val rows = docids.asSequence().zip(entities.asSequence().map { it.publicationId })
        insertRanges(SentenceIndexRanges.runsOf(rows).map { (first, last, id) -> SentenceIndexRangeEntity(first, last, id) }.toList())
    }

    @Transaction
    open suspend fun deleteForPublication(publicationId: String) {
        rangesOf(publicationId).forEach { deleteRows(it.firstDocid, it.lastDocid) }
        deleteRanges(publicationId)
    }

    /**
     * `text MATCH` et non `sentence_index MATCH` : une correspondance sur la
     * TABLE porte sur toutes ses colonnes, y compris l'identifiant du livre,
     * le chemin interne du chapitre et l'offset. Chercher « html », « text »
     * ou un nombre remontait alors toutes les phrases des livres dont un
     * chemin de fichier contient ce mot.
     *
     * Les phrases d'un livre retiré de la bibliothèque restent dans l'index
     * (aucune purge à la suppression) : la jointure les écarte, sans quoi
     * elles menaient à « Publication introuvable ».
     *
     * Borné et ordonné : sans borne, un mot courant chargeait en mémoire
     * toutes les phrases correspondantes de toute la bibliothèque, à chaque
     * frappe. Ordre de lecture (livre, chapitre, position), seul ordre qui
     * garde un sens une fois la liste tronquée. Les colonnes d'une table
     * FTS4 n'ont pas d'affinité de type : les nombres sont convertis avant
     * de trier, faute de quoi « 10 » précéderait « 2 ».
     */
    @Query(
        """
        SELECT $HIT_COLUMNS FROM (
            SELECT docid, publicationId, chapterIndex, resourceHref, charOffset, text FROM sentence_index
            WHERE text MATCH :query
                AND publicationId IN (SELECT id FROM publications)
            ORDER BY publicationId, CAST(chapterIndex AS INTEGER), CAST(charOffset AS INTEGER)
            LIMIT :limit
        ) h
        """,
    )
    abstract suspend fun searchAll(query: String, limit: Int): List<SentenceHit>

    /** Même requête que [searchAll], restreinte à un livre. */
    @Query(
        """
        SELECT $HIT_COLUMNS FROM (
            SELECT docid, publicationId, chapterIndex, resourceHref, charOffset, text FROM sentence_index
            WHERE text MATCH :query
                AND publicationId = :publicationId
                AND publicationId IN (SELECT id FROM publications)
            ORDER BY CAST(chapterIndex AS INTEGER), CAST(charOffset AS INTEGER)
            LIMIT :limit
        ) h
        """,
    )
    abstract suspend fun searchInPublication(query: String, publicationId: String, limit: Int): List<SentenceHit>

    private companion object {
        /**
         * Phrases voisines lues par `docid ± 1`, accès direct à l'index, pour les seuls résultats
         * retenus : les phrases d'un chapitre sont insérées en une fois, dans l'ordre de lecture
         * ([insertAll]), et la reconstruction les recopie dans le même ordre. La voisine n'est
         * retenue que dans le même livre, le même chapitre, et du bon côté de la position.
         */
        const val HIT_COLUMNS = """
            h.publicationId, h.chapterIndex, h.resourceHref, h.charOffset, h.text,
            (SELECT p.text FROM sentence_index p WHERE p.docid = h.docid - 1
                AND p.publicationId = h.publicationId AND p.chapterIndex = h.chapterIndex
                AND p.charOffset < h.charOffset) AS previousText,
            (SELECT n.text FROM sentence_index n WHERE n.docid = h.docid + 1
                AND n.publicationId = h.publicationId AND n.chapterIndex = h.chapterIndex
                AND n.charOffset > h.charOffset) AS nextText
        """
    }
}

/** Phrase trouvée et ses voisines du même chapitre, `null` en bord de chapitre. */
data class SentenceHit(
    val publicationId: String,
    val chapterIndex: Int,
    val resourceHref: String,
    val charOffset: Int,
    val text: String,
    val previousText: String?,
    val nextText: String?,
)
