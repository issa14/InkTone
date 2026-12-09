package com.inktone.feature.library

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing

@Composable
internal fun FreeNoteMarkdownToolbar(
    onToggleLinePrefix: (MarkdownLinePrefix) -> Unit,
    onOpenHighlightPicker: () -> Unit,
    onStartDictation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = InkToneSpacing.sm, vertical = InkToneSpacing.xs),
                horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onToggleLinePrefix(MarkdownLinePrefix.HEADING) }) {
                    Text(stringResource(R.string.free_note_format_heading))
                }
                TextButton(onClick = { onToggleLinePrefix(MarkdownLinePrefix.BULLET) }) {
                    Text(stringResource(R.string.free_note_format_bullet))
                }
                TextButton(onClick = { onToggleLinePrefix(MarkdownLinePrefix.CHECKLIST) }) {
                    Text(stringResource(R.string.free_note_format_checklist))
                }
                TextButton(onClick = { onToggleLinePrefix(MarkdownLinePrefix.QUOTE) }) {
                    Text(stringResource(R.string.free_note_format_quote))
                }
                IconButton(onClick = onOpenHighlightPicker) {
                    AppIcon(
                        AppSymbol.Highlight,
                        contentDescription = stringResource(R.string.free_note_insert_highlight),
                    )
                }
                IconButton(onClick = onStartDictation) {
                    AppIcon(
                        AppSymbol.Mic,
                        contentDescription = stringResource(R.string.free_note_dictate),
                    )
                }
            }
        }
    }
}
