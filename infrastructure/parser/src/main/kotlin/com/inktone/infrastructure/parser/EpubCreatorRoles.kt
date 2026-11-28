package com.inktone.infrastructure.parser

import android.content.Context
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * Auteurs d'un EPUB d'après le rôle MARC de chaque `dc:creator` : `opf:role` (EPUB 2) ou
 * `<meta property="role" refines="#id">` (EPUB 3). Readium 3.0.0 range parmi les auteurs un
 * créateur traducteur (`trl`, rôle perdu) ou préfacier (`wpr`, rôle gardé), d'où cette
 * lecture directe de l'OPF, qui n'est pas exposé par `Publication.get()`.
 */
internal object EpubCreatorRoles {

    /** Créateurs sans rôle ou de rôle `aut`, dans l'ordre de l'OPF ; `null` si l'OPF est illisible. */
    fun readAuthors(context: Context, fileUri: String): List<String>? = runCatching {
        val containerXml = EpubZipAccess.readEntryBytes(context, fileUri, "META-INF/container.xml")
            ?: return null
        val opfPath = Jsoup.parse(containerXml.decodeToString(), "", Parser.xmlParser())
            .selectFirst("rootfile")?.attr("full-path")?.takeIf { it.isNotBlank() }
            ?: return null
        val opf = EpubZipAccess.readEntryBytes(context, fileUri, opfPath) ?: return null
        authorsIn(opf.decodeToString())
    }.getOrNull()

    internal fun authorsIn(opfText: String): List<String> {
        val doc = Jsoup.parse(opfText, "", Parser.xmlParser())
        val refinedRoles = doc.getElementsByTag("meta")
            .plus(doc.getElementsByTag("opf:meta"))
            .filter { it.attr("property") == "role" && it.attr("refines").startsWith("#") }
            .groupBy({ it.attr("refines").removePrefix("#") }, { it.text().trim() })
        return doc.getElementsByTag("dc:creator")
            .filter { creator -> rolesOf(creator, refinedRoles).let { it.isEmpty() || AUTHOR_ROLE in it } }
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
    }

    private fun rolesOf(creator: Element, refinedRoles: Map<String, List<String>>): Set<String> =
        (listOf(creator.attr("opf:role")) + refinedRoles[creator.id()].orEmpty())
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

    private const val AUTHOR_ROLE = "aut"
}
