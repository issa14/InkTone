package com.inktone.feature.reader

import com.inktone.core.designsystem.InkToneSegmentedControl
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.rememberScrollState


import androidx.compose.material3.LocalTextStyle
import com.inktone.core.designsystem.emphasized
import com.inktone.domain.model.UserPreferences
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import kotlin.math.abs
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.resolve

/**
 * Panneau Minuteur : minuteur de sommeil de la narration (puces 15/30/45, ou
 * « Autre » qui dévoile la roue heures/minutes) et rappel de repos oculaire,
 * indépendant de la narration. Puces et roue émettent le même intent
 * (`ReaderIntent.SetSleepTimer`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerPanel(
    /** Temps restant du minuteur en cours, `null` si aucun. */
    remainingMs: Long?,
    /** Durée initialement armée, pour que la puce choisie reste sélectionnée pendant tout le décompte. */
    armedMinutes: Int?,
    onSetSleepTimer: (Int?) -> Unit,
    /** Le minuteur attend la fin du chapitre en cours. */
    chapterEndArmed: Boolean = false,
    /** Écoute restante du chapitre narré, `null` tant que le rythme de la voix n'est pas mesuré. */
    chapterRemainingMs: Long? = null,
    onSetChapterEnd: () -> Unit = {},
    eyeRestReminderEnabled: Boolean,
    eyeRestReminderIntervalMinutes: Int,
    onSetEyeRestReminderEnabled: (Boolean) -> Unit,
    onSetEyeRestReminderInterval: (Int) -> Unit,
    onDismiss: () -> Unit,
    // Sans narration à mettre en pause (PDF), seul le repos oculaire a un sens (décision actée 16).
    showSleepTimer: Boolean = true,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val armedIsCustom = armedMinutes != null && armedMinutes !in SLEEP_TIMER_CHIP_MINUTES
    var showWheel by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Puces, roue et repos oculaire ne tiennent pas à grande police (audit UI P2-16).
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.lg),
        ) {
            if (showSleepTimer) {
                Text(stringResource(R.string.reader_sleep_timer), style = MaterialTheme.typography.titleLarge)

                // Une seule ligne d'état : ce que fait le minuteur, ou quand il s'arrêtera.
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val armed = remainingMs != null || chapterEndArmed
                    Text(
                        when {
                            remainingMs != null ->
                                stringResource(R.string.timer_pauses_in, formatSleepTimerRemaining(remainingMs).resolve())
                            chapterEndArmed -> stringResource(R.string.timer_pauses_at_chapter_end)
                            else -> stringResource(R.string.timer_explanation)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (armed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (armed) {
                        TextButton(onClick = { onSetSleepTimer(null) }) { Text(stringResource(DesignR.string.common_cancel)) }
                    }
                }

                Spacer(Modifier.height(InkToneSpacing.sm))

                // Même forme que les marges d'Apparence. Le choix suit la durée ARMÉE, pas le temps
                // restant : sinon le segment se désélectionnerait au bout d'une seconde.
                InkToneSegmentedControl<Int>(
                    options = SLEEP_TIMER_CHIP_MINUTES + CUSTOM_DURATION_CHOICE,
                    selected = when {
                        showWheel || armedIsCustom -> CUSTOM_DURATION_CHOICE
                        else -> armedMinutes
                    },
                    onSelect = { choice ->
                        if (choice == CUSTOM_DURATION_CHOICE) {
                            showWheel = !showWheel
                        } else {
                            showWheel = false
                            onSetSleepTimer(choice)
                        }
                    },
                    optionLabel = { choice ->
                        if (choice == CUSTOM_DURATION_CHOICE) {
                            stringResource(R.string.timer_custom)
                        } else {
                            stringResource(R.string.timer_chip_minutes, choice)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(InkToneSpacing.sm))
                // Même forme que les durées au-dessus : un choix de plus, exclusif des autres.
                val chapterEndLabel = chapterRemainingMs
                    ?.let { stringResource(R.string.timer_chapter_end_about, narrationRemainingText(narrationRemainingMinutes(it)).resolve()) }
                    ?: stringResource(R.string.timer_chapter_end)
                InkToneSegmentedControl(
                    options = listOf(Unit),
                    selected = if (chapterEndArmed) Unit else null,
                    onSelect = {
                        showWheel = false
                        onSetChapterEnd()
                    },
                    optionLabel = { chapterEndLabel },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.sm))
                // Le geste ne se devine pas : le panneau qui arme le minuteur le dit.
                Text(
                    stringResource(R.string.timer_shake_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (showWheel) {
                    Spacer(Modifier.height(InkToneSpacing.md))
                    CustomDurationWheel(
                        onConfirm = { totalMinutes ->
                            showWheel = false
                            onSetSleepTimer(totalMinutes)
                        },
                    )
                }

                Spacer(Modifier.height(InkToneSpacing.lg))
                HorizontalDivider()
                Spacer(Modifier.height(InkToneSpacing.sm))
            }

            // ── Repos oculaire, indépendant de la narration ──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = eyeRestReminderEnabled,
                        onValueChange = onSetEyeRestReminderEnabled,
                        role = Role.Switch,
                    )
                    .padding(vertical = InkToneSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.eye_rest_title), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.eye_rest_supporting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // La ligne entière porte la sémantique d'interrupteur.
                Switch(checked = eyeRestReminderEnabled, onCheckedChange = null)
            }

            if (eyeRestReminderEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.eye_rest_every), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            onSetEyeRestReminderInterval(
                                (eyeRestReminderIntervalMinutes - UserPreferences.EYE_REST_INTERVAL_STEP).coerceIn(UserPreferences.EYE_REST_INTERVAL_RANGE),
                            )
                        },
                    ) { AppIcon(AppSymbol.Remove, contentDescription = stringResource(R.string.eye_rest_shorter)) }
                    Text(
                        formatEyeRestInterval(eyeRestReminderIntervalMinutes).resolve(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(min = 56.dp),
                    )
                    IconButton(
                        // Même plafond qu'aux Réglages (audit UX B9).
                        onClick = {
                            onSetEyeRestReminderInterval(
                                (eyeRestReminderIntervalMinutes + UserPreferences.EYE_REST_INTERVAL_STEP).coerceIn(UserPreferences.EYE_REST_INTERVAL_RANGE),
                            )
                        },
                    ) { AppIcon(AppSymbol.Add, contentDescription = stringResource(R.string.eye_rest_longer)) }
                }
            }

            Spacer(Modifier.height(InkToneSpacing.lg))
        }
    }
}

