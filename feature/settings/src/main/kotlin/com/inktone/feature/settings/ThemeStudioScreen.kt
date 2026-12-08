package com.inktone.feature.settings

import androidx.annotation.StringRes
import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.toColor
import com.inktone.core.ui.R as UiR
import com.inktone.core.ui.percentText
import com.inktone.core.ui.positionText
import com.inktone.core.ui.resolve

/**
 * Lot 9, Tâche 9.5 — Studio de thème personnalisé (UX §Studio de thème
 * personnalisé). `themeId` null = création, non-null = édition (ouvert
 * depuis l'icône crayon de la Galerie).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioScreen(
    themeId: String?,
    onSaved: () -> Unit,
    onDeleted: () -> Unit,
    onBack: () -> Unit,
    viewModel: ThemeStudioViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var colorFieldBeingEdited by remember { mutableStateOf<ColorField?>(null) }
    val defaultName = stringResource(R.string.themes_default_name)

    LaunchedEffect(themeId) { viewModel.onIntent(ThemeStudioIntent.Load(themeId)) }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ThemeStudioEffect.SavedAndClose -> onSaved()
                is ThemeStudioEffect.DeletedAndClose -> onDeleted()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.themes_studio)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                actions = {
                    TextButton(onClick = { viewModel.onIntent(ThemeStudioIntent.Save(defaultName)) }) {
                        Text(stringResource(R.string.settings_save))
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            StudioLivePreview(state)

            LazyColumn(
                modifier = Modifier.weight(1f).padding(horizontal = InkToneSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(InkToneSpacing.lg),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = InkToneSpacing.lg).withBottomBarInset(),
            ) {
                item {
                    OutlinedTextField(
                        shape = InkToneTextField.shape,
                        value = state.name,
                        onValueChange = { viewModel.onIntent(ThemeStudioIntent.SetName(it)) },
                        label = { Text(stringResource(R.string.themes_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    ColorSelectorRow(stringResource(R.string.themes_page_background), state.backgroundColorHex) { colorFieldBeingEdited = ColorField.BACKGROUND }
                }
                item {
                    ColorSelectorRow(stringResource(R.string.themes_main_text), state.textColorHex) { colorFieldBeingEdited = ColorField.TEXT }
                }
                item {
                    ColorSelectorRow(stringResource(R.string.themes_accent), state.accentColorHex) { colorFieldBeingEdited = ColorField.ACCENT }
                }
                item {
                    ColorSelectorRow(stringResource(R.string.themes_highlight), state.highlightColorHex) { colorFieldBeingEdited = ColorField.HIGHLIGHT }
                }
                item {
                    Column {
                        Text(stringResource(R.string.themes_starting_palette), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(InkToneSpacing.sm))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm)) {
                            items(StarterPalette.entries) { palette ->
                                FilterChip(
                                    selected = false,
                                    onClick = { viewModel.onIntent(ThemeStudioIntent.ApplyStarterPalette(palette)) },
                                    label = { Text(stringResource(palette.label())) },
                                )
                            }
                        }
                    }
                }
                if (state.editingThemeId != null) {
                    item {
                        Column {
                            HorizontalDivider(Modifier.padding(vertical = InkToneSpacing.sm))
                            TextButton(onClick = { showDeleteConfirm = true }) {
                                AppIcon(AppSymbol.Delete,  contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(InkToneSpacing.sm))
                                Text(stringResource(R.string.themes_delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    colorFieldBeingEdited?.let { field ->
        val currentHex = when (field) {
            ColorField.BACKGROUND -> state.backgroundColorHex
            ColorField.TEXT -> state.textColorHex
            ColorField.ACCENT -> state.accentColorHex
            ColorField.HIGHLIGHT -> state.highlightColorHex
        }
        ColorPickerDialog(
            initialHex = currentHex,
            onDismiss = { colorFieldBeingEdited = null },
            onConfirm = { hex ->
                val intent = when (field) {
                    ColorField.BACKGROUND -> ThemeStudioIntent.SetBackgroundColor(hex)
                    ColorField.TEXT -> ThemeStudioIntent.SetTextColor(hex)
                    ColorField.ACCENT -> ThemeStudioIntent.SetAccentColor(hex)
                    ColorField.HIGHLIGHT -> ThemeStudioIntent.SetHighlightColor(hex)
                }
                viewModel.onIntent(intent)
                colorFieldBeingEdited = null
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.themes_delete_title)) },
            text = { Text(stringResource(R.string.themes_delete_message, stringResource(UiR.string.reading_theme_papier_clair))) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.onIntent(ThemeStudioIntent.ConfirmDelete)
                }) { Text(stringResource(R.string.pronunciation_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(DesignR.string.common_cancel)) } },
        )
    }
}

private enum class ColorField { BACKGROUND, TEXT, ACCENT, HIGHLIGHT }

@StringRes
private fun StarterPalette.label(): Int = when (this) {
    StarterPalette.SOMBRE -> R.string.themes_palette_dark
    StarterPalette.CLAIR -> R.string.themes_palette_light
    StarterPalette.CHAUD -> R.string.themes_palette_warm
    StarterPalette.NEON -> R.string.themes_palette_neon
}

/**
 * Aperçu dynamique en direct (Tâche 9.5) — mis à jour à chaque changement
 * de couleur puisqu'il lit directement `state`, pas une copie figée. Le
 * mot surligné inline démontre la couleur de surlignage en contexte,
 * pas une pastille séparée.
 */
