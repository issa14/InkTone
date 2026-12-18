package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat

/**
 * Lot 2a.4 — `feature:library` n'a pas le plugin kotlinx.serialization
 * (seuls `app`/`data` l'ont) : `LibraryDetailRoute` (`app/Routes.kt`)
 * porte donc la catégorie en `String` brute, traduite en
 * [LibraryDetailCategory] côté `InkToneNavHost` — même principe que
 * `ReaderRoute` qui n'expose que des primitifs à travers la frontière
 * app/domaine (Blueprint §12.4).
 */
enum class LibraryDetailCategory { SERIES, GENRE, TAG }

/**
 * Écran de détail Séries/Genres (UX §Menu déroulant du titre, écran de
 * détail partagé) — un seul écran réutilisable pour les deux cas.
 * Toujours en vue Liste (décision de la cible, pas de bascule de
 * disposition ici) — `filterAndSort` est partagé avec [LibraryUiState].
 */
data class LibraryDetailUiState(
    val category: LibraryDetailCategory? = null,
    val value: String = "",
    val publications: List<Publication> = emptyList(),
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    /** Barre de recherche ouverte — même raison que [LibraryUiState.isSearchActive]. */
    val isSearchActive: Boolean = false,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.RECENTLY_ADDED,
    val selectedFormats: Set<PublicationFormat> = emptySet(),
    val progressMap: Map<String, Int> = emptyMap(),
    /** Livres ayant un état de reprise — sert au calcul de [SeriesProgress] hors Main. */
    val startedIds: Set<String> = emptySet(),
    /** Champ dérivé, recalculé à chaque émission (comme [LibraryUiState.displayedPublications]). */
    val displayedPublications: List<Publication> = emptyList(),
    /**
     * Nom affiché de la série, choisi par la même règle déterministe que l'écran Séries
     * ([com.inktone.domain.model.SeriesGrouping]) : la route transporte la clé, jamais ce libellé.
     */
    val seriesDisplayName: String? = null,
    /** Auteur principal de la série (même règle que la grille Séries), pour l'en-tête. */
    val seriesMainAuthor: String? = null,
    /** Progression de la série (statut, tome ciblé, compteur, trous) — catégorie SERIES uniquement. */
    val seriesProgress: SeriesProgress? = null,
    /**
     * Lignes éditoriales du détail d'une série, hors recherche et sélection :
     * tomes avec repère, intercalaires des tomes manquants, sans numéro regroupés
     * en fin. Vide = liste plate habituelle.
     */
    val seriesRows: List<SeriesDetailRow> = emptyList(),
    /**
     * Livres sélectionnés ; non vide = mode sélection. Toujours parmi [displayedPublications] :
     * un livre qui quitte l'affichage (filtre, recherche, suppression) quitte la sélection.
     */
    val selectedIds: Set<String> = emptySet(),
    /** Feuille des étiquettes ouverte, sur un livre ou sur la sélection ; `null` = fermée. */
    val tagEditor: TagEditorState? = null,
    /** Feuille des genres (catégorie GENRE seulement), sur un livre ou sur la sélection ; `null` = fermée. */
    val genreEditor: GenreEditorState? = null,
    /** Catégorie TAG : toutes les étiquettes de la bibliothèque, pour annoncer une fusion au renommage. */
    val libraryTags: List<String> = emptyList(),
) {
    val isSelecting: Boolean get() = selectedIds.isNotEmpty()

    /** Livres sélectionnés, dans l'ordre de l'affichage. */
    val selectedPublications: List<Publication> get() = displayedPublications.filter { it.id in selectedIds }

    /** Recalcule l'affichage et émonde la sélection de tout livre qui n'y figure plus. */
    fun withDerivedFields(genreNames: GenreNames): LibraryDetailUiState {
        val displayed = publications.filterAndSort(searchQuery, selectedFormats, sortOrder, genreNames)
        val selected = if (selectedIds.isEmpty()) selectedIds else selectedIds.intersect(displayed.mapTo(HashSet()) { it.id })
        val group = if (category == LibraryDetailCategory.SERIES) {
            com.inktone.domain.model.SeriesGrouping.group(publications).firstOrNull()
        } else {
            null
        }
        val progress = if (category == LibraryDetailCategory.SERIES) seriesProgress(publications, startedIds) else null
        // Le détail d'une série n'a ni tri ni filtre de format : seules la recherche
        // et la sélection ramènent une liste plate.
        val browsing = category == LibraryDetailCategory.SERIES && searchQuery.isBlank() && selectedIds.isEmpty()
        return copy(
            displayedPublications = displayed,
            selectedIds = selected,
            seriesDisplayName = group?.displayName,
            seriesMainAuthor = group?.mainAuthor,
            seriesProgress = progress,
            seriesRows = if (browsing) buildSeriesDetailRows(displayed, progress?.missingIndexes.orEmpty()) else emptyList(),
        )
    }
}

