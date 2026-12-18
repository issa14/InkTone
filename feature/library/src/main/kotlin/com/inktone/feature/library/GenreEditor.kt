package com.inktone.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.model.Genre
import com.inktone.domain.model.Publication
import com.inktone.domain.model.TagCoverage
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.genres
import com.inktone.domain.model.hasSeriesGenresOnly
import com.inktone.domain.usecase.ChooseGenresUseCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.Collator

/** Feuille des genres ouverte sur un livre ou sur une sélection. */
data class GenreEditorState(
    val publicationIds: Set<String>,
    /** Titre du livre visé quand il est seul ; sinon la feuille annonce le nombre de livres. */
    val singleTitle: String?,
    /** Part des livres visés rangés dans chaque genre, pour tous les genres. */
    val coverage: Map<Genre, TagCoverage>,
    /** Au moins un des livres a des genres choisis : on peut lui rendre ceux du livre. */
    val hasChosen: Boolean,
    /** Livre seul, sans genre propre : ceux cochés viennent des autres tomes de sa série. */
    val fromSeries: Boolean = false,
)

/** `null` si aucun des livres visés n'est plus dans [library] (supprimés pendant que la feuille était ouverte). */
internal fun genreEditorState(ids: Set<String>, library: List<Publication>): GenreEditorState? {
    val targets = library.filter { it.id in ids }
    if (targets.isEmpty()) return null
    val genres = targets.map { it.genres }
    return GenreEditorState(
        publicationIds = targets.mapTo(LinkedHashSet()) { it.id },
        singleTitle = targets.singleOrNull()?.title?.cleanedForDisplay(),
        coverage = Genre.entries.associateWith { genre ->
            val count = genres.count { genre in it }
            when (count) {
                0 -> TagCoverage.NONE
                targets.size -> TagCoverage.ALL
                else -> TagCoverage.SOME
            }
        },
        hasChosen = targets.any { it.chosenGenres != null },
        fromSeries = targets.singleOrNull()?.hasSeriesGenresOnly == true,
    )
}

/**
 * Feuille des genres de l'écran de détail. Chaque coche s'applique tout de suite, comme
 * [TagEditorController] ; [library] n'est observé que feuille ouverte.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class GenreEditorController(
    scope: CoroutineScope,
    library: Flow<List<Publication>>,
    private val chooseGenres: ChooseGenresUseCase,
    dispatcher: CoroutineDispatcher,
) {
    private val target = MutableStateFlow<Set<String>?>(null)

    // Une écriture à la fois, dans l'ordre des coches : chacune relit les genres des livres.
    private val edits = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch { for (edit in edits) edit() }
    }

    /** Vrai dès qu'un genre a été changé depuis l'ouverture. */
    var hasChanged: Boolean = false
        private set

    val state: Flow<GenreEditorState?> = target
        .flatMapLatest { ids -> if (ids == null) flowOf(null) else library.map { genreEditorState(ids, it) } }
        .flowOn(dispatcher)

    fun open(publicationIds: Set<String>) {
        if (publicationIds.isEmpty()) return
        hasChanged = false
        target.value = publicationIds
    }

    fun close() {
        target.value = null
    }

    fun setGenre(genre: Genre, chosen: Boolean) = edit { chooseGenres.setGenre(it, genre, chosen) }

    fun restoreDeduced() = edit { chooseGenres.restoreDeduced(it) }

    private fun edit(action: suspend (Set<String>) -> Unit) {
        val ids = target.value ?: return
        hasChanged = true
        edits.trySend { action(ids) }
    }
}

/**
 * Genres d'un livre ou d'une sélection. Les cases montrent les genres actuels, déduits compris ;
 * en changer une remplace la déduction, que « Revenir aux genres du livre » rétablit.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GenreEditorSheet(
    state: GenreEditorState,
    onSetGenre: (genre: Genre, chosen: Boolean) -> Unit,
    onRestoreDeduced: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val names = rememberGenreNames()
    val locale = LocalConfiguration.current.locales[0]
    // Ordre alphabétique, « Romans » en dernier comme sur l'écran Genres : c'est le repli.
    val genres = remember(names, locale) {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        Genre.entries.filter { it != Genre.ROMANS }.sortedWith(compareBy(collator) { names.nameOf(it) }) + Genre.ROMANS
    }
    val isSelection = state.singleTitle == null

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(bottom = InkToneSpacing.lg)) {
            Column(Modifier.padding(horizontal = InkToneSpacing.xl).padding(bottom = InkToneSpacing.sm)) {
                Text(
                    stringResource(R.string.genres_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    state.singleTitle ?: pluralStringResource(R.plurals.tag_editor_books, state.publicationIds.size, state.publicationIds.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!isSelection && (state.hasChosen || state.fromSeries)) {
                    Text(
                        stringResource(if (state.hasChosen) R.string.genre_editor_chosen else R.string.genre_editor_series),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                items(genres, key = { it.name }) { genre ->
                    val coverage = state.coverage[genre] ?: TagCoverage.NONE
                    GenreOptionRow(
                        name = names.nameOf(genre),
                        coverage = coverage,
                        isSelection = isSelection,
                        onClick = { onSetGenre(genre, coverage != TagCoverage.ALL) },
                    )
                }
                if (state.hasChosen) {
                    item(key = "restore") {
                        HorizontalDivider(Modifier.padding(vertical = InkToneSpacing.sm))
                        Text(
                            stringResource(R.string.genre_editor_restore),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable(role = Role.Button, onClick = onRestoreDeduced)
                                .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.lg),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GenreOptionRow(name: String, coverage: TagCoverage, isSelection: Boolean, onClick: () -> Unit) {
    val toggleState = when (coverage) {
        TagCoverage.ALL -> ToggleableState.On
        TagCoverage.SOME -> ToggleableState.Indeterminate
        TagCoverage.NONE -> ToggleableState.Off
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .triStateToggleable(state = toggleState, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (isSelection && coverage == TagCoverage.SOME) {
                Text(
                    stringResource(R.string.tag_editor_partial),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // La rangée porte l'action et l'annonce : la case n'est qu'un témoin.
        TriStateCheckbox(state = toggleState, onClick = null)
    }
}
