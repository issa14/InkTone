package com.inktone.domain.usecase

import com.inktone.domain.model.sliceChapterText
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.CancellationException

/** Texte d'un passage annoté, avec le livre qui le porte, pour le copier ou le partager. */
data class AnnotationPassage(
    val text: String,
    /** Faux quand le passage n'a pas pu être relu dans le livre : [text] est alors l'extrait stocké, borné. */
    val isComplete: Boolean,
    val bookTitle: String?,
    val authors: List<String>,
    val coverUri: String? = null,
) {
    init {
        require(text.isNotBlank()) { "un passage sans texte n'est pas un passage" }
    }
}

/**
 * Relit dans le livre le passage [start]..[end] d'une annotation : l'extrait stocké est
 * borné à l'affichage (`Annotation.MAX_EXCERPT_LENGTH`). Si le livre ou le chapitre ne
 * se relit pas, retombe sur [storedExcerpt] ; null s'il n'y a rien à rendre.
 */
class GetAnnotationPassageUseCase(
    private val publicationRepository: PublicationRepository,
    private val chapterParser: ChapterParser,
) {
    suspend operator fun invoke(
        publicationId: String,
        start: Locator,
        end: Locator,
        storedExcerpt: String?,
    ): AnnotationPassage? {
        val publication = publicationRepository.getById(publicationId)
        val fullText = publication?.let { readPassage(publicationId, it.fileUri, it.contentLanguage, start, end) }
        val text = fullText ?: storedExcerpt?.takeIf { it.isNotBlank() } ?: return null
        return AnnotationPassage(
            text = text,
            isComplete = fullText != null,
            bookTitle = publication?.title,
            authors = publication?.authors.orEmpty(),
            coverUri = publication?.coverUri,
        )
    }

    private suspend fun readPassage(
        publicationId: String,
        fileUri: String,
        language: ContentLanguage,
        start: Locator,
        end: Locator,
    ): String? {
        // Un passage à cheval sur deux fichiers n'est pas posé par le Lecteur : rien à relire.
        if (start.resourceHref != end.resourceHref || end.charOffset <= start.charOffset) return null
        return try {
            chapterParser.registerPublication(publicationId, fileUri, language)
            val chapter = chapterParser.parseChapter(publicationId, start.resourceHref)
            sliceChapterText(chapter.sentences, start.charOffset, end.charOffset).takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
