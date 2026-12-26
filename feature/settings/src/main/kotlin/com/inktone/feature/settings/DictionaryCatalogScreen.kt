package com.inktone.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.ui.fileSizeText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.OnlineDictionary
import java.util.Locale

/** Dictionnaires libres à télécharger. Titre porté par la barre (InkToneNavHost). */
@Composable
fun DictionaryCatalogScreen(viewModel: DictionaryCatalogViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DictionaryCatalogContent(state, viewModel::onIntent)
}

@Composable
internal fun DictionaryCatalogContent(state: DictionaryCatalogUiState, onIntent: (DictionaryCatalogIntent) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val languageName = remember(locale) { { code: String -> Locale.forLanguageTag(code).getDisplayLanguage(locale) } }
    fun shown(dictionaries: List<OnlineDictionary>) = catalogEntries(dictionaries, state.query, state.bookLanguages, locale.language, languageName)
    val definitions = remember(state.definitions, state.query, state.bookLanguages, locale) { shown(state.definitions) }
    val translations = remember(state.dictionaries, state.query, state.bookLanguages, locale) { state.dictionaries?.let(::shown) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = InkToneSpacing.lg,
            end = InkToneSpacing.lg,
            bottom = LocalBottomBarInset.current + InkToneSpacing.lg,
        ),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        item {
            Text(
                stringResource(R.string.dictionary_catalog_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xs),
            )
        }
        item { SearchField(state.query, onQueryChange = { onIntent(DictionaryCatalogIntent.Search(it)) }) }
        if (definitions.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.dictionary_catalog_definitions), stringResource(R.string.dictionary_catalog_definitions_detail)) }
            items(definitions, key = { it.id }) { CatalogItem(it, state, onIntent) }
        }
        if (translations == null || translations.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.dictionary_catalog_translations), stringResource(R.string.dictionary_catalog_translations_detail)) }
        }
        when {
            state.isUnreachable -> item {
                Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
                    Notice(stringResource(R.string.dictionary_catalog_unreachable))
                    Button(onClick = { onIntent(DictionaryCatalogIntent.Retry) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.dictionary_catalog_retry))
                    }
                }
            }
            translations == null -> item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            translations.isEmpty() && definitions.isEmpty() -> item { Notice(stringResource(R.string.dictionary_catalog_no_match)) }
            else -> items(translations, key = { it.id }) { CatalogItem(it, state, onIntent) }
        }
    }
}

@Composable
private fun SectionTitle(title: String, detail: String) {
    Column(Modifier.padding(start = InkToneSpacing.xs, end = InkToneSpacing.xs, top = InkToneSpacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CatalogItem(dictionary: OnlineDictionary, state: DictionaryCatalogUiState, onIntent: (DictionaryCatalogIntent) -> Unit) {
    CatalogRow(
        dictionary = dictionary,
        name = dictionaryTitle(dictionary.languages),
        isInstalled = dictionary.isInstalledIn(state.installed),
        progress = state.progress.takeIf { state.installingId == dictionary.id },
        canInstall = state.installingId == null,
        message = state.message?.takeIf { state.failedId == dictionary.id }?.resolve(),
        onInstall = { onIntent(DictionaryCatalogIntent.Install(dictionary)) },
    )
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = InkToneTextField.searchShape,
        colors = InkToneTextField.searchColors(),
        placeholder = { Text(stringResource(R.string.dictionary_catalog_search)) },
        leadingIcon = { AppIcon(AppSymbol.Search, contentDescription = null, tint = InkToneTextField.searchIconTint) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    AppIcon(AppSymbol.Close, contentDescription = stringResource(R.string.dictionary_catalog_search_clear))
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .padding(horizontal = InkToneSpacing.xs)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun CatalogRow(
    dictionary: OnlineDictionary,
    name: String,
    isInstalled: Boolean,
    /** Part reçue, ou `null` hors installation. */
    progress: Float?,
    canInstall: Boolean,
    message: String?,
    onInstall: () -> Unit,
) {
    InkToneCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = InkToneSpacing.lg, end = InkToneSpacing.xs, top = InkToneSpacing.sm, bottom = InkToneSpacing.sm),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xs)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(
                        R.string.dictionary_catalog_detail,
                        pluralStringResource(R.plurals.dictionaries_words, dictionary.wordCount, dictionary.wordCount),
                        fileSizeText(dictionary.sizeBytes).resolve(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    // Tout est reçu : reste l'installation, sans durée connue.
                    progress != null && progress >= 1f -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    progress != null -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    message != null -> Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            if (isInstalled) {
                AppIcon(
                    AppSymbol.Check,
                    contentDescription = stringResource(R.string.dictionary_catalog_installed),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(InkToneSpacing.md),
                )
            } else {
                IconButton(onClick = onInstall, enabled = canInstall) {
                    AppIcon(AppSymbol.Download, contentDescription = stringResource(R.string.dictionary_catalog_download, name))
                }
            }
        }
    }
}
