package com.inktone.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.EntryRowGlyph
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.domain.model.Genre
import kotlin.math.max

/** Genres de la bibliothèque, illustrés par leurs couvertures ; chacun ouvre [LibraryDetailScreen]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenresScreen(
    onNavigateToGenre: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: GenresViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is GenresEffect.NavigateToGenre -> onNavigateToGenre(effect.value)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Genres") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = "Retour")
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.isEmpty -> InkToneEmptyState(icon = AppSymbol.LibraryShelf, title = "Votre bibliothèque est vide")
                else -> GenresContent(state, onOpenGenre = { viewModel.onIntent(GenresIntent.OpenGenre(it)) })
            }
        }
    }
}

@Composable
internal fun GenresContent(state: GenresUiState, onOpenGenre: (Genre?) -> Unit) = BoxWithConstraints {
    val columns = genreColumnsFor(maxWidth, LocalDensity.current.fontScale)
    val cardWidth = (maxWidth - InkToneSpacing.screenHorizontal * 2 - InkToneSpacing.md * (columns - 1)) / columns
    val coverWidth = (cardWidth - InkToneSpacing.md * 2 - InkToneSpacing.sm * (GENRE_COVER_COUNT - 1)) / GENRE_COVER_COUNT
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(
            horizontal = InkToneSpacing.screenHorizontal,
            vertical = InkToneSpacing.sm,
        ).withBottomBarInset(),
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        items(state.genres, key = { it.genre }) { summary ->
            // Une seule colonne : couvertures plafonnées, sinon chaque carte remplirait l'écran.
            GenreCard(summary, coverWidth.coerceAtMost(MaxCoverWidth), onClick = { onOpenGenre(summary.genre) })
        }
        if (state.novelCount > 0 || state.noGenreCount > 0) {
            // Repli et reste : en rangées, sinon leurs grands nombres passeraient devant les vrais genres.
            item(key = "rest", span = { GridItemSpan(maxLineSpan) }) {
                InkToneCard(Modifier.fillMaxWidth()) {
                    if (state.novelCount > 0) {
                        GenreRow(Genre.ROMANS.label, state.novelCount, onClick = { onOpenGenre(Genre.ROMANS) })
                    }
                    if (state.novelCount > 0 && state.noGenreCount > 0) {
                        HorizontalDivider(Modifier.padding(horizontal = InkToneSpacing.lg))
                    }
                    if (state.noGenreCount > 0) {
                        GenreRow(NO_GENRE_LABEL, state.noGenreCount, onClick = { onOpenGenre(null) })
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreCard(summary: GenreSummary, coverWidth: Dp, onClick: () -> Unit) {
    val count = bookCountLabel(summary.count)
    InkToneCard(
        onClick = onClick,
        // Les couvertures illustrent : TalkBack n'annonce que le genre, en un seul bouton.
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = "${summary.genre.label}, $count"
            role = Role.Button
            onClick { onClick(); true }
        },
    ) {
        Column(Modifier.padding(InkToneSpacing.md)) {
            Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm)) {
                summary.covers.forEach { publication ->
                    BookCover(
                        publication = publication,
                        onClick = null,
                        onToggleFavorite = {},
                        modifier = Modifier.width(coverWidth),
                        showTitle = false,
                        showOverlays = false,
                        decodeWidth = coverWidth,
                    )
                }
            }
            Text(
                summary.genre.label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = InkToneSpacing.sm),
            )
            Text(count, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GenreRow(label: String, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
    ) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(bookCountLabel(count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        EntryRowGlyph(AppSymbol.ChevronRight)
    }
}

/** Deux colonnes au moins, sauf en grande police : un nom de genre n'y tiendrait plus. */
internal fun genreColumnsFor(width: Dp, fontScale: Float): Int = when {
    fontScale <= SINGLE_COLUMN_FONT_SCALE -> max(2, (width / GenreCardMinWidth).toInt())
    else -> max(1, (width / (GenreCardMinWidth * fontScale)).toInt())
}

private fun bookCountLabel(count: Int): String = if (count == 1) "1 livre" else "$count livres"

private val GenreCardMinWidth = 180.dp
private val MaxCoverWidth = 72.dp
private const val SINGLE_COLUMN_FONT_SCALE = 1.3f
