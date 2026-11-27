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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import java.util.Locale
import java.time.format.TextStyle
import com.inktone.core.designsystem.NARROW_NBSP
import com.inktone.domain.usecase.MonthOverview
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

@Composable
private fun DailyGoalGauge(kpi: com.inktone.domain.usecase.KpiState) {
    val progress = (kpi.todayReadingMinutes.toFloat() / kpi.dailyGoalMinutes).coerceIn(0f, 1f)
    val goalReached = kpi.dailyGoalMinutes > 0 && kpi.todayReadingMinutes >= kpi.dailyGoalMinutes
    val progressColor = if (progress >= 1f) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.tertiary

    InkToneCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(InkToneSpacing.cardPadding).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(120.dp)) {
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
                    color = progressColor,
                    strokeWidth = GAUGE_STROKE,
                )
                // « 98 / 30 min » tenait sur UNE ligne en `headlineSmall` au
                // centre d'un cercle de 120 dp : le texte était plus large que
                // la jauge et mordait sur son anneau. Empilé, il tient — et se
                // lit mieux : le temps atteint devient le chiffre principal,
                // l'objectif passe en second rang, ce qu'il est.
                // Objectif atteint : « 117 / 10 min » ne disait rien de plus
                // qu'une jauge pleine ; le temps réel passe sous la jauge.
                if (goalReached) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AppIcon(AppSymbol.Success, contentDescription = null, tint = progressColor, modifier = Modifier.size(32.dp))
                        Text("Atteint", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "${kpi.todayReadingMinutes}",
                            style = MaterialTheme.typography.headlineMedium.emphasized(),
                            maxLines = 1,
                        )
                        Text(
                            "/ ${kpi.dailyGoalMinutes} min",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (goalReached) {
                Spacer(Modifier.height(InkToneSpacing.sm))
                Text(
                    "${formatDurationMinutes(kpi.todayReadingMinutes)} aujourd'hui · objectif ${formatDurationMinutes(kpi.dailyGoalMinutes.toLong())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(InkToneSpacing.lg))
            // Série égale au record : un seul chiffre, qui le dit, plutôt que
            // deux fois le même et une phrase qui le répète.
            val streakIsRecord = kpi.currentStreakDays > 0 && kpi.currentStreakDays >= kpi.maxStreakDays
            if (streakIsRecord) {
                GoalStreakItem(icon = AppSymbol.Streak, label = "Série · votre record", value = "${kpi.currentStreakDays} j")
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    GoalStreakItem(icon = AppSymbol.Streak, label = "Série", value = "${kpi.currentStreakDays} j")
                    GoalStreakItem(icon = AppSymbol.TrendingUp, label = "Record", value = "${kpi.maxStreakDays} j")
                }
                Spacer(Modifier.height(InkToneSpacing.sm))
                Text(
                    kpi.regularityLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Anneau de l'objectif : fin, pour que la jauge ne pèse pas plus que ce qu'elle mesure. */
private val GAUGE_STROKE = 5.dp

/** Titre de section, toujours hors de la carte qu'il annonce. */
@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun GoalStreakItem(icon: AppSymbol, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Column {
            Text(value, style = MaterialTheme.typography.titleSmall.emphasized())
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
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
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onIntent(StatisticsIntent.PreviousPeriod) }) {
                AppIcon(AppSymbol.ChevronLeft, contentDescription = "Période précédente")
            }
            Text(
                period.title,
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            // Masquée plutôt que grisée sur la période en cours : il n'y a rien au-delà.
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (period.canGoNext) {
                    IconButton(onClick = { onIntent(StatisticsIntent.NextPeriod) }) {
                        AppIcon(AppSymbol.ChevronRight, contentDescription = "Période suivante")
                    }
                }
            }
        }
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
        // À l'échelle d'une année, les douze mois suffisent ; le jour par jour est dans le journal.
        if (period.period is ReadingPeriod.Year) {
            Spacer(Modifier.height(InkToneSpacing.sm))
            YearOverview(period.months, onMonthClick = { onIntent(StatisticsIntent.OpenMonth(it)) })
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

/**
 * Les douze mois d'une année : une barre fine pour le temps passé, l'initiale du mois
 * et ses jours lus. Volume et régularité d'un seul regard, sans le détail jour par
 * jour, qui n'a de sens qu'à l'échelle d'un mois. Un toucher ouvre le mois.
 */
@Composable
private fun YearOverview(months: List<MonthOverview>, onMonthClick: (Int) -> Unit) {
    val maxMs = months.maxOfOrNull { it.totalMs }?.coerceAtLeast(1L) ?: 1L
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth()) {
        months.forEach { month ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !month.isFuture) { onMonthClick(month.month) }
                    .clearAndSetSemantics {
                        contentDescription = month.description
                        if (!month.isFuture) {
                            role = Role.Button
                            onClick(label = "Voir ce mois") { onMonthClick(month.month); true }
                        }
                    }
                    .padding(vertical = InkToneSpacing.xs),
            ) {
                Box(Modifier.fillMaxWidth().height(YearBarAreaHeight), contentAlignment = Alignment.BottomCenter) {
                    when {
                        month.isFuture -> Unit
                        // Un mois sans lecture garde un socle : l'axe reste continu.
                        month.totalMs == 0L -> Box(
                            Modifier.size(width = YearBarWidth, height = 2.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(1.dp)),
                        )
                        else -> Box(
                            Modifier
                                .width(YearBarWidth)
                                .height((YearBarAreaHeight * (month.totalMs.toFloat() / maxMs)).coerceAtLeast(4.dp))
                                .background(
                                    if (month.isCurrent) accent else accent.copy(alpha = 0.45f),
                                    RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                                ),
                        )
                    }
                }
                Text(
                    java.time.Month.of(month.month).getDisplayName(TextStyle.NARROW_STANDALONE, Locale.FRENCH).uppercase(Locale.FRENCH),
                    style = if (month.isCurrent) MaterialTheme.typography.labelMedium.emphasized() else MaterialTheme.typography.labelMedium,
                    color = when {
                        month.isCurrent -> accent
                        month.isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(top = InkToneSpacing.xs),
                )
                // Hauteur réservée même vide : les initiales restent alignées.
                Text(
                    if (month.readDays > 0) "${month.readDays}${NARROW_NBSP}j" else " ",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private val YearBarAreaHeight = 96.dp
private val YearBarWidth = 10.dp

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
