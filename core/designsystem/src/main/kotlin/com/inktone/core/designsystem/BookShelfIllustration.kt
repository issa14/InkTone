package com.inktone.core.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Étagère de quatre livres en aplat violet, dessinée dans une grille 120 × 110 :
 * illustration de marque de la carte « Ajoutez votre premier livre » et de la
 * bibliothèque vide, dans le style du logo plutôt qu'en symbole Material.
 */
@Composable
fun BookShelfIllustration(width: Dp, modifier: Modifier = Modifier) {
    val dark = !MaterialTheme.colorScheme.isLight
    val deep = if (dark) Color(0xFFC8BFFF) else InkToneBrand.violet
    val mid = if (dark) Color(0xFFA698E1) else Color(0xFF4B3B94)
    val soft = Color(0xFF7661D1)
    val mark = if (dark) InkToneBrand.violet else Color(0xFFC8BFFF)
    val label = if (dark) Color(0xFF2C1E67) else Color(0xFFE4DFF6)
    Canvas(modifier.width(width).aspectRatio(120f / 110f).clearAndSetSemantics {}) {
        val u = size.width / 120f
        fun book(x: Float, y: Float, w: Float, h: Float, color: Color) = spine(u, x, y, w, h, color)
        book(8f, 18f, 20f, 80f, deep)
        book(12f, 30f, 12f, 2.5f, mark)
        book(12f, 84f, 12f, 2.5f, mark)
        book(32f, 8f, 24f, 90f, mid)
        book(37f, 22f, 14f, 10f, label)
        book(60f, 26f, 17f, 72f, soft)
        // Le quatrième penche vers la gauche, posé sur l'angle haut du troisième.
        rotate(degrees = -16f, pivot = Offset(97.7f * u, 98f * u)) {
            book(97.7f, 22f, 19f, 76f, deep)
            book(101.7f, 36f, 11f, 2.5f, mark)
        }
        book(2f, 98f, 116f, 5f, deep)
    }
}

private fun DrawScope.spine(u: Float, x: Float, y: Float, w: Float, h: Float, color: Color) {
    val radius = minOf(4f, w / 2f, h / 2f) * u
    drawRoundRect(
        color = color,
        topLeft = Offset(x * u, y * u),
        size = Size(w * u, h * u),
        cornerRadius = CornerRadius(radius, radius),
    )
}
