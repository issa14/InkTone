package com.inktone.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneSectionHeader
import com.inktone.core.designsystem.InkToneShapes
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.NARROW_NBSP
import com.inktone.core.designsystem.formatDurationMinutes
import com.inktone.core.designsystem.formatPercent
import com.inktone.domain.model.Publication
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay

/**
 * Écran Lecture, onglet de départ (Lot Navigation basse, tâche B.1, maquette
 * « InkTone navigation basse ») : le livre en cours en grand, l'objectif du
 * jour, puis les livres récemment ouverts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingHomeScreen(
    onNavigateToReader: (publicationId: String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenStatistics: () -> Unit,
    onOpenLibrary: () -> Unit,
    onImportClick: () -> Unit,
    // Signale le premier chargement terminé : le splash attend l'écran rempli
    // plutôt que de découvrir un écran vide (audit UX P0-7).
    onContentReady: () -> Unit = {},
    viewModel: ReadingHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) onContentReady()
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ReadingHomeEffect.NavigateToReader -> onNavigateToReader(effect.publicationId)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Lecture") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        AppIcon(AppSymbol.Settings, contentDescription = "Réglages")
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            val currentBook = state.currentBook
            when {
                // Premier chargement : rien plutôt qu'un squelette, le splash le couvre.
                state.isLoading -> Unit
                !state.hasBooks -> InkToneEmptyState(
                    icon = AppSymbol.LibraryShelf,
                    title = "Votre bibliothèque est vide",
                    message = "Importez un livre pour commencer à lire.",
                    action = { Button(onClick = onImportClick) { Text("Importer votre premier livre") } },
                )
                currentBook == null -> InkToneEmptyState(
                    icon = AppSymbol.Reading,
                    title = "Aucun livre ouvert",
                    message = "Le livre que vous lisez apparaîtra ici.",
                    action = { Button(onClick = onOpenLibrary) { Text("Parcourir la bibliothèque") } },
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(InkToneSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
                ) {
                    item(key = "current") {
                        CurrentBookCard(
                            publication = currentBook,
                            progressPercent = state.currentBookProgressPercent,
                            remainingTimeFormatted = state.remainingTimeFormatted,
                            isNarrating = state.isCurrentBookNarrating,
                            onContinue = { viewModel.onIntent(ReadingHomeIntent.ContinueReading) },
                            onToggleListening = { viewModel.onIntent(ReadingHomeIntent.ToggleListening) },
                        )
                    }
                    state.goal?.let { goal ->
                        item(key = "goal") { DailyGoalRow(goal = goal, onClick = onOpenStatistics) }
                    }
                    if (state.recentBooks.isNotEmpty()) {
                        item(key = "recents") {
                            Column {
                                InkToneSectionHeader("Récemment ouverts", startPadding = 0.dp)
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
                                    items(state.recentBooks, key = { it.id }) { publication ->
                                        RecentBookTile(
                                            publication = publication,
                                            progressPercent = state.progressMap[publication.id] ?: 0,
                                            onClick = {
                                                viewModel.onIntent(ReadingHomeIntent.OpenPublication(publication.id))
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentBookCard(
    publication: Publication,
    progressPercent: Int?,
    remainingTimeFormatted: String?,
    isNarrating: Boolean,
    onContinue: () -> Unit,
    onToggleListening: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = InkToneShapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(InkToneSpacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 120.dp, height = 172.dp)
                    .shadow(6.dp, shape = InkToneShapes.medium)
                    .clip(InkToneShapes.medium),
            ) {
                BookCover(
                    publication = publication,
                    onClick = onContinue,
                    onToggleFavorite = {},
                    progressPercent = progressPercent ?: 0,
                    isStarted = true,
                    showTitle = false,
                    showOverlays = false,
                )
            }
            Spacer(Modifier.size(InkToneSpacing.md))
            Text(
                text = publication.title.cleanedForDisplay(),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = listOfNotNull(
                publication.authors.takeIf { it.isNotEmpty() }?.cleanedAuthorsForDisplay(),
                progressPercent?.let(::formatPercent),
                remainingTimeFormatted?.let { "encore ≈$NARROW_NBSP$it" },
            )
            if (details.isNotEmpty()) {
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = InkToneSpacing.xs),
                )
            }
            // FlowRow : en grande police, « Écouter » passe sous « Continuer »
            // au lieu d'être coupé en plein mot.
            FlowRow(
                modifier = Modifier.padding(top = InkToneSpacing.lg),
                horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
            ) {
                Button(onClick = onContinue) { Text("Continuer") }
                // Narration seule, sans ouvrir le Lecteur.
                OutlinedButton(onClick = onToggleListening) {
                    AppIcon(
                        if (isNarrating) AppSymbol.Pause else AppSymbol.Play,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(if (isNarrating) "Pause" else "Écouter")
                }
            }
        }
    }
}

@Composable
private fun DailyGoalRow(goal: DailyGoalState, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = InkToneShapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(InkToneSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { (goal.todayMinutes.toFloat() / goal.goalMinutes.coerceAtLeast(1)).coerceAtMost(1f) },
                    modifier = Modifier.size(40.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                if (goal.isReached) {
                    AppIcon(
                        AppSymbol.Success,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(InkToneSpacing.lg))
            Column {
                Text(
                    text = if (goal.isReached) "Objectif du jour atteint" else "Objectif du jour",
                    style = MaterialTheme.typography.titleSmall,
                )
                val today = formatDurationMinutes(goal.todayMinutes)
                Text(
                    text = listOfNotNull(
                        if (goal.isReached) {
                            "$today aujourd'hui"
                        } else {
                            "$today sur ${formatDurationMinutes(goal.goalMinutes.toLong())}"
                        },
                        // Abrégé comme aux Statistiques (« 7 j ») : la ligne tient en grande police.
                        goal.streakDays.takeIf { it > 0 }?.let { "série de $it${NARROW_NBSP}j" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RecentBookTile(publication: Publication, progressPercent: Int, onClick: () -> Unit) {
    Column(Modifier.width(96.dp)) {
        Box(
            modifier = Modifier
                .size(width = 96.dp, height = 137.dp)
                .clip(InkToneShapes.medium),
        ) {
            BookCover(
                publication = publication,
                onClick = onClick,
                onToggleFavorite = {},
                progressPercent = progressPercent,
                isStarted = true,
                showTitle = false,
                showOverlays = false,
            )
        }
        Text(
            text = publication.title.cleanedForDisplay(),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = InkToneSpacing.xs),
        )
    }
}
