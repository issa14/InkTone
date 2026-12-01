package com.inktone.feature.library

import com.inktone.domain.model.Genre
import com.inktone.domain.model.Publication
import com.inktone.domain.model.genres
import java.text.Collator
import java.util.Locale

/** Un genre de l'écran Genres : son nombre de livres et les livres qui l'illustrent. */
data class GenreSummary(val genre: Genre, val count: Int, val covers: List<Publication>)

data class GenresUiState(
    val isLoading: Boolean = true,
    /** Genres non vides, du plus fourni au moins fourni, hors repli [Genre.ROMANS]. */
    val genres: List<GenreSummary> = emptyList(),
    val novelCount: Int = 0,
    val noGenreCount: Int = 0,
) {
    val isEmpty: Boolean get() = genres.isEmpty() && novelCount == 0 && noGenreCount == 0
}

sealed interface GenresIntent {
    /** [genre] `null` : les livres sans genre. */
    data class OpenGenre(val genre: Genre?) : GenresIntent
}

sealed interface GenresEffect {
    data class NavigateToGenre(val value: String) : GenresEffect
}

internal const val GENRE_COVER_COUNT = 3

internal fun genresUiState(publications: List<Publication>): GenresUiState {
    val byGenre = mutableMapOf<Genre, MutableList<Publication>>()
    var noGenreCount = 0
    publications.forEach { publication ->
        val genres = publication.genres
        if (genres.isEmpty()) noGenreCount++
        genres.forEach { byGenre.getOrPut(it) { mutableListOf() } += publication }
    }
    val collator = Collator.getInstance(Locale.FRENCH)
    return GenresUiState(
        isLoading = false,
        genres = byGenre
            .filterKeys { it != Genre.ROMANS }
            .map { (genre, books) -> GenreSummary(genre, books.size, books.sortedWith(CoverOrder).take(GENRE_COVER_COUNT)) }
            .sortedWith(compareByDescending<GenreSummary> { it.count }.thenBy(collator) { it.genre.label }),
        novelCount = byGenre[Genre.ROMANS]?.size ?: 0,
        noGenreCount = noGenreCount,
    )
}

/** Livres illustrés d'abord, puis les derniers ouverts, puis les derniers importés. */
private val CoverOrder = compareBy<Publication> { it.coverUri == null }
    .thenByDescending { it.lastOpened ?: 0L }
    .thenByDescending { it.importDate }

/** Valeur de route des livres sans genre : un argument vide ne s'apparie pas. */
internal const val NO_GENRE_VALUE = "NONE"

internal const val NO_GENRE_LABEL = "Sans genre"

/** Titre de l'écran de détail pour la valeur portée par la route. */
internal fun genreLabel(value: String): String = Genre.entries.firstOrNull { it.name == value }?.label ?: NO_GENRE_LABEL
