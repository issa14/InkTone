package com.inktone.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.domain.valueobject.ContentLanguage

/**
 * « Infos du livre » (point P2) : corrige le titre, les auteurs et la langue. Un auteur par
 * ligne ; les lignes vides sont retirées à l'enregistrement. La coche n'est active qu'avec un
 * titre non vide. Seul écran de correction d'un livre : la fiche de détails y mène par son crayon.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PublicationInfoScreen(
    publicationId: String,
    onBack: () -> Unit,
    viewModel: PublicationInfoViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(publicationId) {
        viewModel.onIntent(PublicationInfoIntent.Load(publicationId))
    }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                PublicationInfoEffect.Saved, PublicationInfoEffect.Missing -> onBack()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.publication_info_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.onIntent(PublicationInfoIntent.Save) }, enabled = state.canSave) {
                        AppIcon(AppSymbol.Check, contentDescription = stringResource(R.string.publication_info_save))
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            OutlinedTextField(
                value = state.title,
                onValueChange = { viewModel.onIntent(PublicationInfoIntent.SetTitle(it)) },
                label = { Text(stringResource(R.string.publication_info_field_title)) },
                singleLine = true,
                shape = InkToneTextField.shape,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.authorsText,
                onValueChange = { viewModel.onIntent(PublicationInfoIntent.SetAuthors(it)) },
                label = { Text(stringResource(R.string.publication_info_field_authors)) },
                placeholder = { Text(stringResource(R.string.publication_info_authors_hint)) },
                minLines = 3,
                shape = InkToneTextField.shape,
                modifier = Modifier.fillMaxWidth(),
            )
            LanguageField(
                selected = state.language,
                onSelect = { viewModel.onIntent(PublicationInfoIntent.SetLanguage(it)) },
            )
        }
    }
}

/** Langue du livre, parmi celles que l'app sait découper, lire et césurer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageField(selected: ContentLanguage, onSelect: (ContentLanguage) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = languageDisplayName(selected.code, locale),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.book_language_title)) },
            supportingText = { Text(stringResource(R.string.book_language_explanation)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            shape = InkToneTextField.shape,
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ContentLanguage.SUPPORTED.forEach { language ->
                DropdownMenuItem(
                    text = { Text(languageDisplayName(language.code, locale)) },
                    onClick = {
                        expanded = false
                        onSelect(language)
                    },
                )
            }
        }
    }
}
