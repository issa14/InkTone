package com.inktone.domain.service

import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterLengths

/**
 * Cache disque de la pré-analyse des chapitres d'une publication (Lot 22,
 * Palier A) : le travail lourd du parsing HTML (`Jsoup`) et du découpage de
 * phrases, relu à chaque ouverture au lieu d'être refait (5–84 ms contre
 * 32–202 ms par chapitre, mesuré sur Snapdragon 680).
 *
 * Décision 1 (Lot 22) : fichier sérialisé par publication, **pas Room**. Les
 * blocs de chapitre sont des blobs lus séquentiellement, jamais interrogés :
 * Room ferait payer une migration à chaque évolution du parseur.
 *
 * ## Cache plafonné (lot Stockage allégé)
 *
 * Seuls les livres OUVERTS ont une pré-analyse : elle est construite à la
 * première ouverture d'un livre ([PreAnalysisScheduler]), et le cache est
 * ramené sous son plafond en octets, le livre ouvert le moins récemment
 * sortant le premier. L'import n'en écrit plus : persister celle de toute la
 * bibliothèque coûtait 1,5 Go pour 538 livres. Rien d'autre que le Lecteur
 * ne la lit : index de recherche, longueurs de chapitres et ré-ancrage des
 * positions sont refaits en mémoire par `RefreshStalePreAnalysesUseCase`.
 *
 * Le cache est **versionné** (version du format + version du parseur) et
 * **clé par le `fileHash`** calculé à l'import : il n'est jamais servi pour
 * une source différente, ni après une évolution du format ou du parseur.
 *
 * ## Purge
 *
 * Le fichier n'étant pas une table Room, la purge à la suppression d'une
 * publication est du code explicite ([delete]), testé.
 */
interface PreAnalysisStore {

    /**
     * Persiste la pré-analyse complète d'une publication.
     *
     * @param publicationId Identifiant de la publication (clé de fichier).
     * @param fileHash Hash SHA-256 de la source — sert à invalider le
     *   cache si le fichier change.
     * @param chapters Chapitres déjà parsés (blocs + phrases), dans
     *   l'ordre du spine.
     */
    suspend fun save(publicationId: String, fileHash: String, chapters: List<Chapter>)

    /**
     * Relit la pré-analyse persistée d'UN chapitre — jamais celle du livre
     * entier : la pré-analyse d'un gros livre atteint plusieurs dizaines de
     * Mo (25 Mo, 181 chapitres, pour L'Arcane des Épées), dont la lecture
     * complète prenait ~10 s sur V2206 pour n'afficher qu'un chapitre.
     *
     * @return Le chapitre persisté, ou `null` si la pré-analyse est absente,
     *   corrompue, périmée (version du format/parseur différente, ou
     *   [fileHash] divergent de celui enregistré à l'écriture), ou si elle
     *   ne contient pas [chapterHref].
     */
    suspend fun loadChapter(publicationId: String, fileHash: String, chapterHref: String): Chapter?

    /**
     * Vrai si une pré-analyse VALIDE existe pour [publicationId] — mêmes
     * critères que [loadChapter] (version du format, version du parseur,
     * [fileHash]) ; seul l'en-tête est lu. Sert à décider d'une
     * régénération.
     */
    suspend fun isFresh(publicationId: String, fileHash: String): Boolean

    /**
     * Longueurs des chapitres de la pré-analyse VALIDE de [publicationId]
     * (mêmes critères que [loadChapter]), dans l'ordre où ils ont été
     * enregistrés — même résultat que `ChapterLengths.of` appliqué à la liste
     * passée à [save], mais lue un chapitre à la fois : jamais le livre
     * entier en mémoire. `null` si la pré-analyse est absente, périmée ou
     * incomplète.
     */
    suspend fun chapterLengths(publicationId: String, fileHash: String): ChapterLengths?

    /** Supprime la pré-analyse d'une publication (purge à sa suppression). */
    suspend fun delete(publicationId: String)

    /** Vrai si une pré-analyse existe pour [publicationId], même périmée : le livre a été ouvert. */
    suspend fun exists(publicationId: String): Boolean

    /** Ramène le cache sous son plafond, en retirant d'abord les livres ouverts le moins récemment. */
    suspend fun trimToBudget()
}
