package com.inktone.feature.settings

import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.ReservedInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.inktone.core.designsystem.InkToneSectionHeader
import androidx.compose.foundation.layout.ColumnScope
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneEntryDivider
import com.inktone.core.designsystem.InkToneEntryRow
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.formatRelativeTime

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
                .windowInsetsPadding(ReservedInsets.statusBars)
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
                InkToneEntryRow(AppSymbol.Stats, "Statistiques", state.stats?.let { "${it.monthTotalFormatted} en ${it.monthName}" } ?: "…", onOpenStatistics)
                InkToneEntryDivider()
                InkToneEntryRow(AppSymbol.Calendar, "Calendrier de lecture", state.stats?.let { readDaysLabel(it) } ?: "…", onOpenJournal)
            }
            EntryGroup("Bibliothèque") {
                InkToneEntryRow(AppSymbol.Article, "Catalogues en ligne", catalogLabel(state.catalogCount), onOpenCatalogs)
                InkToneEntryDivider()
                InkToneEntryRow(AppSymbol.Sync, "Synchronisation", state.sync.label(), onOpenSync)
            }
            EntryGroup("Application") {
                InkToneEntryRow(AppSymbol.Settings, "Réglages", "Narration, apparence…", onOpenSettings)
                InkToneEntryDivider()
                InkToneEntryRow(AppSymbol.Info, "À propos", "Version, licences", onOpenAbout)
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
        InkToneSectionHeader(title)
        InkToneCard(modifier = Modifier.fillMaxWidth()) {
            Column(content = content)
        }
    }
}

private fun PlusSyncStatus.label(): String = when (this) {
    PlusSyncStatus.NotConfigured -> "Non configurée"
    PlusSyncStatus.NeverSynced -> "Jamais synchronisée"
    PlusSyncStatus.Failed -> "Échec de la dernière synchronisation"
    is PlusSyncStatus.Synced -> formatRelativeTime(at).replaceFirstChar { it.uppercase() }
}

private fun catalogLabel(count: Int): String = when (count) {
    0 -> "Aucun catalogue"
    1 -> "1 catalogue"
    else -> "$count catalogues"
}
