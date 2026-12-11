package com.inktone.feature.search

import com.inktone.domain.service.SearchResult
import com.inktone.domain.valueobject.Locator

data class SearchUiState(
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val isSearching: Boolean = false,
    /** Recherche limitée au livre ouvert dans le Lecteur. */
    val isBookScoped: Boolean = false,
    /** Titre du livre de chaque résultat, pour une recherche dans toute la bibliothèque. */
    val bookTitles: Map<String, String> = emptyMap(),
    /** Titre du sommaire où tombe chaque résultat ; absent, sa position s'affiche (chapitre N, page N). */
    val chapterTitles: Map<SearchResult, String> = emptyMap(),
    /** Avancement (0 à 1) de la reconstruction de l'index ; `null` hors reconstruction. */
    val indexRebuildProgress: Float? = null,
)

sealed interface SearchIntent {
    data class QueryChanged(val query: String) : SearchIntent
    data class NavigateToResult(val result: SearchResult) : SearchIntent
}

/** Effet ponctuel (Blueprint §4.4) — la navigation réelle est câblée par l'appelant (`MainActivity`). */
sealed interface SearchEffect {
    data class NavigateToReader(val publicationId: String, val locator: Locator) : SearchEffect
}
