package com.inktone.core.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import com.inktone.core.designsystem.R as DesignR
import java.io.File
import kotlin.math.ceil

/** Ce que porte une carte de citation : le passage, et le livre d'où il vient. */
data class QuoteCardContent(
    val passage: String,
    val bookTitle: String?,
    val authors: String?,
    val coverUri: String?,
    val note: String?,
)

/** Fond de la carte, choisi dans l'aperçu. */
enum class QuoteCardStyle(
    internal val background: Int,
    internal val text: Int,
    internal val muted: Int,
    internal val accent: Int,
) {
    LIGHT(0xFFFAF8F5.toInt(), 0xFF1F1E1C.toInt(), 0xFF6B675F.toInt(), 0xFF8A6D3B.toInt()),
    SEPIA(0xFFF3EAD6.toInt(), 0xFF3B2F20.toInt(), 0xFF7A6A55.toInt(), 0xFFA0522D.toInt()),
    DARK(0xFF1C1B1F.toInt(), 0xFFECE6DC.toInt(), 0xFFA8A29A.toInt(), 0xFFD4B26A.toInt()),
}

const val QUOTE_CARD_WIDTH = 1080
/** Format portrait 4:5, celui des réseaux sociaux : hauteur d'une carte tant que le texte y tient. */
const val QUOTE_CARD_HEIGHT = 1350
/**
 * 9:16, celui des statuts : une carte s'allonge jusque-là. Plus haute, la messagerie qui la
 * réduit à sa grande dimension rendrait le texte illisible.
 */
const val QUOTE_CARD_MAX_HEIGHT = 1920

private const val PADDING = 96f
private const val QUOTE_MAX_SIZE = 64f
private const val QUOTE_MIN_SIZE = 36f
/** En deçà, la carte s'allonge avant que le texte rapetisse ; taille aussi d'une série de cartes. */
private const val QUOTE_TALL_SIZE = 40f
private const val QUOTE_LINE_SPACING = 1.35f
/** Aux petites tailles d'un long passage, l'interligne se resserre : plus de texte par carte. */
private const val QUOTE_TALL_LINE_SPACING = 1.18f
private const val NOTE_SIZE = 36f
private const val NOTE_MAX_LINES = 3
private const val COVER_WIDTH = 112f
private const val COVER_HEIGHT = 168f
private val ELISION = Regex("(?<=\\p{L})[’'](?=\\p{L})")

/** Les cartes d'un passage, dans l'ordre ; [truncated] quand il dépasse [QUOTE_MAX_PAGES]. */
class QuoteCards(val pages: List<Bitmap>, val truncated: Boolean)

/**
 * Dessine le passage sur une carte : 4:5, la citation rapetissant au besoin, puis allongée
 * jusqu'à 9:16. Au-delà, sur plusieurs cartes 9:16 numérotées, sans le couper. La note, si [includeNote], tient en
 * [NOTE_MAX_LINES] lignes au plus, sur la dernière carte. À appeler hors du fil principal
 * (lecture de la couverture).
 */
