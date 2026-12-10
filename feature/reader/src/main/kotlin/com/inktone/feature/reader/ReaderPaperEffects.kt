package com.inktone.feature.reader

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

@Composable
internal fun ReaderPaperEffects(
    modifier: Modifier = Modifier,
    showBinding: Boolean,
) {
    val grainBrush = remember { paperGrainBrush() }
    val bindingWidthPx = with(LocalDensity.current) { BINDING_GRADIENT_WIDTH.dp.toPx() }

    Canvas(modifier) {
        drawRect(grainBrush)
        if (showBinding) {
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0f to Color.Black.copy(alpha = BINDING_EDGE_ALPHA),
                        0.2f to Color.Black.copy(alpha = BINDING_INNER_ALPHA),
                        1f to Color.Transparent,
                    ),
                    startX = 0f,
                    endX = bindingWidthPx,
                ),
            )
        }
    }
}

private fun paperGrainBrush(): ShaderBrush {
    val side = GRAIN_TILE_SIZE
    val pixels = IntArray(side * side)
    var seed = GRAIN_SEED
    repeat(GRAIN_SPECKLE_COUNT) {
        seed = seed * 1_664_525 + 1_013_904_223
        val x = seed ushr 24
        seed = seed * 1_664_525 + 1_013_904_223
        val y = seed ushr 24
        val alpha = GRAIN_MIN_ALPHA + ((seed ushr 16) and GRAIN_ALPHA_VARIATION)
        pixels[y * side + x] = android.graphics.Color.argb(alpha, 50, 42, 30)
    }
    val bitmap = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    return ShaderBrush(ImageShader(bitmap, TileMode.Repeated, TileMode.Repeated))
}

private const val GRAIN_TILE_SIZE = 256
private const val GRAIN_SPECKLE_COUNT = 3_200
private const val GRAIN_MIN_ALPHA = 4
private const val GRAIN_ALPHA_VARIATION = 7
private const val GRAIN_SEED = 0x5EED1234
private const val BINDING_GRADIENT_WIDTH = 32
private const val BINDING_EDGE_ALPHA = 0.035f
private const val BINDING_INNER_ALPHA = 0.012f