/**
 * Temps restant du minuteur, **secondes comprises** : « 29 min 52 s ».
 *
 * L'affichage se contentait des minutes entières (division tronquée), si bien
 * qu'un minuteur de 30 minutes affichait « 29 min restantes » pendant une
 * minute entière puis sautait à 28 — impossible de voir qu'il tournait
 * réellement. L'ordonnanceur décompte déjà à la seconde ; il ne manquait que
 * de l'afficher.
 *
 * Les secondes disparaissent au-delà d'une heure : à cette échelle elles
 * n'apprennent rien et rendent la ligne illisible.
 */
internal fun formatSleepTimerRemaining(remainingMs: Long): UiText {
    val totalSeconds = (remainingMs.coerceAtLeast(0) + 999L) / 1000L // arrondi SUPÉRIEUR : jamais « 0 s » tant qu'il reste du temps
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return when {
        hours > 0 -> UiText(R.string.timer_remaining_hours, hours, minutes)
        minutes > 0 -> UiText(R.string.timer_remaining_minutes, minutes, seconds)
        else -> UiText(R.string.timer_remaining_seconds, seconds)
    }
}

/** 3d.5 — « 1 h 30 », « 1 h », « 45 min » ; espaces fines insécables en français (audit UI P2-11). */
internal fun formatEyeRestInterval(totalMinutes: Int): UiText {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours == 0 -> UiText(R.string.eye_rest_interval_minutes, minutes)
        minutes == 0 -> UiText(R.string.eye_rest_interval_hours, hours)
        else -> UiText(R.string.eye_rest_interval_hours_minutes, hours, minutes)
    }
}

private val SLEEP_TIMER_CHIP_MINUTES = listOf(15, 30, 45)

/** Segment « Autre » : aucune durée prédéfinie ne vaut zéro minute. */
private const val CUSTOM_DURATION_CHOICE = 0

