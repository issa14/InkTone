package com.inktone.data.preanalysis

import com.inktone.domain.model.BlockAlignment
import com.inktone.domain.model.BlockDirection
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.BookLength
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.EmbeddedFont
import com.inktone.domain.model.InlineImage
import com.inktone.domain.model.ListMarker
import com.inktone.domain.model.ListMarkerStyle
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.SpaceBefore
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.TableCell
import com.inktone.domain.model.TableRow
import kotlinx.serialization.Serializable

/**
 * DTOs de sérialisation de la pré-analyse persistée (Lot 22, Palier A).
 *
 * Séparés des modèles de domaine (qui restent purs Kotlin, Blueprint
 * §4.6) — même principe que `com.inktone.data.backup.BackupModels`.
 * Les `globalOffsetRange` (IntRange) et `SpanStyles` (value class) sont
 * aplatis en champs scalaires pour une sérialisation sans serializer
 * dédié.
 */

@Serializable
internal data class PreAnalysisHeader(
    val formatVersion: Int,
    val parserVersion: Int,
    val fileHash: String,
    /** Hrefs des chapitres, dans l'ordre : le rang donne le fichier du chapitre. */
    val chapterHrefs: List<String> = emptyList(),
)

@Serializable
internal data class ChapterDto(
    val index: Int,
    val href: String,
    val title: String? = null,
    val blocks: List<BookBlockDto>,
    val sentences: List<SentenceDto>,
    /** Ancres du chapitre (audit UX B5) ; absent d'une pré-analyse plus ancienne. */
    val anchors: Map<String, Int> = emptyMap(),
    val fonts: List<EmbeddedFontDto> = emptyList(),
)

@Serializable
internal data class EmbeddedFontDto(
    val family: String,
    val href: String,
    val weight: Int = 400,
    val italic: Boolean = false,
)

@Serializable
internal data class SentenceDto(
    val index: Int,
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
    val blockIndex: Int = -1,
)

/** Espace propre au-dessus d'un paragraphe ([SpaceBefore]). */
@Serializable
internal data class SpaceBeforeDto(val gap: List<BookLengthDto>, val usual: List<BookLengthDto>, val atChapterStart: Boolean = false)

@Serializable
internal data class BookLengthDto(val em: Float, val fraction: Float = 0f)

private fun BookLength.toDto() = BookLengthDto(em, fraction)

private fun BookLengthDto.toDomain() = BookLength(em, fraction)

/** `type` discrimine les variants de [BookBlock] (sealed class). */
@Serializable
internal data class BookBlockDto(
    val type: String,
    val richText: StyledTextDto? = null,
    val globalOffsetStart: Int? = null,
    val globalOffsetEnd: Int? = null,
    val isFigureCaption: Boolean = false,
    val alignment: String = "START",
    val firstLineIndentEm: Float = 0f,
    val startIndentEm: Float = 0f,
    /** Nom d'un [ListMarkerStyle] ; `null` hors d'un élément de liste. */
    val listMarkerStyle: String? = null,
    val listOrdinal: Int = 1,
    val fontScale: Float = 1f,
    val tableRow: TableRowDto? = null,
    val direction: String = "AUTO",
    val spaceBefore: SpaceBeforeDto? = null,
    val firstLineIndentFraction: Float = 0f,
    val startIndentFraction: Float = 0f,
    val endIndentEm: Float = 0f,
    val endIndentFraction: Float = 0f,
    val level: Int? = null,
    val href: String? = null,
    val alt: String? = null,
    val intrinsicWidth: Int? = null,
    val intrinsicHeight: Int? = null,
)

@Serializable
internal data class TableRowDto(
    val tableId: Int,
    val columnCount: Int,
    val cells: List<TableCellDto>,
    /** [TableRow.continuedColumns], bornes incluses deux à deux. */
    val continuedColumns: List<Int> = emptyList(),
)

@Serializable
internal data class TableCellDto(
    val start: Int,
    val end: Int,
    val column: Int,
    val columnSpan: Int = 1,
    val alignment: String = "START",
)

@Serializable
internal data class StyledTextDto(
    val plainText: String,
    val spans: List<SpanDto>,
    val inlineImages: List<InlineImageDto> = emptyList(),
)

@Serializable
internal data class InlineImageDto(
    val offset: Int,
    val href: String,
    val alt: String? = null,
)

