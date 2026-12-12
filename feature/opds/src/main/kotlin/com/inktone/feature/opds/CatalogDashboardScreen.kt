package com.inktone.feature.opds

import androidx.compose.runtime.saveable.rememberSaveable
import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.InkToneSpacing

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.core.designsystem.InkToneSegmentedControl
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.resolve
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import com.inktone.domain.model.CatalogKind
import com.inktone.domain.model.OpdsCatalog

/**
 * Écran OPDS (Lot 13, tâche 13.4/13.6, drawer b4) — tableau de bord des
 * catalogues au repos, navigation dans un flux quand un catalogue est
 * ouvert. Le bouton Retour (système et UI) remonte d'un niveau de flux,
 * puis revient au tableau de bord, puis ferme l'écran — règle d'or UX
 * d'`OPDS.md` §1.2, reliée à `OpdsViewModel.goBack()`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogDashboardScreen(
    viewModel: OpdsViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    onOpenPublication: (String) -> Unit = {},
    onOpenWebCatalog: (catalogId: String) -> Unit = {},
    openFreeBooks: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Une seule fois : au retour du flux, le tableau des catalogues reste affiché.
    var freeBooksOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(openFreeBooks) {
        if (openFreeBooks && !freeBooksOpened) {
            freeBooksOpened = true
            viewModel.onIntent(OpdsIntent.OpenFreeBooks)
        }
    }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                OpdsEffect.CloseScreen -> onBack()
                is OpdsEffect.OpenWebCatalog -> onOpenWebCatalog(effect.catalogId)
                is OpdsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message.resolve(resources))
                is OpdsEffect.DownloadComplete -> {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.opds_added_to_library, effect.bookTitle),
                        actionLabel = resources.getString(R.string.opds_read_now),
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        onOpenPublication(effect.publicationId)
                    }
                }
            }
        }
    }

    BackHandler { viewModel.onIntent(OpdsIntent.GoBack) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = LocalBottomBarInset.current)) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (val s = state) {
                            is OpdsUiState.Feed -> s.title.resolve()
                            is OpdsUiState.Dashboard -> stringResource(R.string.opds_title)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    // Tableau de bord : retour aux Réglages qui l'ont ouvert ;
                    // dans un flux, remonter d'un niveau, pas fermer
                    // (règle d'or `OPDS.md` §1.2).
                    IconButton(
                        onClick = {
                            if (state is OpdsUiState.Dashboard) onBack() else viewModel.onIntent(OpdsIntent.GoBack)
                        },
                    ) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                actions = {
                    val s = state
                    if (s is OpdsUiState.Feed && s.searchTemplateUrl != null) {
                        IconButton(onClick = { showSearch = true }) {
                            AppIcon(AppSymbol.Search, contentDescription = stringResource(R.string.opds_search))
                        }
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
        floatingActionButton = {
            if (state is OpdsUiState.Dashboard) {
                FloatingActionButton(
                    onClick = { viewModel.onIntent(OpdsIntent.OpenAddSheet) },
                    modifier = Modifier.padding(bottom = LocalBottomBarInset.current),
                ) {
                    AppIcon(AppSymbol.Add, contentDescription = stringResource(R.string.opds_add_catalog))
                }
            }
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when (val s = state) {
                is OpdsUiState.Dashboard -> CatalogDashboardContent(
                    state = s,
                    onOpenCatalog = { viewModel.onIntent(OpdsIntent.OpenCatalog(it)) },
                    onRemoveCatalog = { viewModel.onIntent(OpdsIntent.RemoveCatalog(it)) },
                    onEditCatalog = { viewModel.onIntent(OpdsIntent.OpenEditSheet(it)) },
                    onAddSuggestion = { viewModel.onIntent(OpdsIntent.AddSuggestedCatalog(it.name, it.url, it.kind)) },
                )
                is OpdsUiState.Feed -> OpdsFeedScreen(
                    state = s,
                    onOpenNavigation = { viewModel.onIntent(OpdsIntent.OpenNavigation(it)) },
                    onLoadNextPage = { viewModel.onIntent(OpdsIntent.LoadNextPage(it)) },
                    onDownloadBook = { viewModel.onIntent(OpdsIntent.DownloadBook(it)) },
                    onRetry = { viewModel.onIntent(OpdsIntent.RetryFeed) },
                    httpClient = viewModel.httpClient,
                )
            }
        }
    }

    val sheet = (state as? OpdsUiState.Dashboard)?.sheet
    if (sheet != null) {
        val editing = sheet.editing
        AddCatalogBottomSheet(
            sheet = sheet,
            onConfirm = { name, url, username, password, kind ->
                if (editing == null) {
                    viewModel.onIntent(OpdsIntent.AddCatalog(name, url, username, password))
                } else {
                    viewModel.onIntent(OpdsIntent.UpdateCatalog(editing.id, name, url, username, password, kind))
                }
            },
            onDismiss = { viewModel.onIntent(OpdsIntent.DismissSheet) },
        )
    }

    if (showSearch) {
        // Clavier ouvert à l'ouverture du dialogue : il ne sert qu'à saisir.
        val searchFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { searchFocusRequester.requestFocus() }
        AlertDialog(
            onDismissRequest = { showSearch = false },
            title = { Text(stringResource(R.string.opds_search)) },
            text = {
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.opds_search_hint)) },
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocusRequester),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.onIntent(OpdsIntent.Search(searchQuery))
                        showSearch = false
                        searchQuery = ""
                    },
                    enabled = searchQuery.isNotBlank(),
                ) { Text(stringResource(R.string.opds_search)) }
            },
            dismissButton = {
                TextButton(onClick = { showSearch = false }) { Text(stringResource(DesignR.string.common_cancel)) }
            },
        )
    }
}

@Composable
private fun CatalogDashboardContent(
    state: OpdsUiState.Dashboard,
    onOpenCatalog: (OpdsCatalog) -> Unit,
    onRemoveCatalog: (String) -> Unit,
    onEditCatalog: (OpdsCatalog) -> Unit,
    onAddSuggestion: (CatalogSuggestion) -> Unit,
) {
    when {
        state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        state.catalogs.isEmpty() -> InkToneEmptyState(
            icon = AppSymbol.Library,
            title = stringResource(R.string.opds_no_catalog),
            message = stringResource(R.string.opds_no_catalog_message),
        ) {
            DefaultCatalogs.ALL.forEachIndexed { index, suggestion ->
                if (index > 0) Spacer(Modifier.height(InkToneSpacing.sm))
                DefaultCatalogSuggestion(suggestion = suggestion, onAdd = onAddSuggestion)
            }
        }
        else -> LazyColumn(
            // contentPadding et non padding : les cartes défilent jusqu'au bord
            // au lieu d'être coupées 12 dp avant.
            modifier = Modifier.fillMaxSize(),
            // 16 dp sur les côtés, comme le contenu des autres écrans ; 12 dp sous la barre.
            contentPadding = PaddingValues(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md).withBottomBarInset(),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            items(state.catalogs, key = { it.id }) { catalog ->
                CatalogCard(
                    catalog = catalog,
                    onClick = { onOpenCatalog(catalog) },
                    onEdit = { onEditCatalog(catalog) },
                    onRemove = { onRemoveCatalog(catalog.id) },
                )
            }
        }
    }
}

/** Carte d'un catalogue par défaut, ajoutable en un geste depuis le Dashboard vide. */
@Composable
private fun DefaultCatalogSuggestion(
    suggestion: CatalogSuggestion,
    onAdd: (CatalogSuggestion) -> Unit,
) {
    InkToneCard(onClick = { onAdd(suggestion) }) {
        Column(Modifier.fillMaxWidth().padding(InkToneSpacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(AppSymbol.AddCircle, contentDescription = null)
                Spacer(Modifier.width(InkToneSpacing.sm))
                Text(
                    suggestion.name,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Text(
                suggestion.url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CatalogCard(
    catalog: OpdsCatalog,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    var confirmRemove by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    InkToneCard(onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(InkToneSpacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(if (catalog.kind == CatalogKind.WEB) AppSymbol.Web else AppSymbol.Article, contentDescription = null)
                Spacer(Modifier.width(InkToneSpacing.sm))
                Text(
                    catalog.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // Un menu plutôt que Modifier et Supprimer côte à côte : l'action
                // destructive n'est plus à un doigt de l'édition (audit UI P2-10).
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        AppIcon(AppSymbol.MoreActions, contentDescription = stringResource(R.string.opds_catalog_actions, catalog.name))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.opds_edit)) },
                            leadingIcon = { AppIcon(AppSymbol.Edit, contentDescription = null) },
                            onClick = { menuOpen = false; onEdit() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.opds_delete)) },
                            leadingIcon = { AppIcon(AppSymbol.Delete, contentDescription = null) },
                            onClick = { menuOpen = false; confirmRemove = true },
                        )
                    }
                }
            }
            Text(
                catalog.rootUrl,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (catalog.hasCredentials) {
                CatalogBadge(AppSymbol.Lock, stringResource(R.string.opds_protected))
            }
            if (catalog.kind == CatalogKind.WEB) {
                CatalogBadge(AppSymbol.Web, stringResource(R.string.opds_kind_web))
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(R.string.opds_delete_title)) },
            text = { Text(stringResource(R.string.opds_delete_message, catalog.name)) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = false; onRemove() }) { Text(stringResource(R.string.opds_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text(stringResource(DesignR.string.common_cancel)) }
            },
        )
    }
}

