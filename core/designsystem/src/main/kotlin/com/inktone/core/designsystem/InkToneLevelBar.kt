package com.inktone.core.designsystem

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

/**
 * Barre de niveau d'InkTone — même dessin que [InkToneSlider] (piste fine,
 * pouce rond), mais **sans chiffre** et saisissable n'importe où sur sa
 * largeur.
 *
 * Réservée aux valeurs continues dont le chiffre n'apprend rien au lecteur :
 * en pratique la **luminosité**, où seul le résultat à l'écran compte. Pour
 * tout réglage dont la valeur se lit et se compare, utiliser [InkToneSlider].
 *
 * Ce réglage se manipule au pouce, souvent dans le noir : la cible tactile
 * garde 48 dp de haut sur toute la largeur, et un toucher n'importe où sur la
 * barre y place le niveau, sans viser le pouce.
 *
 * Le rendu ne dépend d'aucun état interne : [value] reste la seule source de
 * vérité, ce composant ne fait que la lire et signaler les gestes.
 *
 * @param value niveau courant, entre `0f` et `1f`.
 * @param onValueChange appelé pendant le geste, valeur déjà bornée à `0f..1f`.
 * @param contentDescription annoncé par TalkBack — un rail sans libellé propre
 *   n'annoncerait rien du tout.
 */
@Composable
fun InkToneLevelBar(
    value: Float,
    onValueChange: (Float) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val level = value.coerceIn(0f, 1f)
    // Le geste est capté hors composition : `rememberUpdatedState` évite de
    // relancer le `pointerInput` (et donc d'interrompre un glissement en
    // cours) à chaque nouvelle valeur remontée par l'appelant.
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = inactiveTrackColor()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TOUCH_HEIGHT)
            .pointerInput(Unit) {
                // Le centre du pouce parcourt la piste diminuée d'un rayon à chaque bout,
                // comme celui d'InkToneSlider : ses bords restent alignés sur la marge.
                val radius = THUMB_DIAMETER.toPx() / 2
                fun report(x: Float) {
                    val span = size.width - 2 * radius
                    if (span > 0f) currentOnValueChange(((x - radius) / span).coerceIn(0f, 1f))
                }
                detectTapGestures { offset -> report(offset.x) }
            }
            .pointerInput(Unit) {
                val radius = THUMB_DIAMETER.toPx() / 2
                detectHorizontalDragGestures { change, _ ->
                    val span = size.width - 2 * radius
                    if (span > 0f) currentOnValueChange(((change.position.x - radius) / span).coerceIn(0f, 1f))
                }
            }
            .progressSemantics(level)
            .semantics {
                this.contentDescription = contentDescription
                // Réglable avec TalkBack, pas seulement au toucher (audit UX B16).
                setProgress { target ->
                    currentOnValueChange(target.coerceIn(0f, 1f))
                    true
                }
            }
            .drawBehind {
                val track = TRACK_HEIGHT.toPx()
                val radius = THUMB_DIAMETER.toPx() / 2
                val top = (size.height - track) / 2
                val thumbX = radius + level * (size.width - 2 * radius)
                val corner = CornerRadius(track / 2)
                drawRoundRect(inactiveColor, Offset(0f, top), Size(size.width, track), corner)
                drawRoundRect(activeColor, Offset(0f, top), Size(thumbX, track), corner)
                drawCircle(activeColor, radius, Offset(thumbX, size.height / 2))
            },
    )
}

private val TRACK_HEIGHT = 4.dp
private val THUMB_DIAMETER = 20.dp
private val TOUCH_HEIGHT = 48.dp
