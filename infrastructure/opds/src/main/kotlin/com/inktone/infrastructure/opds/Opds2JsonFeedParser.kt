package com.inktone.infrastructure.opds

import com.inktone.domain.model.OpdsFeed
import com.inktone.domain.model.OpdsItem
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsFeedParser
import com.inktone.domain.service.OpdsParseResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.net.URI
import java.util.Locale
import javax.inject.Inject

/**
 * Parseur de flux OPDS 2.0 (JSON), plan Catalogues web, tâche 2.3 (ADR-023 amendé).
 * Lu en arbre (`JsonElement`) : la spécification permet qu'un même champ soit une
 * chaîne, un objet ou un tableau (titres traduits, auteurs).
 *
 * - `navigation` donne des dossiers, `publications` des livres ;
 * - un groupe (`groups`) qui a sa propre page (`self`) devient un dossier vers elle,
 *   sinon son contenu est repris tel quel ;
 * - un livre sans lien d'acquisition est ignoré, comme dans [XmlOpdsFeedParser] ;
 * - la recherche (`{?query}`, RFC 6570) est ramenée au gabarit OpenSearch
 *   `{searchTerms}` que remplit `SearchOpdsFeedUseCase`.
 */
class Opds2JsonFeedParser @Inject constructor() : OpdsFeedParser {

    override fun parse(body: String, baseUrl: String): OpdsParseResult = try {
        // kotlinx.serialization refuse une marque d'ordre d'octets en tête.
        OpdsParseResult.Success(parseFeed(Json.parseToJsonElement(body.removePrefix("\uFEFF")).jsonObject, baseUrl))
    } catch (e: Exception) {
        OpdsParseResult.Failure(OpdsFailureReason.MALFORMED_FEED, e.message ?: "Flux OPDS 2.0 malformé")
    }

    private fun parseFeed(root: JsonObject, baseUrl: String): OpdsFeed {
        val links = linksOf(root["links"], baseUrl)
        val items = buildList {
            root.array("navigation").forEach { navigationOf(it, baseUrl)?.let(::add) }
            root.array("publications").forEach { bookOf(it, baseUrl)?.let(::add) }
            root.array("groups").forEach { addAll(groupItems(it, baseUrl)) }
        }
        return OpdsFeed(
            title = (root["metadata"] as? JsonObject)?.get("title")?.localized().orEmpty(),
            items = items,
            nextPageUrl = links.firstOrNull { "next" in it.rels }?.href,
            searchTemplateUrl = links.firstOrNull { "search" in it.rels }?.let(::searchTemplate),
        )
    }

    private fun navigationOf(element: JsonElement, baseUrl: String): OpdsItem.Navigation? {
        val link = linkOf(element, baseUrl) ?: return null
        return OpdsItem.Navigation(title = link.title ?: link.href, href = link.href)
    }

    private fun bookOf(element: JsonElement, baseUrl: String): OpdsItem.Book? {
        val publication = element as? JsonObject ?: return null
        val metadata = publication["metadata"] as? JsonObject ?: return null
        val title = metadata["title"]?.localized()?.takeIf { it.isNotBlank() } ?: return null
        val acquisitions = linksOf(publication["links"], baseUrl).filter { link ->
            link.rels.any { it.startsWith(ACQUISITION_REL) }
        }
        // EPUB d'abord, puis PDF : les formats que l'import sait lire.
        val acquisition = acquisitions.firstOrNull { it.type.orEmpty().contains("epub", ignoreCase = true) }
            ?: acquisitions.firstOrNull { it.type.orEmpty().contains("pdf", ignoreCase = true) }
            ?: acquisitions.firstOrNull()
            ?: return null
        return OpdsItem.Book(
            title = title,
            authors = contributorNames(metadata["author"]),
            coverUrl = linksOf(publication["images"], baseUrl).firstOrNull()?.href,
            acquisitionHref = acquisition.href,
            mimeType = acquisition.type.orEmpty(),
            summary = metadata["description"]?.localized()?.let(::cleanDescription)?.takeIf { it.isNotBlank() },
        )
    }

