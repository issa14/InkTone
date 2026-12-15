package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.tagKey
import com.inktone.domain.model.tagSummaries
import java.text.Collator
import java.util.Locale

/** Une étiquette de l'écran Étiquettes : son nombre de livres et les livres qui l'illustrent. */
data class TagShelf(val name: String, val count: Int, val covers: List<Publication>)

data class TagsUiState(
    val isLoading: Boolean = true,
    val tags: List<TagShelf> = emptyList(),
)

sealed interface TagsIntent {
    data class OpenTag(val name: String) : TagsIntent
}

sealed interface TagsEffect {
    data class NavigateToTag(val name: String) : TagsEffect
}

internal fun tagsUiState(publications: List<Publication>): TagsUiState {
    val byKey = mutableMapOf<String, MutableList<Publication>>()
    publications.forEach { publication ->
        publication.tags.forEach { byKey.getOrPut(tagKey(it)) { mutableListOf() } += publication }
    }
    return TagsUiState(
        isLoading = false,
        tags = tagSummaries(publications).map { summary ->
            val books = byKey[tagKey(summary.name)].orEmpty()
            TagShelf(summary.name, summary.count, books.sortedWith(CoverOrder).take(GENRE_COVER_COUNT))
        },
    )
}

/** Ordre alphabétique de la langue : des étiquettes qu'on a nommées soi-même se cherchent par leur nom. */
internal fun List<TagShelf>.sortedForDisplay(locale: Locale): List<TagShelf> {
    val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
    return sortedWith(compareBy(collator) { it.name })
}
