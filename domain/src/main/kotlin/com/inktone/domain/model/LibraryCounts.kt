package com.inktone.domain.model

/**
 * Inventaire de la bibliothèque. Chaque compte suit la même règle que le filtre du même nom
 * (`PublicationRepository.observeFiltered`) : le nombre affiché sur un filtre est celui des
 * livres qu'il montre. Non lu = aucune position et aucune date de fin ;
 * une position fait un livre en cours ou terminé selon [isFinishedAt].
 */
data class LibraryCounts(
    val total: Int,
    val inProgress: Int,
    val unread: Int,
    val finished: Int,
    val favorites: Int,
) {
    init {
        require(inProgress + unread + finished == total) {
            "en cours ($inProgress) + non lus ($unread) + terminés ($finished) doivent faire le total ($total)"
        }
        require(favorites in 0..total) { "favoris ($favorites) hors de 0..$total" }
    }

    /** Compte du filtre [mode] ; `null` pour un filtre qui ouvre une liste (série, genre, auteur). */
    fun of(mode: FilterMode): Int? = when (mode) {
        FilterMode.ALL -> total
        FilterMode.IN_PROGRESS -> inProgress
        FilterMode.UNREAD -> unread
        FilterMode.READ -> finished
        FilterMode.FAVORITES -> favorites
        FilterMode.SERIES, FilterMode.GENRE, FilterMode.TAG, FilterMode.BY_AUTHOR -> null
    }

    companion object {
        val EMPTY = LibraryCounts(total = 0, inProgress = 0, unread = 0, finished = 0, favorites = 0)

        fun of(publications: List<Publication>, readingStates: List<ReadingState>): LibraryCounts {
            val locators = readingStates.associate { it.publicationId to it.locator }
            var inProgress = 0
            var finished = 0
            for (publication in publications) {
                if (publication.finishedAt != null) {
                    finished++
                    continue
                }
                val locator = locators[publication.id] ?: continue
                if (publication.isFinishedAt(locator)) finished++ else inProgress++
            }
            return LibraryCounts(
                total = publications.size,
                inProgress = inProgress,
                unread = publications.size - inProgress - finished,
                finished = finished,
                favorites = publications.count { it.isFavorite },
            )
        }
    }
}
