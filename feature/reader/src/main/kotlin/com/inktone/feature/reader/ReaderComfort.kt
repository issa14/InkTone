package com.inktone.feature.reader

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.inktone.domain.model.ReaderOrientation
import com.inktone.domain.model.UserPreferences

/**
 * P4 (plan polissage Pareto) — réglages de confort de lecture visuelle qui
 * touchent la fenêtre ou la géométrie de page, hors du panneau lui-même.
 */

/**
 * Convertit un cran de marge en valeur concrète.
 *
 * Trois crans plutôt qu'un curseur continu : l'utilisateur choisit un confort,
 * pas une mesure. `NORMAL` reprend exactement l'ancienne valeur en dur (16 dp),
 * pour qu'une bibliothèque existante s'ouvre sans changement visible.
 *
 * Le résultat alimente une seule variable côté `ReaderScreen`, consommée à la
 * fois par la mesure de pagination et par le rendu — jamais deux valeurs
 * distinctes, qui feraient déborder le texte hors de la page mesurée.
 */
fun readerMarginFor(step: Int): Dp = when (step.coerceIn(UserPreferences.MARGIN_STEP_RANGE)) {
    0 -> 8.dp
    2 -> 32.dp
    else -> 16.dp
}

/**
 * Largeur maximale d'une ligne de texte, hors marges : à 18 sp, environ
 * 70 caractères, dans la plage de confort de 45 à 75 (audit UI P1-5).
 */
val ReaderMaxMeasure: Dp = 640.dp

/** Libellé du cran de marge, pour le panneau de réglages. */
@StringRes
fun readerMarginLabel(step: Int): Int = when (step.coerceIn(UserPreferences.MARGIN_STEP_RANGE)) {
    0 -> R.string.appearance_margins_narrow
    2 -> R.string.appearance_margins_wide
    else -> R.string.appearance_margins_normal
}

/**
 * Convertit un cran d'espacement entre paragraphes en hauteur (en em) ajoutée entre deux blocs.
 * `0` = serré (aucun espace supplémentaire), `1` = normal, `2` = aéré.
 */
fun readerParagraphSpacingEm(step: Int): Float = when (step.coerceIn(UserPreferences.PARAGRAPH_SPACING_STEP_RANGE)) {
    0 -> 0f
    2 -> 0.8f
    else -> 0.35f
}

/** Libellé du cran d'espacement entre paragraphes, pour le panneau de réglages. */
@StringRes
fun readerParagraphSpacingLabel(step: Int): Int = when (step.coerceIn(UserPreferences.PARAGRAPH_SPACING_STEP_RANGE)) {
    0 -> R.string.appearance_paragraph_spacing_tight
    2 -> R.string.appearance_paragraph_spacing_wide
    else -> R.string.appearance_paragraph_spacing_normal
}

/**
 * Convertit un cran de graisse en [FontWeight] Compose (`null` pour le cran normal,
 * afin de préserver la graisse par défaut de la police ou du thème).
 */
fun readerFontWeightFor(step: Int): FontWeight? = when (step.coerceIn(UserPreferences.FONT_WEIGHT_STEP_RANGE)) {
    1 -> FontWeight.Medium
    2 -> FontWeight.SemiBold
    else -> null
}

/** Libellé du cran de graisse, pour le panneau de réglages. */
@StringRes
fun readerFontWeightLabel(step: Int): Int = when (step.coerceIn(UserPreferences.FONT_WEIGHT_STEP_RANGE)) {
    1 -> R.string.appearance_font_weight_medium
    2 -> R.string.appearance_font_weight_semibold
    else -> R.string.appearance_font_weight_normal
}

/**
 * Maintient l'écran allumé pendant la lecture visuelle.
 *
 * `DisposableEffect` plutôt qu'un drapeau posé une fois : le maintien doit
 * disparaître avec l'écran de lecture, sinon il survivrait à la fermeture du
 * Lecteur et viderait la batterie sur un autre écran de l'app — le genre de
 * fuite qu'un simple `addFlags` sans retrait produit systématiquement.
 *
 * Sans effet sur la narration écran éteint : celle-ci ne dépend pas de
 * l'écran, elle est portée par le service de lecture (P1).
 */
@Composable
fun KeepScreenOnEffect(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled) {
        val window = (view.context as? Activity)?.window
        if (enabled) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

/**
 * Verrouille l'orientation pendant la lecture, et la rend au système à la sortie du Lecteur. La
 * rotation que provoque le verrou recrée l'activité : la restaurer à ce moment-là la ferait
 * tourner aussitôt dans l'autre sens.
 */
@Composable
fun ReaderOrientationEffect(orientation: ReaderOrientation) {
    val view = LocalView.current
    DisposableEffect(orientation) {
        val activity = view.context as? Activity
        if (orientation != ReaderOrientation.SYSTEM) activity?.requestedOrientation = orientation.toActivityInfo()
        onDispose {
            if (activity != null && !activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

/** Les deux sens de chaque orientation restent permis : couché, on lit d'un côté ou de l'autre. */
internal fun ReaderOrientation.toActivityInfo(): Int = when (this) {
    ReaderOrientation.SYSTEM -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    ReaderOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    ReaderOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}
