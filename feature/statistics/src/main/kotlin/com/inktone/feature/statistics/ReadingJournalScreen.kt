package com.inktone.feature.statistics

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.ui.resolve
import com.inktone.domain.usecase.JournalBook
import java.io.File
import java.time.DayOfWeek
import java.time.format.TextStyle

/**
 * Journal de lecture : chaque jour d'une année montre les couvertures des livres lus ce
 * jour-là. Les mois défilent verticalement ; l'écran s'ouvre sur le mois demandé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingJournalScreen(
    onBack: () -> Unit,
    onBookClick: (String) -> Unit = {},
    viewModel: ReadingJournalViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_reading_calendar)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back)) }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding).fillMaxSize()) {
            when (val s = state) {
                ReadingJournalUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is ReadingJournalUiState.Ready -> {
                    JournalContent(s, viewModel::onIntent)
                    s.selectedDay?.let { day ->
                        DayPanel(
                            day = day,
                            onBookClick = { id ->
                                viewModel.onIntent(ReadingJournalIntent.DismissDay)
                                onBookClick(id)
                            },
                            onDismiss = { viewModel.onIntent(ReadingJournalIntent.DismissDay) },
                        )
                    }
                }
            }
        }
    }
}

/** Panneau d'un jour : sa date, puis les couvertures de ses livres et le temps passé ce jour-là. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPanel(day: SelectedJournalDay, onBookClick: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            day.title.resolve(),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = InkToneSpacing.xl),
        )
        Spacer(Modifier.height(InkToneSpacing.lg))
        LazyRow(
            contentPadding = PaddingValues(horizontal = InkToneSpacing.xl),
            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            items(day.books, key = { it.publicationId }) { book ->
                val duration = book.duration.resolve()
                val description = stringResource(R.string.stats_book_time, book.title, duration)
                val openLabel = stringResource(R.string.stats_open_book_details)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(PanelCoverWidth)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onBookClick(book.publicationId) }
                        .clearAndSetSemantics {
                            contentDescription = description
                            role = Role.Button
                            onClick(label = openLabel) { onBookClick(book.publicationId); true }
                        },
                ) {
                    JournalCover(
                        book.coverUri,
                        Modifier.size(PanelCoverWidth, PanelCoverHeight).clip(RoundedCornerShape(6.dp)),
                    )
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
        Spacer(Modifier.height(InkToneSpacing.xxl))
    }
}

private val PanelCoverWidth = 80.dp
private val PanelCoverHeight = 120.dp

@Composable
private fun JournalContent(state: ReadingJournalUiState.Ready, onIntent: (ReadingJournalIntent) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { onIntent(ReadingJournalIntent.PreviousYear) }) {
                AppIcon(AppSymbol.ChevronLeft, contentDescription = stringResource(R.string.journal_previous_year))
            }
            Text(
                state.year.toString(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                if (state.canGoNextYear) {
                    IconButton(onClick = { onIntent(ReadingJournalIntent.NextYear) }) {
                        AppIcon(AppSymbol.ChevronRight, contentDescription = stringResource(R.string.journal_next_year))
                    }
                }
            }
        }
        // Une liste par année : changer d'année repart du mois de focus de la nouvelle.
        key(state.year) {
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.focusMonth - 1)
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = InkToneSpacing.screenHorizontal,
                    end = InkToneSpacing.screenHorizontal,
                    bottom = LocalBottomBarInset.current + InkToneSpacing.lg,
                ),
                verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xl),
            ) {
                items(state.months, key = { it.month }) { month ->
                    JournalMonthGrid(month, onDayClick = { onIntent(ReadingJournalIntent.SelectDay(it)) })
                }
            }
        }
    }
}

@Composable
private fun JournalMonthGrid(month: JournalMonth, onDayClick: (java.time.LocalDate) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(month.title.resolve(), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().padding(top = InkToneSpacing.sm, bottom = InkToneSpacing.xs)) {
            weekdayInitials().forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        val cells = List(month.leadingBlanks) { null } + month.days
        cells.chunked(7).forEach { week ->
            // Une semaine sans livre se replie sur ses numéros : les périodes creuses se
            // resserrent, celles de lecture gardent la place des couvertures.
            val showCovers = week.any { it != null && it.books.isNotEmpty() }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                (0 until 7).forEach { i ->
                    Box(Modifier.weight(1f).padding(horizontal = 2.dp)) {
                        week.getOrNull(i)?.let { JournalDayCell(it, showCovers, onDayClick) }
                    }
                }
            }
        }
    }
}

/** Numéro du jour et, dessous, la mosaïque des couvertures. */
@Composable
private fun JournalDayCell(day: JournalDay, showCovers: Boolean, onDayClick: (java.time.LocalDate) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val description = when {
        day.isFuture -> stringResource(R.string.journal_day_upcoming, day.date.dayOfMonth)
        day.books.isEmpty() -> stringResource(R.string.journal_day_no_book, day.date.dayOfMonth)
        else -> stringResource(R.string.journal_day_books, day.date.dayOfMonth, day.books.joinToString(", ") { it.title })
    }
    val seeBooksLabel = stringResource(R.string.journal_see_day_books)
    val hasBooks = day.books.isNotEmpty()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            // Tout jour lu s'ouvre, quel que soit le nombre de livres : un seul geste à apprendre.
            .clickable(enabled = hasBooks) { onDayClick(day.date) }
            .clearAndSetSemantics {
                contentDescription = description
                if (hasBooks) {
                    role = Role.Button
                    onClick(label = seeBooksLabel) { onDayClick(day.date); true }
                }
            },
    ) {
        // Pas de flamme d'objectif : les couvertures disent déjà qu'on a lu, et l'objectif
        // a sa place dans les Statistiques et l'onglet Plus.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(DayNumberSize)
                .then(if (day.isToday) Modifier.border(1.5.dp, primary, CircleShape) else Modifier),
        ) {
            Text(
                day.date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (day.isFuture) 0.4f else 1f),
            )
        }
        if (showCovers) {
            Spacer(Modifier.height(2.dp))
            CoverMosaic(day.books)
        }
    }
}

