package com.inktone.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.ui.fileSizeText
import com.inktone.core.ui.resolve
import com.inktone.domain.service.AppRelease
import com.inktone.domain.service.AppUpdateFailure
import com.inktone.domain.service.AppUpdateState

/** ADR-037 : rechercher, télécharger et installer une version publiée sur GitHub. */
@Composable
internal fun AppUpdateRows(update: AppUpdateUi, onAction: (AppUpdateAction) -> Unit) {
    when (val state = update.state) {
        is AppUpdateState.Available -> ReleaseRows(
            release = state.release,
            actionLabel = stringResource(R.string.settings_update_install_size, fileSizeText(state.release.sizeBytes).resolve()),
            onAction = { onAction(AppUpdateAction.DOWNLOAD) },
        )
        is AppUpdateState.ReadyToInstall -> ReleaseRows(
            release = state.release,
            actionLabel = stringResource(R.string.settings_update_install),
            onAction = { onAction(AppUpdateAction.INSTALL) },
        )
        is AppUpdateState.Downloading -> Column(rowPadding()) {
            Text(
                stringResource(
                    R.string.settings_update_downloading,
                    state.release.versionName,
                    fileSizeText(state.downloadedBytes).resolve(),
                    fileSizeText(state.release.sizeBytes).resolve(),
                ),
                style = MaterialTheme.typography.bodyLarge,
            )
            LinearProgressIndicator(
                progress = { state.downloadedBytes.toFloat() / state.release.sizeBytes },
                modifier = Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm),
            )
            TextButton(onClick = { onAction(AppUpdateAction.CANCEL) }) {
                Text(stringResource(R.string.settings_update_cancel))
            }
        }
        else -> {
            val failed = state as? AppUpdateState.Failed
            val detail = when {
                failed != null -> stringResource(
                    when (failed.reason) {
                        AppUpdateFailure.CHECK -> R.string.settings_update_check_failed
                        AppUpdateFailure.DOWNLOAD -> R.string.settings_update_download_failed
                        AppUpdateFailure.INVALID_FILE -> R.string.settings_update_invalid_file
                    },
                )
                state == AppUpdateState.Checking -> stringResource(R.string.settings_update_checking)
                state == AppUpdateState.UpToDate ->
                    stringResource(R.string.settings_update_up_to_date, update.installedVersion)
                else -> stringResource(R.string.settings_update_version, update.installedVersion)
            }
            ActionRow(
                icon = AppSymbol.Refresh,
                title = stringResource(
                    if (failed != null) R.string.settings_update_retry else R.string.settings_update_check,
                ),
                subtitle = detail,
                onClick = {
                    when {
                        state == AppUpdateState.Checking -> Unit
                        failed?.release != null -> onAction(AppUpdateAction.DOWNLOAD)
                        else -> onAction(AppUpdateAction.CHECK)
                    }
                },
            )
        }
    }
}

@Composable
private fun ReleaseRows(release: AppRelease, actionLabel: String, onAction: () -> Unit) {
    var showNotes by remember { mutableStateOf(false) }
    Column(rowPadding()) {
        Text(
            stringResource(R.string.settings_update_available, release.versionName),
            style = MaterialTheme.typography.bodyLarge,
        )
        Row(
            modifier = Modifier.padding(top = InkToneSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
        ) {
            Button(onClick = onAction) { Text(actionLabel) }
            if (release.notes.isNotBlank()) {
                TextButton(onClick = { showNotes = true }) { Text(stringResource(R.string.settings_update_notes)) }
            }
        }
    }
    if (showNotes) {
        AlertDialog(
            onDismissRequest = { showNotes = false },
            title = { Text(stringResource(R.string.settings_update_notes)) },
            text = {
                Text(plainReleaseNotes(release.notes), modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = { TextButton(onClick = { showNotes = false }) { Text(stringResource(R.string.settings_ok)) } },
        )
    }
}

private fun rowPadding() = Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm)

/**
 * Notes de publication (Markdown) en texte : titres, gras, code et liens perdent leurs
 * marques ; les lignes d'un même paragraphe, coupées à la source, sont recollées.
 */
internal fun plainReleaseNotes(markdown: String): String = markdown
    .replace("\r\n", "\n")
    .replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1")
    .replace(Regex("""\*\*|`"""), "")
    .replace(Regex("""(?m)^#+\s*(.*)$"""), "\n$1\n")
    .replace(Regex("""(?<=[^\n])\n[ \t]*(?![ \t\n]|- )"""), " ")
    .replace(Regex("""(?m)^- """), "• ")
    .replace(Regex("""\n{3,}"""), "\n\n")
    .trim()
