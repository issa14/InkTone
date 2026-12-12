package com.inktone.feature.library

import com.inktone.core.ui.UiText
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.LibraryCounts
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.genres
import com.inktone.domain.service.ImportProgress
import com.inktone.domain.service.ImportResultEntry
import com.inktone.domain.service.SyncOperationResult
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/**
 * Tache 9bis.4 — tri et recherche titre/auteur en derive du `publications`
 * deja filtre par `PublicationRepository.observeFiltered` (Tache 6.5),
 * pas une nouvelle requete Room : la recherche **dans la bibliotheque**
 * (titre/auteur) est plus simple que la recherche plein texte **dans un
 * livre** (`SearchService`/FTS, Phase 7) - ne pas reutiliser FTS pour un
 * filtrage de titres qui n'en a pas besoin, ne pas confondre les deux.
 *
 * `selectedFormats` (Lot 2a.1) suit le meme principe : filtre client-cote,
 * pas une nouvelle requete. Ensemble vide = aucun filtre (« Tous »),
 * cohabite avec `activeFilter`/`filterValue` qui restent le filtre
 * serveur (statut, serie, genre, auteur).
 */
data class LibraryUiState(
    val publications: List<Publication> = emptyList(),
    val isLoading: Boolean = true,
    val activeFilter: FilterMode = FilterMode.ALL,
    val filterValue: String? = null,
    val searchQuery: String = "",
    /**
     * Barre de recherche ouverte. Dans l'état de l'écran, pas dans un
     * `remember` du composable : la requête vit ici et survit à la
     * navigation et à la rotation, la barre devait donc survivre avec elle.
     * Avant, au retour du Lecteur, la barre redevenait « Bibliothèque » alors
     * que la grille restait filtrée sur la requête, sans rien qui l'indique.
     */
    val isSearchActive: Boolean = false,
    val sortOrder: LibrarySortOrder = LibrarySortOrder.RECENTLY_ADDED,
    val layoutMode: LibraryLayoutMode = LibraryLayoutMode.GRID_DETAILED,
    val selectedFormats: Set<PublicationFormat> = emptySet(),
    // Tache 6.8 — cache par defaut (total == 0 && !hasQueuedChunks).
    val importProgress: ImportProgress = ImportProgress(),
    val errorMessage: UiText? = null,
    val progressMap: Map<String, Int> = emptyMap(),
    /** Livres entamés, que leur progression soit connue ou non ([startedPublicationIds]). */
    val startedPublicationIds: Set<String> = emptySet(),
    // Lot 5 — résultats d'import consultables après la fin du worker
    val importResults: List<ImportResultEntry> = emptyList(),
    val showImportDetails: Boolean = false,
    val importSessionId: String? = null,
    // AUDIT_REACTIVITE_UX §3.5 — ces dérivations étaient des `get()`
    // rejouées à CHAQUE recomposition de LibraryScreen (dont à chaque frappe,
    // sans debounce). Elles sont désormais des champs calculés UNE FOIS par
    // émission dans LibraryViewModel (voir `withDerivedFields`), à l'image de
    // `computeProgressMap` déjà déplacé sur `defaultDispatcher`.
    /**
     * Séries de TOUTE la bibliothèque, quel que soit le filtre, regroupées par clé canonique
     * ([com.inktone.domain.model.SeriesGrouping]) : variantes d'orthographe réunies, compteurs
     * de livres et de tomes, statut ([com.inktone.domain.model.SeriesStatus]).
     */
    val seriesGroups: List<com.inktone.domain.model.SeriesGroup> = emptyList(),
    /** Comptes des filtres sur toute la bibliothèque ; `null` avant le premier chargement. */
    val filterCounts: LibraryCounts? = null,
    val displayedPublications: List<Publication> = emptyList(),
    /**
     * Livres sélectionnés ; non vide = mode sélection. Toujours parmi [displayedPublications] :
     * un livre qui quitte l'affichage (filtre, recherche, suppression) quitte la sélection.
     */
    val selectedIds: Set<String> = emptySet(),
) {
    val isSelecting: Boolean get() = selectedIds.isNotEmpty()

    /** Livres sélectionnés, dans l'ordre de l'affichage. */
    val selectedPublications: List<Publication> get() = displayedPublications.filter { it.id in selectedIds }
}