/** Étiquette sous le nom d'un catalogue : protégé, site web. */
@Composable
private fun CatalogBadge(symbol: AppSymbol, label: String) {
    Spacer(Modifier.height(InkToneSpacing.sm))
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(
            symbol,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(InkToneSpacing.xs))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** Catalogue proposé à l'écran vide et en pré-remplissage, de nature connue. */
private data class CatalogSuggestion(val name: String, val url: String, val kind: CatalogKind)

/** Catalogues par défaut proposés en pré-remplissage (décision actée §10, jamais imposés).
 * Feedbooks (flux vide depuis Cantook Market) et Gallica (403) sont écartés ; Gutenberg,
 * refusé en août, répond de nouveau (vérifié le 2026-12-09). La BEQ n'a pas de flux
 * OPDS : elle s'ouvre en site web. */
private object DefaultCatalogs {
    val ALL = listOf(
        CatalogSuggestion("Ebooks gratuits", "https://www.ebooksgratuits.com/opds/", CatalogKind.OPDS),
        CatalogSuggestion("Project Gutenberg", "https://www.gutenberg.org/ebooks.opds/", CatalogKind.OPDS),
        CatalogSuggestion("Unglue.it", "https://unglue.it/api/opds/", CatalogKind.OPDS),
        CatalogSuggestion("Bibliothèque du Québec", "https://beq.ebooksgratuits.com/", CatalogKind.WEB),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AddCatalogBottomSheet(
    sheet: CatalogSheet,
    onConfirm: (name: String, rootUrl: String, username: String?, password: String?, kind: CatalogKind) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = sheet.editing
    var kind by remember { mutableStateOf(initial?.kind ?: CatalogKind.OPDS) }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var rootUrl by remember { mutableStateOf(initial?.rootUrl.orEmpty()) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    val isEdit = initial != null
    // Retour, appui hors de la feuille ou glissement vers le bas : une saisie n'est jamais
    // perdue sans confirmation.
    val hasInput = name != initial?.name.orEmpty() || rootUrl != initial?.rootUrl.orEmpty() ||
        username.isNotEmpty() || password.isNotEmpty() || kind != (initial?.kind ?: CatalogKind.OPDS)
    val currentHasInput by rememberUpdatedState(hasInput)
    var confirmDiscard by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { value ->
            if (value == SheetValue.Hidden && currentHasInput) {
                confirmDiscard = true
                false
            } else {
                true
            }
        },
    )

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(if (isEdit) R.string.opds_discard_edit_title else R.string.opds_discard_add_title)) },
            text = { Text(stringResource(R.string.opds_discard_message)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onDismiss() }) { Text(stringResource(R.string.opds_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.opds_keep_editing)) }
            },
        )
    }

    val scope = rememberCoroutineScope()
    // Le retour cache la feuille sans consulter confirmValueChange : elle est rouverte, et la
    // confirmation décide.
    ModalBottomSheet(
        onDismissRequest = {
            if (currentHasInput) {
                confirmDiscard = true
                scope.launch { sheetState.show() }
            } else {
                onDismiss()
            }
        },
        sheetState = sheetState,
    ) {
        // Clavier ouvert : la feuille défile au-dessus de lui, « Ajouter » reste atteignable.
        Column(
            Modifier.fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.xl).padding(bottom = InkToneSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            Text(
                stringResource(if (isEdit) R.string.opds_edit_catalog else R.string.opds_add_catalog),
                style = MaterialTheme.typography.titleLarge,
            )

            if (!isEdit) {
                // Catalogues par défaut : pré-remplissage du formulaire
                // (décision actée §1.4), uniquement en mode ajout.
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
                ) {
                    DefaultCatalogs.ALL.forEach { suggestion ->
                        OutlinedButton(onClick = {
                            name = suggestion.name
                            rootUrl = suggestion.url
                        }) { Text(suggestion.name) }
                    }
                }
            } else {
                // La nature d'un nouveau catalogue est détectée ; en modification, elle se corrige.
                InkToneSegmentedControl(
                    options = CatalogKind.entries,
                    selected = kind,
                    onSelect = { kind = it },
                    optionLabel = {
                        stringResource(if (it == CatalogKind.WEB) R.string.opds_kind_web else R.string.opds_kind_opds)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutlinedTextField(
                shape = InkToneTextField.shape,
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.opds_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                shape = InkToneTextField.shape,
                value = rootUrl,
                onValueChange = { rootUrl = it },
                label = { Text(stringResource(R.string.opds_address)) },
                supportingText = if (isEdit) null else ({ Text(stringResource(R.string.opds_address_hint)) }),
                singleLine = true,
                // Clavier d'adresse, sans correction : le clavier texte mettait des espaces
                // et des majuscules après chaque point, l'adresse devenait injoignable.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            // Un site web n'a pas d'identifiants Basic : on s'y connecte dans la page.
            if (kind == CatalogKind.OPDS) OutlinedTextField(
                shape = InkToneTextField.shape,
                value = username,
                onValueChange = { username = it },
                label = { Text(stringResource(R.string.opds_username)) },
                supportingText = { Text(stringResource(if (isEdit) R.string.opds_keep_blank else R.string.opds_optional)) },
                singleLine = true,
                // Clavier d'e-mail : sans lui, le clavier glisse une espace après chaque point (« issa. test »).
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth(),
            )
            if (kind == CatalogKind.OPDS) OutlinedTextField(
                shape = InkToneTextField.shape,
                value = password,
                onValueChange = { password = it },
                label = { Text(stringResource(R.string.opds_password)) },
                supportingText = { Text(stringResource(if (isEdit) R.string.opds_keep_blank else R.string.opds_optional)) },
                singleLine = true,
                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        AppIcon(
                            if (passwordVisible) AppSymbol.VisibilityOff else AppSymbol.Visibility,
                            contentDescription = stringResource(if (passwordVisible) R.string.opds_hide_password else R.string.opds_show_password),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            // Avertissement cleartext — non désactivable (décision actée §10).
            if (rootUrl.trim().startsWith("http://")) {
                Text(
                    stringResource(R.string.opds_http_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            val isWeb = kind == CatalogKind.WEB
            val hasUsername = username.isNotBlank() && !isWeb
            val hasPassword = password.isNotBlank() && !isWeb
            val credentialsValid = hasUsername == hasPassword
            val formValid = name.isNotBlank() && rootUrl.isNotBlank() && credentialsValid && !sheet.isChecking

            if (!credentialsValid) {
                Text(
                    stringResource(R.string.opds_credentials_together),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            sheet.error?.let { error ->
                Text(
                    error.resolve(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            TextButton(
                onClick = {
                    onConfirm(
                        name.trim(),
                        rootUrl.trim(),
                        username.trim().takeIf { hasUsername },
                        password.takeIf { hasPassword },
                        kind,
                    )
                },
                enabled = formValid,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    stringResource(
                        when {
                            sheet.isChecking -> R.string.opds_checking
                            isEdit -> R.string.opds_save
                            else -> R.string.opds_add
                        },
                    ),
                )
            }
        }
    }
}