fun renderQuoteCards(context: Context, content: QuoteCardContent, style: QuoteCardStyle, includeNote: Boolean): QuoteCards {
    val serif = ResourcesCompat.getFont(context, DesignR.font.literata_variable) ?: Typeface.SERIF
    val sans = ResourcesCompat.getFont(context, DesignR.font.work_sans_variable) ?: Typeface.SANS_SERIF
    val width = (QUOTE_CARD_WIDTH - 2 * PADDING).toInt()

    // Pied : couverture, titre, auteur, puis la marque de l'app.
    val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = weighted(sans, 600)
        textSize = 28f
        color = style.muted
        letterSpacing = 0.08f
    }
    val cover = content.coverUri?.let { loadCover(context, it) }
    val metaLeft = if (cover != null) PADDING + COVER_WIDTH + 32f else PADDING
    val metaWidth = (QUOTE_CARD_WIDTH - PADDING - metaLeft).toInt()
    val titleLayout = content.bookTitle?.takeIf { it.isNotBlank() }?.let {
        layout(it, TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = weighted(sans, 600)
            textSize = 38f
            color = style.text
        }, metaWidth, maxLines = 2)
    }
    val authorLayout = content.authors?.takeIf { it.isNotBlank() }?.let {
        layout(it, TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = sans
            textSize = 32f
            color = style.muted
        }, metaWidth, maxLines = 1)
    }
    val metaTextHeight = (titleLayout?.height ?: 0) + (authorLayout?.let { it.height + 8 } ?: 0)
    val footerHeight = maxOf(if (cover != null) COVER_HEIGHT else 0f, metaTextHeight.toFloat())

    // Note : réservée d'abord, bornée en lignes.
    val noteLayout = content.note?.trim()?.takeIf { includeNote && it.isNotEmpty() }?.let {
        layout(it, TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(sans, Typeface.ITALIC)
            textSize = NOTE_SIZE
            color = style.muted
        }, width - 28, maxLines = NOTE_MAX_LINES)
    }
    val noteHeight = noteLayout?.let { it.height + 48 } ?: 0

    // Distances depuis le bas de la carte, dont la hauteur dépend du texte.
    val brandFromBottom = PADDING - 10f
    val footerTopFromBottom = brandFromBottom + 28f + 40f + footerHeight
    val ruleFromBottom = footerTopFromBottom + 48f
    val openFromBottom = brandFromBottom + 80f
    val closingFromBottom = (if (footerHeight > 0f) ruleFromBottom + 48f else openFromBottom) + noteHeight
    val markedTop = PADDING + 170f
    val plainTop = PADDING

    // Citation : sur une carte, la plus grande taille qui tient.
    val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif; color = style.text }
    // Une élision (« d’esprit ») ne se coupe pas en fin de ligne : Android coupe après l'apostrophe
    // typographique, pas après l'apostrophe-lettre U+02BC, de même dessin.
    val passage = content.passage.trim().replace(ELISION, "\u02BC")
    var quoteLayout: StaticLayout
    fun typeset(size: Float): StaticLayout {
        quotePaint.textSize = size
        val spacing = if (size > QUOTE_TALL_SIZE) QUOTE_LINE_SPACING else QUOTE_TALL_LINE_SPACING
        return layout(passage, quotePaint, width, lineSpacing = spacing)
    }
    fun neededHeight(text: StaticLayout) = ceil(markedTop + text.height + closingFromBottom).toInt()

    // La plus grande taille qui tient en 4:5 ; sinon la carte s'allonge ; en dernier, le texte
    // rapetisse encore un peu plutôt que de passer à deux cartes.
    var size = QUOTE_MAX_SIZE
    quoteLayout = typeset(size)
    while (neededHeight(quoteLayout) > QUOTE_CARD_HEIGHT && size > QUOTE_TALL_SIZE) {
        size -= 2f
        quoteLayout = typeset(size)
    }
    while (neededHeight(quoteLayout) > QUOTE_CARD_MAX_HEIGHT && size > QUOTE_MIN_SIZE) {
        size -= 2f
        quoteLayout = typeset(size)
    }
    val height: Int
    val pagination: QuotePagination
    if (neededHeight(quoteLayout) <= QUOTE_CARD_MAX_HEIGHT) {
        height = maxOf(QUOTE_CARD_HEIGHT, neededHeight(quoteLayout))
        pagination = QuotePagination(listOf(QuotePage(0, quoteLayout.lineCount - 1)), truncated = false)
    } else {
        height = QUOTE_CARD_MAX_HEIGHT
        quoteLayout = typeset(QUOTE_TALL_SIZE)
        val lines = quoteLayout
        val openBottom = height - openFromBottom
        pagination = paginateQuote(
            lineHeights = List(lines.lineCount) { lines.getLineBottom(it) - lines.getLineTop(it) },
            isBlank = { passage.substring(lines.getLineStart(it), lines.getLineEnd(it)).isBlank() },
            firstHeight = (openBottom - markedTop).toInt(),
            middleHeight = (openBottom - plainTop).toInt(),
            lastHeight = (height - closingFromBottom - plainTop).toInt(),
        )
    }

    val brandBaseline = height - brandFromBottom
    val footerTop = height - footerTopFromBottom
    val ruleY = height - ruleFromBottom
    val openBottom = height - openFromBottom
    val closingBottom = height - closingFromBottom

    val bitmaps = pagination.pages.mapIndexed { index, page ->
        val isFirst = index == 0
        val isLast = index == pagination.pages.lastIndex
        val bitmap = Bitmap.createBitmap(QUOTE_CARD_WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(style.background)

        // Guillemet d'ouverture, en couleur d'accent.
        if (isFirst) {
            val markPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = serif
                textSize = 180f
                color = style.accent
            }
            canvas.drawText("\u201C", PADDING - 8f, PADDING + 130f, markPaint)
        }

        val top = if (isFirst) markedTop else plainTop
        val bottom = if (isLast) closingBottom else openBottom
        val textTop = quoteLayout.getLineTop(page.first)
        val textHeight = quoteLayout.getLineBottom(page.last) - textTop
        // Carte unique : citation et note centrées, une citation courte ne colle pas au guillemet.
        val blockTop = if (pagination.pages.size == 1) top + ((bottom - top - textHeight) / 2f).coerceAtLeast(0f) else top
        canvas.save()
        canvas.translate(PADDING, blockTop - textTop)
        canvas.clipRect(-PADDING, textTop.toFloat(), width + PADDING, (textTop + textHeight).toFloat())
        quoteLayout.draw(canvas)
        canvas.restore()
        if (isLast && pagination.truncated) {
            canvas.drawText("\u2026", PADDING, blockTop + textHeight + quotePaint.textSize, quotePaint)
        }

        if (isLast && noteLayout != null) {
            val noteTop = blockTop + textHeight + 48f
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.accent }
            canvas.drawRect(PADDING, noteTop, PADDING + 4f, noteTop + noteLayout.height, barPaint)
            canvas.save()
            canvas.translate(PADDING + 28f, noteTop)
            noteLayout.draw(canvas)
            canvas.restore()
        }

        if (isLast && footerHeight > 0f) {
            // Filet qui sépare la citation du livre.
            val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.muted; alpha = 70; strokeWidth = 2f }
            canvas.drawLine(PADDING, ruleY, PADDING + 120f, ruleY, rulePaint)
            if (cover != null) {
                val rect = RectF(PADDING, footerTop, PADDING + COVER_WIDTH, footerTop + COVER_HEIGHT)
                canvas.save()
                val clip = android.graphics.Path().apply { addRoundRect(rect, 8f, 8f, android.graphics.Path.Direction.CW) }
                canvas.clipPath(clip)
                canvas.drawBitmap(cover, null, centerCrop(cover, rect), Paint(Paint.FILTER_BITMAP_FLAG))
                canvas.restore()
            }
            var metaY = footerTop + (footerHeight - metaTextHeight) / 2f
            titleLayout?.let {
                canvas.save(); canvas.translate(metaLeft, metaY); it.draw(canvas); canvas.restore()
                metaY += it.height + 8f
            }
            authorLayout?.let {
                canvas.save(); canvas.translate(metaLeft, metaY); it.draw(canvas); canvas.restore()
            }
        }

        val brand = context.getString(R.string.quote_card_brand)
        canvas.drawText(brand, QUOTE_CARD_WIDTH - PADDING - brandPaint.measureText(brand), brandBaseline, brandPaint)
        if (pagination.pages.size > 1) {
            canvas.drawText("${index + 1} / ${pagination.pages.size}", PADDING, brandBaseline, brandPaint)
        }
        bitmap
    }
    cover?.recycle()
    return QuoteCards(bitmaps, pagination.truncated)
}