internal const val WHEEL_HOURS_TAG = "sleep-timer-wheel-hours"
internal const val WHEEL_MINUTES_TAG = "sleep-timer-wheel-minutes"

/**
 * Roue à deux colonnes (heures/minutes), pas de pas de 15 minutes — la
 * cible distingue explicitement la roue personnalisée des puces fixes
 * (`UX_FLOW_DESIGN.md` §Minuteur, section 1). `rememberSnapFlingBehavior`
 * (foundation, pas de dépendance nouvelle) centre l'item le plus proche
 * après un lâcher, `firstVisibleItemScrollOffset == 0` au repos signale la
 * valeur sélectionnée — patron standard de wheel-picker Compose.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CustomDurationWheel(onConfirm: (totalMinutes: Int) -> Unit) {
    var hours by remember { mutableStateOf(0) }
    var minutes by remember { mutableStateOf(30) }

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WheelColumn(
                range = 0..5,
                selected = hours,
                onSelect = { hours = it },
                // Étiquettes de test : la sélection dépend de la géométrie réelle
                // (voir WheelColumn), elle ne se prouve qu'en faisant défiler la roue.
                modifier = Modifier.width(56.dp).testTag(WHEEL_HOURS_TAG),
            )
            Text(stringResource(R.string.timer_unit_hours), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(InkToneSpacing.lg))
            WheelColumn(
                range = 0..59,
                selected = minutes,
                onSelect = { minutes = it },
                modifier = Modifier.width(56.dp).testTag(WHEEL_MINUTES_TAG),
            )
            Text(stringResource(R.string.timer_unit_minutes), style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(InkToneSpacing.sm))
        FilledTonalButton(
            onClick = { onConfirm((hours * 60 + minutes).coerceAtLeast(1)) },
            enabled = hours > 0 || minutes > 0,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.timer_start)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WheelColumn(
    range: IntRange,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val itemHeight = 36.dp
    val visibleItems = 3
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selected - range.first).coerceIn(0, range.last - range.first))
    val flingBehavior = rememberSnapFlingBehavior(listState)

    // Bug réel signalé par Issa : le bouton « Valider » restait grisé quoi
    // qu'on règle, et la valeur en gras ne suivait pas la roue.
    //
    // L'ancienne condition — « pas de défilement en cours ET
    // `firstVisibleItemScrollOffset == 0` » — n'était pratiquement jamais vraie
    // après un geste : un `contentPadding` décale l'origine du contenu, et un
    // glissement relâché sans lancer ne repasse pas forcément par un offset
    // exactement nul. `onSelect` ne se rappelait donc plus jamais, l'état
    // interne restait figé à sa valeur initiale, et il suffisait qu'il vaille
    // zéro pour que le bouton soit définitivement inerte. Pire, l'affichage
    // mentait : la roue montrait une valeur au centre pendant que l'état en
    // retenait une autre.
    //
    // La position centrée est désormais DÉDUITE de la géométrie réelle
    // (`layoutInfo`) : l'item dont le centre est le plus proche du centre du
    // viewport. Vrai à tout instant, pendant le geste comme au repos — donc
    // aucune condition d'arrêt à satisfaire, et la valeur affichée en gras est
    // par construction celle qui est retenue.
    val centeredValue by remember(range) {
        derivedStateOf {
            val info = listState.layoutInfo
            val viewportCenter = (info.viewportStartOffset + info.viewportEndOffset) / 2f
            info.visibleItemsInfo
                .minByOrNull { abs((it.offset + it.size / 2f) - viewportCenter) }
                ?.let { (range.first + it.index).coerceIn(range) }
        }
    }

    LaunchedEffect(centeredValue) {
        centeredValue?.let(onSelect)
    }

    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        modifier = modifier.height(itemHeight * visibleItems),
        contentPadding = PaddingValues(vertical = itemHeight * (visibleItems / 2)),
    ) {
        items(range.last - range.first + 1) { i ->
            val value = range.first + i
            Box(
                modifier = Modifier.height(itemHeight).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "%02d".format(value),
                    style = if (value == selected) LocalTextStyle.current.emphasized() else LocalTextStyle.current,
                    color = if (value == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
