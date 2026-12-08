package com.inktone.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.PronunciationRule

/**
 * Règles de prononciation, ouvertes depuis le panneau Voix du Lecteur et la
 * section Narration des Réglages. Le titre est porté par la barre de l'écran
 * (InkToneNavHost). Aucun terme technique à l'écran : un motif s'appelle
 * « mode avancé ».
 */
@Composable
fun PronunciationRulesScreen(viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PronunciationRulesContent(
        rules = state.pronunciationRules,
        isPreviewing = state.isPreviewing,
        previewError = state.previewError?.resolve(),
        onIntent = viewModel::onIntent,
    )
}

@Composable
internal fun PronunciationRulesContent(
    rules: List<PronunciationRule>,
    isPreviewing: Boolean,
    previewError: String?,
    onIntent: (SettingsIntent) -> Unit,
) {
    var showRuleDialog by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<PronunciationRule?>(null) }
    // Audit UX C7 : une suppression demande confirmation.
    var ruleToDelete by remember { mutableStateOf<PronunciationRule?>(null) }
    val bottomInset = LocalBottomBarInset.current

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.lg)
                // La dernière règle remonte au-dessus de la barre d'onglets et du bouton d'ajout.
                .padding(bottom = bottomInset + FAB_CLEARANCE),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            Text(
                stringResource(R.string.pronunciation_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xs),
            )
            InkToneCard(modifier = Modifier.fillMaxWidth()) {
                if (rules.isEmpty()) {
                    Text(
                        stringResource(R.string.pronunciation_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(InkToneSpacing.lg),
                    )
                } else {
                    rules.forEachIndexed { index, rule ->
                        PronunciationRuleRow(
                            rule = rule,
                            onClick = { editingRule = rule; showRuleDialog = true },
                            onToggle = { onIntent(SettingsIntent.TogglePronunciationRule(rule)) },
                        )
                        if (index != rules.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = InkToneSpacing.lg))
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { editingRule = null; showRuleDialog = true },
            icon = { AppIcon(AppSymbol.Add, contentDescription = null) },
            text = { Text(stringResource(R.string.pronunciation_add)) },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = InkToneSpacing.lg, bottom = bottomInset + InkToneSpacing.lg),
        )
    }

    if (showRuleDialog) {
        PronunciationRuleDialog(
            editing = editingRule,
            isPreviewing = isPreviewing,
            previewError = previewError,
            onListen = { text -> onIntent(SettingsIntent.PlayPronunciation(text)) },
            onSave = { draft ->
                onIntent(SettingsIntent.StopPreview)
                onIntent(
                    SettingsIntent.SavePronunciationRule(
                        id = editingRule?.id,
                        originalText = draft.originalText,
                        replacementText = draft.replacementText,
                        isRegex = draft.advanced,
                        wholeWord = draft.wholeWord,
                        label = draft.label,
                    ),
                )
                showRuleDialog = false
            },
            onDelete = { rule -> ruleToDelete = rule },
            onDismiss = {
                // Fermer la fiche coupe une écoute en cours.
                onIntent(SettingsIntent.StopPreview)
                showRuleDialog = false
            },
        )
    }

    ruleToDelete?.let { rule ->
        AlertDialog(
            onDismissRequest = { ruleToDelete = null },
            title = { Text(stringResource(R.string.pronunciation_delete_title)) },
            text = { Text(ruleTitle(rule)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        ruleToDelete = null
                        showRuleDialog = false
                        onIntent(SettingsIntent.DeletePronunciationRule(rule.id))
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.pronunciation_delete)) }
            },
            dismissButton = { TextButton(onClick = { ruleToDelete = null }) { Text(stringResource(DesignR.string.common_cancel)) } },
        )
    }
}

/** Mot affiché en tête de ligne : le nom d'une règle avancée s'il existe, sinon le texte cherché. */
internal fun ruleTitle(rule: PronunciationRule): String =
    rule.label?.takeIf { rule.isRegex && it.isNotBlank() } ?: rule.originalText

/** Ce que la narration en fait : « se lit « Gou » », ou « n'est pas lu » pour un remplacement vide. */
internal fun ruleReading(rule: PronunciationRule): UiText =
    if (rule.replacementText.isBlank()) {
        UiText(R.string.pronunciation_not_read)
    } else {
        UiText(R.string.pronunciation_reads_as, rule.replacementText)
    }

/** Précision après la lecture : l'état désactivé prime, puis le mode de la règle. */
@StringRes
internal fun ruleTag(rule: PronunciationRule): Int? = when {
    !rule.isEnabled -> R.string.pronunciation_tag_disabled
    rule.isRegex -> R.string.pronunciation_tag_advanced
    rule.wholeWord -> R.string.pronunciation_tag_whole_word
    else -> null
}

