package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesStatus

/**
 * Une série de la grille : le regroupement du domaine, sa progression de
 * lecture ([SeriesProgress], calcul partagé avec le détail) et les livres
 * qui illustrent sa pile de couvertures.
 */
data class SeriesSummary(
    val key: String,
    val displayName: String,
    val mainAuthor: String?,
    val bookCount: Int,
    val volumeCount: Int,
    val status: SeriesStatus,
    val progress: SeriesProgress,
    /** Dernière lecture d'un de ses livres (état de reprise), null si jamais lue. */
    val lastReadAt: Long?,
    /** Tome ciblé en premier, puis les tomes suivants — 3 au plus. */
    val covers: List<Publication>,
) {
    val isSuspicious: Boolean get() = status == SeriesStatus.SUSPICIOUS
    val isSingleVolume: Boolean get() = volumeCount == 1
}

/**
 * Tri de la grille : A–Z (défaut), les sagas les plus fournies d'abord, ou
 * les plus récemment lues d'abord (les jamais lues ensuite, en A–Z).
 */
enum class SeriesSortMode { ALPHABETICAL, MOST_VOLUMES, RECENTLY_READ }

/** Filtre de statut de la grille, à choix unique : un statut de saga ou toutes. */
enum class SeriesStatusFilter(val status: SeriesSagaStatus?) {
    ALL(null),
    IN_PROGRESS(SeriesSagaStatus.EN_COURS),
    NOT_STARTED(SeriesSagaStatus.A_DEMARRER),
    FINISHED(SeriesSagaStatus.TERMINEE),
}

data class SeriesUiState(
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val sortMode: SeriesSortMode = SeriesSortMode.ALPHABETICAL,
    val statusFilter: SeriesStatusFilter = SeriesStatusFilter.ALL,
    /** Nombre de séries par filtre de statut, sur toutes les séries (comptes des pilules). */
    val statusCounts: Map<SeriesStatusFilter, Int> = emptyMap(),
    /** Séries de toute la bibliothèque, avant recherche/tri — IGNORED exclu. */
    val summaries: List<SeriesSummary> = emptyList(),
    val grid: List<SeriesSummary> = emptyList(),
    val singleVolume: List<SeriesSummary> = emptyList(),
    val toVerify: List<SeriesSummary> = emptyList(),
) {
    /** Aucune série dans la bibliothèque : état vide de l'écran, sans contrôles. */
    val isEmpty: Boolean get() = summaries.isEmpty()

    /** Des séries existent mais la recherche ou le filtre n'en garde aucune : les contrôles restent. */
    val isFilteredEmpty: Boolean get() = !isEmpty && grid.isEmpty() && singleVolume.isEmpty() && toVerify.isEmpty()

    fun withDerivedFields(): SeriesUiState {
        val collator = frenchCollator()
        val tokens = searchWords(searchQuery)
        val matches: (SeriesSummary) -> Boolean = { summary ->
            val searchable = sequenceOf(summary.displayName) + listOfNotNull(summary.mainAuthor).asSequence()
            val words = searchable.flatMap { searchWords(it).asSequence() }.toList()
            tokens.isEmpty() || tokens.all { token -> words.any { it.startsWith(token) } }
        }
        val filtered = summaries.filter { summary ->
            matches(summary) && (statusFilter.status == null || summary.progress.status == statusFilter.status)
        }
        val byName: Comparator<SeriesSummary> = compareBy(collator) { summary -> summary.displayName }
        val bySortMode: Comparator<SeriesSummary> = when (sortMode) {
            SeriesSortMode.ALPHABETICAL -> byName
            SeriesSortMode.MOST_VOLUMES -> compareByDescending<SeriesSummary> { it.volumeCount }.then(byName)
            SeriesSortMode.RECENTLY_READ ->
                compareBy<SeriesSummary, Long?>(nullsLast(reverseOrder())) { it.lastReadAt }.then(byName)
        }
        val countsByStatus = summaries.groupingBy { it.progress.status }.eachCount()
        return copy(
            statusCounts = SeriesStatusFilter.entries.associateWith { filter ->
                filter.status?.let { countsByStatus[it] ?: 0 } ?: summaries.size
            },
            grid = filtered.filter { !it.isSuspicious && !it.isSingleVolume }.sortedWith(bySortMode),
            singleVolume = filtered.filter { !it.isSuspicious && it.isSingleVolume }.sortedWith(byName),
            toVerify = filtered.filter { it.isSuspicious }.sortedWith(byName),
        )
    }
}

sealed interface SeriesIntent {
    data class SetSearchQuery(val query: String) : SeriesIntent
    data class SetSortMode(val mode: SeriesSortMode) : SeriesIntent
    data class SetStatusFilter(val filter: SeriesStatusFilter) : SeriesIntent
    data class OpenSeries(val key: String) : SeriesIntent
}

sealed interface SeriesEffect {
    data class NavigateToSeries(val key: String) : SeriesEffect
}

/** Livres illustrant la pile : le tome ciblé en premier, puis l'ordre des tomes. */
internal fun SeriesSummary.coverStack(books: List<Publication>): List<Publication> {
    val ordered = books.sortedWith(
        Comparator.comparing<Publication, Float?>({ it.seriesEffectiveIndex }, nullsLast())
            .thenComparing { it.title },
    )
    val targetedId = progress.targetedPublicationId
    val targetFirst = if (targetedId == null) ordered else ordered.sortedByDescending { it.id == targetedId }
    return targetFirst.take(3)
}

/**
 * Séries de toute la bibliothèque, quel que soit le filtre de Livres :
 * regroupées par clé canonique, illustrées par leurs couvertures et
 * dotées de leur progression (même règles que le détail d'une série).
 */
internal fun seriesSummaries(publications: List<Publication>, readingStates: List<ReadingState>): List<SeriesSummary> {
    val startedIds = startedPublicationIds(readingStates)
    val lastReadById = readingStates.associate { it.publicationId to it.lastReadAt }
    val byKey = publications
        .mapNotNull { publication -> SeriesGrouping.keyOf(publication)?.let { it to publication } }
        .groupBy({ it.first }, { it.second })
    return SeriesGrouping.group(publications)
        .filter { it.status != SeriesStatus.IGNORED }
        .map { group ->
            val books = byKey[group.key].orEmpty()
            SeriesSummary(
                key = group.key,
                displayName = group.displayName,
                mainAuthor = group.mainAuthor,
                bookCount = group.bookCount,
                volumeCount = group.volumeCount,
                status = group.status,
                progress = seriesProgress(books, startedIds),
                lastReadAt = books.mapNotNull { lastReadById[it.id] }.maxOrNull(),
                covers = emptyList(),
            ).let { it.copy(covers = it.coverStack(books)) }
        }
}
