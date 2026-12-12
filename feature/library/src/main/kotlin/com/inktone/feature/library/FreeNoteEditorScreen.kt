package com.inktone.feature.library

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.annotationMarkerColor
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.ui.relativeTimeText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.model.cleanedForDisplay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FreeNoteEditorScreen(
    onBack: () -> Unit,
    onOpenLinkedBook: (publicationId: String) -> Unit = {},
    onOpenCitation: (FreeNoteCitationTarget) -> Unit,
    viewModel: FreeNoteEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val readAloudFailedMessage = stringResource(R.string.free_note_read_aloud_failed)
    val dictationUnavailableMessage = stringResource(R.string.free_note_dictation_unavailable)
    val citationRemovedMessage = stringResource(R.string.free_note_citation_removed)
    val citationCopiedMessage = stringResource(R.string.free_note_citation_copied)
    val undoLabel = stringResource(R.string.free_note_undo)
    val scope = rememberCoroutineScope()
    var isMenuExpanded by remember { mutableStateOf(false) }
    val contentFocusRequester = remember { FocusRequester() }

    // Le curseur vit ici, au plus près du champ (recommandation Compose) ; le ViewModel garde le texte.
    var contentField by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var contentLoaded by rememberSaveable { mutableStateOf(false) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var citationMenuId by remember { mutableStateOf<String?>(null) }
    val clipboardManager = LocalClipboardManager.current
    val density = LocalDensity.current
    // Une seule représentation de la citation (audit UX P2) : son blockquote. La ligne d'attribution
    // en est le lien vers le passage ; la section « Passages cités » n'existe plus.
    val citationRanges = remember(state.content, state.citations) {
        findCitationTextRanges(state.content, state.citations)
    }
    val citationBoxes = remember(textLayout, citationRanges) {
        val layout = textLayout ?: return@remember emptyList()
        citationRanges.mapNotNull { range -> citationLineBox(layout, range) }
    }
    val accentColor = MaterialTheme.colorScheme.primary
    val bandColor = accentColor.copy(alpha = 0.14f)
    fun updateContent(value: TextFieldValue) {
        contentField = value
        viewModel.onIntent(FreeNoteEditorIntent.SetContent(value.text))
    }
    LaunchedEffect(state.isLoading) {
        if (state.isLoading) return@LaunchedEffect
        if (!contentLoaded) {
            contentField = TextFieldValue(state.content, TextRange(state.content.length))
            contentLoaded = true
        } else {
            // Recréé après la mort du processus : le texte sauvegardé avec l'écran est le plus récent.
            viewModel.onIntent(FreeNoteEditorIntent.SetContent(contentField.text))
        }
    }
    val uiLanguageTag = LocalConfiguration.current.locales[0].toLanguageTag()
    val noteLanguageTag = state.availableBooks.firstOrNull { it.id == state.publicationId }?.language ?: uiLanguageTag

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spoken.isNullOrEmpty()) {
                updateContent(contentField.withDictation(spoken))
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                FreeNoteEditorEffect.NavigateBack -> onBack()
                FreeNoteEditorEffect.ReadAloudFailed -> snackbarHostState.showSnackbar(readAloudFailedMessage)
                // Le snackbar attend sa décision : hors du collecteur, pour ne pas retenir les
                // autres effets (retour à la bibliothèque) tant qu'il est affiché.
                is FreeNoteEditorEffect.CitationsRemoved -> scope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = citationRemovedMessage,
                        actionLabel = undoLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        updateContent(contentField.restoreCitations(effect.removals))
                        viewModel.onIntent(FreeNoteEditorIntent.RestoreCitations(effect.removals.map { it.citation }))
                    }
                }
            }
        }
    }

    LaunchedEffect(state.isLoading, state.isNewNote) {
        if (!state.isLoading && state.isNewNote) {
            contentFocusRequester.requestFocus()
        }
    }

    BackHandler {
        viewModel.onIntent(FreeNoteEditorIntent.SaveNowAndExit)
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {},
                colors = inkToneTopAppBarColors(),
                navigationIcon = {
                    IconButton(onClick = { viewModel.onIntent(FreeNoteEditorIntent.SaveNowAndExit) }) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(R.string.free_note_back))
                    }
                },
                actions = {
                    IconButton(
                        onClick = { viewModel.onIntent(FreeNoteEditorIntent.ToggleReadAloud(uiLanguageTag)) },
                        enabled = state.hasContent || state.isReadingAloud,
                    ) {
                        AppIcon(
                            if (state.isReadingAloud) AppSymbol.Pause else AppSymbol.Speaking,
                            contentDescription = stringResource(
                                if (state.isReadingAloud) R.string.free_note_stop_reading else R.string.free_note_read_aloud,
                            ),
                            selected = state.isReadingAloud,
                        )
                    }
                    IconButton(onClick = { viewModel.onIntent(FreeNoteEditorIntent.TogglePin) }) {
                        AppIcon(
                            AppSymbol.Pin,
                            contentDescription = stringResource(
                                if (state.isPinned) R.string.book_unpin else R.string.book_pin,
                            ),
                            selected = state.isPinned,
                        )
                    }
                    Box {
                        IconButton(onClick = { isMenuExpanded = true }) {
                            AppIcon(AppSymbol.MoreActions, contentDescription = stringResource(R.string.free_note_more))
                        }
                        DropdownMenu(expanded = isMenuExpanded, onDismissRequest = { isMenuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.free_note_color)) },
                                leadingIcon = {
                                    val colorTint = state.color?.let { annotationMarkerColor(it.argb) }
                                    if (colorTint != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(InkToneSpacing.lg)
                                                .clip(CircleShape)
                                                .background(colorTint),
                                        )
                                    } else {
                                        AppIcon(AppSymbol.Theme, contentDescription = null)
                                    }
                                },
                                onClick = {
                                    isMenuExpanded = false
                                    viewModel.onIntent(FreeNoteEditorIntent.ToggleColorPicker)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.free_note_export_markdown)) },
                                leadingIcon = { AppIcon(AppSymbol.Share, contentDescription = null) },
                                enabled = state.hasContent,
                                onClick = {
                                    isMenuExpanded = false
                                    val markdown = buildMarkdownExport(state)
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, state.title.ifBlank { null })
                                        putExtra(Intent.EXTRA_TEXT, markdown)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, null))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.notes_delete)) },
                                leadingIcon = {
                                    AppIcon(
                                        AppSymbol.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    isMenuExpanded = false
                                    viewModel.onIntent(FreeNoteEditorIntent.RequestDelete)
                                },
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!state.isLoading) {
                FreeNoteMarkdownToolbar(
                    onToggleLinePrefix = { prefix ->
                        updateContent(contentField.toggledLinePrefix(prefix))
                        contentFocusRequester.requestFocus()
                    },
                    onOpenHighlightPicker = { viewModel.onIntent(FreeNoteEditorIntent.OpenQuotePicker) },
                    onStartDictation = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                            )
                            // Balise BCP 47 attendue en chaîne : un objet Locale serait ignoré.
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, noteLanguageTag)
                        }
                        try {
                            speechLauncher.launch(intent)
                        } catch (e: ActivityNotFoundException) {
                            scope.launch { snackbarHostState.showSnackbar(dictationUnavailableMessage) }
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState()),
            ) {
                AnimatedVisibility(visible = state.isColorPickerOpen) {
                    FreeNoteColorRow(
                        selectedColor = state.color,
                        onSelectColor = { viewModel.onIntent(FreeNoteEditorIntent.SelectColor(it)) },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = InkToneSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AssistChip(
                        onClick = { viewModel.onIntent(FreeNoteEditorIntent.OpenBookPicker) },
                        leadingIcon = {
                            AppIcon(
                                AppSymbol.Books,
                                contentDescription = null,
                                modifier = Modifier.size(InkToneSpacing.lg),
                            )
                        },
                        label = {
                            Text(
                                text = state.publicationTitle?.cleanedForDisplay()
                                    ?: stringResource(R.string.free_note_link_book_chip),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                    val linkedBookId = state.publicationId
                    if (linkedBookId != null) {
                        TextButton(onClick = { onOpenLinkedBook(linkedBookId) }) {
                            Text(stringResource(R.string.free_note_open_linked_book))
                        }
                    }
                }

                Spacer(Modifier.height(InkToneSpacing.sm))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = InkToneSpacing.lg),
                ) {
                    if (state.title.isEmpty()) {
                        Text(
                            text = stringResource(R.string.free_note_title_placeholder),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = state.title,
                        onValueChange = { viewModel.onIntent(FreeNoteEditorIntent.SetTitle(it)) },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (!state.isNewNote && state.updatedAt > 0L) {
                    Text(
                        text = stringResource(R.string.free_note_modified, relativeTimeText(state.updatedAt).resolve()),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.xs),
                    )
                }

                Spacer(Modifier.height(InkToneSpacing.md))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.sm),
                ) {
                    if (contentField.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.free_note_content_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val markerColor = MaterialTheme.colorScheme.primary
                    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
                    BasicTextField(
                        value = contentField,
                        onValueChange = ::updateContent,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        visualTransformation = remember(markerColor, mutedColor, accentColor) {
                            MarkdownVisualTransformation(markerColor, mutedColor, accentColor)
                        },
                        // La puce de la citation est peinte derrière son texte : le champ reste
                        // éditable, et effacer le blockquote détache le lien.
                        onTextLayout = { result ->
                            val previous = textLayout
                            if (
                                previous == null ||
                                previous.layoutInput.text != result.layoutInput.text ||
                                previous.size != result.size
                            ) {
                                textLayout = result
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = MinEditorHeight)
                            .focusRequester(contentFocusRequester)
                            .drawBehind {
                                val inset = CitationBandInset.toPx()
                                val radius = CitationBandRadius.toPx()
                                citationBoxes.forEach { box ->
                                    drawRoundRect(
                                        color = bandColor,
                                        topLeft = Offset(box.left - inset, box.top + inset),
                                        size = Size(
                                            width = box.right - box.left + inset * 2,
                                            height = box.bottom - box.top - inset * 2,
                                        ),
                                        cornerRadius = CornerRadius(radius),
                                    )
                                }
                            },
                    )
                    citationBoxes.forEach { box ->
                        val citation = box.citation
                        CitationLink(
                            box = box,
                            isAvailable = state.availableBooks.any { it.id == citation.publicationId },
                            isMenuOpen = citationMenuId == citation.id,
                            onOpen = { onOpenCitation(citation.toTarget()) },
                            onLongPress = { citationMenuId = citation.id },
                            onDismissMenu = { citationMenuId = null },
                            onCopy = {
                                citationMenuId = null
                                clipboardManager.setText(AnnotatedString(citation.copyText()))
                                scope.launch { snackbarHostState.showSnackbar(citationCopiedMessage) }
                            },
                            onRemove = {
                                citationMenuId = null
                                updateContent(contentField.withoutCitation(box.range))
                            },
                        )
                    }
                }
            }
        }
    }

    if (state.isBookPickerOpen) {
        BookPickerSheet(
            books = state.visibleBooks,
            query = state.bookQuery,
            onQueryChange = { viewModel.onIntent(FreeNoteEditorIntent.SetBookQuery(it)) },
            selectedBookId = state.publicationId,
            onSelectBook = { viewModel.onIntent(FreeNoteEditorIntent.SelectBook(it)) },
            onDismiss = { viewModel.onIntent(FreeNoteEditorIntent.CloseBookPicker) },
        )
    }

    if (state.isQuotePickerOpen) {
        HighlightPickerSheet(
            quotes = state.visibleQuotes,
            query = state.quoteQuery,
            onQueryChange = { viewModel.onIntent(FreeNoteEditorIntent.SetQuoteQuery(it)) },
            onSelectQuote = { quote ->
                updateContent(contentField.withParagraph(formatHighlightQuote(quote)))
                viewModel.onIntent(FreeNoteEditorIntent.HighlightInserted(quote))
            },
            onDismiss = { viewModel.onIntent(FreeNoteEditorIntent.CloseQuotePicker) },
        )
    }

    if (state.showDeleteDialog) {
        DeleteFreeNoteDialog(
            onConfirm = { viewModel.onIntent(FreeNoteEditorIntent.ConfirmDelete) },
            onDismiss = { viewModel.onIntent(FreeNoteEditorIntent.CancelDelete) },
        )
    }
}

/** Puce de la ligne d'attribution : sa zone tactile couvre exactement le texte de la ligne. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CitationLink(
    box: CitationBox,
    isAvailable: Boolean,
    isMenuOpen: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onDismissMenu: () -> Unit,
    onCopy: () -> Unit,
    onRemove: () -> Unit,
) {
    val density = LocalDensity.current
    val title = box.citation.publicationTitle?.cleanedForDisplay()
    val openLabel = stringResource(R.string.free_note_citation_open)
    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (box.left - with(density) { CitationChipPadding.toPx() }).roundToInt(),
                    (box.top - with(density) { CitationChipPadding.toPx() }).roundToInt(),
                )
            }
            .size(
                width = with(density) { (box.right - box.left).toDp() } + CitationChipPadding * 2,
                height = with(density) { (box.bottom - box.top).toDp() } + CitationChipPadding * 2,
            )
            // La puce reste active quand le livre a disparu : le menu garde de quoi retirer la citation.
            .combinedClickable(
                onClickLabel = if (title != null) stringResource(R.string.free_note_open_citation, title) else openLabel,
                onLongClickLabel = stringResource(R.string.free_note_citation_actions),
                onClick = { if (isAvailable) onOpen() },
                onLongClick = onLongPress,
            ),
    ) {
        DropdownMenu(expanded = isMenuOpen, onDismissRequest = onDismissMenu) {
            DropdownMenuItem(
                text = { Text(openLabel) },
                leadingIcon = { AppIcon(AppSymbol.Reading, contentDescription = null) },
                enabled = isAvailable,
                onClick = onOpen,
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.free_note_citation_copy)) },
                leadingIcon = { AppIcon(AppSymbol.Copy, contentDescription = null) },
                onClick = onCopy,
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.free_note_citation_remove)) },
                leadingIcon = { AppIcon(AppSymbol.Delete, contentDescription = null) },
                onClick = onRemove,
            )
        }
    }
}

/**
 * Boîte de la ligne d'attribution dans le repère du champ : la ligne peut être repliée sur
 * plusieurs lignes si le titre du livre est long.
 */
private fun citationLineBox(layout: TextLayoutResult, range: CitationTextRange): CitationBox? {
    val text = layout.layoutInput.text
    if (text.isEmpty() || range.lineStart !in 0..text.length) return null
    val firstLine = layout.getLineForOffset(range.lineStart.coerceIn(0, text.length))
    val lastOffset = (range.lineEnd - 1).coerceIn(0, text.length - 1)
    val lastLine = layout.getLineForOffset(lastOffset)
    if (firstLine > lastLine || lastLine >= layout.lineCount) return null
    var left = Float.MAX_VALUE
    var right = 0f
    for (line in firstLine..lastLine) {
        left = min(left, layout.getLineLeft(line))
        right = max(right, layout.getLineRight(line))
    }
    if (left > right) return null
    return CitationBox(range, left, layout.getLineTop(firstLine), right, layout.getLineBottom(lastLine))
}

private data class CitationBox(
    val range: CitationTextRange,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val citation get() = range.citation
}

private fun FreeNoteCitation.toTarget() = FreeNoteCitationTarget(
    publicationId = publicationId,
    resourceHref = locator.resourceHref,
    chapterIndex = locator.chapterIndex,
    paragraphIndex = locator.paragraphIndex,
    charOffset = locator.charOffset,
    pageOffsetY = locator.pageOffsetY,
    textBefore = locator.text?.before,
    textAfter = locator.text?.after,
)

private fun FreeNoteCitation.copyText(): String {
    val quote = "« ${excerpt.trim()} »"
    val title = publicationTitle?.cleanedForDisplay()?.trim()?.takeIf { it.isNotEmpty() }
    return if (title != null) "$quote — $title" else quote
}

private fun buildMarkdownExport(state: FreeNoteEditorUiState): String = buildString {
    if (state.title.isNotBlank()) {
        append("# ").append(state.title.trim()).append("\n\n")
    }
    state.publicationTitle?.takeIf { it.isNotBlank() }?.let { book ->
        append("_").append(book.cleanedForDisplay()).append("_\n\n")
    }
    append(state.content.trim())
}

private val MinEditorHeight = 320.dp

/** Retrait de la puce peinte derrière la ligne d'attribution, et arrondi de ses coins. */
private val CitationBandInset = 2.dp
private val CitationBandRadius = 8.dp

/**
 * Marge tactile autour de la puce : la zone reste bornée à la ligne et à son interligne, plutôt
 * que d'atteindre 48 dp et de voler les taps des lignes voisines du texte éditable.
 */
private val CitationChipPadding = 6.dp
