package com.inktone.feature.sync

import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.ui.percentText
import com.inktone.core.ui.positionText
import com.inktone.core.ui.relativeTimeText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.ReadingPositionSnapshot
import com.inktone.domain.valueobject.isFixedPage
import com.inktone.domain.valueobject.Locator
import kotlin.math.roundToInt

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
                    Text(stringResource(R.string.sync_conflict_title), style = MaterialTheme.typography.titleLarge)
                }
            }
            Text(conflict.bookTitle, style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.sync_conflict_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            PositionOption(
                originLabel = stringResource(R.string.sync_on_this_device),
                snapshot = conflict.local,
                actionLabel = stringResource(conflict.local.locator.resumeLabel(), conflict.local.locator.chapterIndex + 1),
                onChoose = { viewModel.resolve(conflict, conflict.local.locator) },
            )
            PositionOption(
                originLabel = stringResource(R.string.sync_from_device, conflict.remote.deviceLabel),
                snapshot = conflict.remote,
                actionLabel = stringResource(conflict.remote.locator.resumeLabel(), conflict.remote.locator.chapterIndex + 1),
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
                relativeTimeText(snapshot.at).resolve(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(
                    R.string.sync_position_progress,
                    positionText(snapshot.locator.isFixedPage, snapshot.locator.chapterIndex).resolve(),
                    percentText((snapshot.progressFraction * 100).roundToInt()).resolve(),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onChoose, modifier = Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm)) {
                Text(actionLabel)
            }
        }
    }
}

/** « Reprendre à la page N » ou « au chapitre N » ; N est passé par l'appelant. */
@StringRes
private fun Locator.resumeLabel(): Int =
    if (isFixedPage) R.string.sync_resume_page else R.string.sync_resume_chapter
