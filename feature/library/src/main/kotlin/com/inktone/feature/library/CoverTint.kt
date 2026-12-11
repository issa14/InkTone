package com.inktone.feature.library

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Teinte (0–360°) dominante de la couverture, `null` tant qu'elle est inconnue ou si l'image est sans couleur. */
@Composable
internal fun rememberCoverHue(coverModel: Any?): State<Float?> {
    val context = LocalContext.current
    return produceState<Float?>(initialValue = null, coverModel) {
        value = null
        if (coverModel == null) return@produceState
        val request = ImageRequest.Builder(context)
            .data(coverModel)
            .size(SAMPLE_SIZE)
            .memoryCacheKey(coverMemoryCacheKey(coverModel, SAMPLE_SIZE, SAMPLE_SIZE))
            .allowHardware(false)
            .build()
        val bitmap = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
        value = bitmap?.let { withContext(Dispatchers.Default) { dominantHue(it.pixels()) } }
    }
}

private fun Bitmap.pixels(): IntArray = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }

/**
 * Teinte dominante, pondérée par la couleur des pixels : le papier blanc et le noir ne comptent
 * pas. Seule la teinte est gardée : clarté et saturation viennent du thème ([coverHaloColor],
 * [coverAccent]), pour qu'une couverture pâle ou criarde reste lisible. `null` si l'image est
 * presque grise.
 */
internal fun dominantHue(pixels: IntArray): Float? {
    if (pixels.isEmpty()) return null
    val bins = FloatArray(HUE_BINS)
    var total = 0f
    for (pixel in pixels) {
        val (hue, chroma) = hueAndChroma(pixel)
        if (chroma < MIN_PIXEL_CHROMA) continue
        bins[(hue / 360f * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)] += chroma
        total += chroma
    }
    if (total / pixels.size < MIN_MEAN_CHROMA) return null
    val best = bins.indices.maxBy { bins[it] }
    // Teinte moyenne autour du maximum, en vecteurs : 350° et 10° font 0°, pas 180°.
    var x = 0.0
    var y = 0.0
    for (offset in -1..1) {
        val bin = (best + offset + HUE_BINS) % HUE_BINS
        val angle = (bin + 0.5) / HUE_BINS * 2 * PI
        x += cos(angle) * bins[bin]
        y += sin(angle) * bins[bin]
    }
    return ((atan2(y, x) / (2 * PI) + 1) % 1 * 360).toFloat()
}

private fun hueAndChroma(pixel: Int): Pair<Float, Float> {
    val r = (pixel shr 16 and 0xFF) / 255f
    val g = (pixel shr 8 and 0xFF) / 255f
    val b = (pixel and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val chroma = max - minOf(r, g, b)
    if (chroma == 0f) return 0f to 0f
    val sector = when (max) {
        r -> ((g - b) / chroma + 6) % 6
        g -> (b - r) / chroma + 2
        else -> (r - g) / chroma + 4
    }
    return sector * 60f to chroma
}

/** Couleur du halo : franche, mais assez claire en clair et assez sourde en sombre pour rester un fond. */
internal fun coverHaloColor(hue: Float, light: Boolean): Color =
    if (light) Color.hsv(hue, HALO_LIGHT_SATURATION, HALO_LIGHT_VALUE) else Color.hsv(hue, HALO_DARK_SATURATION, HALO_DARK_VALUE)

/**
 * Accent tiré de la couverture pour le texte et les traits posés sur [background] : la teinte du
 * livre, poussée vers le noir (fond clair) ou le blanc (fond sombre) jusqu'à tenir
 * [MIN_ACCENT_CONTRAST] sur ce fond. Lisible quelle que soit la couverture, une jaune pâle comprise.
 */
internal fun coverAccent(hue: Float, background: Color): Color {
    val light = background.luminance() >= 0.5f
    val start = if (light) Color.hsv(hue, ACCENT_LIGHT_SATURATION, ACCENT_LIGHT_VALUE) else Color.hsv(hue, ACCENT_DARK_SATURATION, ACCENT_DARK_VALUE)
    val toward = if (light) Color.Black else Color.White
    var step = 0
    var accent = start
    while (contrast(accent, background) < MIN_ACCENT_CONTRAST && step < ACCENT_STEPS) {
        step++
        accent = lerp(start, toward, step / ACCENT_STEPS.toFloat())
    }
    return accent
}

internal fun contrast(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Halo elliptique derrière la couverture, éteint avant le bas de la carte. */
internal fun Modifier.coverHalo(tint: () -> Color, surface: Color): Modifier = drawBehind {
    val color = tint()
    if (color.alpha == 0f) return@drawBehind
    val strength = if (surface.luminance() >= 0.5f) LIGHT_STRENGTH else DARK_STRENGTH
    val center = Offset(size.width / 2, size.height * HALO_CENTER_Y)
    val radius = size.width * HALO_RADIUS
    withTransform({ scale(1f, size.height * HALO_REACH / radius, center) }) {
        drawCircle(
            Brush.radialGradient(
                listOf(color.copy(alpha = color.alpha * strength), color.copy(alpha = 0f)),
                center,
                radius,
            ),
            radius,
            center,
        )
    }
}

private const val SAMPLE_SIZE = 48
private const val HUE_BINS = 24
private const val MIN_PIXEL_CHROMA = 0.12f
private const val MIN_MEAN_CHROMA = 0.015f
private const val HALO_LIGHT_SATURATION = 0.55f
private const val HALO_LIGHT_VALUE = 0.85f
private const val HALO_DARK_SATURATION = 0.8f
private const val HALO_DARK_VALUE = 0.75f
private const val ACCENT_LIGHT_SATURATION = 0.75f
private const val ACCENT_LIGHT_VALUE = 0.55f
private const val ACCENT_DARK_SATURATION = 0.7f
private const val ACCENT_DARK_VALUE = 0.85f
private const val MIN_ACCENT_CONTRAST = 4.5f
private const val ACCENT_STEPS = 20
private const val LIGHT_STRENGTH = 0.45f
private const val DARK_STRENGTH = 0.75f
private const val HALO_CENTER_Y = 0.32f
private const val HALO_RADIUS = 0.7f
private const val HALO_REACH = 0.42f
