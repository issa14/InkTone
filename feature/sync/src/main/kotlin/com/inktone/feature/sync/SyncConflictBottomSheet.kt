package com.inktone.feature.sync

import com.inktone.core.designsystem.formatRelativeTime
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.domain.model.ReadingPositionSnapshot
import java.util.Locale
import com.inktone.domain.valueobject.positionLabel
import com.inktone.domain.valueobject.isFixedPage
import com.inktone.domain.valueobject.Locator

/**
 * Conçu directement en code, sans maquette préalable (tâche 11.10,
 * exception assumée à la méthode habituelle) — `UX_FLOW_DESIGN.md` ne
 * décrivait aucun écran de conflit, c'est un manque de conception, pas
 * un oubli d'implémentation.
 *
 * N'arbitre **que** la position de lecture — aucun chemin d'ici ne
 * permet d'écraser en bloc les annotations ou les marque-pages (fusion
 * silencieuse, jamais de question posée pour ces catégories).
 * [PendingConflictsViewModel] présente les conflits en file : cet appel
 * ne doit afficher qu'un conflit à la fois, l'appelant relance
 * l'affichage tant que la liste n'est pas vide.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncConflictBottomSheet(
    viewModel: PendingConflictsViewModel = hiltViewModel(),
) {
    val conflicts by viewModel.conflicts.collectAsStateWithLifecycle()
    val conflict = conflicts.firstOrNull() ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = { /* pas de rejet silencieux : un conflit doit être tranché, pas escamoté */ }, sheetState = sheetState) {
        Column(
            // Défile : en grande police, le second choix sortait de l'écran.
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.lg),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(AppSymbol.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Row(Modifier.padding(start = InkToneSpacing.sm)) {
                    Text("Conflit de synchronisation", style = MaterialTheme.typography.titleLarge)
                }
            }
            Text(conflict.bookTitle, style = MaterialTheme.typography.titleMedium)
            Text(
                "Ce livre a été lu sur deux appareils à des endroits différents. Choisissez où reprendre.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            PositionOption(
                originLabel = "Sur cet appareil",
                snapshot = conflict.local,
                actionLabel = "Reprendre ${conflict.local.locator.resumeLabel()}",
                onChoose = { viewModel.resolve(conflict, conflict.local.locator) },
            )
            PositionOption(
                originLabel = "Depuis ${conflict.remote.deviceLabel}",
                snapshot = conflict.remote,
                actionLabel = "Reprendre ${conflict.remote.locator.resumeLabel()}",
                onChoose = { viewModel.resolve(conflict, conflict.remote.locator) },
            )
        }
    }
}

@Composable
private fun PositionOption(originLabel: String, snapshot: ReadingPositionSnapshot, actionLabel: String, onChoose: () -> Unit) {
    // La version la plus récente est signalée, jamais présélectionnée
    // (tâche 11.10) : la fraîcheur n'est qu'une information de contexte
    // parmi d'autres, pas un choix par défaut.
    InkToneCard {
        Column(Modifier.padding(InkToneSpacing.lg), verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xs)) {
            Text(originLabel, style = MaterialTheme.typography.titleSmall)
            Text(
                formatRelativeTime(snapshot.at),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "${snapshot.locator.positionLabel()}, ${formatPercent(snapshot.progressFraction)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onChoose, modifier = Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm)) {
                Text(actionLabel)
            }
        }
    }
}

private fun formatPercent(fraction: Float): String = String.format(Locale.FRANCE, "%.1f %%", fraction * 100)

/** « à la page N » ou « au chapitre N », pour le bouton de reprise. */
private fun Locator.resumeLabel(): String =
    if (isFixedPage) "à la page ${chapterIndex + 1}" else "au chapitre ${chapterIndex + 1}"
