package com.inktone.domain.usecase

import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationsExport
import com.inktone.domain.model.AnnotationsExportEntry
import com.inktone.domain.model.AnnotationsExportSection
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.Publication
import com.inktone.domain.model.excerptForDisplay
import com.inktone.domain.model.sliceChapterText
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ChapterParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Rassemble les annotations d'un livre pour les exporter : passages entiers relus dans le
 * livre (l'extrait stocké est borné), notes et dates, groupés sous le titre de leur chapitre.
 * Chaque chapitre n'est lu qu'une fois. `null` si le livre n'existe plus ou n'a rien à exporter.
 */
class ExportAnnotationsUseCase(
    private val annotationRepository: AnnotationRepository,
    private val publicationRepository: PublicationRepository,
    private val chapterParser: ChapterParser,
) {
    suspend operator fun invoke(publicationId: String): AnnotationsExport? {
        val publication = publicationRepository.getById(publicationId) ?: return null
        val annotations = annotationRepository.observeForPublication(publicationId).first()
            .sortedWith(compareBy<Annotation> { it.startLocator }.thenBy { it.createdAt })
        if (annotations.isEmpty()) return null

        val chapters = ChapterCache(publication)
        val groups = mutableListOf<Group>()
        for (annotation in annotations) {
            val entry = annotation.toEntry(chapters) ?: continue
            val title = publication.chapterHeadings?.titleAt(annotation.startLocator)
            // Hors sommaire, un chapitre du fichier fait une section : deux pages liminaires ne se confondent pas.
            val key: Any = title ?: annotation.startLocator.chapterIndex
            val last = groups.lastOrNull()
            if (last != null && last.key == key) {
                last.entries += entry
            } else {
                groups += Group(key, title, annotation, mutableListOf(entry))
            }
        }
        if (groups.isEmpty()) return null
        return AnnotationsExport(
            bookTitle = publication.title,
            authors = publication.authors,
            sections = groups.map { AnnotationsExportSection(it.title, it.first.startLocator, it.entries.toList()) },
        )
    }

    private class Group(val key: Any, val title: String?, val first: Annotation, val entries: MutableList<AnnotationsExportEntry>)

    private suspend fun Annotation.toEntry(chapters: ChapterCache): AnnotationsExportEntry? {
        val passage = chapters.passage(this) ?: excerpt?.takeIf { it.isNotBlank() }?.excerptForDisplay()
        val note = content?.takeIf { it.isNotBlank() }
        if (passage == null && note == null) return null
        return AnnotationsExportEntry(passage, note, createdAt)
    }

    /** Chapitres déjà lus, par href ; `null` retenu pour un chapitre qui ne se relit pas. */
    private inner class ChapterCache(private val publication: Publication) {
        private val byHref = mutableMapOf<String, Chapter?>()
        private var registered = false

        suspend fun passage(annotation: Annotation): String? {
            val start = annotation.startLocator
            val end = annotation.endLocator
            // Un passage à cheval sur deux fichiers n'est pas posé par le Lecteur : rien à relire.
            if (start.resourceHref != end.resourceHref || end.charOffset <= start.charOffset) return null
            val chapter = chapter(start.resourceHref) ?: return null
            return sliceChapterText(chapter.sentences, start.charOffset, end.charOffset).takeIf { it.isNotBlank() }
        }

        private suspend fun chapter(href: String): Chapter? {
            if (href in byHref) return byHref[href]
            val chapter = try {
                if (!registered) {
                    chapterParser.registerPublication(publication.id, publication.fileUri, publication.contentLanguage)
                    registered = true
                }
                chapterParser.parseChapter(publication.id, href)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            byHref[href] = chapter
            return chapter
        }
    }
}