@Serializable
internal data class SpanDto(
    val stylesMask: Int,
    val start: Int,
    val end: Int,
    val href: String? = null,
    val sizeEm: Float = 1f,
    val fontFamily: String? = null,
    val color: Int? = null,
)

// ── Chapter ↔ ChapterDto ──────────────────────────────────────────────

internal fun Chapter.toDto(): ChapterDto {
    val blocks = (content as? ChapterContent.Rich)?.blocks.orEmpty()
    return ChapterDto(
        index = index,
        href = href,
        title = title,
        blocks = blocks.map { it.toDto() },
        sentences = sentences.map { it.toDto() },
        anchors = anchors,
        fonts = fonts.map { EmbeddedFontDto(it.family, it.href, it.weight, it.italic) },
    )
}

internal fun ChapterDto.toDomain(): Chapter = Chapter(
    index = index,
    href = href,
    title = title,
    content = ChapterContent.Rich(blocks = blocks.map { it.toDomain() }),
    sentences = sentences.map { it.toDomain() },
    anchors = anchors,
    // Une face illisible est écartée seule : le texte se rend alors dans la police du lecteur.
    fonts = fonts.mapNotNull { runCatching { EmbeddedFont(it.family, it.href, it.weight, it.italic) }.getOrNull() },
)

internal fun Sentence.toDto(): SentenceDto =
    SentenceDto(index, text, startOffset, endOffset, blockIndex)

internal fun SentenceDto.toDomain(): Sentence =
    Sentence(index, text, startOffset, endOffset, blockIndex)

// ── BookBlock ↔ BookBlockDto ──────────────────────────────────────────

private fun BookBlock.toDto(): BookBlockDto = when (this) {
    is BookBlock.ParagraphBlock -> BookBlockDto(
        type = "paragraph",
        richText = richText.toDto(),
        globalOffsetStart = globalOffsetRange.first,
        globalOffsetEnd = globalOffsetRange.last,
        isFigureCaption = isFigureCaption,
        alignment = alignment.name,
        firstLineIndentEm = firstLineIndentEm,
        startIndentEm = startIndentEm,
        listMarkerStyle = listMarker?.style?.name,
        listOrdinal = listMarker?.ordinal ?: 1,
        fontScale = fontScale,
        direction = direction.name,
        spaceBefore = spaceBefore?.toDto(),
        firstLineIndentFraction = firstLineIndentFraction,
        startIndentFraction = startIndentFraction,
        endIndentEm = endIndentEm,
        endIndentFraction = endIndentFraction,
        tableRow = tableRow?.let { row ->
            TableRowDto(
                row.tableId,
                row.columnCount,
                row.cells.map { TableCellDto(it.start, it.end, it.column, it.columnSpan, it.alignment.name) },
                row.continuedColumns.flatMap { listOf(it.first, it.last) },
            )
        },
    )
    is BookBlock.HeadingBlock -> BookBlockDto(
        type = "heading",
        richText = richText.toDto(),
        globalOffsetStart = globalOffsetRange.first,
        globalOffsetEnd = globalOffsetRange.last,
        alignment = alignment.name,
        direction = direction.name,
        level = level,
        spaceBefore = spaceBefore?.toDto(),
        startIndentEm = startIndentEm,
        startIndentFraction = startIndentFraction,
        endIndentEm = endIndentEm,
        endIndentFraction = endIndentFraction,
    )
    is BookBlock.ImageBlock -> BookBlockDto(
        type = "image",
        href = href,
        alt = alt,
        intrinsicWidth = intrinsicWidth,
        intrinsicHeight = intrinsicHeight,
        spaceBefore = spaceBefore?.toDto(),
    )
    BookBlock.SeparatorBlock -> BookBlockDto(type = "separator")
}

