package com.inktone.infrastructure.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "publications",
    indices = [
        Index("title"), Index("lastOpened"), Index("seriesName"), Index("seriesNormalizedKey"),
        Index("fileHash", unique = true),
    ],
)
data class PublicationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val subtitle: String?,
    val authors: List<String>,
    val publisher: String?,
    val language: String?,
    val description: String?,
    val coverUri: String?,
    // Largeur / hauteur de l'image de couverture (MIGRATION_64_65). NULL = inconnu.
    val coverAspectRatio: Float? = null,
    val format: String,
    val fileUri: String,
    val fileHash: String,
    val fileSize: Long,
    val chapterCount: Int,
    val pageCount: Int? = null,
    // Longueur de chaque chapitre, CSV d'entiers dans l'ordre de lecture
    // (MIGRATION_32_33). NULL = pas encore calculée, ou PDF.
    val chapterLengths: String? = null,
    val seriesName: String?,
    val seriesIndex: Float?,
    val isFavorite: Boolean,
    val isPinned: Boolean = false,
    val subjects: List<String>,
    val isDrmProtected: Boolean,
    val importDate: Long,
    val lastOpened: Long?,
    // Version du parseur pour laquelle les positions de ce livre ont été ancrées
    // (ADR-027, MIGRATION_37_38) ; 0 = pas encore.
    val locatorAnchorVersion: Int = 0,
    // Version de l'index plein texte complet du livre (MIGRATION_39_40) ; 0 = incomplet ou à refaire.
    val searchIndexVersion: Int = 0,
    // Versions (parseur, index) pour lesquelles le rafraîchissement de fond a échoué
    // (MIGRATION_42_43) ; null = aucun échec en cours.
    val refreshFailedFor: String? = null,
    // Sommaire rangé par position, en JSON (MIGRATION_44_45) ; null = pas encore calculé.
    val chapterHeadings: String? = null,
    // Date de fin de lecture (MIGRATION_45_46) ; null = pas terminé, ou pas encore rattrapé.
    val finishedAt: Long? = null,
    // PDF affiché sans ses marges (MIGRATION_47_48).
    val cropsPdfMargins: Boolean = false,
    // Disposition des pages d'un PDF, nom de `PdfLayout` (MIGRATION_48_49).
    val pdfLayout: String = "PAGED",
    // Double page d'un PDF en paysage (MIGRATION_49_50).
    val showsPdfSpreads: Boolean = false,
    // Pages fixes tournées de droite à gauche (MIGRATION_77_78).
    val readsRightToLeft: Boolean = false,
    // Dernière édition du titre/auteurs par l'utilisateur (MIGRATION_61_62) ; null = jamais.
    val metadataUpdatedAt: Long? = null,
    // Forme dérivée de la série (MIGRATION_62_63, provenance et tome calculé en MIGRATION_63_64).
    // `seriesName` et `seriesIndex` restent la donnée brute/stockée, jamais réécrite par un calcul.
    val seriesNormalizedKey: String? = null,
    val seriesDisplayName: String? = null,
    val seriesStatus: String? = null,
    // Provenance (`MANUAL`, `METADATA`, `TITLE_MARKER`, `KNOWN_SERIES`, `TITLE_PREFIX`).
    val seriesSource: String? = null,
    // Tome calculé (index Calibre corrigé ou tome déduit), distinct de `seriesIndex`.
    val seriesDerivedIndex: Float? = null,
    // Version de l'algorithme de dérivation qui a produit les trois champs ci-dessus.
    val seriesDerivedVersion: Int = 0,
    // Intervention manuelle : prime sur la dérivation, jamais écrasée par un backfill.
    val seriesManualOverride: Boolean = false,
    // Étiquettes du lecteur (MIGRATION_65_66), même séparateur que `authors` ; date de leur
    // dernière modification, null = jamais modifiées.
    val tags: List<String> = emptyList(),
    val tagsUpdatedAt: Long? = null,
    // Genres choisis par le lecteur (MIGRATION_73_74) : noms séparés par des virgules, chaîne vide
    // = aucun genre, null = genres déduits des sujets ; date du dernier choix.
    val chosenGenres: String? = null,
    val genresUpdatedAt: Long? = null,
    // Couverture choisie par le lecteur (MIGRATION_74_75) : gardée par la reconstruction des couvertures.
    val hasChosenCover: Boolean = false,
)