/**
 * Rectangle de couverture (2:3) d'un jour, subdivisé en quatre quarts : le 1er livre le
 * remplit, les suivants se posent en bas à gauche, en bas à droite puis en haut à droite ;
 * au-delà de quatre, un badge « +N ».
 */
@Composable
private fun CoverMosaic(books: List<JournalBook>) {
    val shape = RoundedCornerShape(3.dp)
    // Un jour sans livre garde sa place, sans aplat : des rangées de cases grises
    // feraient lire d'abord ce qui manque.
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(2f / 3f)
            .clip(shape),
    ) {
        if (books.isEmpty()) return@BoxWithConstraints
        val quarterWidth = maxWidth / 2
        val quarterHeight = maxHeight / 2
        JournalCover(books[0].coverUri, Modifier.fillMaxSize())
        QuarterAlignments.zip(books.drop(1).take(3)).forEach { (alignment, book) ->
            JournalCover(
                book.coverUri,
                Modifier
                    .align(alignment)
                    .size(quarterWidth, quarterHeight)
                    // Liseré de la couleur du fond : une couverture posée sur une autre s'en détache.
                    .border(1.dp, MaterialTheme.colorScheme.surface),
            )
        }
        if (books.size > 4) {
            Text(
                "+${books.size - 4}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(2.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                    .padding(horizontal = 3.dp),
            )
        }
    }
}

private val QuarterAlignments = listOf(Alignment.BottomStart, Alignment.BottomEnd, Alignment.TopEnd)

/** Couverture réduite ; sans image lisible, un aplat neutre plutôt qu'une icône à cette taille. */
@Composable
private fun JournalCover(coverUri: String?, modifier: Modifier) {
    val context = LocalContext.current
    val model: Any? = remember(coverUri) {
        when {
            coverUri == null -> null
            coverUri.startsWith("content://") -> Uri.parse(coverUri)
            else -> File(coverUri).takeIf { it.exists() }
        }
    }
    val placeholder = MaterialTheme.colorScheme.surfaceVariant
    if (model == null) {
        Box(modifier.background(placeholder))
        return
    }
    AsyncImage(
        model = remember(model) { ImageRequest.Builder(context).data(model).crossfade(true).build() },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.background(placeholder),
    )
}

/** Initiales des jours, du lundi au dimanche, dans la langue de l'interface : « L M M J V S D » ; “M T W T F S S”. */
@Composable
private fun weekdayInitials(): List<String> {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) {
        DayOfWeek.entries.map { it.getDisplayName(TextStyle.NARROW_STANDALONE, locale).uppercase(locale) }
    }
}
private val DayNumberSize: Dp = 20.dp