private fun layout(
    text: CharSequence,
    paint: TextPaint,
    width: Int,
    maxLines: Int = Int.MAX_VALUE,
    lineSpacing: Float = 1.2f,
): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
    .setLineSpacing(0f, lineSpacing)
    .setIncludePad(false)
    .setMaxLines(maxLines)
    .setEllipsize(TextUtils.TruncateAt.END)
    .build()

private fun weighted(typeface: Typeface, weight: Int): Typeface =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(typeface, weight, false) else Typeface.create(typeface, Typeface.BOLD)

/** Rectangle où dessiner [bitmap] pour qu'il remplisse [target] sans déformation, débordement rogné. */
private fun centerCrop(bitmap: Bitmap, target: RectF): RectF {
    val scale = maxOf(target.width() / bitmap.width, target.height() / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    val left = target.centerX() - w / 2
    val top = target.centerY() - h / 2
    return RectF(left, top, left + w, top + h)
}

/** Couverture réduite à la taille utile ; `null` si elle ne se lit pas (la carte s'en passe). */
private fun loadCover(context: Context, uri: String): Bitmap? = try {
    val open = {
        if (uri.startsWith("content://")) context.contentResolver.openInputStream(Uri.parse(uri)) else File(uri).inputStream()
    }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= COVER_WIDTH * 2 && bounds.outHeight / (sample * 2) >= COVER_HEIGHT * 2) sample *= 2
    open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
} catch (e: Exception) {
    null
}
