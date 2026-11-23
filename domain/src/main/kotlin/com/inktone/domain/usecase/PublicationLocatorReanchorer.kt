package com.inktone.domain.usecase

import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorReanchoring
import com.inktone.domain.valueobject.LocatorText
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.BookmarkRepository
import com.inktone.domain.repository.ReadingStateRepository
import kotlinx.coroutines.flow.first

/**
 * Ancre les positions d'un livre sur le texte actuel de ses chapitres (ADR-027) :
 *
 * - **rattrapage** : une position sans contexte textuel reçoit celui du texte actuel, sans bouger ;
 * - **ré-ancrage** : une position qui a un contexte est recalée dans le texte actuel, ce qui la
 *   déplace seulement si le texte a changé (nouveau parseur).
 *
 * Position de reprise, signets et annotations. Une position n'est jamais supprimée ; un chapitre
 * introuvable laisse ses positions intactes.
 */
class PublicationLocatorReanchorer(
    private val readingStateRepository: ReadingStateRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val annotationRepository: AnnotationRepository,
) {

    data class Result(val reanchored: Int, val notReanchored: Int)

    /**
     * @param chapterOf rang dans l'ordre de lecture et texte brut du chapitre d'un fichier, ou
     *   `null` s'il est introuvable.
     */
    suspend fun reanchor(
        publicationId: String,
        chapterOf: suspend (href: String) -> Pair<Int, String?>?,
    ): Result {
        var reanchored = 0
        var notReanchored = 0
        val chapters = HashMap<String, Pair<Int, String?>?>()
        suspend fun cached(href: String): Pair<Int, String?>? = chapters.getOrPut(href) { chapterOf(href) }

        suspend fun fix(locator: Locator): Locator {
            val (index, text) = cached(locator.resourceHref) ?: return locator
            // Le fichier fait foi, pas le rang : une page de couverture ajoutée ou retirée
            // décale tous les index d'un livre (audit UX D1, D4).
            val located = if (locator.chapterIndex == index) locator else locator.copy(chapterIndex = index)
            if (text == null) return located
            return if (located.text == null) {
                located.copy(text = LocatorText.capture(text, located.charOffset))
            } else {
                val result = LocatorReanchoring.reanchor(located, text)
                if (result.anchored) reanchored++ else notReanchored++
                result.locator
            }
        }

        readingStateRepository.get(publicationId)?.let { state ->
            // Calculé avant l'écriture atomique : le texte vient d'un accès suspendu.
            val fixed = fix(state.locator)
            readingStateRepository.update(publicationId) { current ->
                // La lecture a pu avancer entre-temps : sa position plus récente prime.
                if (current != null && current.locator != state.locator) current else (current ?: state).copy(locator = fixed)
            }
        }
        for (bookmark in bookmarkRepository.observeForPublication(publicationId).first()) {
            bookmarkRepository.update(bookmark.copy(locator = fix(bookmark.locator)))
        }
        for (annotation in annotationRepository.observeForPublication(publicationId).first()) {
            annotationRepository.update(
                annotation.copy(startLocator = fix(annotation.startLocator), endLocator = fix(annotation.endLocator)),
            )
        }
        return Result(reanchored, notReanchored)
    }
}
