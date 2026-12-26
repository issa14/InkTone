package com.inktone.domain.service

import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat

/**
 * Contrat implémenté par infrastructure/parser (Readium pour EPUB — voir
 * ADR-011 : encapsulé ici, jamais exposé au-delà de ce module).
 */
interface PublicationParser {
    val supportedFormats: List<PublicationFormat>

    /**
     * Parsing d'IMPORT : structure de la publication ET effets de bord
     * propres à l'import — extraction et écriture de la couverture
     * ([PublicationMetadata.coverUri]).
     */
    suspend fun parse(fileUri: String): ParseResult

    /**
     * Ouverture pour la LECTURE (Lecteur, narration) d'une publication déjà
     * importée : structure seule (chapitres, sommaire, DRM), sans aucun
     * effet de bord d'import. [PublicationMetadata.coverUri] y vaut `null` —
     * la couverture fait foi dans `Publication.coverUri`, écrite à l'import.
     *
     * Raison d'être : [parse] ré-extrayait la couverture à CHAQUE ouverture.
     * Sur un EPUB dont la couverture n'est déclarée que dans `<guide>`
     * (éditions Calibre), cela coûtait plusieurs lectures séquentielles de
     * l'archive, un décodage d'image pleine résolution et une réécriture
     * JPEG — premier affichage observé à ~7 s sur V2206 (L'Arcane des Épées).
     *
     * Reçoit la [Publication] déjà importée, pas un simple chemin :
     * - son [Publication.format] fait foi — aucune interrogation du
     *   fournisseur de fichiers pour deviner le format d'après le nom
     *   (~250 ms par requête SAF mesurés sur V2206) ;
     * - son [Publication.id] permet à l'implémentation de partager UNE
     *   ouverture de l'archive avec le chargement des chapitres et des
     *   images (K2) au lieu d'en ouvrir une de plus.
     *
     * Défaut = [parse] : un format sans effet de bord d'import (TXT) n'a
     * rien à distinguer.
     */
    suspend fun openForReading(publication: Publication): ParseResult = parse(publication.fileUri)

    /**
     * Ré-extrait la seule couverture depuis le fichier source, sans
     * re-parser le contenu (Lot 19 — « Reconstruire les couvertures »).
     *
     * Trois issues distinctes, jamais réduites à un `null` ambigu :
     * - [CoverExtractionResult.Success] avec `coverUri = null` : le format
     *   n'a pas de couverture (TXT) ou l'EPUB n'en contient aucune — c'est
     *   un résultat valide, qui pose la couverture procédurale par défaut.
     * - [CoverExtractionResult.Success] avec un chemin : couverture extraite.
     * - [CoverExtractionResult.Failure] : échec d'ouverture du fichier
     *   (permission SAF perdue, stockage démonté, fichier déplacé) — le
     *   Use Case ne doit **jamais** écraser la couverture existante.
     *
     * Défaut = [CoverExtractionResult.Failure] : un parseur qui oublie
     * d'override ne peut pas effacer silencieusement les couvertures.
     */
    suspend fun extractCover(fileUri: String): CoverExtractionResult = CoverExtractionResult.Failure
}

/**
 * Résultat d'une extraction de couverture (Lot 19) — distingue « pas de
 * couverture » de « échec d'ouverture », que la couverture existante ne
 * doit pas être écrasée par un dégradé procédural par erreur.
 */
sealed interface CoverExtractionResult {
    /** [coverAspectRatio] : format de l'image enregistrée (largeur / hauteur), `null` sans image. */
    data class Success(val coverUri: String?, val coverAspectRatio: Float? = null) : CoverExtractionResult
    data object Failure : CoverExtractionResult
}

/**
 * Jamais un échec silencieux (Blueprint §7.11) : chaque cas d'erreur
 * attendu est un type, pas une exception qui remonte au hasard.
 */
sealed interface ParseResult {
    data class Success(
        val documentModel: DocumentModel,
        val isDrmProtected: Boolean,
        val metadata: PublicationMetadata = PublicationMetadata(),
    ) : ParseResult
    data class DrmProtected(val message: String) : ParseResult
    data class Corrupted(val message: String) : ParseResult
    data class UnsupportedFormat(val format: String) : ParseResult
}

/**
 * Métadonnées portées par [ParseResult.Success] (Tâche 6.1.1) — déjà
 * réduites aux types primitifs du domaine ici : `ReadiumPublicationParser`
 * fait la traduction depuis `Metadata`/`Contributor`/`Subject` (Readium),
 * jamais exposés au-delà d'infrastructure/parser (ADR-011).
 */
data class PublicationMetadata(
    val title: String? = null,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val language: String? = null,
    val description: String? = null,
    val seriesName: String? = null,
    val seriesIndex: Float? = null,
    val subjects: List<String> = emptyList(),
    val coverUri: String? = null,
    /** Format de l'image [coverUri] (largeur / hauteur), mesuré par le parseur qui l'enregistre. */
    val coverAspectRatio: Float? = null,
    /**
     * EPUB à mise en page fixe (`rendition:layout` `pre-paginated`) : ses pages sont dessinées pour
     * un format donné, que le Lecteur recompose ; l'import le signale.
     */
    val isFixedLayout: Boolean = false,
    /** Pages fixes à tourner de droite à gauche (manga). */
    val readsRightToLeft: Boolean = false,
)
