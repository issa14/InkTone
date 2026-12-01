package com.inktone.feature.settings

import com.inktone.core.designsystem.LocalBottomBarInset
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.InkToneSectionHeader
import androidx.compose.foundation.layout.ColumnScope
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing

/**
 * Onglet Plus (Lot Navigation basse, tâche C.2) : Statistiques en carte large, puis
 * Synchronisation, Catalogues et Réglages en rangées d'une même carte. Pas de titre :
 * l'onglet actif le dit déjà, comme pour Lecture. Seul chemin vers ces écrans.
 */
@Composable
fun PlusScreen(
    onOpenStatistics: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenCatalogs: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit = {},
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
            // Une seule forme pour les entrées : des rangées à chevron, rangées en trois groupes
            // titrés. Les statistiques comme le reste : une carte pleine de chiffres ne disait
            // pas qu'elle menait ailleurs.
            EntryGroup("Lecture") {
                EntryRow(AppSymbol.Stats, "Statistiques", state.stats?.let { "${it.monthTotalFormatted} en ${it.monthName}" } ?: "…", onOpenStatistics)
                EntryDivider()
                EntryRow(AppSymbol.Calendar, "Calendrier de lecture", state.stats?.let { readDaysLabel(it) } ?: "…", onOpenJournal)
            }
            EntryGroup("Bibliothèque") {
                EntryRow(AppSymbol.Article, "Catalogues en ligne", catalogLabel(state.catalogCount), onOpenCatalogs)
                EntryDivider()
                EntryRow(AppSymbol.Sync, "Synchronisation", state.sync.label(), onOpenSync)
            }
            EntryGroup("Application") {
                EntryRow(AppSymbol.Settings, "Réglages", "Narration, apparence…", onOpenSettings)
                EntryDivider()
                EntryRow(AppSymbol.Info, "À propos", "Version, licences", onOpenAbout)
            }
        }
    }
}

/** « 12 jours lus en novembre », « Aucun jour lu en novembre ». */
private fun readDaysLabel(stats: PlusStats): String = when (stats.monthReadDays) {
    0 -> "Aucun jour lu en ${stats.monthName}"
    1 -> "1 jour lu en ${stats.monthName}"
    else -> "${stats.monthReadDays} jours lus en ${stats.monthName}"
}

/** Groupe d'entrées : un titre de section, puis ses rangées sous un même cadre. */
@Composable
private fun EntryGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        InkToneSectionHeader(title, startPadding = InkToneSpacing.xs)
        InkToneCard(interactive = true, modifier = Modifier.fillMaxWidth()) {
            Column(content = content)
        }
    }
}

/** Rangée d'entrée : glyphe monochrome nu, titre, état, chevron. */
@Composable
private fun EntryRow(symbol: AppSymbol, title: String, status: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = EntryPadding, vertical = 16.dp),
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
        thickness = DividerThickness,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DividerAlpha),
    )
}

private val GoalRingSize = 48.dp
private val EntryPadding = 16.dp
private val DividerThickness = 0.5.dp
private const val DividerAlpha = 0.5f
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
