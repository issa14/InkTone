package com.inktone.feature.settings

import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.ReservedInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.inktone.core.designsystem.InkToneSectionHeader
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneEntryDivider
import com.inktone.core.designsystem.InkToneEntryRow
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.ui.UiText
import com.inktone.core.ui.durationText
import com.inktone.core.ui.relativeTimeText
import com.inktone.domain.model.LibraryCounts
import com.inktone.core.ui.resolve
import java.time.ZoneId

/**
 * Onglet Plus (Lot Navigation basse, tâche C.2) : Statistiques en carte large, puis
 * Synchronisation, Catalogues et Réglages en rangées d'une même carte. Pas de titre :
 * l'onglet actif le dit déjà, comme pour Lecture. Seul chemin vers ces écrans.
 */
@Composable
fun PlusScreen(
    onOpenStatistics: () -> Unit,
    onOpenJournal: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenCatalogs: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit = {},
    onOpenVocabulary: () -> Unit = {},
    viewModel: PlusViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { innerPadding ->
        if (state.isLoading) return@Scaffold
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(ReservedInsets.statusBars)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.lg)
                .padding(top = InkToneSpacing.xs, bottom = InkToneSpacing.sm)
                // Dans le défilement : la dernière carte remonte au-dessus de la barre d'onglets.
                .padding(bottom = LocalBottomBarInset.current),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
        ) {
            // Une seule forme pour les entrées : des rangées à chevron, rangées en trois groupes
            // titrés. Les statistiques comme le reste : une carte pleine de chiffres ne disait
            // pas qu'elle menait ailleurs.
            EntryGroup(stringResource(R.string.plus_reading)) {
                InkToneEntryRow(
                    AppSymbol.Stats,
                    stringResource(R.string.plus_statistics),
                    state.stats?.let { monthTotalText(it).resolve() } ?: "…",
                    onOpenStatistics,
                )
                InkToneEntryDivider()
                InkToneEntryRow(
                    AppSymbol.Calendar,
                    stringResource(R.string.plus_reading_calendar),
                    state.stats?.let { readDaysText(it).resolve() } ?: "…",
                    onOpenJournal,
                )
                InkToneEntryDivider()
                InkToneEntryRow(AppSymbol.Article, stringResource(R.string.plus_vocabulary), vocabularyText(state.wordsToReview).resolve(), onOpenVocabulary)
            }
            EntryGroup(stringResource(R.string.plus_library)) {
                InkToneEntryRow(
                    AppSymbol.Books,
                    stringResource(R.string.plus_my_books),
                    state.library?.let { libraryText(it).resolve() } ?: "…",
                    onOpenLibrary,
                )
                InkToneEntryDivider()
                InkToneEntryRow(AppSymbol.TravelExplore, stringResource(R.string.plus_online_catalogs), catalogText(state.catalogCount).resolve(), onOpenCatalogs)
                InkToneEntryDivider()
                InkToneEntryRow(AppSymbol.Sync, stringResource(R.string.plus_sync), state.sync.label(), onOpenSync)
            }
            EntryGroup(stringResource(R.string.plus_app)) {
                InkToneEntryRow(AppSymbol.Settings, stringResource(R.string.plus_settings), stringResource(R.string.plus_settings_summary), onOpenSettings)
                InkToneEntryDivider()
                InkToneEntryRow(AppSymbol.Info, stringResource(R.string.plus_about), stringResource(R.string.plus_about_summary), onOpenAbout)
            }
        }
    }
}

/** « 51 h 05 en novembre ». */
private fun monthTotalText(stats: PlusStats): UiText =
    UiText(R.string.plus_month_total, durationText(stats.monthTotalMinutes), monthNameText(stats))

/** « 12 jours lus en novembre », « Aucun jour lu en novembre ». */
private fun readDaysText(stats: PlusStats): UiText = when (stats.monthReadDays) {
    0 -> UiText(R.string.plus_no_read_day, monthNameText(stats))
    else -> UiText.Plural(R.plurals.plus_read_days, stats.monthReadDays, listOf(stats.monthReadDays, monthNameText(stats)))
}

/** Nom du mois dans une phrase : « novembre » ; “November”. */
private fun monthNameText(stats: PlusStats): UiText =
    UiText.Date(stats.month.atDay(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), "MMMM")

/** Groupe d'entrées : un titre de section, puis ses rangées sous un même cadre. */
@Composable
private fun EntryGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        InkToneSectionHeader(title)
        InkToneCard(modifier = Modifier.fillMaxWidth()) {
            Column(content = content)
        }
    }
}

@Composable
private fun PlusSyncStatus.label(): String = when (this) {
    PlusSyncStatus.NotConfigured -> stringResource(R.string.plus_sync_not_configured)
    PlusSyncStatus.NeverSynced -> stringResource(R.string.plus_sync_never)
    PlusSyncStatus.Failed -> stringResource(R.string.plus_sync_failed)
    is PlusSyncStatus.Synced -> relativeTimeText(at).resolve().replaceFirstChar { it.uppercase() }
}

/** « 248 livres, 31 terminés », « 3 livres », « Aucun livre ». */
private fun libraryText(counts: LibraryCounts): UiText {
    if (counts.total == 0) return UiText(R.string.plus_no_book)
    val books = UiText.Plural(R.plurals.plus_books, counts.total)
    return if (counts.finished == 0) {
        books
    } else {
        UiText.Plural(R.plurals.plus_books_finished, counts.finished, listOf(books, counts.finished))
    }
}

private fun vocabularyText(toReview: Int): UiText = when (toReview) {
    0 -> UiText(R.string.plus_vocabulary_summary)
    else -> UiText.Plural(R.plurals.plus_vocabulary_to_review, toReview)
}

private fun catalogText(count: Int): UiText = when (count) {
    0 -> UiText(R.string.plus_no_catalog)
    else -> UiText.Plural(R.plurals.plus_catalogs, count)
}
