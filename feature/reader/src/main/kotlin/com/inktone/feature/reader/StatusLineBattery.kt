package com.inktone.feature.reader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.ui.percentText
import com.inktone.core.ui.resolve
import androidx.compose.ui.res.stringResource
import kotlin.math.roundToInt

/** Niveau (0 à 100) et charge de la batterie. */
@Immutable
internal data class BatteryStatus(val percent: Int, val charging: Boolean)

/**
 * Niveau de batterie suivi tant que la ligne de statut est affichée. Le signal système est
 * rémanent : l'inscription rend aussitôt le dernier niveau connu, sans permission. `null` quand
 * l'appareil n'en donne pas.
 */
@Composable
internal fun rememberBatteryStatus(): BatteryStatus? {
    val context = LocalContext.current
    var status by remember { mutableStateOf<BatteryStatus?>(null) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                status = batteryStatusOf(intent)
            }
        }
        val sticky = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        sticky?.let { status = batteryStatusOf(it) }
        onDispose { context.unregisterReceiver(receiver) }
    }
    return status
}

private fun batteryStatusOf(intent: Intent): BatteryStatus? {
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    val state = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    val charging = state == BatteryManager.BATTERY_STATUS_CHARGING || state == BatteryManager.BATTERY_STATUS_FULL
    return BatteryStatus((level * 100f / scale).roundToInt().coerceIn(0, 100), charging)
}

/** Pile dessinée, remplie selon le niveau, suivie du pourcentage ; un éclair pendant la charge. */
@Composable
internal fun StatusLineBattery(status: BatteryStatus, color: Color, textStyle: TextStyle, modifier: Modifier = Modifier) {
    val percent = percentText(status.percent).resolve()
    val description = stringResource(R.string.status_battery_description, percent)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BatteryGlyph(status, color, Modifier.size(width = 18.dp, height = 10.dp))
        Spacer(Modifier.width(InkToneSpacing.xs))
        Text(percent, style = textStyle, color = color)
    }
}

@Composable
private fun BatteryGlyph(status: BatteryStatus, color: Color, modifier: Modifier) {
    // Couche à part : l'éclair se découpe dans le remplissage au lieu de s'y peindre.
    Canvas(modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
        val stroke = 1.dp.toPx()
        val capWidth = 1.5.dp.toPx()
        val body = Size(size.width - capWidth, size.height)
        val radius = CornerRadius(2.dp.toPx())
        drawRoundRect(
            color = color,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(body.width - stroke, body.height - stroke),
            cornerRadius = radius,
            style = Stroke(stroke),
        )
        val capHeight = body.height * 0.4f
        drawRect(color, Offset(body.width, (size.height - capHeight) / 2), Size(capWidth, capHeight))
        val inset = stroke * 2
        val innerWidth = body.width - inset * 2
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size(innerWidth * status.percent / 100f, body.height - inset * 2),
            cornerRadius = CornerRadius(1.dp.toPx()),
        )
        if (status.charging) {
            val w = body.width
            val h = body.height
            val bolt = Path().apply {
                moveTo(w * 0.56f, h * 0.08f)
                lineTo(w * 0.30f, h * 0.56f)
                lineTo(w * 0.48f, h * 0.56f)
                lineTo(w * 0.42f, h * 0.92f)
                lineTo(w * 0.70f, h * 0.42f)
                lineTo(w * 0.52f, h * 0.42f)
                close()
            }
            // Contour découpé puis éclair plein : lisible sur une pile vide comme pleine.
            drawPath(bolt, Color.Black, style = Stroke(stroke * 1.5f), blendMode = BlendMode.Clear)
            drawPath(bolt, color)
        }
    }
}
