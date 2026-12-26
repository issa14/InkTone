package com.inktone.domain.model

/**
 * Formats qu'un site ou un catalogue peut proposer et que l'import lit, du plus agréable à lire au
 * moins souple. Sans les pages web : un lien vers du HTML y mène à une page, pas à un livre.
 */
private enum class DownloadableFormat(val extension: String, val otherExtensions: List<String> = emptyList(), vararg val mimeMarkers: String) {
    EPUB("epub", emptyList(), "epub"),
    FB2("fb2", listOf("fb2.zip"), "fb2", "fictionbook"),
    AZW3("azw3", listOf("azw"), "mobi8", "x-azw3", "vnd.amazon.ebook"),
    MOBI("mobi", listOf("prc"), "mobipocket", "x-mobi"),
    DOCX("docx", emptyList(), "wordprocessingml.document"),
    DOC("doc", emptyList(), "application/msword"),
    ODT("odt", emptyList(), "opendocument.text"),
    RTF("rtf", emptyList(), "application/rtf", "text/rtf"),
    MARKDOWN("md", listOf("markdown"), "text/markdown"),
    CBZ("cbz", emptyList(), "comicbook+zip", "x-cbz"),
    PDF("pdf", emptyList(), "pdf"),
    TXT("txt", emptyList(), "text/plain"),
}

private fun formatOfName(name: String): DownloadableFormat? = DownloadableFormat.entries.firstOrNull { format ->
    (format.otherExtensions + format.extension).any { name.endsWith(".$it", ignoreCase = true) }
}

private fun formatOfMime(mimeType: String): DownloadableFormat? = DownloadableFormat.entries.firstOrNull { format ->
    format.mimeMarkers.any { mimeType.contains(it, ignoreCase = true) }
}

private fun pathOf(url: String): String = url.substringBefore('?').substringBefore('#').trimEnd('/')

/** Nom court du format d'un fichier proposé au téléchargement (« EPUB »), `null` si l'import ne le lit pas ou s'il n'est pas annoncé. */
fun downloadableFormatLabel(mimeType: String?, nameOrUrl: String): String? =
    (formatOfMime(mimeType.orEmpty()) ?: formatOfName(pathOf(nameOrUrl)))?.extension?.uppercase()

/** Rang de préférence entre plusieurs fichiers d'un même livre, le plus petit d'abord. */
fun downloadPreference(mimeType: String?, url: String): Int =
    (formatOfMime(mimeType.orEmpty()) ?: formatOfName(pathOf(url)))?.ordinal ?: Int.MAX_VALUE

/**
 * Extension sous laquelle ranger un fichier reçu, d'où l'import tire son format : celle de son nom,
 * de son adresse, puis de son type annoncé, enfin son contenu ([header]). Un PDF se reconnaît
 * toujours à son contenu, et un « texte » annoncé se vérifie : c'est le type par défaut de bien des serveurs.
 */
fun downloadedFileExtension(fileName: String?, url: String, mimeType: String?, header: ByteArray): String {
    val sniffed = detectPublicationFormat("", header)
    if (sniffed == PublicationFormat.PDF) return sniffed.fileExtension
    val announced = formatOfName(fileName.orEmpty())
        ?: formatOfName(pathOf(url))
        ?: formatOfMime(mimeType.orEmpty())?.takeUnless { it == DownloadableFormat.TXT }
    return announced?.extension ?: sniffed.fileExtension
}
