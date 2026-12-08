package com.inktone.feature.statistics

import com.inktone.core.designsystem.LocalBottomBarInset


import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.inkToneTopAppBarColors

import com.inktone.core.designsystem.emphasized
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import android.widget.Toast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.semantics.contentDescription
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.inktone.domain.model.progressionPercent
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.service.ExportFormat
import com.inktone.domain.model.ReadingPeriod
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.percentText
import com.inktone.core.ui.resolve
import com.inktone.domain.usecase.CurrentBookState
import kotlinx.coroutines.flow.collectLatest
import java.io.File

/**
 * Tableau de bord statistiques (Lot Statistiques Palier 3).
 *
 * Trois sections rendues dans une [LazyColumn] avec
 * [safeDrawingPadding] pour ne pas être mangé par la barre de navigation.
 * L'état est consommé via [collectAsStateWithLifecycle].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    onNavigateToBookDetail: (String) -> Unit = {},
    onOpenJournal: (year: Int, month: Int) -> Unit = { _, _ -> },
    onBack: () -> Unit = {},
    viewModel: StatisticsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showExportSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.effects.collectLatest { event ->
            when (event) {
                is ExportEvent.Share -> {
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        event.file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = event.format.mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    // Sélecteur de partage, et aucun plantage sans application cible
                    // (audit UX D38).
                    try {
                        context.startActivity(Intent.createChooser(intent, context.getString(R.string.stats_share)))
                    } catch (e: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, R.string.stats_no_app_for_file, Toast.LENGTH_LONG).show()
                    }
                }
                is ExportEvent.Error -> {
                    Toast.makeText(context, event.message.resolve(context.resources), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_title)) },
                // Écran de détail de l'onglet Plus (Lot Navigation basse, D8).
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                // Action rare : une icône de la barre, pas un bouton plein en bas de l'écran.
                actions = {
                    IconButton(onClick = { showExportSheet = true }) {
                        AppIcon(AppSymbol.Download, contentDescription = stringResource(R.string.stats_export))
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            when (val s = state) {
                is StatisticsUiState.Loading -> LoadingContent()
                is StatisticsUiState.Ready -> DashboardContent(s, onNavigateToBookDetail, onOpenJournal, viewModel)
            }
        }
    }
    if (showExportSheet) {
        ExportFormatSheet(viewModel, onDismiss = { showExportSheet = false })
    }
}

// ───── Loading ─────

@Composable
private fun LoadingContent() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

// ───── Dashboard ─────

@Composable
private fun DashboardContent(
    state: StatisticsUiState.Ready,
    onNavigateToBookDetail: (String) -> Unit,
    onOpenJournal: (year: Int, month: Int) -> Unit,
    viewModel: StatisticsViewModel,
) {
    LazyColumn(
        // Marge posée par bloc, pas sur la liste : l'étagère défile jusqu'au bord de l'écran.
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xl),
        // Barre d'onglets flottante (encart système compris) : la dernière carte remonte au-dessus.
        contentPadding = PaddingValues(top = InkToneSpacing.md, bottom = LocalBottomBarInset.current),
    ) {
        // Compte neuf : une phrase plutôt que des zéros seuls (audit UX C13).
        if (isStatisticsEmpty(state.kpi, state.currentBook)) {
            item {
                Text(
                    stringResource(R.string.stats_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = InkToneSpacing.screenHorizontal),
                )
            }
        }
        item {
            PeriodSection(
                state.period,
                onIntent = viewModel::onIntent,
                onBookClick = onNavigateToBookDetail,
                onOpenJournal = { onOpenJournal(state.period.journalMonth.year, state.period.journalMonth.monthValue) },
            )
        }
        if (state.currentBook != null) {
            item { Section3CurrentBook(state.currentBook!!, state.currentBookRemaining, onNavigateToBookDetail) }
        }
    }
}

/** Titre de section, toujours hors de la carte qu'il annonce. */
@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
}

// ═══════════════════════════════════════════════
// Période : Mois ou Année civils
// ═══════════════════════════════════════════════

