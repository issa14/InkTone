package com.inktone.domain.service

import java.io.File

/** Document de texte que l'import transforme en EPUB : le Lecteur n'a qu'un format recomposable à connaître. */
enum class ConvertibleDocument(internal val extensions: List<String>) {
    FB2(listOf(".fb2", ".fb2.zip")),
    DOCX(listOf(".docx")),
    DOC(listOf(".doc")),
    ODT(listOf(".odt")),
    RTF(listOf(".rtf")),
    HTML(listOf(".html", ".htm", ".xhtml")),
    MARKDOWN(listOf(".md", ".markdown")),
    KINDLE(listOf(".mobi", ".azw3", ".azw", ".prc")),
    ;

    companion object {
        /** Reconnu au nom : le contenu d'un FB2, d'une page web ou d'un Markdown se confond avec un simple texte. */
        fun of(fileName: String): ConvertibleDocument? =
            entries.firstOrNull { kind -> kind.extensions.any { fileName.endsWith(it, ignoreCase = true) } }
    }
}

interface DocumentConverter {
    /**
     * EPUB temporaire tiré du document, que l'appelant supprime. [fallbackTitle] sert quand il ne
     * porte pas de titre.
     */
    suspend fun toEpub(fileUri: String, kind: ConvertibleDocument, fallbackTitle: String): DocumentConversion
}

sealed interface DocumentConversion {
    data class Success(val epub: File) : DocumentConversion
    data object DrmProtected : DocumentConversion

    /** Document abîmé, vide, ou d'une variante inconnue. */
    data object Unreadable : DocumentConversion
}