@Composable
private fun StudioLivePreview(state: ThemeStudioUiState) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(state.backgroundColorHex.toColor())
            .padding(InkToneSpacing.lg),
    ) {
        WcagBadge(state)
        Spacer(Modifier.height(InkToneSpacing.md))
        Text(
            stringResource(R.string.themes_preview_chapter),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, // texte du livre : aperçu d'un titre de chapitre
            color = state.textColorHex.toColor(),
        )
        Spacer(Modifier.height(InkToneSpacing.sm))
        // Texte du livre simulé : bodyLarge (16 sp), proche de la lecture, que
        // le corps de l'interface (bodyMedium, 14 sp) ferait paraître trop petit.
        Column {
            Text(
                stringResource(R.string.themes_preview_line1),
                style = MaterialTheme.typography.bodyLarge,
                color = state.textColorHex.toColor(),
            )
            Row {
                Text(stringResource(R.string.themes_preview_line2_start), style = MaterialTheme.typography.bodyLarge, color = state.textColorHex.toColor())
                Text(
                    stringResource(R.string.themes_preview_line2_highlight),
                    style = MaterialTheme.typography.bodyLarge,
                    color = state.textColorHex.toColor(),
                    modifier = Modifier
                        .background(state.highlightColorHex.toColor().copy(alpha = 0.55f), RoundedCornerShape(2.dp))
                        .padding(horizontal = 2.dp),
                )
                Text(stringResource(R.string.themes_preview_line2_end), style = MaterialTheme.typography.bodyLarge, color = state.textColorHex.toColor())
            }
        }
        Spacer(Modifier.height(InkToneSpacing.lg))
        androidx.compose.material3.LinearProgressIndicator(
            progress = { 0.35f },
            modifier = Modifier.fillMaxWidth(),
            color = state.accentColorHex.toColor(),
            trackColor = state.accentColorHex.toColor().copy(alpha = 0.2f),
        )
        Spacer(Modifier.height(InkToneSpacing.xs))
        Text(
            stringResource(R.string.themes_preview_position, percentText(35).resolve(), positionText(isFixedPage = true, chapterIndex = 41).resolve()),
            style = MaterialTheme.typography.labelSmall,
            color = state.textColorHex.toColor().copy(alpha = 0.7f),
        )
    }
}

/**
 * Badge WCAG calculé en direct — informatif, JAMAIS bloquant (Tâche 9.5,
 * décision actée à la lettre) : le bouton Enregistrer reste actif quel
 * que soit le ratio, ce badge ne fait qu'avertir sous le seuil.
 */
@Composable
private fun WcagBadge(state: ThemeStudioUiState) {
    val (label, color, icon) = when (state.wcagLevel) {
        WcagLevel.AAA -> Triple(stringResource(R.string.themes_contrast_very_readable, state.contrastRatio), Color4Ok, AppSymbol.Success)
        WcagLevel.AA -> Triple(stringResource(R.string.themes_contrast_readable, state.contrastRatio), Color4Ok, AppSymbol.Success)
        WcagLevel.BELOW_THRESHOLD -> Triple(
            stringResource(R.string.themes_contrast_hard, state.contrastRatio),
            MaterialTheme.colorScheme.error,
            AppSymbol.Warning,
        )
    }
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
    if (state.wcagLevel == WcagLevel.BELOW_THRESHOLD) {
        Text(
            stringResource(R.string.themes_contrast_warning),
            style = MaterialTheme.typography.bodySmall,
            color = state.textColorHex.toColor().copy(alpha = 0.8f),
            modifier = Modifier.padding(top = InkToneSpacing.xs),
        )
    }
}

private val Color4Ok = androidx.compose.ui.graphics.Color(0xFF2E7D32)

@Composable
private fun ColorSelectorRow(label: String, hex: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)).padding(InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(hex.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(hex.toColor()),
        )
        Spacer(Modifier.width(InkToneSpacing.xs))
        IconButton(onClick = onClick) {
            AppIcon(AppSymbol.Edit,  contentDescription = stringResource(R.string.themes_edit_color, label))
        }
    }
}

private val PRESET_SWATCHES = listOf(
    "#FFFFFF", "#000000", "#F4ECD8", "#1976D2", "#E64A19", "#2E7D32", "#FFEB3B", "#FF00E5",
)

@Composable
private fun ColorPickerDialog(initialHex: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var draft by remember { mutableStateOf(initialHex) }
    val isValid = remember(draft) { Regex("^#[0-9A-Fa-f]{6}$").matches(draft) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.themes_choose_color)) },
        text = {
            Column {
                LazyRow {
                    items(PRESET_SWATCHES) { swatch ->
                        val isSelected = swatch.equals(draft, ignoreCase = true)
                        val swatchLabel = stringResource(R.string.themes_color_swatch, swatch)
                        // Zone tactile de 48 dp autour d'un disque de 36 dp, comme les couleurs d'annotation.
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .selectable(selected = isSelected, role = Role.RadioButton) { draft = swatch }
                                .semantics { contentDescription = swatchLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clip(CircleShape)
                                    .background(swatch.toColor()),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(InkToneSpacing.lg))
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(stringResource(R.string.themes_hex_value)) },
                    isError = !isValid,
                    singleLine = true,
                    supportingText = { if (!isValid) Text(stringResource(R.string.themes_hex_format)) },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = isValid, onClick = { onConfirm(draft) }) { Text(stringResource(R.string.themes_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) } },
    )
}
