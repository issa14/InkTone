package com.inktone.infrastructure.opds

import com.inktone.domain.service.OpdsFeedParser
import com.inktone.domain.service.OpdsParseResult
import javax.inject.Inject

/**
 * Choisit l'analyseur d'un flux d'après son contenu (plan Catalogues web, tâche 2.1) :
 * un objet JSON est un flux OPDS 2.0, le reste de l'Atom (OPDS 1.2). Le contenu plutôt
 * que le `Content-Type`, que bien des serveurs annoncent de travers (`text/xml`,
 * `application/json`).
 */
class CompositeFeedParser @Inject constructor(
    private val atom: XmlOpdsFeedParser,
    private val json: Opds2JsonFeedParser,
) : OpdsFeedParser {

    override fun parse(body: String, baseUrl: String): OpdsParseResult =
        if (body.removePrefix("\uFEFF").trimStart().startsWith("{")) json.parse(body, baseUrl) else atom.parse(body, baseUrl)
}
