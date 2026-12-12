package com.inktone.domain.service

/**
 * Comparaison d'auteurs pour les fusions de séries.
 *
 * Deux auteurs sont « communs » quand ils partagent un mot d'au moins quatre lettres après
 * normalisation : « Child, Lee » / « Lee Child », « Tolkien J.R.R. » / « J.R.R. Tolkien »,
 * « George R.R. Martin » / « George RR Martin ». Les auteurs vides ou génériques ne comptent
 * jamais.
 */
object SeriesAuthors {

    private const val MIN_TOKEN_LENGTH = 4

    fun tokens(authors: List<String>): Set<String> {
        if (authors.isEmpty()) return emptySet()
        val useful = authors.filterNot(SeriesVocabulary::isGenericAuthor)
        if (useful.isEmpty()) return emptySet()
        return useful
            .flatMap { SeriesNormalizer.normalize(it).split(' ') }
            .filter { it.length >= MIN_TOKEN_LENGTH }
            .toSet()
    }

    fun haveCommon(a: Set<String>, b: Set<String>): Boolean = a.any { it in b }
}
