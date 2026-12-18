package com.inktone.core.ui

import android.content.Context
import android.content.Intent
import android.content.res.Resources

/**
 * Texte partagé d'un passage : la citation, puis le livre et ses auteurs, puis la note.
 * Commun au panneau du Lecteur et au Carnet, pour qu'un passage se partage partout pareil.
 */
fun passageShareText(
    resources: Resources,
    passage: String,
    bookTitle: String?,
    authors: List<String>,
    note: String?,
): String = buildString {
    append(resources.getString(R.string.passage_share_quote, passage.trim()))
    val source = listOfNotNull(bookTitle?.takeIf { it.isNotBlank() }, authors.filter { it.isNotBlank() }.joinToString().ifBlank { null })
    if (source.isNotEmpty()) append('\n').append(resources.getString(R.string.passage_share_source, source.joinToString()))
    note?.trim()?.takeIf { it.isNotEmpty() }?.let { append("\n\n").append(resources.getString(R.string.passage_share_note, it)) }
}

/** Ouvre le sélecteur de partage d'Android sur [text]. */
fun Context.shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    startActivity(Intent.createChooser(send, null))
}

/** Passage prêt pour [QuoteShareSheet] : la carte en image, et le texte du partage d'avant. */
data class QuoteShare(val card: QuoteCardContent, val text: String)

/** Partage d'un passage annoté : citation, livre, couverture et note, sous les deux formes. */
fun quoteShare(
    resources: Resources,
    passage: String,
    bookTitle: String?,
    authors: List<String>,
    coverUri: String?,
    note: String?,
): QuoteShare = QuoteShare(
    card = QuoteCardContent(
        passage = passage,
        bookTitle = bookTitle,
        authors = authors.filter { it.isNotBlank() }.joinToString().ifBlank { null },
        coverUri = coverUri,
        note = note,
    ),
    text = passageShareText(resources, passage, bookTitle, authors, note),
)
