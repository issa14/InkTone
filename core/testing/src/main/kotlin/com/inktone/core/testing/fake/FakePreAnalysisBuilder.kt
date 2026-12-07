package com.inktone.core.testing.fake

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.service.PreAnalysisBuilder

/**
 * Fake pour [PreAnalysisBuilder] — produit un chapitre vide par href, sans
 * parsing. [failingFileUris] simule une source illisible ; les appels sont
 * exposés pour les assertions.
 */
class FakePreAnalysisBuilder(
    private val failingFileUris: Set<String> = emptySet(),
    /** Texte d'un paragraphe par href, pour les tests qui ancrent des positions dessus. */
    private val textByHref: Map<String, String> = emptyMap(),
    /** Ancres d'un chapitre par href, pour les tests du sommaire. */
    private val anchorsByHref: Map<String, Map<String, Int>> = emptyMap(),
) : PreAnalysisBuilder {

    val analyzedFileUris = mutableListOf<String>()
    val rewrittenPublicationIds = mutableListOf<String>()

    override suspend fun analyzeAll(fileUri: String, chapterHrefs: List<String>, language: ContentLanguage): List<Chapter> {
        if (fileUri in failingFileUris) throw IllegalStateException("Source illisible : $fileUri")
        analyzedFileUris += fileUri
        return chapterHrefs.mapIndexed { index, href ->
            val text = textByHref[href]
            val blocks = if (text == null) emptyList() else listOf(BookBlock.ParagraphBlock(StyledText.plain(text), 0 until text.length))
            Chapter(index = index, href = href, title = null, content = ChapterContent.Rich(blocks = blocks), anchors = anchorsByHref[href].orEmpty())
        }
    }

    override fun onPreAnalysisRewritten(publicationId: String) {
        rewrittenPublicationIds += publicationId
    }
}
