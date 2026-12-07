package com.inktone.domain.usecase

import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.TableOfContentsEntry
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PreAnalysisBuilder
import com.inktone.domain.service.PublicationParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/**
 * Calcule le sommaire rangé par position ([ChapterHeadings]) des EPUB importés avant
 * qu'il ne soit enregistré (colonne ajoutée à NULL par `MIGRATION_44_45`). Les livres
 * neufs ou réanalysés le reçoivent de [RefreshTextDerivedDataUseCase].
 *
 * Léger quand il le peut : la lecture de la structure suffit tant qu'aucune entrée ne
 * vise une ancre ; sinon, les chapitres sont analysés pour situer ces ancres. TXT et
 * PDF n'ont pas de sommaire à enregistrer.
 *
 * Idempotent : un livre déjà pourvu est ignoré, y compris d'un sommaire vide. Un échec
 * (source illisible) est compté puis ignoré, jamais bloquant pour les suivants.
 */
class BackfillChapterHeadingsUseCase(
    private val publicationRepository: PublicationRepository,
    private val publicationParser: PublicationParser,
    private val preAnalysisBuilder: PreAnalysisBuilder,
) {

    data class Outcome(val filled: Int, val failed: Int)

    suspend operator fun invoke(): Outcome {
        var filled = 0
        var failed = 0
        for (publication in publicationRepository.observeAll().first()) {
            if (publication.chapterHeadings != null || publication.format != PublicationFormat.EPUB) continue
            try {
                val model = (publicationParser.parse(publication.fileUri) as? ParseResult.Success)?.documentModel
                if (model == null) {
                    failed++
                    continue
                }
                val chapters = if (model.tableOfContents.any { it.targetsAnchor() }) {
                    preAnalysisBuilder.analyzeAll(publication.fileUri, model.chapters.map { it.href }, publication.contentLanguage)
                } else {
                    model.chapters
                }
                publicationRepository.setChapterHeadings(publication.id, ChapterHeadings.of(model.tableOfContents, chapters))
                filled++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
            }
        }
        return Outcome(filled = filled, failed = failed)
    }
}

private fun TableOfContentsEntry.targetsAnchor(): Boolean = fragment != null || children.any { it.targetsAnchor() }
