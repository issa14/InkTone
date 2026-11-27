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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import android.widget.Toast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.inktone.domain.usecase.PeriodChoice
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import java.util.Locale
import java.time.format.TextStyle
import com.inktone.core.designsystem.NARROW_NBSP
import com.inktone.domain.usecase.ShelfBook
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
import com.inktone.core.designsystem.formatDurationMinutes
import com.inktone.core.designsystem.formatPercent
import com.inktone.domain.service.ExportFormat
import com.inktone.domain.usecase.PeriodState
import com.inktone.domain.model.ReadingPeriod
import androidx.compose.runtime.LaunchedEffect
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
                        context.startActivity(Intent.createChooser(intent, "Partager les statistiques"))
                    } catch (e: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, "Aucune application ne peut recevoir ce fichier", Toast.LENGTH_LONG).show()
                    }
                }
                is ExportEvent.Error -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statistiques") },
                // Écran de détail de l'onglet Plus (Lot Navigation basse, D8).
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = "Retour")
                    }
                },
                // Action rare : une icône de la barre, pas un bouton plein en bas de l'écran.
                actions = {
                    IconButton(onClick = { showExportSheet = true }) {
                        AppIcon(AppSymbol.Download, contentDescription = "Exporter les statistiques")
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding)) {
            when (val s = state) {
                is com.inktone.domain.usecase.StatisticsUiState.Loading -> LoadingContent()
                is com.inktone.domain.usecase.StatisticsUiState.Ready -> DashboardContent(s, onNavigateToBookDetail, onOpenJournal, viewModel)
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
    state: com.inktone.domain.usecase.StatisticsUiState.Ready,
    onNavigateToBookDetail: (String) -> Unit,
    onOpenJournal: (year: Int, month: Int) -> Unit,
    viewModel: StatisticsViewModel,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = InkToneSpacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        // Barre d'onglets flottante (encart système compris) : la dernière carte remonte au-dessus.
        contentPadding = PaddingValues(bottom = LocalBottomBarInset.current),
    ) {
        // Compte neuf : une phrase plutôt que des zéros seuls (audit UX C13).
        if (isStatisticsEmpty(state.kpi, state.currentBook)) {
            item {
                Text(
                    "Aucune lecture enregistrée pour l'instant : vos statistiques apparaîtront ici dès votre première session.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { DailyGoalSection(state.kpi) }
        item {
            PeriodSection(
                state.period,
                onIntent = viewModel::onIntent,
                onBookClick = onNavigateToBookDetail,
                onOpenJournal = { onOpenJournal(state.period.journalMonth.year, state.period.journalMonth.monthValue) },
            )
        }
        if (state.currentBook != null) {
            item { Section3CurrentBook(state.currentBook!!, onNavigateToBookDetail) }
        }
    }
}

// ═══════════════════════════════════════════════
// Objectif du jour
// ═══════════════════════════════════════════════

/** Quotidien, indépendant de la période choisie plus bas. */
@Composable
private fun DailyGoalSection(kpi: com.inktone.domain.usecase.KpiState) {
    Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
        SectionTitle("Objectif du jour")
        DailyGoalGauge(kpi)
    }
}

/**
 * Objectif du jour sur une rangée : un petit anneau (coche une fois atteint), puis
 * l'état, le temps du jour et la série. Trois informations ne justifiaient pas un
 * tiers d'écran.
 */
@Composable
private fun DailyGoalGauge(kpi: com.inktone.domain.usecase.KpiState) {
    val progress = (kpi.todayReadingMinutes.toFloat() / kpi.dailyGoalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)
    val goalReached = kpi.dailyGoalMinutes > 0 && kpi.todayReadingMinutes >= kpi.dailyGoalMinutes
    val today = formatDurationMinutes(kpi.todayReadingMinutes)
    val goal = formatDurationMinutes(kpi.dailyGoalMinutes.toLong())
    // La série et le record côte à côte ; égaux, un seul chiffre qui le dit.
    val streakLine = when {
        kpi.currentStreakDays <= 0 -> kpi.regularityLabel
        kpi.currentStreakDays >= kpi.maxStreakDays -> "Série de ${kpi.currentStreakDays}${NARROW_NBSP}j · votre record"
        else -> "Série de ${kpi.currentStreakDays}${NARROW_NBSP}j · record ${kpi.maxStreakDays}${NARROW_NBSP}j"
    }

    InkToneCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(InkToneSpacing.cardPadding).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(GoalRingSize)) {
                CircularProgressIndicator(
                    progress = { 1f },
                    modifier = Modifier.fillMaxSize(),
                    strokeCap = StrokeCap.Round,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    strokeWidth = GAUGE_STROKE,
                )
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    strokeCap = StrokeCap.Round,
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = GAUGE_STROKE,
                )
                if (goalReached) {
                    AppIcon(AppSymbol.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.width(InkToneSpacing.lg))
            Column(Modifier.weight(1f)) {
                Text(if (goalReached) "Atteint" else "$today sur $goal", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (goalReached) "$today aujourd'hui · objectif $goal" else "Objectif de $goal par jour",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(streakLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Anneau de l'objectif : petit et fin, il accompagne le texte au lieu de le dominer. */
private val GoalRingSize = 56.dp
private val GAUGE_STROKE = 4.dp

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
    Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle("Activité")
            PeriodKindSelector(isYear = period.period is ReadingPeriod.Year, onIntent = onIntent)
        }
        PeriodStrip(period.choices, onSelect = { onIntent(StatisticsIntent.SelectPeriod(it)) })
        Column(Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.xs)) {
            if (period.emptyMessage != null) {
                Text(period.emptyMessage!!, style = MaterialTheme.typography.titleMedium)
            } else {
                // Trois chiffres qui se lisent d'un regard ; « terminé » reste à 0 pour que
                // la rangée garde ses trois colonnes d'une période à l'autre.
                // L'écoute et la vitesse précisent la durée : elles se rangent sous elle, dans
                // une colonne plus large que celles des comptes, aux chiffres courts.
                Row(Modifier.fillMaxWidth()) {
                    SummaryColumn(period.booksReadCount.toString(), if (period.booksReadCount == 1) "livre lu" else "livres lus", weight = 0.7f)
                    SummaryColumn(period.finishedCount.toString(), if (period.finishedCount > 1) "terminés" else "terminé", weight = 0.7f)
                    SummaryColumn(
                        period.totalFormatted,
                        "de lecture",
                        weight = 1.6f,
                        details = listOfNotNull(period.listening, period.speed),
                    )
                }
            }
        }
        if (period.books.isNotEmpty()) {
            Spacer(Modifier.height(InkToneSpacing.xs))
            BookShelf(period.books, onBookClick)
        }
        // Le détail jour par jour, couvertures comprises, vit dans le journal de lecture.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onOpenJournal)
                .padding(vertical = InkToneSpacing.md, horizontal = InkToneSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Calendrier de lecture", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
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
    LazyRow(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
        items(books, key = { it.id }) { book ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(ShelfCoverWidth)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onBookClick(book.id) }
                    .clearAndSetSemantics {
                        contentDescription = "${book.title}, ${book.durationFormatted}" + if (book.isFinished) ", terminé" else ""
                        role = Role.Button
                        onClick(label = "Ouvrir la fiche du livre") { onBookClick(book.id); true }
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
                    book.durationFormatted,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(top = InkToneSpacing.xs),
                )
            }
        }
    }
}

private val ShelfCoverWidth = 64.dp
private val ShelfCoverHeight = 96.dp

@Composable
private fun RowScope.SummaryColumn(value: String, label: String, weight: Float, details: List<String> = emptyList()) {
    Column(Modifier.weight(weight)) {
        Text(value, style = MaterialTheme.typography.headlineSmall.emphasized(), maxLines = 1)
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
private fun PeriodStrip(choices: List<PeriodChoice>, onSelect: (ReadingPeriod) -> Unit) {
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
        modifier = Modifier.fillMaxWidth(),
        // Centrée tant qu'elle tient dans l'écran : un seul mois se lit comme un titre.
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.xs, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(choices, key = { it.period.start.toString() + it.period::class.simpleName }) { choice ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = "Choisir cette période") { onSelect(choice.period) }
                    .padding(horizontal = InkToneSpacing.md, vertical = InkToneSpacing.sm),
            ) {
                Text(
                    choice.label,
                    style = if (choice.isSelected) MaterialTheme.typography.titleSmall.emphasized() else MaterialTheme.typography.bodyMedium,
                    color = if (choice.isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                // Trait sous la période choisie, réservé sous les autres : la frise ne saute pas.
                Box(
                    Modifier
                        .padding(top = 4.dp)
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
            modifier = Modifier.height(PeriodButtonHeight),
            label = { Text("Mois", style = MaterialTheme.typography.labelMedium) },
        )
        SegmentedButton(
            selected = isYear,
            onClick = { onIntent(StatisticsIntent.ShowYears) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            icon = {},
            modifier = Modifier.height(PeriodButtonHeight),
            label = { Text("Année", style = MaterialTheme.typography.labelMedium) },
        )
    }
}

// ═══════════════════════════════════════════════
// Section 3 — Livre en cours & Export
// ═══════════════════════════════════════════════

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Section3CurrentBook(book: com.inktone.domain.usecase.CurrentBookState, onNavigate: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
        SectionTitle("Livre en cours")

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
                    Text(book.title.cleanedForDisplay(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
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
                    val remaining = book.remainingTimeFormatted
                    val remainingLabel = if (remaining != null) "encore ≈ $remaining estimées" else "—"
                    Text(
                        if (progress != null) "${formatPercent(progressionPercent(progress))} · $remainingLabel" else remainingLabel,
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
            "Format d'export",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = InkToneSpacing.screenHorizontal, vertical = InkToneSpacing.md),
        )
        ListItem(
            headlineContent = { Text("Tableur (CSV)") },
            supportingContent = { Text("Une ligne par séance de lecture") },
            leadingContent = { AppIcon(AppSymbol.Stats, contentDescription = null) },
            modifier = Modifier.clickable {
                onDismiss()
                viewModel.export(ExportFormat.CSV)
            },
        )
        ListItem(
            headlineContent = { Text("Données complètes (JSON)") },
            supportingContent = { Text("Pour un traitement automatique") },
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
internal fun isStatisticsEmpty(kpi: com.inktone.domain.usecase.KpiState, currentBook: com.inktone.domain.usecase.CurrentBookState?): Boolean =
    currentBook == null && kpi.booksFinished == 0 && kpi.todayReadingMinutes == 0L &&
        kpi.totalVisualTimeFormatted == EMPTY_DURATION && kpi.totalTtsTimeFormatted == EMPTY_DURATION

private val EMPTY_DURATION = formatDurationMinutes(0)
