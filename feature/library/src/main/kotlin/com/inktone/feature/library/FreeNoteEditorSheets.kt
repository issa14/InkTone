package com.inktone.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.annotationMarkerColor
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.Publication
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.excerptForDisplay

@Composable
internal fun FreeNoteColorRow(
    selectedColor: AnnotationColor?,
    onSelectColor: (AnnotationColor?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(ColorSwatchSize)
                .clip(CircleShape)
                .border(
                    width = if (selectedColor == null) SelectedBorderWidth else DefaultBorderWidth,
                    color = if (selectedColor == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    shape = CircleShape,
                )
                .clickable { onSelectColor(null) },
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(
                AppSymbol.Close,
                contentDescription = stringResource(R.string.free_note_color_none),
                modifier = Modifier.size(InkToneSpacing.lg),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnnotationColor.PRESETS.forEach { preset ->
            val isSelected = selectedColor == preset
            Box(
                modifier = Modifier
                    .size(ColorSwatchSize)
                    .clip(CircleShape)
                    .background(annotationMarkerColor(preset.argb))
                    .then(
                        if (isSelected) {
                            Modifier.border(SelectedBorderWidth, MaterialTheme.colorScheme.primary, CircleShape)
                        } else {
                            Modifier
                        },
                    )
                    .clickable { onSelectColor(preset) },
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    AppIcon(
                        AppSymbol.Check,
                        contentDescription = null,
                        modifier = Modifier.size(InkToneSpacing.lg),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookPickerSheet(
    books: List<Publication>,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedBookId: String?,
    onSelectBook: (Publication?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = InkToneSpacing.xl)) {
            Text(
                text = stringResource(R.string.free_note_link_book_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
            )
            SheetSearchField(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.free_note_search_books),
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.xs),
            )
            if (selectedBookId != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectBook(null) }
                        .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
                ) {
                    AppIcon(AppSymbol.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(
                        text = stringResource(R.string.free_note_unlink_book),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                HorizontalDivider()
            }
            if (books.isEmpty()) {
                Text(
                    text = stringResource(if (query.isBlank()) R.string.free_note_no_books else R.string.free_note_no_matching_books),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(InkToneSpacing.lg),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(books, key = { it.id }) { book ->
                        val isSelected = book.id == selectedBookId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectBook(book) }
                                .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
                        ) {
                            AppIcon(
                                AppSymbol.Books,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = book.title.cleanedForDisplay(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                book.authors.joinToString(", ").takeIf { it.isNotBlank() }?.let { author ->
                                    Text(
                                        text = author,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (isSelected) {
                                AppIcon(AppSymbol.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HighlightPickerSheet(
    quotes: List<QuoteCandidate>,
    query: String,
    onQueryChange: (String) -> Unit,
    onSelectQuote: (QuoteCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = InkToneSpacing.xl)) {
            Text(
                text = stringResource(R.string.free_note_insert_highlight_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
            )
            SheetSearchField(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.free_note_search_highlights),
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.xs),
            )
            if (quotes.isEmpty()) {
                Text(
                    text = stringResource(
                        if (query.isBlank()) R.string.free_note_no_highlights else R.string.free_note_no_matching_highlights,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(InkToneSpacing.lg),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(quotes, key = { it.id }) { quote ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectQuote(quote) }
                                .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
                        ) {
                            Text(
                                text = quote.excerpt.excerptForDisplay(),
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            quote.publicationTitle?.let { bookTitle ->
                                Spacer(Modifier.height(InkToneSpacing.xs))
                                Text(
                                    text = bookTitle.cleanedForDisplay(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

/** Champ de recherche en pilule, même habillage que celui des onglets Livres et Notes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        interactionSource = interactionSource,
        modifier = modifier.fillMaxWidth().height(SearchFieldHeight),
    ) { innerTextField ->
        TextFieldDefaults.DecorationBox(
            value = query,
            innerTextField = innerTextField,
            enabled = true,
            singleLine = true,
            visualTransformation = VisualTransformation.None,
            interactionSource = interactionSource,
            placeholder = {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = { AppIcon(AppSymbol.Search, contentDescription = null, tint = InkToneTextField.searchIconTint) },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        AppIcon(AppSymbol.Close, contentDescription = stringResource(R.string.library_search_clear))
                    }
                }
            } else {
                null
            },
            shape = InkToneTextField.searchShape,
            colors = InkToneTextField.searchColors(),
            contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(top = 0.dp, bottom = 0.dp),
        )
    }
}

private val SearchFieldHeight = 48.dp

@Composable
internal fun DeleteFreeNoteDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.notes_delete_free_note_title)) },
        text = { Text(stringResource(R.string.notes_delete_message)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(stringResource(R.string.notes_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(DesignR.string.common_cancel))
            }
        },
    )
}

private val ColorSwatchSize = 28.dp
private val SelectedBorderWidth = 2.dp
private val DefaultBorderWidth = 1.dp
