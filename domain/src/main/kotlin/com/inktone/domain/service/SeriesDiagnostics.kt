package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesStatus

/**
 * Rapport lisible de ce que la chaîne des séries a retenu pour chaque livre : métadonnée brute,
 * forme dérivée, statut, groupe obtenu et déduction proposée. Sert à comprendre, sur une vraie
 * bibliothèque, pourquoi un livre n'apparaît pas dans l'écran Séries.
 *
 * Pur : aucun accès à Android, aucune écriture. Le rendu est destiné au journal (`logcat`), pas à
 * l'écran.
 */
object SeriesDiagnostics {

    /** Longueur maximale d'une ligne, pour rester lisible dans `logcat`. */
    private const val MAX_VALUE = 120

    fun report(publications: List<Publication>, maxBooks: Int = 300): String {
        if (publications.isEmpty()) return "bibliothèque vide"
        val groups = SeriesGrouping.group(publications)
        val inferred = SeriesInference.infer(
            publications.filter { it.seriesName.isNullOrBlank() && !it.seriesManualOverride },
            publications,
        )
        val booksByKey = publications
            .mapNotNull { book -> SeriesGrouping.keyOf(book)?.let { it to book } }
            .groupBy({ it.first }, { it.second })

        return buildString {
            appendLine("groupes=${groups.size} livres=${publications.size}")
            groups.forEach { group ->
                appendLine(
                    "GROUPE « ${group.displayName} » key=${group.key} livres=${group.bookCount} " +
                        "tomes=${group.volumeCount} statut=${group.status} index=${group.hasExplicitIndexes}",
                )
            }
            publications.take(maxBooks).forEach { book ->
                val key = SeriesGrouping.keyOf(book)
                val display = SeriesGrouping.displayNameOf(book)
                val groupSize = key?.let { booksByKey[it]?.size } ?: 0
                val guess = inferred[book.id]
                append("LIVRE « ${book.title.short()} » ")
                append("serieBrute=${book.seriesName.orDash()} ")
                append("tome=${book.seriesIndex?.toString() ?: "-"} ")
                append("cle=${key.orDash()} affiche=${display.orDash()} ")
                append("statut=${book.seriesStatus?.name ?: "-"} version=${book.seriesDerivedVersion} ")
                append("manuel=${if (book.seriesManualOverride) "oui" else "non"} ")
                append("groupe=${groupSize} ")
                append("sujets=${book.subjects.joinToString("|").short()} ")
                append(
                    when {
                        key == null && guess == null -> "deduction=aucune"
                        key == null -> "deduction=${guess!!.source} « ${guess.displayName} »"
                        else -> "deduction=-"
                    },
                )
                appendLine()
            }
            val hidden = publications.count { it.seriesStatus == SeriesStatus.IGNORED }
            if (hidden > 0) appendLine("masques(IGNORED)=$hidden")
        }
    }

    private fun String?.orDash(): String = this?.short() ?: "-"

    private fun String.short(): String = if (length <= MAX_VALUE) this else take(MAX_VALUE - 1) + "…"
}
