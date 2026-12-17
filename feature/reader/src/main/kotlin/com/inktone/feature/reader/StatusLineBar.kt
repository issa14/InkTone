package com.inktone.feature.reader

import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.domain.model.progressionPercent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.inktone.core.ui.UiText
import com.inktone.core.ui.durationText
import com.inktone.core.ui.percentText
import com.inktone.core.ui.positionText
import com.inktone.core.ui.resolve
import kotlinx.coroutines.delay
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Ligne de statut persistante (Tâche 3b.4) — hors HUD, visible en
 * permanence y compris panneau masqué : c'est `ImmersiveReaderChrome`
 * qui gère l'auto-masquage du panneau/barre du haut, cette barre-ci
 * n'y est jamais soumise (appelée en dehors de ce mécanisme dans
 * `ReaderScreen`).
 *
 * Portée du compteur de page : page **dans le chapitre courant**
 * (`Chapitre 3 (12/47)` = page 12 sur 47 du chapitre 3) — lecture la
 * plus naturelle du format cible, non explicitée dans le document ; à
 * confirmer à la vérification device (point 5 de la checklist du lot).
 */
@Composable
fun StatusLineBar(
    chapterNumber: Int,
    pageInChapter: Int,
    pageCountInChapter: Int,
    /** Pourcentage lu, par [progressionPercent] comme à l'accueil : un seul arrondi (audit UX 17). */
    bookPercent: Int?,
    modifier: Modifier = Modifier,
    showPageCounter: Boolean = true,
    sectionTitle: String? = null,
    isFixedPage: Boolean = false,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    backgroundColor: Color = Color.Transparent,
    // Hauteur de la bande hors barre de navigation : le Lecteur la retire de
    // la zone de lecture (audit UI P1-4).
    onBandHeightChanged: (Int) -> Unit = {},
    showClock: Boolean = true,
    showBattery: Boolean = true,
    /** Écoute restante du chapitre en minutes arrondies au-dessus, `0` sous la minute ; remplace le pourcentage. */
    narrationRemainingMinutes: Long? = null,
) {

    val mutedColor = contentColor.copy(alpha = StatusLineAlpha)
    val tabularStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(backgroundColor)
            .navigationBarsPadding()
            // Côtés uniquement (encoche en paysage). `displayCutoutPadding()`
            // appliquait aussi l'encoche du HAUT de l'écran à cette barre
            // posée en BAS : ~44 px de vide au-dessus du texte, soit une
            // bande deux fois trop haute.
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            // Mesurée sous les insets : la barre de navigation, qui n'apparaît
            // que le temps d'un balayage, ne doit pas relancer la pagination.
            .onSizeChanged { onBandHeightChanged(it.height) }
            .padding(horizontal = InkToneSpacing.lg, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val battery = if (showBattery) rememberBatteryStatus() else null
        if (showClock || battery != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (battery != null) {
                    StatusLineBattery(battery, mutedColor, tabularStyle)
                    if (showClock) Spacer(Modifier.width(InkToneSpacing.sm))
                }
                if (showClock) {
                    val timeText by rememberAlignedClockText()
                    Text(timeText, style = tabularStyle, color = mutedColor)
                }
            }
        }
        Text(
            (
                if (isFixedPage) fixedPageCounterText(chapterNumber, pageCountInChapter)
                else chapterCounterText(chapterNumber, pageInChapter, pageCountInChapter, showPageCounter, sectionTitle)
            ).resolve(),
            style = tabularStyle,
            color = mutedColor,
            // Le titre d'une section peut être long : il se tronque, jamais les chiffres voisins.
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = InkToneSpacing.md),
        )
        // Progression inconnue : emplacement vide, jamais un chiffre estimé.
        val trailing = narrationRemainingMinutes?.let(::narrationRemainingText) ?: bookPercent?.let(::percentText)
        Text(trailing?.resolve().orEmpty(), style = tabularStyle, color = mutedColor)
    }
}

private const val StatusLineAlpha = 0.65f