/** Ligne du détail d'une série, hors recherche et sélection. */
sealed interface SeriesDetailRow {
    /** Un tome. Le numéro n'est pas répété à l'écran : les titres le portent déjà. */
    data class Volume(val id: String) : SeriesDetailRow

    /** Intercalaire discret : les tomes [from] à [to] (inclus) ne sont pas dans la bibliothèque. */
    data class MissingTomes(val from: Int, val to: Int) : SeriesDetailRow

    /** Séparateur calme avant les tomes sans numéro. */
    data object UnnumberedHeader : SeriesDetailRow
}

/**
 * Lignes du détail dans l'ordre de lecture : les tomes numérotés, un
 * intercalaire par plage de [missingIndexes] consécutifs (calculés par
 * [seriesProgress]) placé avant le premier tome qui la suit, puis les tomes
 * sans numéro sous un séparateur. [displayed] est trié par tome.
 */
internal fun buildSeriesDetailRows(
    displayed: List<Publication>,
    missingIndexes: List<Float>,
): List<SeriesDetailRow> = buildList {
    val pending = ArrayDeque(missingRanges(missingIndexes.map { it.toInt() }))
    for (publication in displayed) {
        val index = publication.seriesEffectiveIndex ?: continue
        while (pending.isNotEmpty() && pending.first().first < index) {
            val range = pending.removeFirst()
            add(SeriesDetailRow.MissingTomes(range.first, range.last))
        }
        add(SeriesDetailRow.Volume(publication.id))
    }
    val unnumbered = displayed.filter { it.seriesEffectiveIndex == null }
    if (unnumbered.isNotEmpty()) {
        add(SeriesDetailRow.UnnumberedHeader)
        unnumbered.forEach { add(SeriesDetailRow.Volume(it.id)) }
    }
}

/** [1, 2, 4] -> [1..2, 4..4]. [sorted] est croissant, sans doublon. */
private fun missingRanges(sorted: List<Int>): List<IntRange> = buildList {
    var start = sorted.firstOrNull() ?: return@buildList
    var end = start
    for (value in sorted.drop(1)) {
        if (value == end + 1) {
            end = value
        } else {
            add(start..end)
            start = value
            end = value
        }
    }
    add(start..end)
}

sealed interface LibraryDetailIntent {
    data class Load(val category: LibraryDetailCategory, val value: String) : LibraryDetailIntent
    data class OpenPublication(val publicationId: String) : LibraryDetailIntent
    data class ToggleFavorite(val publicationId: String, val isFavorite: Boolean) : LibraryDetailIntent
    data class TogglePin(val publicationId: String, val isPinned: Boolean) : LibraryDetailIntent
    data class DeletePublication(val publicationId: String) : LibraryDetailIntent
    data class SetReadingStatus(val publicationId: String, val isRead: Boolean) : LibraryDetailIntent
    data class SetSearchQuery(val query: String) : LibraryDetailIntent

    /** Ouvre la barre de recherche ; la fermer efface aussi la requête. */
    data class SetSearchActive(val active: Boolean) : LibraryDetailIntent
    data class SetSortOrder(val order: LibrarySortOrder) : LibraryDetailIntent
    data class ToggleFileFormat(val format: PublicationFormat) : LibraryDetailIntent
    data object ClearFileFormats : LibraryDetailIntent
    data class ToggleSelection(val publicationId: String) : LibraryDetailIntent
    data object ToggleSelectAll : LibraryDetailIntent
    data object ClearSelection : LibraryDetailIntent
    data object ToggleSelectionFavorite : LibraryDetailIntent
    data object ToggleSelectionPin : LibraryDetailIntent
    data object DeleteSelection : LibraryDetailIntent
    data object ToggleSelectionRead : LibraryDetailIntent
    data class OpenTagEditor(val publicationId: String) : LibraryDetailIntent
    data object OpenSelectionTagEditor : LibraryDetailIntent
    data object CloseTagEditor : LibraryDetailIntent
    data class SetTag(val name: String, val tagged: Boolean) : LibraryDetailIntent
    data class OpenGenreEditor(val publicationId: String) : LibraryDetailIntent
    data object OpenSelectionGenreEditor : LibraryDetailIntent
    data object CloseGenreEditor : LibraryDetailIntent
    data class SetGenre(val genre: com.inktone.domain.model.Genre, val chosen: Boolean) : LibraryDetailIntent
    data object RestoreDeducedGenres : LibraryDetailIntent

    /** Étiquette affichée (catégorie TAG) : la renommer, ou la fusionner avec une existante. */
    data class RenameTag(val newName: String) : LibraryDetailIntent
    /** Étiquette affichée (catégorie TAG) : la retirer de tous ses livres ; l'écran se referme. */
    data object DeleteTag : LibraryDetailIntent
}

sealed interface LibraryDetailEffect {
    data class NavigateToReader(val publicationId: String) : LibraryDetailEffect
}