@Composable
private fun PeriodSection(
    period: PeriodState,
    onIntent: (StatisticsIntent) -> Unit,
    onBookClick: (String) -> Unit,
    onOpenJournal: () -> Unit,
) {
    val inset = Modifier.padding(horizontal = InkToneSpacing.screenHorizontal)
    Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
        Row(
            modifier = inset.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(stringResource(R.string.stats_activity))
            PeriodKindSelector(isYear = period.period is ReadingPeriod.Year, onIntent = onIntent)
        }
        PeriodStrip(period.choices, onSelect = { onIntent(StatisticsIntent.SelectPeriod(it)) }, modifier = inset)
        Column(inset.fillMaxWidth().padding(horizontal = InkToneSpacing.xs)) {
            if (period.emptyMessage != null) {
                Text(period.emptyMessage!!.resolve(), style = MaterialTheme.typography.titleMedium)
            } else {
                // Trois chiffres qui se lisent d'un regard ; « terminé » reste à 0 pour que
                // la rangée garde ses trois colonnes d'une période à l'autre.
                // L'écoute et la vitesse précisent la durée : elles se rangent sous elle, dans
                // une colonne plus large que celles des comptes, aux chiffres courts.
                val booksLabel = stringResource(if (period.booksReadCount == 1) R.string.stats_book_read else R.string.stats_books_read)
                val finishedLabel = stringResource(if (period.finishedCount > 1) R.string.stats_finished_other else R.string.stats_finished_one)
                val ofReading = stringResource(R.string.stats_of_reading)
                val total = period.total.resolve()
                val details = listOfNotNull(period.listening, period.speed).map { it.resolve() }
                // En grande police, trois colonnes couperaient chiffres et libellés : l'un sous l'autre.
                if (LocalDensity.current.fontScale > SummaryStackFontScale) {
                    Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
                        SummaryBlock(period.booksReadCount.toString(), booksLabel)
                        SummaryBlock(period.finishedCount.toString(), finishedLabel)
                        SummaryBlock(total, ofReading, details = details)
                    }
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        SummaryBlock(period.booksReadCount.toString(), booksLabel, Modifier.weight(0.7f))
                        SummaryBlock(period.finishedCount.toString(), finishedLabel, Modifier.weight(0.7f))
                        SummaryBlock(total, ofReading, Modifier.weight(1.6f), details)
                    }
                }
            }
        }
        if (period.books.isNotEmpty()) {
            Spacer(Modifier.height(InkToneSpacing.xs))
            BookShelf(period.books, onBookClick)
        }
        // Le détail jour par jour, couvertures comprises, vit dans le journal de lecture.
        Row(
            modifier = inset
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onOpenJournal)
                .padding(vertical = InkToneSpacing.md, horizontal = InkToneSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.stats_reading_calendar), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            AppIcon(AppSymbol.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Livres lus dans la période, du plus lu au moins lu : la couverture seule, et
 * dessous le temps passé dans la période, sans libellé. TalkBack lit titre et temps.
 */
@Composable
private fun BookShelf(books: List<ShelfBook>, onBookClick: (String) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        contentPadding = PaddingValues(horizontal = InkToneSpacing.screenHorizontal),
    ) {
        items(books, key = { it.id }) { book ->
            val duration = book.duration.resolve()
            val description = stringResource(
                if (book.isFinished) R.string.stats_book_finished else R.string.stats_book_time,
                book.title,
                duration,
            )
            val openLabel = stringResource(R.string.stats_open_book_details)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(ShelfCoverWidth)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onBookClick(book.id) }
                    .clearAndSetSemantics {
                        contentDescription = description
                        role = Role.Button
                        onClick(label = openLabel) { onBookClick(book.id); true }
                    },
            ) {
                Box {
                    BookCoverThumbnail(book.coverUri, width = ShelfCoverWidth, height = ShelfCoverHeight)
                    if (book.isFinished) {
                        // Coche discrète, posée sur le coin : le livre a été terminé dans la période.
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(InkToneSpacing.xs)
                                .size(20.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        ) {
                            AppIcon(AppSymbol.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Text(
                    duration,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(top = InkToneSpacing.xs),
                )
            }
        }
    }
}

// Assez grandes pour se lire comme des livres, l'écran ayant de la place depuis le retrait de l'objectif.
private val ShelfCoverWidth = 80.dp
private val ShelfCoverHeight = 120.dp

private const val SummaryStackFontScale = 1.3f

@Composable
private fun SummaryBlock(value: String, label: String, modifier: Modifier = Modifier, details: List<String> = emptyList()) {
    Column(modifier) {
        Text(
            value,
            style = MaterialTheme.typography.headlineMedium.emphasized().copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (details.isNotEmpty()) {
            Spacer(Modifier.height(InkToneSpacing.xs))
            details.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Frise des périodes, de la plus ancienne lue à la période en cours : on remonte de
 * plusieurs mois d'un geste et on voit où l'on est. La période choisie, en toutes
 * lettres et en accent, reste centrée.
 */
@Composable
private fun PeriodStrip(choices: List<PeriodChoice>, onSelect: (ReadingPeriod) -> Unit, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val selectedIndex = choices.indexOfFirst { it.isSelected }
    LaunchedEffect(selectedIndex, choices.size) {
        if (selectedIndex < 0) return@LaunchedEffect
        listState.scrollToItem(selectedIndex)
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == selectedIndex } ?: return@LaunchedEffect
        val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
        listState.animateScrollBy((item.offset + item.size / 2 - center).toFloat())
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        // Centrée tant qu'elle tient dans l'écran : un seul mois se lit comme un titre.
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.xs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(choices, key = { it.period.start.toString() + it.period::class.simpleName }) { choice ->
            val chooseLabel = stringResource(R.string.stats_choose_period)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = chooseLabel) { onSelect(choice.period) }
                    .padding(horizontal = InkToneSpacing.md, vertical = InkToneSpacing.sm),
            ) {
                Text(
                    choice.label.resolve(),
                    style = if (choice.isSelected) MaterialTheme.typography.titleSmall.emphasized() else MaterialTheme.typography.bodyMedium,
                    color = if (choice.isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                // Trait sous la période choisie, réservé sous les autres : la frise ne saute pas.
                Box(
                    Modifier
                        .padding(top = InkToneSpacing.xs)
                        .size(width = 16.dp, height = 2.dp)
                        .background(
                            if (choice.isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            RoundedCornerShape(1.dp),
                        ),
                )
            }
        }
    }
}

// Sélecteur secondaire : compact, sans coche, il ne doit pas peser plus que le titre à côté.
private val PeriodButtonHeight = 32.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodKindSelector(isYear: Boolean, onIntent: (StatisticsIntent) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        SegmentedButton(
            selected = !isYear,
            onClick = { onIntent(StatisticsIntent.ShowMonths) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            icon = {},
            modifier = Modifier.heightIn(min = PeriodButtonHeight),
            label = { Text(stringResource(R.string.stats_month), style = MaterialTheme.typography.labelMedium) },
        )
        SegmentedButton(
            selected = isYear,
            onClick = { onIntent(StatisticsIntent.ShowYears) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            icon = {},
            modifier = Modifier.heightIn(min = PeriodButtonHeight),
            label = { Text(stringResource(R.string.stats_year), style = MaterialTheme.typography.labelMedium) },
        )
    }
}

// ═══════════════════════════════════════════════
// Section 3 — Livre en cours & Export
// ═══════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Section3CurrentBook(book: CurrentBookState, remainingTime: UiText?, onNavigate: (String) -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = InkToneSpacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        SectionTitle(stringResource(R.string.stats_current_book))

        InkToneCard(
            onClick = { onNavigate(book.id) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(InkToneSpacing.cardPadding).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BookCoverThumbnail(book.coverUri, width = 40.dp, height = 56.dp)
                Spacer(Modifier.width(InkToneSpacing.md))
                Column(Modifier.weight(1f)) {
                    Text(book.title.cleanedForDisplay(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    // Progression inconnue (longueurs de chapitres pas encore
                    // calculées) : ni barre ni pourcentage, jamais un chiffre faux.
                    val progress = book.progressPercent
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            // Barre continue : ni évidement autour de l'avancée, ni point final.
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    val remainingLabel = remainingTime?.let { stringResource(R.string.stats_remaining_estimate, it.resolve()) } ?: "—"
                    Text(
                        if (progress != null) {
                            stringResource(R.string.stats_progress_and_remaining, percentText(progressionPercent(progress)).resolve(), remainingLabel)
                        } else {
                            remainingLabel
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AppIcon(AppSymbol.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// Couverture réelle, repli sur une vignette neutre si `coverUri` est absent ou
// illisible (même résolution d'URI que `BookCover` de `feature/library`, dupliquée :
// les modules de fonctionnalité ne dépendent pas les uns des autres).
@Composable
private fun BookCoverThumbnail(coverUri: String?, width: Dp, height: Dp) {
    val context = LocalContext.current
    val coverModel: Any? = remember(coverUri) {
        when {
            coverUri == null -> null
            coverUri.startsWith("content://") -> Uri.parse(coverUri)
            else -> File(coverUri).takeIf { it.exists() }
        }
    }
    val shape = RoundedCornerShape(6.dp)
    val placeholder = @Composable {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(width, height).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            AppIcon(AppSymbol.Reading, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (coverModel == null) {
        placeholder()
        return
    }
    SubcomposeAsyncImage(
        model = ImageRequest.Builder(context).data(coverModel).crossfade(true).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(width, height).clip(shape),
        error = { placeholder() },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExportFormatSheet(viewModel: StatisticsViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            stringResource(R.string.stats_export_format),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = InkToneSpacing.screenHorizontal, vertical = InkToneSpacing.md),
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.stats_export_csv)) },
            supportingContent = { Text(stringResource(R.string.stats_export_csv_detail)) },
            leadingContent = { AppIcon(AppSymbol.Stats, contentDescription = null) },
            modifier = Modifier.clickable {
                onDismiss()
                viewModel.export(ExportFormat.CSV)
            },
        )
        ListItem(
            headlineContent = { Text(stringResource(R.string.stats_export_json)) },
            supportingContent = { Text(stringResource(R.string.stats_export_json_detail)) },
            leadingContent = { AppIcon(AppSymbol.ReadingModeScroll, contentDescription = null) },
            modifier = Modifier.clickable {
                onDismiss()
                viewModel.export(ExportFormat.JSON)
            },
        )
        Spacer(Modifier.height(InkToneSpacing.xxl))
    }
}

/** Vrai pour un compte sans aucune lecture : ni temps, ni livre fini, ni livre en cours (audit UX C13). */
internal fun isStatisticsEmpty(kpi: KpiState, currentBook: CurrentBookState?): Boolean =
    currentBook == null && kpi.booksFinished == 0 && kpi.todayReadingMinutes == 0L &&
        kpi.totalVisualMinutes == 0L && kpi.totalTtsMinutes == 0L
