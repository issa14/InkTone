package com.inktone.feature.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR
import com.inktone.domain.model.Tags
import com.inktone.domain.model.tagKey

/** Menu ⋮ du détail d'une étiquette : la renommer ou la supprimer. */
@Composable
internal fun TagMenuButton(onRename: () -> Unit, onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            AppIcon(AppSymbol.MoreActions, contentDescription = stringResource(R.string.tag_more_actions))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tag_rename)) },
                leadingIcon = { AppIcon(AppSymbol.Edit, contentDescription = null) },
                onClick = { expanded = false; onRename() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.tag_delete)) },
                leadingIcon = { AppIcon(AppSymbol.Delete, contentDescription = null) },
                onClick = { expanded = false; onDelete() },
            )
        }
    }
}

/**
 * Renomme [current]. Vers le nom d'une autre étiquette de [libraryTags], le dialogue prévient que
 * les deux vont fusionner : c'est voulu (réunir « SF » et « Science-fiction »), pas une surprise.
 */
@Composable
internal fun RenameTagDialog(
    current: String,
    libraryTags: List<String>,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var field by remember { mutableStateOf(TextFieldValue(current, TextRange(current.length))) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val cleaned = Tags.clean(field.text)
    val mergeTarget = cleaned?.let { name ->
        libraryTags.firstOrNull { tagKey(it) == tagKey(name) && tagKey(it) != tagKey(current) }
    }
    val canConfirm = cleaned != null && cleaned != current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tag_rename)) },
        text = {
            Column {
                OutlinedTextField(
                    value = field,
                    onValueChange = { field = it.copy(text = it.text.take(Tags.MAX_LENGTH)) },
                    label = { Text(stringResource(R.string.tag_rename_field)) },
                    singleLine = true,
                    shape = InkToneTextField.shape,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (canConfirm) onConfirm(cleaned!!) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
                if (mergeTarget != null) {
                    Text(
                        stringResource(R.string.tag_rename_merge, mergeTarget),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = InkToneSpacing.sm),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { cleaned?.let(onConfirm) }, enabled = canConfirm) {
                Text(stringResource(R.string.tag_rename_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
        },
    )
}

/** Supprimer une étiquette ne retire que l'étiquette : le dialogue le dit, les livres restent. */
@Composable
internal fun DeleteTagDialog(name: String, bookCount: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tag_delete_title, name)) },
        text = { Text(pluralStringResource(R.plurals.tag_delete_message, bookCount, bookCount)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.tag_delete_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
        },
    )
}
