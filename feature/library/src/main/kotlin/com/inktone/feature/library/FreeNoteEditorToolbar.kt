package com.inktone.feature.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
                        .padding(horizontal = InkToneSpacing.sm, vertical = InkToneSpacing.xs),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FormatButton(AppSymbol.Heading, R.string.free_note_format_heading) {
                    onToggleLinePrefix(MarkdownLinePrefix.HEADING)
                }
                FormatButton(AppSymbol.BulletList, R.string.free_note_format_bullet) {
                    onToggleLinePrefix(MarkdownLinePrefix.BULLET)
                }
                FormatButton(AppSymbol.Checklist, R.string.free_note_format_checklist) {
                    onToggleLinePrefix(MarkdownLinePrefix.CHECKLIST)
                }
                FormatButton(AppSymbol.Highlight, R.string.free_note_insert_highlight, onOpenHighlightPicker)
                FormatButton(AppSymbol.Mic, R.string.free_note_dictate, onStartDictation)
            }
        }
    }
}

/** Bouton icône de la barre, avec son libellé en infobulle à l'appui long. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormatButton(symbol: AppSymbol, @StringRes label: Int, onClick: () -> Unit) {
    val text = stringResource(label)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) {
            AppIcon(symbol, contentDescription = text)
        }
    }
}
