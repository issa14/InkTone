package com.inktone.domain.model

import com.inktone.domain.valueobject.ContentLanguage

enum class PublicationFormat {
    EPUB,
    TXT,
    PDF,

    /** Bande dessinée : archive ZIP d'images, une par page. */
    CBZ,
    ;

    /** Pages dessinées une fois pour toutes, affichées telles quelles : page = chapitre, sans recomposition. */
    val hasFixedPages: Boolean get() = this == PDF || this == CBZ

    /** Le livre peut porter du texte : recherche, dictionnaire et narration ont un objet. */
    val canHaveText: Boolean get() = this != CBZ
}

/** Disposition des pages d'un PDF à l'écran. */
enum class PdfLayout {
    /** Une page à la fois, tournée d'un glissement horizontal. */
    PAGED,

    /** Les pages les unes sous les autres, défilées verticalement. */
    CONTINUOUS,

    /** Le texte extrait des pages, mis en forme comme un EPUB, en défilement. */
    TEXT,
}

/**
 * Œuvre importée dans la bibliothèque (Blueprint §3.3).
 *
 * `seriesName`/`seriesIndex`/`isFavorite`/`subjects` font partie du
 * modèle dès la v1 (acquis K11 — extraction via `belongsTo` Readium et
 * `subjects` peuplés à l'import, pas une évolution future).
 *
 * `pageCount` (Lot 12, tâche 12.4) — la définition précise annoncée ici
 * depuis la revue B5 : `null` pour un format reflowable (EPUB/TXT, pas de
 * pagination fixe), un entier strictement positif pour un format paginé
 * (PDF). Distinct de `chapterCount`, qui reste la structure de lecture/
 * recherche générique — les deux coïncident numériquement pour un PDF
 * (page = chapitre, `PdfPublicationParser`) mais portent des intentions
 * différentes, jamais fusionnés en un champ générique ambigu.
 *
 * `chapterLengths` — longueur de chaque chapitre (EPUB/TXT), base de la
 * progression ([progressionAt]). `null` tant qu'elle n'est pas calculée
 * (livre importé avant son existence, en attente de
 * `BackfillChapterLengthsUseCase`) ou pour un PDF, dont la progression se
 * compte en pages.
 */
