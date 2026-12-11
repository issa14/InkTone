package com.inktone.core.testing.fake

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.service.ChapterParser

/**
 * Fake pour [ChapterParser] — retourne des chapitres vides, sans parsing.
 * Les tests qui ont besoin d'un contenu spécifique construisent
 * directement les [Chapter] dans leur fixture.
 */
class FakeChapterParser(
    /** Chapitres dont la lecture échoue, comme une page corrompue. */
    private val failingHrefs: Set<String> = emptySet(),
    /** Chapitres rendus tels quels pour leur href ; les autres sont vides. */
    private val chaptersByHref: Map<String, Chapter> = emptyMap(),
) : ChapterParser {

    private val registered = mutableMapOf<String, String>()

    override fun registerPublication(publicationId: String, fileUri: String, language: ContentLanguage) {
        registered[publicationId] = fileUri
    }

    /** Correctif — vérifie que `registerPublication` a bien été appelé, tous formats confondus. */
    fun isRegistered(publicationId: String): Boolean = registered.containsKey(publicationId)

    override suspend fun parseChapter(
        publicationId: String,
        chapterHref: String,
        fragment: String?,
    ): Chapter = if (chapterHref in failingHrefs) {
        throw IllegalStateException("chapitre illisible : $chapterHref")
    } else chaptersByHref[chapterHref] ?: Chapter(
        index = 0,
        href = chapterHref,
        title = null,
        content = ChapterContent.Rich(blocks = emptyList()),
    )

    override fun preload(
        publicationId: String,
        chapterHref: String,
        scope: kotlinx.coroutines.CoroutineScope,
    ): kotlinx.coroutines.Job =
        kotlinx.coroutines.Job().apply { complete() }

    override fun invalidate(publicationId: String) {
        registered.remove(publicationId)
    }
}
