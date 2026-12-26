package com.inktone.data.mapper

import com.inktone.domain.model.ChapterHeading
import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.Genre
import com.inktone.domain.model.PdfLayout
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesStatus
import com.inktone.domain.model.Tags
import com.inktone.infrastructure.database.entity.PublicationEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

fun Publication.toEntity(): PublicationEntity = PublicationEntity(
    id = id, title = title, subtitle = subtitle, authors = authors,
    publisher = publisher, language = language, description = description,
    coverUri = coverUri, coverAspectRatio = coverAspectRatio, format = format.name, fileUri = fileUri,
    fileHash = fileHash, fileSize = fileSize, chapterCount = chapterCount,
    pageCount = pageCount, chapterLengths = chapterLengths?.toColumn(),
    seriesName = seriesName, seriesIndex = seriesIndex, isFavorite = isFavorite,
    isPinned = isPinned, subjects = subjects, isDrmProtected = isDrmProtected,
    importDate = importDate, lastOpened = lastOpened, locatorAnchorVersion = locatorAnchorVersion,
    searchIndexVersion = searchIndexVersion, refreshFailedFor = refreshFailedFor,
    seriesNormalizedKey = seriesNormalizedKey, seriesDisplayName = seriesDisplayName,
    seriesStatus = seriesStatus?.name, seriesSource = seriesSource?.name,
    seriesDerivedIndex = seriesDerivedIndex, seriesDerivedVersion = seriesDerivedVersion,
    seriesManualOverride = seriesManualOverride,
    chapterHeadings = chapterHeadings?.toColumn(), finishedAt = finishedAt,
    cropsPdfMargins = cropsPdfMargins, pdfLayout = pdfLayout.name, showsPdfSpreads = showsPdfSpreads,
    readsRightToLeft = readsRightToLeft,
    metadataUpdatedAt = metadataUpdatedAt, tags = tags, tagsUpdatedAt = tagsUpdatedAt,
    chosenGenres = chosenGenres?.toGenresColumn(), genresUpdatedAt = genresUpdatedAt,
    hasChosenCover = hasChosenCover,
)

fun PublicationEntity.toDomain(): Publication = Publication(
    id = id, title = title, subtitle = subtitle, authors = authors,
    publisher = publisher, language = language, description = description,
    coverUri = coverUri, coverAspectRatio = coverAspectRatio?.takeIf { it > 0f },
    format = PublicationFormat.valueOf(format), fileUri = fileUri,
    fileHash = fileHash, fileSize = fileSize, chapterCount = chapterCount,
    pageCount = pageCount, chapterLengths = chapterLengthsFromColumn(chapterLengths, chapterCount),
    seriesName = seriesName, seriesIndex = seriesIndex, isFavorite = isFavorite,
    isPinned = isPinned, subjects = subjects, isDrmProtected = isDrmProtected,
    importDate = importDate, lastOpened = lastOpened, locatorAnchorVersion = locatorAnchorVersion,
    searchIndexVersion = searchIndexVersion, refreshFailedFor = refreshFailedFor,
    seriesNormalizedKey = seriesNormalizedKey, seriesDisplayName = seriesDisplayName,
    // Une valeur inconnue (version future rétrogradée) est traitée comme absente : la dérivation
    // la recalculera, plutôt que de faire planter la bibliothèque sur un statut illisible.
    seriesStatus = seriesStatus?.let { stored -> SeriesStatus.entries.firstOrNull { it.name == stored } },
    seriesSource = seriesSource?.let { stored -> com.inktone.domain.model.SeriesSource.entries.firstOrNull { it.name == stored } },
    seriesDerivedIndex = seriesDerivedIndex,
    seriesDerivedVersion = seriesDerivedVersion, seriesManualOverride = seriesManualOverride,
    chapterHeadings = chapterHeadingsFromColumn(chapterHeadings), finishedAt = finishedAt,
    cropsPdfMargins = cropsPdfMargins,
    // Une valeur inconnue (version future rétrogradée) retombe sur la page à page.
    pdfLayout = PdfLayout.entries.firstOrNull { it.name == pdfLayout } ?: PdfLayout.PAGED,
    showsPdfSpreads = showsPdfSpreads,
    readsRightToLeft = readsRightToLeft,
    metadataUpdatedAt = metadataUpdatedAt,
    // Nettoyées à la lecture : une liste écrite par une version antérieure ne fait jamais planter.
    tags = Tags.normalize(tags), tagsUpdatedAt = tagsUpdatedAt,
    chosenGenres = chosenGenres?.let(::genresFromColumn), genresUpdatedAt = genresUpdatedAt,
    hasChosenCover = hasChosenCover,
)

/** Noms des genres séparés par des virgules, dans l'ordre de [Genre] ; chaîne vide = aucun genre. */
fun Set<Genre>.toGenresColumn(): String = sorted().joinToString(",") { it.name }

/** Un nom inconnu (version future rétrogradée) est ignoré, jamais un crash à la lecture. */
fun genresFromColumn(column: String): Set<Genre> =
    column.split(',').mapNotNullTo(sortedSetOf()) { name -> Genre.entries.firstOrNull { it.name == name } }

/** CSV d'entiers, dans l'ordre de lecture (`"0,1520,8840"`). */
fun ChapterLengths.toColumn(): String = values.joinToString(",")

/**
 * Relit la colonne. Une valeur illisible ou dont le nombre de chapitres ne
 * correspond plus à [chapterCount] est traitée comme ABSENTE (progression
 * inconnue, recalculée par le rattrapage) — jamais un crash à la lecture de
 * la bibliothèque, jamais une progression calculée sur des longueurs
 * décalées.
 */
internal fun chapterLengthsFromColumn(column: String?, chapterCount: Int): ChapterLengths? {
    if (column == null) return null
    val values = if (column.isEmpty()) emptyList() else column.split(",").map { it.toIntOrNull() ?: return null }
    if (values.size != chapterCount || values.any { it < 0 }) return null
    return ChapterLengths(values)
}

/** Une entrée du sommaire en colonne : clés courtes, la colonne compte des centaines d'entrées. */
@Serializable
private data class ChapterHeadingColumn(val c: Int, val o: Int, val t: String)

private val headingsJson = Json { ignoreUnknownKeys = true }

fun ChapterHeadings.toColumn(): String =
    headingsJson.encodeToString(entries.map { ChapterHeadingColumn(it.chapterIndex, it.charOffset, it.title) })

/**
 * Relit la colonne. Une valeur illisible est traitée comme ABSENTE : le rattrapage la recalcule,
 * et l'affichage retombe sur le rang du chapitre — jamais un crash à la lecture de la bibliothèque.
 */
internal fun chapterHeadingsFromColumn(column: String?): ChapterHeadings? {
    if (column == null) return null
    return runCatching {
        ChapterHeadings(headingsJson.decodeFromString<List<ChapterHeadingColumn>>(column).map { ChapterHeading(it.c, it.o, it.t) })
    }.getOrNull()
}
