package com.inktone.domain.service

import com.inktone.domain.model.OpdsFeed

/** Résultat du parsing d'un flux OPDS, Atom ou JSON (Lot 13, tâche 13.2.2). */
sealed interface OpdsParseResult {
    data class Success(val feed: OpdsFeed) : OpdsParseResult
    data class Failure(val reason: OpdsFailureReason, val message: String) : OpdsParseResult
}

/**
 * Parseur de flux OPDS 1.2 (Atom) et 2.0 (JSON), ADR-023 — abstraction du
 * domaine, pour que l'implémentation reste dans `infrastructure:opds`.
 * [body] est le corps de la réponse ; [baseUrl] l'URL du flux consulté, contre
 * laquelle les hrefs relatifs sont résolus via `java.net.URI.resolve`
 * (mécanisme dédié — jamais `JsoupChapterParser.resolveHref`, qui est
 * propre aux chemins internes d'un ZIP EPUB).
 */
interface OpdsFeedParser {
    fun parse(body: String, baseUrl: String): OpdsParseResult
}
