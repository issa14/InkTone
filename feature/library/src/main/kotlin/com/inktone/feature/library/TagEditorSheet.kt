package com.inktone.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.domain.model.TagCoverage
import com.inktone.domain.model.Tags
import com.inktone.domain.model.tagKey
import java.text.Collator

/**
 * Étiquettes d'un livre ou d'une sélection. Le champ cherche parmi les étiquettes de la
 * bibliothèque et crée celle qui manque ; chaque coche s'applique aussitôt. Sur une sélection, une
 * étiquette portée par une partie des livres est à moitié cochée : la cocher la pose sur tous.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TagEditorSheet(
    state: TagEditorState,
    onSetTag: (name: String, tagged: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by rememberSaveable { mutableStateOf("") }
    val locale = LocalConfiguration.current.locales[0]
    val sorted = remember(state.options, locale) {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        state.options.sortedWith(compareBy(collator) { it.name })
    }
    val typed = Tags.clean(query)
    val typedKey = typed?.let(::tagKey)
    val shown = if (typedKey == null) sorted else sorted.filter { tagKey(it.name).contains(typedKey) }
    // Créer n'est proposé que pour un nom qui n'existe pas encore, à la casse et aux accents près.
    val creatable = typed?.takeIf { name -> sorted.none { tagKey(it.name) == tagKey(name) } }

    fun toggle(option: TagOption) = onSetTag(option.name, option.coverage != TagCoverage.ALL)
    fun submit() {
        val name = typed ?: return
        val existing = sorted.firstOrNull { tagKey(it.name) == tagKey(name) }
        if (existing == null || existing.coverage != TagCoverage.ALL) onSetTag(existing?.name ?: name, true)
        query = ""
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.imePadding().padding(bottom = InkToneSpacing.lg)) {
            Column(Modifier.padding(horizontal = InkToneSpacing.xl).padding(bottom = InkToneSpacing.md)) {
                Text(
                    stringResource(R.string.tags_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    state.singleTitle ?: pluralStringResource(
                        R.plurals.tag_editor_books,
                        state.publicationIds.size,
                        state.publicationIds.size,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextField(
                value = query,
                onValueChange = { query = it.take(Tags.MAX_LENGTH) },
                shape = InkToneTextField.searchShape,
                colors = InkToneTextField.searchColors(),
                placeholder = { Text(stringResource(R.string.tag_editor_field)) },
                leadingIcon = { AppIcon(AppSymbol.Search, contentDescription = null, tint = InkToneTextField.searchIconTint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.lg),
            )
            LazyColumn(Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm)) {
                if (creatable != null) {
                    item(key = "create") {
                        TagActionRow(
                            label = stringResource(R.string.tag_editor_create, creatable),
                            onClick = { submit() },
                        )
                    }
                }
                items(shown, key = { tagKey(it.name) }) { option ->
                    TagOptionRow(option, isSelection = state.singleTitle == null, onClick = { toggle(option) })
                }
                if (shown.isEmpty() && creatable == null) {
                    item(key = "empty") {
                        Text(
                            stringResource(if (sorted.isEmpty()) R.string.tag_editor_empty else R.string.tag_editor_no_match),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TagOptionRow(option: TagOption, isSelection: Boolean, onClick: () -> Unit) {
    val toggleState = when (option.coverage) {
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
        AppIcon(
            AppSymbol.Label,
            contentDescription = null,
            selected = option.coverage != TagCoverage.NONE,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            Text(option.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (isSelection && option.coverage == TagCoverage.SOME) {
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

@Composable
private fun TagActionRow(label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm),
    ) {
        AppIcon(AppSymbol.NewLabel, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
