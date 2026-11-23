package com.inktone.feature.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneShapes
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.NARROW_NBSP
import com.inktone.core.designsystem.formatDurationMinutes

/**
 * Onglet Plus (Lot Navigation basse, tâche C.2, variante B de la maquette du
 * 2026-11-22) : Statistiques en carte large, Synchronisation et Catalogues
 * côte à côte (en rangées quand la grille passe en une colonne), Réglages en
 * pleine largeur. Seul chemin vers ces écrans.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlusScreen(
    onOpenStatistics: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenCatalogs: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PlusViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(topBar = { TopAppBar(title = { Text("Plus") }) }) { innerPadding ->
        if (state.isLoading) return@Scaffold
        BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding)) {
        val twoColumns = longestTileWordFits(maxWidth)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            StatisticsCard(state.stats, onClick = onOpenStatistics)
            val syncStatus = state.sync.label()
            val catalogStatus = catalogLabel(state.catalogCount)
            if (twoColumns) {
                Row(
                    modifier = Modifier.height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
                ) {
                    val tile = Modifier.weight(1f).fillMaxHeight()
                    TileCard(AppSymbol.Sync, "Synchronisation", syncStatus, onOpenSync, tile)
                    TileCard(AppSymbol.Article, "Catalogues en ligne", catalogStatus, onOpenCatalogs, tile)
                }
            } else {
                // En une colonne, une demi-carte étirée laisse un vide entre icône et titre.
                EntryRow(AppSymbol.Sync, "Synchronisation", syncStatus, onOpenSync)
                EntryRow(AppSymbol.Article, "Catalogues en ligne", catalogStatus, onOpenCatalogs)
            }
            EntryRow(AppSymbol.Settings, "Réglages", "Narration, apparence, données", onOpenSettings)
        }
        }
    }
}

/**
 * D10, mesurée plutôt que déduite de l'échelle de police : deux colonnes tant
 * que « Synchronisation », le plus long mot des titres, tient dans une demi-carte.
 * Sinon une colonne : jamais de mot coupé.
 */
@Composable
private fun longestTileWordFits(screenWidth: Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val style = TileTitleStyle()
    val wordWidth = with(LocalDensity.current) { measurer.measure("Synchronisation", style).size.width.toDp() }
    val textWidth = (screenWidth - InkToneSpacing.lg * 2 - InkToneSpacing.md) / 2 - TilePadding * 2
    return wordWidth <= textWidth
}

@Composable
private fun TileTitleStyle(): TextStyle = MaterialTheme.typography.titleSmall

private val TilePadding = 16.dp

private val CardShape = RoundedCornerShape(22.dp)

@Composable
private fun cardColors() = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatisticsCard(stats: PlusStats?, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = CardShape, colors = cardColors()) {
        Column(Modifier.padding(InkToneSpacing.xl - 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    if (stats == null) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    } else {
                        CircularProgressIndicator(
                            progress = {
                                (stats.todayMinutes.toFloat() / stats.dailyGoalMinutes.coerceAtLeast(1)).coerceAtMost(1f)
                            },
                            modifier = Modifier.size(64.dp),
                            strokeWidth = 6.dp,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                        if (stats.isGoalReached) {
                            AppIcon(
                                AppSymbol.Success,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp),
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
                                stats.streakDays.takeIf { it > 0 }?.let { "série de $it${NARROW_NBSP}j" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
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

@Composable
private fun TileCard(symbol: AppSymbol, title: String, status: String, onClick: () -> Unit, modifier: Modifier) {
    Card(onClick = onClick, modifier = modifier, shape = CardShape, colors = cardColors()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(TilePadding),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            SymbolChip(symbol)
            Column(Modifier.padding(top = InkToneSpacing.xl)) {
                Text(title, style = TileTitleStyle())
                Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EntryRow(symbol: AppSymbol, title: String, status: String, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = CardShape, colors = cardColors()) {
        Row(
            modifier = Modifier.padding(TilePadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SymbolChip(symbol)
            Column(Modifier.weight(1f).padding(horizontal = InkToneSpacing.lg)) {
                Text(title, style = TileTitleStyle())
                Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppIcon(AppSymbol.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SymbolChip(symbol: AppSymbol) {
    Surface(
        shape = InkToneShapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            AppIcon(symbol, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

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
