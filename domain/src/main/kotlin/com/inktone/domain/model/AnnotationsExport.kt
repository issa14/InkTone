package com.inktone.domain.model

import com.inktone.domain.valueobject.Locator

/**
 * Annotations d'un livre prêtes à sortir de l'app : rangées par position, groupées sous le
 * titre de leur chapitre.
 */
data class AnnotationsExport(
    val bookTitle: String,
    val authors: List<String>,
    val sections: List<AnnotationsExportSection>,
) {
    init {
        require(sections.isNotEmpty()) { "un export sans annotation n'a rien à dire" }
    }
}

/**
 * Annotations consécutives sous un même titre du sommaire. [title] est `null` hors sommaire
 * (livre sans sommaire, pages liminaires) : la section se nomme alors par sa position, [start].
 */
data class AnnotationsExportSection(
    val title: String?,
    val start: Locator,
    val entries: List<AnnotationsExportEntry>,
) {
    init {
        require(entries.isNotEmpty()) { "une section vide ne s'exporte pas" }
    }
}

/** Une annotation exportée : le passage relu dans le livre, ou à défaut l'extrait stocké. */
data class AnnotationsExportEntry(
    val passage: String?,
    val note: String?,
    val createdAt: Long,
) {
    init {
        require(!passage.isNullOrBlank() || !note.isNullOrBlank()) { "une annotation exportée a un passage ou une note" }
    }
}

/**
 * Document Markdown de l'export. Les libellés qui dépendent de la langue de l'app viennent de
 * l'appelant : [untitledSection] nomme une section hors sommaire, [formatDate] écrit une date.
 */
fun AnnotationsExport.toMarkdown(
    untitledSection: (Locator) -> String,
    formatDate: (Long) -> String,
): String = buildString {
    append("# ").append(bookTitle.oneLine()).append('\n')
    authors.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.let {
        append('\n').append(it.joinToString { author -> author.oneLine() }).append('\n')
    }
    for (section in sections) {
        append("\n## ").append((section.title ?: untitledSection(section.start)).oneLine()).append('\n')
        for (entry in section.entries) {
            entry.passage?.takeIf { it.isNotBlank() }?.let { passage ->
                append('\n')
                passage.trim().lines().forEach { line -> append(if (line.isBlank()) ">" else "> ${line.trim()}").append('\n') }
            }
            entry.note?.trim()?.takeIf { it.isNotEmpty() }?.let { append('\n').append(it).append('\n') }
            append('\n').append('*').append(formatDate(entry.createdAt)).append("*\n")
        }
    }
}

/**
 * Page HTML autonome de l'export : s'ouvre mise en forme dans tout navigateur, s'imprime en
 * PDF. Mêmes libellés fournis par l'appelant que [toMarkdown].
 */
fun AnnotationsExport.toHtml(
    untitledSection: (Locator) -> String,
    formatDate: (Long) -> String,
): String = buildString {
    append("<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"utf-8\">\n")
    append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
    append("<title>").append(bookTitle.oneLine().escapeHtml()).append("</title>\n")
    append("<style>").append(HTML_STYLE).append("</style>\n</head>\n<body>\n")
    append("<h1>").append(bookTitle.oneLine().escapeHtml()).append("</h1>\n")
    authors.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.let {
        append("<p class=\"authors\">").append(it.joinToString { author -> author.oneLine() }.escapeHtml()).append("</p>\n")
    }
    for (section in sections) {
        append("<h2>").append((section.title ?: untitledSection(section.start)).oneLine().escapeHtml()).append("</h2>\n")
        for (entry in section.entries) {
            append("<div class=\"entry\">\n")
            entry.passage?.takeIf { it.isNotBlank() }?.let { passage ->
                append("<blockquote>").append(passage.trim().lines().joinToString("<br>") { it.trim().escapeHtml() }).append("</blockquote>\n")
            }
            entry.note?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append("<p class=\"note\">").append(it.lines().joinToString("<br>") { line -> line.escapeHtml() }).append("</p>\n")
            }
            append("<p class=\"date\">").append(formatDate(entry.createdAt).escapeHtml()).append("</p>\n</div>\n")
        }
    }
    append("</body>\n</html>\n")
}

/** Format d'export des annotations : extension et type MIME du fichier produit. */
enum class AnnotationsExportFormat(val extension: String, val mimeType: String) {
    HTML("html", "text/html"),
    MARKDOWN("md", "text/markdown"),
}

/**
 * Nom du fichier d'export : le titre du livre sans les caractères que refusent les systèmes de
 * fichiers courants, borné pour rester lisible dans un sélecteur.
 */
fun annotationsExportFileName(bookTitle: String, format: AnnotationsExportFormat): String {
    val cleaned = bookTitle
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(MAX_FILE_TITLE_LENGTH)
        .trimEnd(' ', '.')
    val base = if (cleaned.isEmpty()) "annotations" else "$cleaned - annotations"
    return "$base.${format.extension}"
}

// Lisible sur téléphone comme à l'impression, sans ressource externe.
private const val HTML_STYLE =
    "body{font-family:Georgia,serif;max-width:40em;margin:0 auto;padding:1em;line-height:1.5;color:#222}" +
        "h1{margin-bottom:0}.authors{color:#666;margin-top:.3em}h2{margin-top:2em;border-bottom:1px solid #ddd}" +
        "blockquote{margin:1em 0 .5em;padding-left:1em;border-left:3px solid #c9a227}" +
        ".note{margin:.3em 0}.date{color:#888;font-size:.85em;margin:.3em 0 1.5em}"

private fun String.escapeHtml(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private const val MAX_FILE_TITLE_LENGTH = 80

private fun String.oneLine(): String = replace(Regex("\\s+"), " ").trim()

/** Document de l'export dans [format]. */
fun AnnotationsExport.render(
    format: AnnotationsExportFormat,
    untitledSection: (Locator) -> String,
    formatDate: (Long) -> String,
): String = when (format) {
    AnnotationsExportFormat.HTML -> toHtml(untitledSection, formatDate)
    AnnotationsExportFormat.MARKDOWN -> toMarkdown(untitledSection, formatDate)
}
