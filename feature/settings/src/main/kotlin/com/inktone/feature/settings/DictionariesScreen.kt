package com.inktone.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.ui.resolve
import com.inktone.core.ui.queryDictionaryApps
import com.inktone.core.ui.textAppLabel
import com.inktone.domain.model.DictionaryChoice
import com.inktone.domain.model.DictionaryLanguages
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.valueobject.ContentLanguage
import java.util.Locale
import com.inktone.core.designsystem.R as DesignR

/** Dictionnaires hors ligne consultés par « Définir » dans le Lecteur. Titre porté par la barre (InkToneNavHost). */
@Composable
fun DictionariesScreen(onOpenCatalog: () -> Unit, viewModel: DictionariesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Plusieurs fichiers : un dictionnaire non archivé en compte au moins trois.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.onIntent(DictionariesIntent.Import(uris.map { it.toString() }))
    }
    // Aucun type MIME n'est attribué à ces fichiers : le contenu décide, à l'import.
    DictionariesContent(
        state,
        onOpenCatalog = onOpenCatalog,
        onImport = { picker.launch(arrayOf("*/*")) },
        onDelete = { viewModel.onIntent(DictionariesIntent.Delete(it)) },
        onChoose = { language, choice -> viewModel.onIntent(DictionariesIntent.Choose(language, choice)) },
    )
}

@Composable
internal fun DictionariesContent(
    state: DictionariesUiState,
    onOpenCatalog: () -> Unit,
    onImport: () -> Unit,
    onDelete: (String) -> Unit,
    onChoose: (ContentLanguage, DictionaryChoice) -> Unit,
) {
    var toDelete by remember { mutableStateOf<InstalledDictionary?>(null) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = InkToneSpacing.lg)
            .padding(bottom = LocalBottomBarInset.current + InkToneSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        Text(
            stringResource(R.string.dictionaries_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = InkToneSpacing.xs),
        )
        DefineWithCard(state, onChoose)
        val dictionaries = state.dictionaries.orEmpty()
        if (dictionaries.isNotEmpty()) {
            InkToneCard(modifier = Modifier.fillMaxWidth()) {
                dictionaries.forEachIndexed { index, dictionary ->
                    DictionaryRow(dictionary, onDelete = { toDelete = dictionary })
                    if (index != dictionaries.lastIndex) HorizontalDivider(modifier = Modifier.padding(horizontal = InkToneSpacing.lg))
                }
            }
        }
        if (state.isImporting) {
            Text(stringResource(R.string.dictionaries_importing), style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        state.message?.let { message ->
            Text(
                message.resolve(),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .padding(horizontal = InkToneSpacing.xs)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Button(onClick = onOpenCatalog, modifier = Modifier.fillMaxWidth()) {
            AppIcon(AppSymbol.Download, contentDescription = null, modifier = Modifier.padding(end = InkToneSpacing.sm))
            Text(stringResource(R.string.dictionaries_download))
        }
        OutlinedButton(onClick = onImport, enabled = !state.isImporting, modifier = Modifier.fillMaxWidth()) {
            AppIcon(AppSymbol.Add, contentDescription = null, modifier = Modifier.padding(end = InkToneSpacing.sm))
            Text(stringResource(R.string.dictionaries_add))
        }
    }

    toDelete?.let { dictionary ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.dictionaries_delete_title)) },
            text = { Text(dictionary.name) },
            confirmButton = {
                TextButton(
                    onClick = {
                        toDelete = null
                        onDelete(dictionary.id)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.pronunciation_delete)) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(DesignR.string.common_cancel)) } },
        )
    }
}

/** Pour chaque langue lue par l'app, ce qu'ouvre « Définir » : InkTone, ou une application du téléphone. */
@Composable
private fun DefineWithCard(state: DictionariesUiState, onChoose: (ContentLanguage, DictionaryChoice) -> Unit) {
    val context = LocalContext.current
    var choosing by remember { mutableStateOf<ContentLanguage?>(null) }
    InkToneCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.dictionaries_define_with),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = InkToneSpacing.lg, end = InkToneSpacing.lg, top = InkToneSpacing.md)
                .semantics { heading() },
        )
        ContentLanguage.SUPPORTED.forEach { language ->
            val app = state.choices[language]?.app
            val appLabel = remember(app) { app?.let { textAppLabel(context, it) } }
            val answersInBook = state.answersInBook(language)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { choosing = language }
                    .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
            ) {
                Text(stringResource(R.string.dictionaries_books_in, languageName(language.code)), style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (answersInBook) stringResource(R.string.dictionaries_in_book) else appLabel ?: stringResource(R.string.dictionaries_choose_later),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    choosing?.let { language ->
        val current = state.choices[language]
        val answersInBook = state.answersInBook(language)
        val apps = remember { queryDictionaryApps(context) }
        fun choose(choice: DictionaryChoice) {
            choosing = null
            onChoose(language, choice)
        }
        AlertDialog(
            onDismissRequest = { choosing = null },
            title = { Text(stringResource(R.string.dictionaries_books_in, languageName(language.code))) },
            text = {
                Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                    ChoiceRow(stringResource(R.string.dictionaries_in_book), isSelected = answersInBook) {
                        choose(DictionaryChoice(current?.app, inBook = true))
                    }
                    apps.forEach { app ->
                        ChoiceRow(app.label, isSelected = !answersInBook && app.component == current?.app) {
                            choose(DictionaryChoice(app.component, inBook = false))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosing = null }) { Text(stringResource(DesignR.string.common_cancel)) } },
        )
    }
}

/** Même règle que « Définir » dans le Lecteur : sans choix, un dictionnaire de définitions installé répond. */
private fun DictionariesUiState.answersInBook(language: ContentLanguage): Boolean =
    choices[language]?.inBook ?: dictionaries.orEmpty().any { it.defines(language.code) }

@Composable
private fun ChoiceRow(label: String, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = InkToneSpacing.md),
    ) {
        RadioButton(selected = isSelected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = InkToneSpacing.md))
    }
}

@Composable
internal fun languageName(code: String): String {
    val locale = LocalConfiguration.current.locales[0]
    return Locale.forLanguageTag(code).getDisplayLanguage(locale)
}

/** « Français », ou « Anglais vers français » pour une traduction. */
@Composable
internal fun dictionaryTitle(languages: DictionaryLanguages): String {
    val locale = LocalConfiguration.current.locales[0]
    val source = languageName(languages.source).replaceFirstChar { it.titlecase(locale) }
    return if (languages.isTranslation) stringResource(R.string.dictionary_catalog_pair, source, languageName(languages.target)) else source
}

@Composable
private fun DictionaryRow(dictionary: InstalledDictionary, onDelete: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = InkToneSpacing.lg, end = InkToneSpacing.xs, top = InkToneSpacing.sm, bottom = InkToneSpacing.sm),
    ) {
        Column(Modifier.weight(1f)) {
            Text(dictionary.name, style = MaterialTheme.typography.bodyLarge)
            dictionary.languages?.let { languages ->
                Text(
                    stringResource(
                        if (languages.isTranslation) R.string.dictionaries_kind_translation else R.string.dictionaries_kind_definitions,
                        dictionaryTitle(languages),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (dictionary.wordCount > 0) {
                Text(
                    pluralStringResource(R.plurals.dictionaries_words, dictionary.wordCount, dictionary.wordCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onDelete) {
            AppIcon(AppSymbol.Delete, contentDescription = stringResource(R.string.dictionaries_delete, dictionary.name))
        }
    }
}
