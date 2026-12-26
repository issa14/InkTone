package com.inktone.domain.repository

import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.Genre
import com.inktone.domain.model.Publication
import com.inktone.domain.model.SeriesStatus
import kotlinx.coroutines.flow.Flow

interface PublicationRepository {
    fun observeAll(): Flow<List<Publication>>

    /**
     * Filtre la bibliothèque (Tâche 6.5). [value] est ignoré sauf pour
     * [FilterMode.SERIES] (clé canonique de série, jamais le libellé affiché), [FilterMode.GENRE] (nom de
     * `Genre`, sinon les livres sans genre), [FilterMode.TAG] (nom d'étiquette, casse et accents
     * ignorés) et [FilterMode.BY_AUTHOR] (nom d'auteur exact).
     */
    fun observeFiltered(mode: FilterMode, value: String? = null): Flow<List<Publication>>
    suspend fun getById(id: String): Publication?
    suspend fun getByFileHash(hash: String): Publication?
    suspend fun insert(publication: Publication)
    suspend fun update(publication: Publication)
    suspend fun delete(id: String)
    suspend fun setFavorite(id: String, isFavorite: Boolean)
    suspend fun setPinned(id: String, isPinned: Boolean)

    /** Remplace la langue déclarée du livre (étiquette BCP 47) : seul l'import l'écrit sinon. */
    suspend fun setLanguage(id: String, language: String)
    suspend fun setCropsPdfMargins(id: String, cropsMargins: Boolean)
    suspend fun setShowsPdfSpreads(id: String, showsSpreads: Boolean)

    /** Sens de lecture des pages fixes de ce livre. */
    suspend fun setReadsRightToLeft(id: String, rightToLeft: Boolean)
    suspend fun setPdfLayout(id: String, layout: com.inktone.domain.model.PdfLayout)
    suspend fun setLastOpened(id: String, lastOpened: Long)

    /**
     * Pose la couverture d'une publication (Lot 19). `null` = couverture
     * par défaut (dégradé procédural de `BookCover`), toute valeur non
     * nulle = chemin local de l'image extraite.
     */
    suspend fun setCoverUri(id: String, coverUri: String?)

    /** Couverture, son format et sa provenance ([Publication.hasChosenCover]) d'un seul coup. */
    suspend fun setCover(id: String, coverUri: String?, aspectRatio: Float?, chosen: Boolean)

    /** Résumé et sujets trouvés en ligne ; `null` laisse le champ tel quel. */
    suspend fun setOnlineMetadata(id: String, description: String?, subjects: List<String>?)

    /** Pose le format de la couverture (largeur / hauteur) ; `null` = inconnu. */
    suspend fun setCoverAspectRatio(id: String, aspectRatio: Float?)

    /** Pose la date de fin de lecture si elle manque ; une date déjà posée n'est jamais réécrite. */
    suspend fun setFinishedAtIfAbsent(id: String, finishedAt: Long)

    /** Retire la date de fin de lecture : le livre n'a pas été achevé. */
    suspend fun clearFinishedAt(id: String)

    /**
     * Remplace le titre et les auteurs d'un livre et marque l'édition de la date [updatedAt],
     * qui arbitre la propagation entre appareils (dernier écrit gagne). [title] doit être non
     * vierge ; [authors] peut être vide.
     */
    suspend fun setMetadata(id: String, title: String, authors: List<String>, updatedAt: Long)

    /**
     * Remplace les étiquettes de plusieurs livres d'un seul geste (renommer une étiquette touche
     * tous ses livres) et marque chacun de la date [updatedAt], qui arbitre leur propagation entre
     * appareils. Chaque liste est passée par [com.inktone.domain.model.Tags.normalize] ; un
     * identifiant inconnu est ignoré.
     */
    suspend fun setTags(tagsById: Map<String, List<String>>, updatedAt: Long)

    /** Genres choisis par livre (`null` : retour à la déduction), tous datés de [updatedAt]. */
    suspend fun setChosenGenres(genresById: Map<String, Set<Genre>?>, updatedAt: Long)

    /**
     * Écrit la forme dérivée d'une série (clé, nom affiché, statut, provenance, tome calculé,
     * version) sans toucher au nom ni au tome d'origine. Utilisée par l'import et par la passe
     * globale ; ignorée par l'implémentation sur un livre dont [Publication.seriesManualOverride]
     * est vrai (seule la version est alors avancée).
     */
    suspend fun setDerivedSeries(
        id: String,
        normalizedKey: String?,
        displayName: String?,
        status: SeriesStatus?,
        version: Int,
        source: com.inktone.domain.model.SeriesSource? = null,
        /** Tome calculé, jamais écrit dans `seriesIndex` (donnée du fichier). */
        derivedIndex: Float? = null,
    )

    /**
     * Surcharge manuelle du nom de série d'un livre (et de son tome) : pose
     * [Publication.seriesManualOverride] à vrai, plus jamais écrasée par un calcul.
     * `seriesName = null` retire le livre de toute série.
     */
    suspend fun overrideSeries(id: String, seriesName: String?, seriesIndex: Float?)

    /** Enregistre la version du parseur pour laquelle les positions du livre sont ancrées (ADR-027). */
    suspend fun setLocatorAnchorVersion(id: String, version: Int)

    /** Enregistre la version de l'index plein texte complet du livre ; 0 le déclare à refaire (audit UX D11). */
    suspend fun setSearchIndexVersion(id: String, version: Int)

    /** Enregistre les versions pour lesquelles le rafraîchissement de fond a échoué ; `null` l'efface. */
    suspend fun setRefreshFailedFor(id: String, versions: String?)

    /** Fait pointer une publication sur un autre fichier du même livre (copie privée, ADR-028). */
    suspend fun setFileUri(id: String, fileUri: String)

    /**
     * Pose les longueurs de chapitres d'une publication (base de sa
     * progression, voir [com.inktone.domain.model.ChapterLengths]) —
     * écrites après l'insertion, une fois le livre entier analysé.
     */
    suspend fun setChapterLengths(id: String, chapterLengths: ChapterLengths)

    /**
     * Remplace d'un seul geste le nombre de chapitres et leurs longueurs, quand la structure du livre
     * a changé (page de couverture ajoutée ou retirée, audit UX D1, D4). [chapterLengths] compte
     * exactement [chapterCount] chapitres.
     */
    suspend fun setChapterStructure(id: String, chapterCount: Int, chapterLengths: ChapterLengths)

    /** Pose le sommaire rangé par position d'une publication ([com.inktone.domain.model.ChapterHeadings]). */
    suspend fun setChapterHeadings(id: String, chapterHeadings: com.inktone.domain.model.ChapterHeadings)

    /** Remet TOUTES les couvertures à la valeur par défaut (`null`). */
    suspend fun resetAllCoversToDefault()

    // ───── Audit fix : COUNT pour le dashboard (pas .first().size) ─────
    suspend fun countFiltered(mode: FilterMode): Int
}
