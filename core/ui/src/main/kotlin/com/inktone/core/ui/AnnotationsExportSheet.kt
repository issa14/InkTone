package com.inktone.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing

/**
 * Choix du format et de la sortie de l'export des annotations d'un livre. [onExport] reçoit
 * `html` (sinon Markdown) et `share` (sinon enregistrement dans un fichier).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnnotationsExportSheet(
    onExport: (html: Boolean, share: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // Page web par défaut : elle s'ouvre mise en forme sur tout téléphone, sans app dédiée.
    var html by rememberSaveable { mutableStateOf(true) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(bottom = InkToneSpacing.xl)) {
            Text(
                stringResource(R.string.annotations_export_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm),
            )
            Column(Modifier.selectableGroup()) {
                FormatOption(
                    selected = html,
                    icon = AppSymbol.Web,
                    title = stringResource(R.string.annotations_export_html),
                    detail = stringResource(R.string.annotations_export_html_detail),
                    onClick = { html = true },
                )
                FormatOption(
                    selected = !html,
                    icon = AppSymbol.Article,
                    title = stringResource(R.string.annotations_export_markdown),
                    detail = stringResource(R.string.annotations_export_markdown_detail),
                    onClick = { html = false },
                )
            }
            Spacer(Modifier.height(InkToneSpacing.lg))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.xl),
                horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
            ) {
                OutlinedButton(onClick = { onDismiss(); onExport(html, false) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.annotations_export_save))
                }
                Button(onClick = { onDismiss(); onExport(html, true) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.annotations_export_share))
                }
            }
        }
    }
}

@Composable
private fun FormatOption(selected: Boolean, icon: AppSymbol, title: String, detail: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(detail) },
        leadingContent = { AppIcon(icon, contentDescription = null) },
        trailingContent = { RadioButton(selected = selected, onClick = null) },
        // Fond de la feuille, pas une bande de couleur par option.
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    )
}
