package com.inktone.feature.library

import androidx.annotation.StringRes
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
    return GenresUiState(
        isLoading = false,
        genres = byGenre
            .filterKeys { it != Genre.ROMANS }
            .map { (genre, books) -> GenreSummary(genre, books.size, books.sortedWith(CoverOrder).take(GENRE_COVER_COUNT)) }
            // Départage par nom dans l'écran, dans la langue de l'interface (sortedForDisplay).
            .sortedByDescending { it.count },
        novelCount = byGenre[Genre.ROMANS]?.size ?: 0,
        noGenreCount = noGenreCount,
    )
}

/** Livres illustrés d'abord, puis les derniers ouverts, puis les derniers importés. */
internal val CoverOrder = compareBy<Publication> { it.coverUri == null }
    .thenByDescending { it.lastOpened ?: 0L }
    .thenByDescending { it.importDate }

/** Valeur de route des livres sans genre : un argument vide ne s'apparie pas. */
internal const val NO_GENRE_VALUE = "NONE"

/** Titre de l'écran de détail pour la valeur portée par la route. */
@StringRes
internal fun genreLabelRes(value: String): Int = Genre.entries.firstOrNull { it.name == value }?.labelRes ?: R.string.genre_none

/** Du plus fourni au moins fourni, puis par nom dans l'ordre alphabétique de la langue. */
internal fun List<GenreSummary>.sortedForDisplay(names: GenreNames, locale: Locale): List<GenreSummary> {
    val collator = Collator.getInstance(locale)
    return sortedWith(compareByDescending<GenreSummary> { it.count }.thenBy(collator) { names.nameOf(it.genre) })
}
