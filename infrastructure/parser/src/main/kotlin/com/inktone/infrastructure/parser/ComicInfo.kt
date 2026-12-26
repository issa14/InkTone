package com.inktone.infrastructure.parser

import com.inktone.domain.model.TableOfContentsEntry
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/** Fiche d'une BD, au format `ComicInfo.xml` de ComicRack que lisent toutes les bibliothèques de BD. */
internal data class ComicInfo(
    val title: String? = null,
    val series: String? = null,
    val number: Float? = null,
    val summary: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val language: String? = null,
    val genres: List<String> = emptyList(),
    val readsRightToLeft: Boolean = false,
    /** Pages marquées d'un titre, dans l'ordre : le sommaire de l'album. */
    val bookmarks: List<Pair<Int, String>> = emptyList(),
)

/** Une fiche mal formée donne ce qu'elle a de lisible, jamais une exception. */
internal fun parseComicInfo(xml: ByteArray): ComicInfo {
    val root = runCatching { Jsoup.parse(xml.inputStream(), null, "", Parser.xmlParser()) }.getOrNull()
        ?.children()?.firstOrNull { it.tagName().equals("ComicInfo", ignoreCase = true) }
        ?: return ComicInfo()
    fun text(name: String): String? = root.child(name)?.text()?.trim()?.takeIf { it.isNotEmpty() }
    fun list(name: String): List<String> = text(name)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
    return ComicInfo(
        title = text("Title"),
        series = text("Series"),
        number = text("Number")?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f },
        summary = text("Summary"),
        authors = (list("Writer") + list("Penciller")).distinct(),
        publisher = text("Publisher"),
        language = text("LanguageISO"),
        genres = list("Genre"),
        readsRightToLeft = text("Manga").equals("YesAndRightToLeft", ignoreCase = true),
        bookmarks = root.child("Pages")?.children().orEmpty().mapNotNull { page ->
            val index = page.attr("Image").toIntOrNull()
            val label = page.attr("Bookmark").trim()
            if (index == null || label.isEmpty()) null else index to label
        }.sortedBy { it.first },
    )
}

/**
 * Sommaire d'une BD : les pages marquées de sa fiche, sinon ses dossiers d'images (un par
 * chapitre dans un recueil). Un seul dossier ne guide pas : aucun sommaire.
 */
internal fun comicTableOfContents(pageNames: List<String>, info: ComicInfo): List<TableOfContentsEntry> {
    val marked = info.bookmarks.filter { it.first in pageNames.indices }.map { (page, label) -> TableOfContentsEntry(label, page) }
    if (marked.isNotEmpty()) return marked
    val folders = pageNames.map { it.replace('\\', '/').substringBeforeLast('/', "") }
    val starts = folders.indices.filter { it == 0 || folders[it] != folders[it - 1] }
    if (starts.size < 2) return emptyList()
    return starts.mapNotNull { page ->
        folders[page].substringAfterLast('/').replace('_', ' ').trim().takeIf { it.isNotEmpty() }?.let { TableOfContentsEntry(it, page) }
    }
}

private fun Element.child(name: String): Element? = children().firstOrNull { it.tagName().equals(name, ignoreCase = true) }