private fun BookBlockDto.toDomain(): BookBlock = when (type) {
    "paragraph" -> BookBlock.ParagraphBlock(
        richText = requireNotNull(richText) { "paragraph sans richText" }.toDomain(),
        globalOffsetRange = range(),
        isFigureCaption = isFigureCaption,
        alignment = alignmentOrStart(),
        firstLineIndentEm = firstLineIndentEm,
        startIndentEm = startIndentEm,
        listMarker = listMarker(),
        fontScale = fontScale.takeIf { it > 0f } ?: 1f,
        direction = directionOrAuto(),
        spaceBefore = spaceBefore?.toDomain(),
        startIndentFraction = startIndentFraction.coerceIn(0f, 1f),
        firstLineIndentFraction = firstLineIndentFraction.coerceAtLeast(-startIndentFraction.coerceIn(0f, 1f)),
        endIndentEm = endIndentEm.coerceAtLeast(0f),
        endIndentFraction = endIndentFraction.coerceIn(0f, 1f),
        tableRow = tableRow?.let { row ->
            TableRow(
                row.tableId,
                row.columnCount,
                row.cells.map { cell ->
                    TableCell(
                        cell.start, cell.end, cell.column, cell.columnSpan,
                        BlockAlignment.entries.firstOrNull { it.name == cell.alignment } ?: BlockAlignment.START,
                    )
                },
                row.continuedColumns.chunked(2).filter { it.size == 2 }.map { (first, last) -> first..last },
            )
        },
    )
    "heading" -> BookBlock.HeadingBlock(
        level = requireNotNull(level) { "heading sans level" },
        richText = requireNotNull(richText) { "heading sans richText" }.toDomain(),
        globalOffsetRange = range(),
        alignment = alignmentOrStart(),
        direction = directionOrAuto(),
        spaceBefore = spaceBefore?.toDomain(),
        startIndentEm = startIndentEm.coerceAtLeast(0f),
        startIndentFraction = startIndentFraction.coerceIn(0f, 1f),
        endIndentEm = endIndentEm.coerceAtLeast(0f),
        endIndentFraction = endIndentFraction.coerceIn(0f, 1f),
    )
    "image" -> BookBlock.ImageBlock(
        href = requireNotNull(href) { "image sans href" },
        alt = alt,
        intrinsicWidth = intrinsicWidth,
        intrinsicHeight = intrinsicHeight,
        spaceBefore = spaceBefore?.toDomain(),
    )
    else -> BookBlock.SeparatorBlock
}

private fun SpaceBefore.toDto() = SpaceBeforeDto(gap.map { it.toDto() }, usual.map { it.toDto() }, atChapterStart)

/** Espace relu ; un espace sans longueur (fichier abîmé) se lit comme aucun. */
private fun SpaceBeforeDto.toDomain(): SpaceBefore? =
    takeIf { gap.isNotEmpty() && usual.isNotEmpty() }?.let { SpaceBefore(gap.map { it.toDomain() }, usual.map { it.toDomain() }, atChapterStart) }

private fun BookBlockDto.range(): IntRange {
    val start = requireNotNull(globalOffsetStart) { "bloc de texte sans globalOffsetStart" }
    val end = requireNotNull(globalOffsetEnd) { "bloc de texte sans globalOffsetEnd" }
    return start..end
}

// ── StyledText / Span ─────────────────────────────────────────────────

private fun StyledText.toDto(): StyledTextDto = StyledTextDto(
    plainText = plainText,
    spans = spans.map { SpanDto(it.styles.mask, it.start, it.end, it.href, it.sizeEm, it.fontFamily, it.color) },
    inlineImages = inlineImages.map { InlineImageDto(it.offset, it.href, it.alt) },
)

private fun StyledTextDto.toDomain(): StyledText = StyledText(
    plainText = plainText,
    spans = spans.map { Span(SpanStyles(it.stylesMask), it.start, it.end, it.href, it.sizeEm.takeIf { size -> size > 0f } ?: 1f, it.fontFamily, it.color?.takeIf { color -> color in 0..0xFFFFFF }) },
    inlineImages = inlineImages.map { InlineImage(it.offset, it.href, it.alt) },
)

/** Alignement relu ; une valeur inconnue (fichier d'une version plus récente) se lit comme le début. */
private fun BookBlockDto.alignmentOrStart(): BlockAlignment =
    BlockAlignment.entries.firstOrNull { it.name == alignment } ?: BlockAlignment.START

/** Sens relu ; une valeur inconnue se lit comme celui du texte. */
private fun BookBlockDto.directionOrAuto(): BlockDirection =
    BlockDirection.entries.firstOrNull { it.name == direction } ?: BlockDirection.AUTO

/** Marque relue ; un style inconnu (fichier d'une version plus récente) ou sans retrait se lit sans marque. */
private fun BookBlockDto.listMarker(): ListMarker? {
    if (startIndentEm <= 0f) return null
    val style = ListMarkerStyle.entries.firstOrNull { it.name == listMarkerStyle } ?: return null
    return ListMarker(style, listOrdinal)
}
