package com.inktone.feature.library

import androidx.annotation.StringRes
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.R as DesignR
import com.inktone.domain.service.ImportResultEntry

/**
 * Résumé de fin de lot d'import (Palier B, Lot 5).
 *
 * Affiche un résumé du type « 9 importés · 2 doublons ignorés ·
 * 1 fichier corrompu » avec un bouton « Détails ». Les catégories
 * vides ne sont pas affichées. Non bloquant — rendu au-dessus du
 * contenu, jamais en overlay.
 */
@Composable
fun ImportResultSummary(
    results: List<ImportResultEntry>,
    onDetailsClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    showDetailsButton: Boolean = true,
) {
    val successCount = results.count { it.resultType == "success" || it.resultType == "success_fixed_layout" }
    val fixedLayoutCount = results.count { it.resultType == "success_fixed_layout" }
    val duplicateCount = results.count { it.resultType == "duplicate" }
    val corruptedCount = results.count { it.resultType == "corrupted" }
    val drmCount = results.count { it.resultType == "drm_protected" }
    val unsupportedCount = results.count { it.resultType == "unsupported_format" }

    InkToneCard(
        modifier = modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.sm, vertical = InkToneSpacing.xs),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(InkToneSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                // Catégories vides omises : « 2 importés », jamais « 0 doublon ».
                val parts = listOf(
                    R.plurals.import_result_imported to successCount,
                    R.plurals.import_result_fixed_layout to fixedLayoutCount,
                    R.plurals.import_result_duplicates to duplicateCount,
                    R.plurals.import_result_corrupted to corruptedCount,
                    R.plurals.import_result_drm to drmCount,
                    R.plurals.import_result_unsupported to unsupportedCount,
                ).filter { (_, count) -> count > 0 }
                    .map { (id, count) -> pluralStringResource(id, count, count) }

                Text(
                    text = parts.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Spacer(Modifier.width(InkToneSpacing.sm))

            if (showDetailsButton) {
                TextButton(onClick = onDetailsClick) {
                    Text(stringResource(R.string.import_result_details))
                }
            }

            TextButton(onClick = onDismiss) {
                Text(stringResource(DesignR.string.common_ok))
            }
        }
    }
}

/**
 * Écran de détail des résultats d'import (Palier B, Lot 5).
 *
 * Deux registres visuels distincts :
 * - **Informationnel** : `Duplicate` (le livre est déjà présent)
 * - **Alerte** : `Corrupted`, `DrmProtected`, `UnsupportedFormat`
 *
 * Pour un `Duplicate`, un bouton permet d'ouvrir le livre déjà présent
 * (`existingPublicationId`). Aucun bouton « Réessayer » sur les erreurs
 * non réessayables (DRM, format non supporté).
 */
@Composable
fun ImportResultDetail(
    results: List<ImportResultEntry>,
    onOpenPublication: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.sm, vertical = InkToneSpacing.xs)) {
        // Résumé en-tête
        // En-tête de la vue détaillée : le bouton « Détails » y restait
        // affiché et ne faisait rien.
        ImportResultSummary(
            results = results,
            onDetailsClick = {},
            onDismiss = onDismiss,
            showDetailsButton = false,
        )

        Spacer(Modifier.height(InkToneSpacing.xs))

        InkToneCard(modifier = Modifier.fillMaxWidth()) {
            LazyColumn(modifier = Modifier.padding(InkToneSpacing.sm)) {
                // Pas de clé dérivée du contenu : deux fichiers de même nom et
                // de même issue dans un lot (deux « livre.epub » de dossiers
                // différents, tous deux en doublon) produisaient la même clé,
                // et LazyColumn lève une exception sur une clé dupliquée. La
                // liste est figée une fois affichée, la position suffit.
                items(results) { entry ->
                    ImportResultRow(entry = entry, onOpenPublication = onOpenPublication)
                }
            }
        }
    }
}

@Composable
private fun ImportResultRow(
    entry: ImportResultEntry,
    onOpenPublication: (String) -> Unit,
) {
    val isAlert = entry.resultType in setOf("corrupted", "drm_protected", "unsupported_format")
    // Importé mais recomposé : une information, comme un doublon, pas une alerte.
    val isDuplicate = entry.resultType == "duplicate" || entry.resultType == "success_fixed_layout"
    val isSuccess = entry.resultType == "success"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(
            when {
                isAlert -> AppSymbol.Error
                // Information neutre (UX §Import : icône ⓘ), pas un livre.
                isDuplicate -> AppSymbol.Info
                else -> AppSymbol.Success
            },
            contentDescription = when {
                isAlert -> stringResource(R.string.import_result_alert)
                entry.resultType == "success_fixed_layout" -> stringResource(R.string.import_result_fixed_layout_label)
                isDuplicate -> stringResource(R.string.import_result_duplicate)
                else -> stringResource(R.string.import_result_success)
            },
            modifier = Modifier.size(20.dp),
            tint = when {
                isAlert -> MaterialTheme.colorScheme.error
                isDuplicate -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.primary
            },
        )

        Spacer(Modifier.width(InkToneSpacing.sm))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.fileName,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val reason = importFailureReason(entry.resultType)
            if (reason != null) {
                Text(
                    text = stringResource(reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (isDuplicate && entry.existingPublicationId != null) {
            Button(
                onClick = { onOpenPublication(entry.existingPublicationId!!) },
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(R.string.import_result_open), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/**
 * Motif d'échec d'un fichier importé, lisible par tous : le message stocké
 * vient du parseur (chemin, exception) et ne s'affiche pas (audit UI P1-13).
 */
@StringRes
internal fun importFailureReason(resultType: String): Int? = when (resultType) {
    "drm_protected" -> R.string.import_failure_drm
    "corrupted" -> R.string.import_failure_corrupted
    "unsupported_format" -> R.string.import_failure_unsupported
    "success_fixed_layout" -> R.string.import_note_fixed_layout
    else -> null
}