/**
 * Lot 2a.4 — factorisé pour être partagé avec `LibraryDetailUiState`
 * (écran de détail Séries/Genres), même filtre recherche/format/tri que
 * la Bibliothèque, pas de logique dupliquée.
 */
internal fun List<Publication>.filterAndSort(
    searchQuery: String,
    selectedFormats: Set<PublicationFormat>,
    sortOrder: LibrarySortOrder,
    genreNames: GenreNames,
): List<Publication> {
    // Insensible aux accents comme à la casse : « eleve » trouve « Élève », « emile » trouve « Émile Zola ».
    val tokens = searchWords(searchQuery)
    val ranks: Map<String, Int>? = if (tokens.isEmpty()) {
        null
    } else {
        buildMap { for (publication in this@filterAndSort) publication.searchRank(tokens, genreNames)?.let { put(publication.id, it) } }
    }
    val searched = if (ranks == null) this else filter { it.id in ranks }
    val filtered = if (selectedFormats.isEmpty()) {
        searched
    } else {
        searched.filter { it.format in selectedFormats }
    }
    val sorted = when (sortOrder) {
        // §3.5 — clés de tri précalculées : la clé est calculée une fois par
        // élément (O(n)), puis le tri compare la clé déjà en cache.
        //
        // Ordre alphabétique français (collation), plus l'ordre binaire des
        // caractères : celui-ci rangeait « Émile » et « À rebours » après
        // « Zola », toute lettre accentuée venant après le z.
        LibrarySortOrder.TITLE -> {
            val collator = frenchCollator()
            filtered
                .map { it to collator.getCollationKey(it.title) }
                .sortedBy { it.second }
                .map { it.first }
        }
        LibrarySortOrder.AUTHOR -> {
            val collator = frenchCollator()
            filtered
                .map { it to it.authors.firstOrNull()?.let(collator::getCollationKey) }
                .sortedWith(compareBy(nullsLast()) { it.second })
                .map { it.first }
        }
        LibrarySortOrder.RECENTLY_ADDED -> filtered.sortedByDescending { it.importDate }
        LibrarySortOrder.RECENTLY_OPENED -> filtered.sortedByDescending { it.lastOpened ?: 0L }
        // Ordre des tomes : les livres sans numéro finissent par titre, jamais en tête.
        LibrarySortOrder.VOLUME -> {
            val collator = frenchCollator()
            filtered
                .map { it to it.seriesEffectiveIndex }
                .sortedWith(
                    compareBy<Pair<Publication, Float?>, Float?>(nullsLast()) { it.second }
                        .thenBy(collator) { it.first.title },
                )
                .map { it.first }
        }
    }
    // Lot 2b.1 — les livres épinglés remontent en tête, quel que soit le
    // tri actif. sortedByDescending est stable : l'ordre issu du tri
    // ci-dessus est conservé au sein de chaque groupe (épinglé/non).
    // Exception : l'ordre des tomes reste strict, sinon un livre épinglé
    // casserait la lecture d'une série.
    val pinnedFirst = if (sortOrder == LibrarySortOrder.VOLUME) sorted else sorted.sortedByDescending { it.isPinned }
    // En recherche, la pertinence prime ; le tri choisi et l'épinglage départagent chaque rang.
    return if (ranks == null) pinnedFirst else pinnedFirst.sortedBy { ranks.getValue(it.id) }
}

/**
 * AUDIT_REACTIVITE_UX §3.5 — calcule les dérivations de [LibraryUiState]
 * une fois, à partir des champs de base (publications + filtre/tri/recherche).
 * Appelée dans LibraryViewModel à chaque émission où ces champs changent (et
 * après le debounce de la recherche), jamais dans la composition.
 */