    private fun groupItems(element: JsonElement, baseUrl: String): List<OpdsItem> {
        val group = element as? JsonObject ?: return emptyList()
        val title = (group["metadata"] as? JsonObject)?.get("title")?.localized()
        val self = linksOf(group["links"], baseUrl).firstOrNull { "self" in it.rels }
        if (self != null && !title.isNullOrBlank()) return listOf(OpdsItem.Navigation(title, self.href))
        return group.array("navigation").mapNotNull { navigationOf(it, baseUrl) } +
            group.array("publications").mapNotNull { bookOf(it, baseUrl) }
    }

    /** Auteur : une chaîne, un objet `{ "name": … }`, ou un tableau des deux. */
    private fun contributorNames(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.flatMap { contributorNames(it) }
        is JsonObject -> listOfNotNull(element["name"]?.localized()?.takeIf { it.isNotBlank() })
        is JsonPrimitive -> listOfNotNull(element.contentOrNull?.takeIf { it.isNotBlank() })
        else -> emptyList()
    }

    private class Link(val href: String, val rels: List<String>, val type: String?, val title: String?, val templated: Boolean)

    private fun linksOf(element: JsonElement?, baseUrl: String): List<Link> =
        (element as? JsonArray).orEmpty().mapNotNull { linkOf(it, baseUrl) }

    private fun linkOf(element: JsonElement, baseUrl: String): Link? {
        val link = element as? JsonObject ?: return null
        val href = link.string("href")?.takeIf { it.isNotBlank() } ?: return null
        val templated = (link["templated"] as? JsonPrimitive)?.booleanOrNull == true
        val rels = when (val rel = link["rel"]) {
            is JsonArray -> rel.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> listOfNotNull(rel.contentOrNull)
            else -> emptyList()
        }
        return Link(
            href = resolve(baseUrl, href, templated),
            rels = rels,
            type = link.string("type"),
            title = link["title"]?.localized()?.takeIf { it.isNotBlank() },
            templated = templated,
        )
    }

    /** `{?query}` ou `{&query}` deviennent `?query={searchTerms}` ; sans variable `query`, pas de recherche. */
    private fun searchTemplate(link: Link): String? {
        if (!link.templated) return null
        var hasQuery = false
        val template = URI_TEMPLATE_EXPRESSION.replace(link.href) { match ->
            val operator = match.groupValues[1]
            val variables = match.groupValues[2].split(',').map { it.trim() }
            when {
                "query" !in variables -> ""
                operator.isEmpty() -> "{searchTerms}".also { hasQuery = true }
                else -> "${operator}query={searchTerms}".also { hasQuery = true }
            }
        }
        return template.takeIf { hasQuery }
    }

    /** Un gabarit ne passe pas `URI.create` : seule sa partie avant la première accolade est résolue. */
    private fun resolve(baseUrl: String, href: String, templated: Boolean): String = try {
        val brace = if (templated) href.indexOf('{') else -1
        if (brace >= 0) {
            URI.create(baseUrl).resolve(href.substring(0, brace)).toString() + href.substring(brace)
        } else {
            URI.create(baseUrl).resolve(href).toString()
        }
    } catch (e: IllegalArgumentException) {
        href
    }

    /** Texte d'un champ : une chaîne, ou une table de traductions (langue de l'appareil, sinon la première). */
    private fun JsonElement.localized(): String? = when (this) {
        is JsonPrimitive -> contentOrNull
        is JsonObject -> {
            val language = Locale.getDefault().language
            ((this[language] ?: values.firstOrNull()) as? JsonPrimitive)?.contentOrNull
        }
        else -> null
    }

    private fun JsonObject.array(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val ACQUISITION_REL = "http://opds-spec.org/acquisition"
        val URI_TEMPLATE_EXPRESSION = Regex("\\{([?&]?)([^}]*)\\}")
    }
}
