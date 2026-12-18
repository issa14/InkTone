package com.inktone.feature.library

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.domain.model.Publication
import java.text.NumberFormat

/**
 * Barre du mode sélection : nombre de livres, puis les actions qui s'appliquent à tous.
 * Partagée entre la Bibliothèque et le détail Séries/Genres.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionTopBar(
    count: Int,
    allSelected: Boolean,
    allFavorite: Boolean,
    allPinned: Boolean,
    allRead: Boolean,
    onClose: () -> Unit,
    onToggleAll: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleRead: () -> Unit,
    onEditTags: () -> Unit,
    onDelete: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    // `null` : hors des listes de l'écran Genres, l'action n'est pas proposée.
    onEditGenres: (() -> Unit)? = null,
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClose) {
                AppIcon(AppSymbol.Close, contentDescription = stringResource(R.string.library_selection_close))
            }
        },
        // Le nombre seul : « 12 sélectionnés » ne tient pas à côté de quatre actions. TalkBack lit la phrase.
        title = {
            val label = pluralStringResource(R.plurals.library_selection_count, count, count)
            Text(
                NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(count),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = label },
            )
        },
        actions = {
            IconButton(onClick = onToggleAll) {
                AppIcon(
                    AppSymbol.SelectAll,
                    contentDescription = stringResource(if (allSelected) R.string.library_deselect_all else R.string.library_select_all),
                )
            }
            IconButton(onClick = onToggleFavorite) {
                AppIcon(
                    AppSymbol.Favorite,
                    contentDescription = stringResource(if (allFavorite) R.string.book_favorite_remove else R.string.book_favorite_add),
                    selected = allFavorite,
                )
            }
            IconButton(onClick = onTogglePin) {
                AppIcon(
                    AppSymbol.Pin,
                    contentDescription = stringResource(if (allPinned) R.string.book_unpin else R.string.book_pin),
                    selected = allPinned,
                )
            }
            IconButton(onClick = onToggleRead) {
                AppIcon(
                    if (allRead) AppSymbol.VisibilityOff else AppSymbol.DoneAll,
                    contentDescription = stringResource(if (allRead) R.string.book_mark_unread else R.string.book_mark_read),
                    selected = allRead,
                )
            }
            IconButton(onClick = onEditTags) {
                AppIcon(AppSymbol.Label, contentDescription = stringResource(R.string.book_tags))
            }
            if (onEditGenres != null) {
                IconButton(onClick = onEditGenres) {
                    AppIcon(AppSymbol.Category, contentDescription = stringResource(R.string.genres_title))
                }
            }
            IconButton(onClick = onDelete) {
                AppIcon(AppSymbol.Delete, contentDescription = stringResource(R.string.book_remove))
            }
        },
        scrollBehavior = scrollBehavior,
        colors = inkToneTopAppBarColors(),
    )
}

/** Un seul livre : la confirmation habituelle, à son titre. Plusieurs : leur nombre. */
@Composable
internal fun DeleteSelectionDialog(books: List<Publication>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    if (books.size == 1) {
        DeleteConfirmationDialog(publicationTitle = books.single().title, onConfirm = onConfirm, onDismiss = onDismiss)
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pluralStringResource(R.plurals.book_remove_many_title, books.size, books.size)) },
        text = { Text(stringResource(R.string.book_remove_many_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.book_remove_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
        },
    )
}
