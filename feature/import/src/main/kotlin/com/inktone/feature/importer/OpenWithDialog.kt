package com.inktone.feature.importer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.ui.resolve
import com.inktone.core.designsystem.R as DesignR

/** Attente de l'import d'un fichier reçu par « Ouvrir avec », puis son éventuel échec. */
@Composable
fun OpenWithDialog(state: OpenWithState, onCancel: () -> Unit, onDismissFailure: () -> Unit) {
    when (state) {
        OpenWithState.Idle -> Unit
        is OpenWithState.Opening -> AlertDialog(
            // Seul Annuler l'interrompt : un appui à côté ne doit pas jeter un import en cours.
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            title = { Text(stringResource(R.string.open_with_opening, state.title)) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.open_with_importing))
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onCancel) { Text(stringResource(DesignR.string.common_cancel)) }
            },
        )
        is OpenWithState.Failed -> AlertDialog(
            onDismissRequest = onDismissFailure,
            title = { Text(stringResource(R.string.open_with_failure_title)) },
            text = { Text(state.message.resolve()) },
            confirmButton = {
                TextButton(onClick = onDismissFailure) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
}