data class Publication(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val language: String? = null,
    val description: String? = null,
    val coverUri: String? = null,
    /**
     * Format de l'image de couverture (largeur / hauteur), mesuré quand elle est enregistrée :
     * les écrans l'affichent entière sans attendre son chargement. `null` = inconnu.
     */
    val coverAspectRatio: Float? = null,
    val format: PublicationFormat,
    val fileUri: String,
    val fileHash: String,
    val fileSize: Long,
    val chapterCount: Int,
    val pageCount: Int? = null,
    val chapterLengths: ChapterLengths? = null,
    /** Sommaire rangé par position, pour nommer une position sans rouvrir le livre ; `null` tant qu'il n'est pas calculé. */
    val chapterHeadings: ChapterHeadings? = null,
    /**
     * Nom de série tel qu'il vient des métadonnées du livre (ou saisi par l'utilisateur quand
     * [seriesManualOverride] est vrai). **Jamais réécrit** par la normalisation ni par la passe
     * globale : c'est la donnée d'origine, celle qui survit à une réindexation ou à un export.
     */
    val seriesName: String? = null,
    /**
     * Numéro de tome du fichier (ou de la saisie manuelle), **jamais réécrit par un calcul**.
     * Le tome effectif, corrigé et complété, est [seriesEffectiveIndex]. Décimal possible (1,5).
     */
    val seriesIndex: Float? = null,
    /** Clé canonique de regroupement ([SeriesNormalizer.normalize]) : le filtre Room s'appuie sur elle. */
    val seriesNormalizedKey: String? = null,
    /** Nom affiché de la série, sans son tome ; recalculable sauf surcharge manuelle. */
    val seriesDisplayName: String? = null,
    /** Classement de l'entrée ([SeriesStatus]) ; recalculable sauf surcharge manuelle. */
    val seriesStatus: SeriesStatus? = null,
    /** Provenance de la série effective ([SeriesSource]) ; `null` tant qu'aucune passe n'a tourné. */
    val seriesSource: SeriesSource? = null,
    /**
     * Tome calculé par la résolution globale, distinct de [seriesIndex] qui reste strictement la
     * donnée du fichier. Pour une série déclarée, il porte l'index corrigé (Calibre 1.0).
     */
    val seriesDerivedIndex: Float? = null,
    /**
     * Version de l'algorithme de dérivation qui a produit les champs ci-dessus ; 0 = jamais dérivé.
     * Elle rend la passe globale idempotente et signale un changement de règles.
     */
    val seriesDerivedVersion: Int = 0,
    /** Vrai dès qu'une intervention manuelle a fixé nom/statut : elle prime sur tout calcul. */
    val seriesManualOverride: Boolean = false,
    val isFavorite: Boolean = false,
    val isPinned: Boolean = false,
    val subjects: List<String> = emptyList(),
    val isDrmProtected: Boolean = false,
    val importDate: Long,
    val lastOpened: Long? = null,
    /** Version du parseur pour laquelle les positions de ce livre sont ancrées (ADR-027) ; 0 = pas encore. */
    val locatorAnchorVersion: Int = 0,
    /** Version de l'index plein texte complet de ce livre ; 0 = incomplet ou à refaire (audit UX D11). */
    val searchIndexVersion: Int = 0,
    /**
     * Versions (parseur, index) pour lesquelles le rafraîchissement de fond a échoué ; le livre
     * n'est plus retenté avant qu'elles changent. `null` = aucun échec en cours.
     */
    val refreshFailedFor: String? = null,
    /**
     * Date (ms) à laquelle le livre a été terminé pour la première fois ([isFinishedAt]) ;
     * `null` s'il ne l'est pas. Jamais effacée par une relecture.
     */
    val finishedAt: Long? = null,
    /** PDF : pages affichées sans leurs marges blanches, choix propre à ce livre. */
    val cropsPdfMargins: Boolean = false,
    /** PDF : disposition des pages, choix propre à ce livre. */
    val pdfLayout: PdfLayout = PdfLayout.PAGED,
    /** PDF en mode Page : deux pages côte à côte en paysage, choix propre à ce livre. */
    val showsPdfSpreads: Boolean = false,
    /** Pages fixes tournées de droite à gauche (manga), choix propre à ce livre. */
    val readsRightToLeft: Boolean = false,
    /**
     * Date (ms) de la dernière édition du titre ou des auteurs par l'utilisateur ; `null` = jamais
     * édité. Arbitre la propagation de ces métadonnées entre appareils (dernier écrit gagne).
     */
    val metadataUpdatedAt: Long? = null,
    /** Étiquettes posées par le lecteur ([Tags]), dans l'ordre où il les a posées. */
    val tags: List<String> = emptyList(),
    /**
     * Date (ms) de la dernière modification des étiquettes de ce livre ; `null` = jamais
     * modifiées. Arbitre leur propagation entre appareils, à part du titre et des auteurs.
     */
    val tagsUpdatedAt: Long? = null,
    /**
     * Genres choisis par le lecteur, qui priment sur ceux déduits des sujets ([genres]) ; `null` =
     * jamais choisis. Un ensemble vide est un choix : le livre n'a aucun genre.
     */
    val chosenGenres: Set<Genre>? = null,
    /** Date (ms) du dernier choix de genres ou retour à la déduction ; arbitre leur propagation entre appareils. */
    val genresUpdatedAt: Long? = null,
    /**
     * Genres des autres tomes de sa série, repris par un livre qui n'en a aucun ([genres]). Posés
     * par le dépôt à la lecture ([withSeriesGenres]), jamais enregistrés : ils suivent les tomes.
     */
    val seriesGenres: Set<Genre> = emptySet(),
    /** [coverUri] est une image choisie par le lecteur : la reconstruction des couvertures la garde. */
    val hasChosenCover: Boolean = false,
) {
    init {
        require(title.isNotBlank()) { "title ne peut pas être vide" }
        require(chapterCount >= 0) { "chapterCount doit être positif ou nul" }
        require(pageCount == null || pageCount > 0) { "pageCount doit être strictement positif si renseigné" }
        require(chapterLengths == null || chapterLengths.values.size == chapterCount) {
            "chapterLengths doit compter exactement chapterCount chapitres"
        }
        require(fileSize >= 0) { "fileSize doit être positif ou nul" }
        require(coverAspectRatio == null || coverAspectRatio > 0f) { "coverAspectRatio doit être strictement positif si renseigné" }
        require(fileHash.isNotBlank()) { "fileHash ne peut pas être vide (détection de doublons K-issue)" }
        require(finishedAt == null || finishedAt >= 0) { "finishedAt doit être positif si renseigné" }
        require(tags == Tags.normalize(tags)) { "tags doit être nettoyé et sans doublon (Tags.normalize)" }
    }

    /** Langue dans laquelle découper, lire et césurer ce livre ([ContentLanguage.ofBook]). */
    val contentLanguage: ContentLanguage get() = ContentLanguage.ofBook(language)

    /**
     * Tome affiché et utilisé pour l'ordre : la saisie manuelle, sinon le tome calculé, sinon
     * celui du fichier. `seriesIndex` n'est jamais réécrit par un calcul ; la surcharge manuelle
     * en est la seule exception, puisqu'elle est une décision de l'utilisateur.
     */
    val seriesEffectiveIndex: Float?
        get() = when {
            seriesManualOverride -> seriesIndex
            // Une série calculée n'emprunte jamais l'index brut : il peut être un numéro de
            // catalogue Calibre (« Littérature » 7468) quand la métadonnée est poubelle.
            seriesSource != null -> seriesDerivedIndex
            else -> seriesDerivedIndex ?: seriesIndex
        }
}