internal fun LibraryUiState.withDerivedFields(genreNames: GenreNames): LibraryUiState {
    val displayed = publications.filterAndSort(searchQuery, selectedFormats, sortOrder, genreNames)
    val selected = if (selectedIds.isEmpty()) selectedIds else selectedIds.intersect(displayed.mapTo(HashSet()) { it.id })
    return copy(displayedPublications = displayed, selectedIds = selected)
}

/**
 * Regroupe les séries de toute la bibliothèque. Ce sont les publications complètes qui entrent :
 * la clé canonique et le nom affiché ne dépendent pas du filtre en cours.
 */
internal fun LibraryUiState.withSeries(allPublications: List<Publication>): LibraryUiState {
    val collator = frenchCollator()
    return copy(
        seriesGroups = com.inktone.domain.model.SeriesGrouping.group(allPublications)
            .sortedWith(compareBy(collator) { it.displayName }),
    )
}

/**
 * Collation française : lettres accentuées à leur place alphabétique, casse
 * ignorée (force SECONDARY — l'accent ne départage que deux mots identiques
 * par ailleurs). Une instance par appel : `Collator` n'est pas garanti
 * thread-safe, et ces dérivations tournent sur le dispatcher de calcul.
 */
internal fun frenchCollator(): Collator =
    Collator.getInstance(Locale.FRENCH).apply { strength = Collator.SECONDARY }

private val HTML_TAG = Regex("<[^>]*>")

/**
 * Rang de [this] pour [tokens], ou null s'il ne correspond pas : 0 si tous les mots cherchés
 * figurent dans le titre, la série ou les auteurs, 1 s'il faut aussi les étiquettes du
 * fichier, les genres, l'éditeur ou la description (décision de l'auteur, audit UX) —
 * jamais le texte des livres, réservé à la recherche plein texte. Les balises de la
 * description ne sont pas cherchées.
 *
 * Chaque mot cherché doit commencer un mot : « logical » ne trouve pas « Psychological ».
 */
private fun Publication.searchRank(tokens: List<String>, genreNames: GenreNames): Int? {
    val primary = wordsOf(sequenceOf(title, seriesName) + authors.asSequence())
    if (tokens.allStartWords(primary)) return 0
    val secondary = wordsOf(
        sequenceOf(publisher, description?.replace(HTML_TAG, " ")) + subjects.asSequence() +
            sequence { genres.forEach { yield(genreNames.nameOf(it)) } },
    )
    return if (tokens.allStartWords(primary + secondary)) 1 else null
}

private fun List<String>.allStartWords(words: List<String>): Boolean = all { token -> words.any { it.startsWith(token) } }

private fun wordsOf(texts: Sequence<String?>): List<String> = texts.filterNotNull().flatMap { searchWords(it) }.toList()

/** Mots de [text] sous leur forme de comparaison ; l'apostrophe et le trait d'union les séparent. */
internal fun searchWords(text: String): List<String> = text.foldedForSearch().split(WORD_SEPARATORS).filter { it.isNotEmpty() }

private val WORD_SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

/** Forme de comparaison pour la recherche : minuscules, sans accents. */
private val combiningMarks = Regex("\\p{Mn}+")

internal fun String.foldedForSearch(): String =
    combiningMarks.replace(Normalizer.normalize(trim(), Normalizer.Form.NFD), "").lowercase(Locale.FRENCH)

/** Lot 2a.1 — « Récents » et « Récemment lus » fusionnés en RECENTLY_OPENED (decision actee, un seul `lastOpened` dans le domaine). */
enum class LibrarySortOrder { RECENTLY_ADDED, TITLE, AUTHOR, RECENTLY_OPENED, VOLUME }

