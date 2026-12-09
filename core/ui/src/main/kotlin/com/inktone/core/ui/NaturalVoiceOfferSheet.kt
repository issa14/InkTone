package com.inktone.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.InkToneSpacing

/**
 * Proposition de la voix naturelle au premier « Écouter » (audit UX 2), avant toute
 * synthèse : la lectrice choisit la voix qui va lire. Les deux choix lancent la lecture ;
 * fermer la feuille n'en lance aucune.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NaturalVoiceOfferSheet(
    english: Boolean,
    replacesVoice: Boolean,
    downloadMegabytes: Int,
    onInstall: () -> Unit,
    onListenNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.lg),
        ) {
            Text(
                stringResource(
                    when {
                        english -> R.string.natural_voice_offer_english_title
                        replacesVoice -> R.string.natural_voice_offer_replace_title
                        else -> R.string.natural_voice_offer_title
                    },
                ),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(InkToneSpacing.sm))
            Text(
                stringResource(
                    when {
                        english -> R.string.natural_voice_offer_english_body
                        replacesVoice -> R.string.natural_voice_offer_replace_body
                        else -> R.string.natural_voice_offer_body
                    },
                    downloadMegabytes,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(InkToneSpacing.lg))
            Button(onClick = onInstall, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.natural_voice_offer_install))
            }
            Spacer(Modifier.height(InkToneSpacing.sm))
            OutlinedButton(onClick = onListenNow, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.natural_voice_offer_listen_now))
            }
        }
    }
}
