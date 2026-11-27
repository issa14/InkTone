package com.inktone.feature.settings

import com.inktone.core.designsystem.LocalBottomBarInset
import android.text.format.DateUtils
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.NARROW_NBSP
import com.inktone.core.designsystem.formatDurationMinutes

/**
 * Onglet Plus (Lot Navigation basse, tâche C.2) : Statistiques en carte large, puis
 * Synchronisation, Catalogues et Réglages en rangées d'une même carte. Pas de titre :
 * l'onglet actif le dit déjà, comme pour Lecture. Seul chemin vers ces écrans.
 */
@Composable
fun PlusScreen(
    onOpenStatistics: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenCatalogs: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PlusViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { innerPadding ->
        if (state.isLoading) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.lg)
                .padding(top = InkToneSpacing.xs, bottom = InkToneSpacing.sm)
                // Dans le défilement : la dernière carte remonte au-dessus de la barre d'onglets.
                .padding(bottom = LocalBottomBarInset.current),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            StatisticsCard(state.stats, onClick = onOpenStatistics)
            // Une seule forme pour les entrées : des rangées sous un même cadre, plutôt que
            // tuiles et carte pleine largeur mêlées.
            InkToneCard(interactive = true, modifier = Modifier.fillMaxWidth()) {
                EntryRow(AppSymbol.Sync, "Synchronisation", state.sync.label(), onOpenSync)
                EntryDivider()
                EntryRow(AppSymbol.Article, "Catalogues en ligne", catalogLabel(state.catalogCount), onOpenCatalogs)
                EntryDivider()
                EntryRow(AppSymbol.Settings, "Réglages", "Narration, apparence…", onOpenSettings)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatisticsCard(stats: PlusStats?, onClick: () -> Unit) {
    InkToneCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(InkToneSpacing.xl - 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Même anneau que l'objectif de l'onglet Lecture : trait fin, coche seule.
                Box(Modifier.size(GoalRingSize), contentAlignment = Alignment.Center) {
                    if (stats == null) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    } else {
                        CircularProgressIndicator(
                            progress = {
                                (stats.todayMinutes.toFloat() / stats.dailyGoalMinutes.coerceAtLeast(1)).coerceAtMost(1f)
                            },
                            modifier = Modifier.size(GoalRingSize),
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                        if (stats.isGoalReached) {
                            AppIcon(
                                AppSymbol.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(InkToneSpacing.lg))
                Column {
                    Text("Statistiques", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    if (stats != null) {
                        Text(
                            if (stats.isGoalReached) "Objectif du jour atteint" else "Objectif du jour",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val today = formatDurationMinutes(stats.todayMinutes)
                        Text(
                            listOfNotNull(
                                if (stats.isGoalReached) {
                                    "$today aujourd'hui"
                                } else {
                                    "$today sur ${formatDurationMinutes(stats.dailyGoalMinutes.toLong())}"
                                },
                                // Insécable : « 5 j » ne part jamais seul à la ligne.
                                stats.streakDays.takeIf { it > 0 }?.let { "série${NBSP}de$NBSP$it${NARROW_NBSP}j" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            stats?.month?.let { month ->
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = InkToneSpacing.lg),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                ReadingCalendar(month)
            }
            if (stats != null) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = InkToneSpacing.lg),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
                ) {
                    Metric(stats.totalReadingFormatted, "Lecture")
                    Metric(stats.totalListeningFormatted, "Écoute")
                    Metric(
                        if (stats.averageWpm > 0) "${stats.averageWpm}${NARROW_NBSP}mots/min" else "—",
                        "Vitesse",
                    )
                }
            }
        }
    }
}

@Composable
private fun Metric(value: String, label: String) {
    Column(Modifier.padding(end = InkToneSpacing.sm)) {
        Text(value, style = MaterialTheme.typography.titleMedium)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Calendrier du mois en cours : sous le numéro de chaque jour lu, une flamme, pleine si
 * l'objectif est atteint, atténuée sinon. Aujourd'hui est cerclé.
 * Une seule annonce pour TalkBack plutôt que trente cases.
 */
@Composable
private fun ReadingCalendar(month: ReadingMonth) {
    val summary = "${month.title} : ${month.readDays} jours de lecture, objectif atteint ${month.goalDays} jours"
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }) {
        Text(month.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm)) {
            WeekdayInitials.forEach { initial ->
                Text(
                    initial,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val cells = List(month.leadingBlanks) { null } + month.days
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                (0 until 7).forEach { i ->
                    Box(Modifier.weight(1f).height(CalendarCellHeight), contentAlignment = Alignment.Center) {
                        week.getOrNull(i)?.let { CalendarDay(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDay(day: ReadingDay) {
    val primary = MaterialTheme.colorScheme.primary
    // Le numéro reste lisible : la flamme se pose dessous, comme le point d'un agenda.
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(CalendarNumberSize)
                .then(if (day.isToday) Modifier.border(1.5.dp, primary, CircleShape) else Modifier),
        ) {
            Text(
                day.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
                    .copy(alpha = if (day.state == ReadingDayState.FUTURE) 0.4f else 1f),
            )
        }
        Box(Modifier.size(CalendarFlameSize), contentAlignment = Alignment.Center) {
            if (day.state == ReadingDayState.GOAL_REACHED || day.state == ReadingDayState.READ) {
                AppIcon(
                    AppSymbol.Flame,
                    contentDescription = null,
                    tint = if (day.state == ReadingDayState.GOAL_REACHED) primary else primary.copy(alpha = 0.35f),
                    modifier = Modifier.size(CalendarFlameSize),
                )
            }
        }
    }
}

private val WeekdayInitials = listOf("L", "M", "M", "J", "V", "S", "D")
private val CalendarCellHeight = 40.dp
private val CalendarNumberSize = 24.dp
private val CalendarFlameSize = 14.dp

/** Rangée d'entrée : glyphe monochrome nu, titre, état, chevron. */
@Composable
private fun EntryRow(symbol: AppSymbol, title: String, status: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = EntryPadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(symbol, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = EntryPadding)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AppIcon(AppSymbol.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Filet aligné sur le texte des rangées, pas sur leur glyphe. */
@Composable
private fun EntryDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = EntryPadding * 2 + 24.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

private val GoalRingSize = 48.dp
private val EntryPadding = 16.dp
private const val NBSP = '\u00A0'

private fun PlusSyncStatus.label(): String = when (this) {
    PlusSyncStatus.NotConfigured -> "Non configurée"
    PlusSyncStatus.NeverSynced -> "Jamais synchronisée"
    PlusSyncStatus.Failed -> "Échec de la dernière synchronisation"
    is PlusSyncStatus.Synced -> "Synchronisée " +
        DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
}

private fun catalogLabel(count: Int): String = when (count) {
    0 -> "Aucun catalogue"
    1 -> "1 catalogue"
    else -> "$count catalogues"
}