/** Lot 2a.1 — 2 dispositions, pas 3 : GRID (couverture + titre) retiree, decision finale UX (grille couvertures seules). */
/**
 * Dispositions de la Bibliothèque. Persistée en TEXTE dans
 * `UserPreferences.libraryLayoutMode` et relue via
 * `runCatching { valueOf(...) }` — ajouter une entrée ici ne demande donc
 * aucune migration Room (la colonne n'est pas contrainte), et une valeur
 * inconnue retombe proprement sur le défaut.
 *
 * [GRID_DETAILED] est le défaut des NOUVELLES installations : un mur de
 * jaquettes seules ne dit ni le titre ni l'auteur, illisibles à 120 dp dès
 * que l'illustration est chargée ou générique. [GRID_COVERS] reste offert
 * tel quel — c'est un choix esthétique légitime, pas un défaut à corriger.
 */
enum class LibraryLayoutMode { LIST, GRID_COVERS, GRID_DETAILED }

sealed interface LibraryIntent {
    data class OpenPublication(val publicationId: String, val autoStartTts: Boolean = false) : LibraryIntent

    data class ToggleFavorite(val publicationId: String, val isFavorite: Boolean) : LibraryIntent
    data class TogglePin(val publicationId: String, val isPinned: Boolean) : LibraryIntent
    data class ChangeLanguage(val publicationId: String, val language: ContentLanguage) : LibraryIntent
    data class DeletePublication(val publicationId: String) : LibraryIntent
    data class SetReadingStatus(val publicationId: String, val isRead: Boolean) : LibraryIntent
    data class ChangeFilter(val filter: FilterMode, val value: String? = null) : LibraryIntent
    data class SetSearchQuery(val query: String) : LibraryIntent

    /** Ouvre la barre de recherche ; la fermer efface aussi la requête. */
    data class SetSearchActive(val active: Boolean) : LibraryIntent
    data class SetSortOrder(val order: LibrarySortOrder) : LibraryIntent
    data class SetLayoutMode(val mode: LibraryLayoutMode) : LibraryIntent
    data class ToggleFileFormat(val format: PublicationFormat) : LibraryIntent
    data object ClearFileFormats : LibraryIntent
    data object Refresh : LibraryIntent
    data object DismissError : LibraryIntent
    data object DismissImportResults : LibraryIntent
    data object OpenImportDetails : LibraryIntent
    // Lot 19 — actions du menu 3-points
    data object OpenRandomBook : LibraryIntent
    data object SyncNow : LibraryIntent

    // Sélection multiple : l'appui long y entre, chaque action en sort.
    data class ToggleSelection(val publicationId: String) : LibraryIntent
    /** Sélectionne tous les livres affichés, ou les désélectionne s'ils le sont déjà tous. */
    data object ToggleSelectAll : LibraryIntent
    data object ClearSelection : LibraryIntent
    /** Favoris pour tous, sauf s'ils le sont déjà tous : alors aucun. */
    data object ToggleSelectionFavorite : LibraryIntent
    /** Épinglés pour tous, sauf s'ils le sont déjà tous : alors aucun. */
    data object ToggleSelectionPin : LibraryIntent
    data object DeleteSelection : LibraryIntent
    data object ToggleSelectionRead : LibraryIntent
}

/**
 * Effets ponctuels (Blueprint §4.4 : canal dédié, jamais mélangé à
 * l'état) — consommé par `InkToneNavHost` (Tâche 9bis.2) via
 * `onNavigateToReader`, qui traduit `publicationId` en `ReaderRoute`.
 */
sealed interface LibraryEffect {
    data class NavigateToReader(val publicationId: String, val autoStartTts: Boolean = false) : LibraryEffect
    // Lot 19 — « Synchroniser avec le cloud » non configuré : bascule
    // vers l'écran de configuration, jamais un bouton désactivé.
    data object NavigateToSync : LibraryEffect
    // Retours des actions du menu 3-points : un retour utilisateur, jamais un no-op muet.
    data object RandomBookUnavailable : LibraryEffect
    /** La synchronisation manuelle démarre : l'écran l'affiche jusqu'à [SyncCompleted] (audit UX B15). */
    data object SyncStarted : LibraryEffect
    data class SyncCompleted(val result: SyncOperationResult) : LibraryEffect
}
