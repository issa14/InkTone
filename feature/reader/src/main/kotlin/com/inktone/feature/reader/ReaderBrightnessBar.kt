package com.inktone.feature.reader

import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.border
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.inktone.core.designsystem.InkToneLevelBar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.view.View
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay

/**
 * 3d.3 — Applique la luminosité choisie à la SEULE fenêtre du lecteur
 * (`WindowManager.LayoutParams.screenBrightness`), jamais au réglage
 * système : même patron que `ImmersiveReaderChrome`
 * (`LocalView.current.context as? Activity`), pas de `CompositionLocal`
 * dédié dans ce codebase pour l'Activity hôte.
 *
 * `value = null` restaure explicitement le comportement système
 * (`BRIGHTNESS_OVERRIDE_NONE`) — c'est la position "système" du réglage,
 * distincte du minimum (0.01f), sans laquelle l'utilisateur ne pourrait
 * plus revenir au comportement par défaut. `onDispose` restaure aussi
 * systématiquement, pour ne jamais laisser la luminosité forcée survivre
 * à la sortie du lecteur même si l'utilisateur quitte sans repasser par
 * "système".
 */
@Composable
fun ReaderBrightnessEffect(value: Float?) {
    val view = LocalView.current
    DisposableEffect(value) {
        val activity = view.context as? Activity
        val window = activity?.window
        if (window != null) {
            window.attributes = window.attributes.apply {
                screenBrightness = value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
        onDispose {
            window?.let {
                it.attributes = it.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }
}

private const val MIN_BRIGHTNESS = 0.01f

/**
 * Réglage de luminosité du lecteur, rangé dans le panneau « Réglages du
 * texte » (audit UI P1-6 : une barre flottante de plus dans le HUD pour un
 * réglage rare). `value = null` signifie "valeur système" : « Auto » y
 * ramène, plutôt que de forcer l'utilisateur à glisser jusqu'au minimum.
 */
@Composable
fun ReaderBrightnessControl(value: Float?, onValueChange: (Float?) -> Unit, modifier: Modifier = Modifier) {
    // État local pendant le geste : l'écran et la barre bougent aussitôt, la base
    // n'est écrite qu'une fois le geste posé (audit UX B16). Chaque échantillon
    // faisait une lecture et une écriture en base, et recomposait tout l'écran.
    var live by remember(value) { mutableStateOf(value) }
    val view = LocalView.current
    val systemBrightness = remember(view) { readSystemBrightness(view) }
    LaunchedEffect(live) {
        applyWindowBrightness(view, live)
        if (live != value) {
            delay(BRIGHTNESS_PERSIST_DELAY_MS)
            onValueChange(live)
        }
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Retour au réglage du système : un libellé « Auto », distinct du soleil
        // de droite (luminosité maximale) qui lui ressemblait trait pour trait.
        val systemLabel = stringResource(R.string.brightness_system)
        val isAuto = live == null
        // État lisible d'un coup d'œil (audit UX 20) : pleine, cochée, en couleur d'accent
        // quand elle est active ; simple contour sinon. TalkBack l'annonce « sélectionné ».
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .selectable(selected = isAuto, role = Role.Button, onClick = { live = null })
                .semantics { contentDescription = systemLabel },
        ) {
            val content = if (isAuto) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .then(
                        if (isAuto) {
                            Modifier.background(MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                        } else {
                            Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                        },
                    )
                    .padding(horizontal = InkToneSpacing.sm, vertical = 6.dp),
            ) {
                if (isAuto) {
                    AppIcon(AppSymbol.Check, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(InkToneSpacing.xs))
                }
                Text(stringResource(R.string.brightness_auto), style = MaterialTheme.typography.labelLarge, color = content)
            }
        }
        Spacer(Modifier.width(InkToneSpacing.sm))
        // Barre de niveau plutôt qu'un curseur chiffré : le chiffre n'apprend
        // rien au lecteur, et toute la largeur se saisit sans viser le pouce.
        InkToneLevelBar(
            // En mode « Auto », la barre montre la luminosité réelle du système plutôt que d'être vide.
            value = live ?: systemBrightness,
            // Le plancher est conservé : à zéro l'écran serait noir, et
            // l'utilisateur n'aurait plus de quoi viser pour remonter.
            onValueChange = { live = it.coerceAtLeast(MIN_BRIGHTNESS) },
            contentDescription = stringResource(R.string.appearance_brightness),
            // Atténuée en mode Auto : elle montre la luminosité du système, elle ne la règle pas.
            modifier = Modifier.weight(1f).alpha(if (isAuto) 0.45f else 1f),
        )
        Spacer(Modifier.width(InkToneSpacing.sm))
        AppIcon(
            AppSymbol.Brightness,
            contentDescription = stringResource(R.string.brightness_maximum),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Luminosité courante du système (0 à 1), lecture seule, sans permission ; repli à mi-course. */
internal fun readSystemBrightness(view: View): Float =
    runCatching {
        android.provider.Settings.System.getInt(view.context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
    }.getOrDefault(0.5f).coerceIn(MIN_BRIGHTNESS, 1f)

/** Délai sans geste avant d'écrire la luminosité en base. */
private const val BRIGHTNESS_PERSIST_DELAY_MS = 250L

internal fun applyWindowBrightness(view: View, value: Float?) {
    val window = (view.context as? Activity)?.window ?: return
    window.attributes = window.attributes.apply {
        screenBrightness = value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }
}
