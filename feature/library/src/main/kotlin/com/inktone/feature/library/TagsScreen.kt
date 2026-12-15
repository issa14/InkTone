package com.inktone.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.withBottomBarInset

/** Étiquettes du lecteur, illustrées par leurs couvertures ; chacune ouvre [LibraryDetailScreen]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagsScreen(
    onNavigateToTag: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: TagsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is TagsEffect.NavigateToTag -> onNavigateToTag(effect.name)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tags_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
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
                // La dernière étiquette supprimée depuis son détail ramène ici : dire comment en poser.
                state.tags.isEmpty() -> InkToneEmptyState(
                    icon = AppSymbol.Label,
                    title = stringResource(R.string.tags_empty_title),
                    message = stringResource(R.string.tags_empty_body),
                )
                else -> TagsContent(state, onOpenTag = { viewModel.onIntent(TagsIntent.OpenTag(it)) })
            }
        }
    }
}

@Composable
internal fun TagsContent(state: TagsUiState, onOpenTag: (String) -> Unit) = BoxWithConstraints {
    val columns = genreColumnsFor(maxWidth, LocalDensity.current.fontScale)
    val cardWidth = (maxWidth - InkToneSpacing.screenHorizontal * 2 - InkToneSpacing.md * (columns - 1)) / columns
    val coverWidth = (cardWidth - InkToneSpacing.md * 2 - InkToneSpacing.sm * (GENRE_COVER_COUNT - 1)) / GENRE_COVER_COUNT
    val locale = LocalConfiguration.current.locales[0]
    val tags = remember(state.tags, locale) { state.tags.sortedForDisplay(locale) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(
            horizontal = InkToneSpacing.screenHorizontal,
            vertical = InkToneSpacing.sm,
        ).withBottomBarInset(),
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        items(tags, key = { it.name }) { tag ->
            ShelfCard(
                name = tag.name,
                count = tag.count,
                covers = tag.covers,
                coverWidth = coverWidth.coerceAtMost(MaxCoverWidth),
                onClick = { onOpenTag(tag.name) },
            )
        }
    }
}
