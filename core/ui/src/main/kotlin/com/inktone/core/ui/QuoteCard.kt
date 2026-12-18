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

/** Format portrait 4:5, celui des réseaux sociaux. */
const val QUOTE_CARD_WIDTH = 1080
const val QUOTE_CARD_HEIGHT = 1350

private const val PADDING = 96f
private const val QUOTE_MAX_SIZE = 64f
private const val QUOTE_MIN_SIZE = 36f
private const val NOTE_SIZE = 36f
private const val NOTE_MAX_LINES = 3
private const val COVER_WIDTH = 112f
private const val COVER_HEIGHT = 168f
private val ELISION = Regex("(?<=\\p{L})[’'](?=\\p{L})")

/**
 * Dessine la carte. La citation rapetisse jusqu'à tenir ; au plus petit, elle se coupe d'un
 * « … ». La note, si [includeNote], tient en [NOTE_MAX_LINES] lignes au plus : la citation garde
 * la place. À appeler hors du fil principal (lecture de la couverture).
 */
fun renderQuoteCard(context: Context, content: QuoteCardContent, style: QuoteCardStyle, includeNote: Boolean): Bitmap {
    val bitmap = Bitmap.createBitmap(QUOTE_CARD_WIDTH, QUOTE_CARD_HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(style.background)

    val serif = ResourcesCompat.getFont(context, DesignR.font.literata_variable) ?: Typeface.SERIF
    val sans = ResourcesCompat.getFont(context, DesignR.font.work_sans_variable) ?: Typeface.SANS_SERIF
    val width = (QUOTE_CARD_WIDTH - 2 * PADDING).toInt()

    // Guillemet d'ouverture, en couleur d'accent.
    val markPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = serif
        textSize = 180f
        color = style.accent
    }
    canvas.drawText("\u201C", PADDING - 8f, PADDING + 130f, markPaint)
    val quoteTop = PADDING + 170f

    // Pied : couverture, titre, auteur, puis la marque de l'app.
    val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = weighted(sans, 600)
        textSize = 28f
        color = style.muted
        letterSpacing = 0.08f
    }
    val brandBaseline = QUOTE_CARD_HEIGHT - PADDING + 10f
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
    val footerBottom = brandBaseline - 28f - 40f
    val footerTop = footerBottom - footerHeight

    // Filet qui sépare la citation du livre.
    val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.muted; alpha = 70; strokeWidth = 2f }
    val ruleY = footerTop - 48f
    if (footerHeight > 0f) canvas.drawLine(PADDING, ruleY, PADDING + 120f, ruleY, rulePaint)

    // Note : réservée d'abord, bornée en lignes.
    val noteLayout = content.note?.trim()?.takeIf { includeNote && it.isNotEmpty() }?.let {
        layout(it, TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(sans, Typeface.ITALIC)
            textSize = NOTE_SIZE
            color = style.muted
        }, width - 28, maxLines = NOTE_MAX_LINES)
    }
    val noteHeight = noteLayout?.let { it.height + 48 } ?: 0
    val quoteBottom = (if (footerHeight > 0f) ruleY - 48f else brandBaseline - 80f) - noteHeight

    // Citation : la plus grande taille qui tient, sinon coupée au plus petit.
    val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = serif; color = style.text }
    val available = (quoteBottom - quoteTop).toInt()
    // Une élision (« d’esprit ») ne se coupe pas en fin de ligne : Android coupe après l'apostrophe
    // typographique, pas après l'apostrophe-lettre U+02BC, de même dessin.
    val passage = content.passage.trim().replace(ELISION, "\u02BC")
    var size = QUOTE_MAX_SIZE
    var quoteLayout: StaticLayout
    while (true) {
        quotePaint.textSize = size
        quoteLayout = layout(passage, quotePaint, width, lineSpacing = 1.35f)
        if (quoteLayout.height <= available || size <= QUOTE_MIN_SIZE) break
        size -= 2f
    }
    if (quoteLayout.height > available) {
        val lineHeight = quoteLayout.height.toFloat() / quoteLayout.lineCount
        val maxLines = (available / lineHeight).toInt().coerceAtLeast(1)
        quoteLayout = layout(passage, quotePaint, width, lineSpacing = 1.35f, maxLines = maxLines)
    }
    // Citation et note centrées dans leur espace : une citation courte ne colle pas au guillemet.
    val blockTop = quoteTop + ((available - quoteLayout.height) / 2f).coerceAtLeast(0f)
    canvas.save()
    canvas.translate(PADDING, blockTop)
    quoteLayout.draw(canvas)
    canvas.restore()

    if (noteLayout != null) {
        val noteTop = blockTop + quoteLayout.height + 48f
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.accent }
        canvas.drawRect(PADDING, noteTop, PADDING + 4f, noteTop + noteLayout.height, barPaint)
        canvas.save()
        canvas.translate(PADDING + 28f, noteTop)
        noteLayout.draw(canvas)
        canvas.restore()
    }

    if (cover != null) {
        val rect = RectF(PADDING, footerTop, PADDING + COVER_WIDTH, footerTop + COVER_HEIGHT)
        canvas.save()
        val clip = android.graphics.Path().apply { addRoundRect(rect, 8f, 8f, android.graphics.Path.Direction.CW) }
        canvas.clipPath(clip)
        canvas.drawBitmap(cover, null, centerCrop(cover, rect), Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        cover.recycle()
    }
    var metaY = footerTop + (footerHeight - metaTextHeight) / 2f
    titleLayout?.let {
        canvas.save(); canvas.translate(metaLeft, metaY); it.draw(canvas); canvas.restore()
        metaY += it.height + 8f
    }
    authorLayout?.let {
        canvas.save(); canvas.translate(metaLeft, metaY); it.draw(canvas); canvas.restore()
    }

    val brand = context.getString(R.string.quote_card_brand)
    canvas.drawText(brand, QUOTE_CARD_WIDTH - PADDING - brandPaint.measureText(brand), brandBaseline, brandPaint)
    return bitmap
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