@Composable
private fun PronunciationRuleRow(
    rule: PronunciationRule,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    val tag = ruleTag(rule)?.let { stringResource(it) }
    val reading = ruleReading(rule).resolve()
    val tagColor = if (rule.isEnabled && rule.isRegex) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val tagStyle = if (rule.isEnabled && rule.isRegex) {
        MaterialTheme.typography.labelLarge.toSpanStyle().copy(color = tagColor)
    } else {
        SpanStyle(color = tagColor)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(start = InkToneSpacing.lg, end = InkToneSpacing.sm, top = InkToneSpacing.md, bottom = InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(if (rule.isEnabled) 1f else DISABLED_ALPHA),
        ) {
            Text(
                ruleTitle(rule),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildAnnotatedString {
                    append(reading)
                    if (tag != null) {
                        append(" · ")
                        withStyle(tagStyle) {
                            append(tag)
                        }
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Plus discret que la taille Material par défaut ; la zone tactile reste celle du Switch.
        Switch(
            checked = rule.isEnabled,
            onCheckedChange = { onToggle() },
            modifier = Modifier.scale(SWITCH_SCALE),
        )
    }
}

/** Saisie en cours dans la fiche d'une règle. */
internal data class RuleDraft(
    val originalText: String,
    val replacementText: String,
    val advanced: Boolean,
    val wholeWord: Boolean,
    val label: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PronunciationRuleDialog(
    editing: PronunciationRule?,
    isPreviewing: Boolean,
    previewError: String?,
    onListen: (String) -> Unit,
    onSave: (RuleDraft) -> Unit,
    onDelete: (PronunciationRule) -> Unit,
    onDismiss: () -> Unit,
) {
    var originalText by remember { mutableStateOf(editing?.originalText ?: "") }
    var replacementText by remember { mutableStateOf(editing?.replacementText ?: "") }
    var advanced by remember { mutableStateOf(editing?.isRegex ?: false) }
    // Activé par défaut à l'ajout : c'est le besoin courant (« Gu » sans toucher « Guerre »).
    var wholeWord by remember { mutableStateOf(editing?.wholeWord ?: true) }
    var label by remember { mutableStateOf(editing?.label ?: "") }
    val problem = PronunciationRule.problemOf(originalText, replacementText, advanced)
    val problemMessage = problem?.message()?.let { stringResource(it) }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(InkToneSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
            ) {
                Text(
                    stringResource(if (editing == null) R.string.pronunciation_add else R.string.pronunciation_edit),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (advanced) {
                    OutlinedTextField(
                        shape = InkToneTextField.shape,
                        value = label,
                        onValueChange = { label = it },
                        label = { Text(stringResource(R.string.pronunciation_name)) },
                        placeholder = { Text(stringResource(R.string.pronunciation_optional)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = originalText,
                    onValueChange = { originalText = it },
                    label = { Text(stringResource(if (advanced) R.string.pronunciation_pattern else R.string.pronunciation_word)) },
                    singleLine = true,
                    textStyle = if (advanced) {
                        MaterialTheme.typography.bodyLarge.merge(TextStyle(fontFamily = FontFamily.Monospace))
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    supportingText = if (advanced) {
                        { Text(stringResource(R.string.pronunciation_pattern_help)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = replacementText,
                    onValueChange = { replacementText = it },
                    label = { Text(stringResource(R.string.pronunciation_pronounced)) },
                    placeholder = { Text(stringResource(R.string.pronunciation_pronounced_placeholder)) },
                    singleLine = true,
                    trailingIcon = {
                        FilledTonalIconButton(
                            onClick = { onListen(replacementText) },
                            enabled = isPreviewing || replacementText.isNotBlank(),
                            modifier = Modifier.padding(end = InkToneSpacing.xs).size(36.dp),
                        ) {
                            AppIcon(
                                if (isPreviewing) AppSymbol.Pause else AppSymbol.Play,
                                contentDescription = stringResource(if (isPreviewing) R.string.pronunciation_stop_listening else R.string.pronunciation_listen),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    supportingText = previewError?.let { message -> { Text(message) } },
                    isError = previewError != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!advanced) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = wholeWord, onValueChange = { wholeWord = it }, role = Role.Switch),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.pronunciation_whole_word_only), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                wholeWordExample(originalText).resolve(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = wholeWord, onCheckedChange = null, modifier = Modifier.scale(SWITCH_SCALE))
                    }
                }
                // La suppression partage la ligne du mode avancé : loin d'« Enregistrer », et la
                // ligne des boutons garde sa largeur quand la police système est grande.
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = { advanced = !advanced },
                        contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
                    ) {
                        AppIcon(
                            if (advanced) AppSymbol.KeyboardArrowUp else AppSymbol.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(InkToneSpacing.xs))
                        Text(stringResource(R.string.pronunciation_advanced_mode))
                    }
                    Spacer(Modifier.weight(1f))
                    if (editing != null) {
                        TextButton(
                            onClick = { onDelete(editing) },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) { Text(stringResource(R.string.pronunciation_delete)) }
                    }
                }
                if (problemMessage != null) {
                    Text(problemMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
                    TextButton(
                        onClick = { onSave(RuleDraft(originalText, replacementText, advanced, wholeWord, label)) },
                        enabled = problem == null,
                    ) { Text(stringResource(R.string.settings_save)) }
                }
            }
        }
    }
}

/** Explication sous l'option, avec le mot saisi quand il y en a un. */
internal fun wholeWordExample(originalText: String): UiText {
    val word = originalText.trim()
    return if (word.isEmpty()) {
        UiText(R.string.pronunciation_whole_word_hint)
    } else {
        UiText(R.string.pronunciation_whole_word_hint_word, word)
    }
}

private const val SWITCH_SCALE = 0.75f
private const val DISABLED_ALPHA = 0.55f
private val FAB_CLEARANCE = 88.dp