/**
 * Minutes affichées pour [remainingMs], arrondies au-dessus : « 1 min » tant qu'il en reste plus
 * d'une. `0` sous la minute. La ligne ne se recompose qu'au changement de ce nombre.
 */
internal fun narrationRemainingMinutes(remainingMs: Long): Long =
    if (remainingMs < 60_000L) 0L else (remainingMs + 59_999L) / 60_000L

/** « 12 min », « 1 h 05 », ou « < 1 min » pour la dernière minute du chapitre. */
internal fun narrationRemainingText(minutes: Long): UiText =
    if (minutes <= 0L) UiText(R.string.status_less_than_a_minute) else durationText(minutes)

/**
 * Compteur d'un format à pages fixes (PDF) : la page est le seul repère, il n'y
 * a pas de chapitres (audit UX B3). [pageCount] est le nombre total de pages.
 */
internal fun fixedPageCounterText(page: Int, pageCount: Int): UiText =
    if (pageCount > 0) UiText(R.string.status_page_of_total, page, pageCount) else positionText(isFixedPage = true, chapterIndex = page - 1)

/**
 * Texte du compteur de chapitre de la ligne de statut. Sans compteur
 * (`showPageCounter = false`, mesure de pagination encore partielle),
 * seul le numéro de chapitre est affiché : jamais un total partiel
 * présenté comme final (« Chapitre 12 (54/54) » alors que le chapitre
 * continue : `pageIndexAt` sur mesure partielle).
 */
internal fun chapterCounterText(
    chapterNumber: Int,
    pageInChapter: Int,
    pageCountInChapter: Int,
    showPageCounter: Boolean,
    sectionTitle: String? = null,
): UiText {
    // La section du sommaire dit où l'on est ; « Chapitre N » ne désigne qu'un fichier du livre, qui
    // peut en contenir plusieurs sections ou une partie seulement d'un chapitre.
    val label = sectionTitle?.let(UiText::Verbatim) ?: positionText(isFixedPage = false, chapterIndex = chapterNumber - 1)
    return if (showPageCounter) UiText(R.string.status_counter, label, pageInChapter, pageCountInChapter) else label
}

/**
 * Heure locale au format 12 ou 24 h choisi dans le téléphone, cadencée à la minute pleine (pas un délai
 * de 60 s depuis l'ouverture de l'écran, qui afficherait une heure en
 * retard de 0 à 59 s). Se réaligne au retour de veille
 * (`Lifecycle.Event.ON_RESUME`) : sans ça, un lecteur laissé en
 * arrière-plan puis repris afficherait une heure figée jusqu'au tick
 * suivant — suivre le cycle de vie plutôt que supposer que la coroutine
 * a continué.
 */
@Composable
private fun rememberAlignedClockText(): State<String> {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val text = remember { mutableStateOf(clockFormatter(context, locale).format(System.currentTimeMillis())) }
    // Le format se relit au retour dans l'app : c'est là qu'arrive un changement fait dans les réglages du téléphone.
    LaunchedEffect(resumeTick, locale) {
        val formatter = clockFormatter(context, locale)
        text.value = formatter.format(System.currentTimeMillis())
        delay(alignedDelayToNextMinuteMillis(System.currentTimeMillis()))
        while (true) {
            text.value = formatter.format(System.currentTimeMillis())
            delay(60_000)
        }
    }
    return text
}

/** « 15:07 » ou « 3:07 PM », selon le réglage 12/24 h du téléphone et les usages de [locale]. */
private fun clockFormatter(context: Context, locale: Locale): SimpleDateFormat {
    val skeleton = if (DateFormat.is24HourFormat(context)) "Hm" else "hma"
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
}

/**
 * Délai jusqu'à la prochaine minute pleine — extrait en fonction pure
 * pour être testée sans horloge réelle (3b.7, test 9) : le piège est un
 * délai fixe de `60_000` depuis l'ouverture de l'écran, qui affiche une
 * heure en retard de 0 à 59 s sur l'horloge système.
 */
internal fun alignedDelayToNextMinuteMillis(nowMillis: Long): Long = 60_000 - nowMillis % 60_000

