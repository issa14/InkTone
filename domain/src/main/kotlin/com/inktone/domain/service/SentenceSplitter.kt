package com.inktone.domain.service

import com.inktone.domain.valueobject.ContentLanguage
import java.text.BreakIterator
import java.util.Locale

/**
 * Découpeur de phrases unique des trois formats (EPUB, PDF, TXT), selon la
 * langue du livre : [java.text.BreakIterator] dans la locale de cette langue,
 * puis recollage des coupures faites après une abréviation de cette langue.
 *
 * ## Pourquoi BreakIterator et pas une regex ?
 *
 * BreakIterator gère seul les points de suspension, les points dans les
 * nombres et les guillemets. Il ne reconnaît pas les abréviations
 * (« M. Dubois », « Mr. Bennet ») : c'est le rôle des listes ci-dessous.
 *
 * ## Contrat de stabilité des offsets
 *
 * Les offsets [startOffset, endOffset[ sont comptés dans l'espace du texte
 * source, sans normalisation : le texte de chaque phrase est un substring
 * exact du texte d'entrée. Un décalage d'un caractère casse le surlignage
 * mot à mot. Le découpage ne touche jamais le texte lui-même : changer de
 * langue déplace les frontières de phrase, pas les positions (`Locator`).
 *
 * ## Listes d'abréviations
 *
 * Conservatrices : seulement les abréviations dont l'absence produirait des
 * phrases d'un seul mot (faux positif pire que faux négatif pour le TTS).
 */
object SentenceSplitter {

    private class Abbreviations(
        /** Toujours suivies d'un nom, jamais une fin de phrase. */
        val titles: Set<String>,
        /**
         * Aussi des mots courants en fin de phrase (« en mai. », « etc. ») : recollées
         * seulement si la suite commence par un chiffre ou une minuscule (« p. 45 »,
         * « etc. et »). Audit UX D70.
         */
        val contextual: Set<String>,
    )

    private val french = Abbreviations(
        titles = hashSetOf(
        "M", "MM", "Mme", "Mmes", "Mlle", "Mlles",
        "Dr", "Pr", "Me", "Sr", "Ste",
        "Mr", "Mrs", "Ms",
        ),
        contextual = hashSetOf(
        "etc", "cf", "vs", "env", "approx",
        "janv", "févr", "mars", "avr", "mai", "juin", "juil", "août",
        "sept", "oct", "nov", "déc",
        "art", "chap", "ch", "fig", "p", "pp",
        "vol", "t", "n", "nos", "éd", "op", "cit",
        "i.e", "e.g",
        ),
    )

    // « St » est un titre (« St. Paul ») ; « Jr », « Sr » finissent souvent la phrase
    // (« John Smith Jr. He left. »), d'où leur place parmi les contextuelles.
    private val english = Abbreviations(
        titles = hashSetOf(
            "Mr", "Mrs", "Ms", "Messrs", "Mme", "Mlle",
            "Dr", "Prof", "Rev", "St", "Mt", "Hon",
            "Capt", "Col", "Gen", "Lt", "Sgt", "Gov", "Sen", "Rep",
        ),
        contextual = hashSetOf(
            "etc", "cf", "vs", "approx", "viz",
            "Jan", "Feb", "Mar", "Apr", "Jun", "Jul", "Aug", "Sep", "Sept", "Oct", "Nov", "Dec",
            "ch", "chap", "fig", "p", "pp", "vol", "vols", "no", "No", "nos", "Nos", "ed", "eds",
            "Jr", "Sr", "Bros", "Co", "Inc", "Ltd", "a.m", "p.m",
            "i.e", "e.g",
        ),
    )

    private fun abbreviationsFor(language: ContentLanguage): Abbreviations =
        if (language == ContentLanguage.ENGLISH) english else french

    /**
     * Découpe [text] en phrases.
     *
     * @return Liste de triplets (texte, startOffset, endOffset). Les offsets
     *         sont dans l'espace du [text] original.
     */
    fun split(text: String, language: ContentLanguage): List<Triple<String, Int, Int>> {
        if (text.isBlank()) return emptyList()

        val iterator = BreakIterator.getSentenceInstance(Locale.forLanguageTag(language.code))
        iterator.setText(text)

        val rawBoundaries = mutableListOf<Int>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            rawBoundaries.add(start)
            rawBoundaries.add(end)
            start = end
            end = iterator.next()
        }

        if (rawBoundaries.isEmpty()) {
            val trimmed = text.trim()
            return if (trimmed.isNotEmpty()) listOf(Triple(trimmed, 0, trimmed.length)) else emptyList()
        }

        // Fusion des segments qui se terminent par une abréviation, puis
        // recalcul des offsets sur le texte TRIMMÉ (un seul passage — le
        // contrat de stabilité des offsets exige que `text.substring(start,
        // end)` reste exactement égal à la phrase retournée).
        val merged = mergeAbbreviationSplits(text, rawBoundaries, abbreviationsFor(language))
        return merged.mapNotNull { (s, e) ->
            val raw = text.substring(s, e)
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val leadingSpaces = raw.length - raw.trimStart().length
            val start = s + leadingSpaces
            Triple(trimmed, start, start + trimmed.length)
        }
    }

    /**
     * Fusionne les coupures qui surviennent après une abréviation.
     *
     * Stratégie : parcourir les frontières 2 par 2. Si le segment courant
     * se termine par une abréviation connue suivie d'un point, l'étendre
     * jusqu'au segment suivant — et RÉÉVALUER : une chaîne d'abréviations
     * consécutives ("M. Dr. Dubois est venu.") doit fusionner tous ses
     * segments, pas seulement les deux premiers.
     */
    private fun mergeAbbreviationSplits(
        text: String,
        boundaries: List<Int>,
        abbreviations: Abbreviations,
    ): List<Pair<Int, Int>> {
        if (boundaries.size < 2) return emptyList()

        val segments = boundaries.chunked(2) { (s, e) -> s to e }
        if (segments.isEmpty()) return emptyList()

        val merged = mutableListOf<Pair<Int, Int>>()
        var i = 0
        while (i < segments.size) {
            val segStart = segments[i].first
            var segEnd = segments[i].second
            var next = i + 1
            while (next < segments.size && endsWithAbbreviation(text, segStart, segEnd, segments[next].first, abbreviations)) {
                segEnd = segments[next].second
                next++
            }
            merged.add(segStart to segEnd)
            i = next
        }
        return merged
    }

    /**
     * Vérifie si le segment [start, end[ se termine par une abréviation
     * connue (mot suivi d'un point).
     */
    private fun endsWithAbbreviation(
        text: String,
        start: Int,
        end: Int,
        nextStart: Int,
        abbreviations: Abbreviations,
    ): Boolean {
        if (end <= start) return false
        val segment = text.substring(start, end).trimEnd()
        // Dernier "mot" avant un point final éventuel — toute espace
        // blanche sépare les mots, pas seulement l'espace ASCII :
        // `substringAfterLast(' ')` manquait les sauts de ligne que
        // PDFium (une ligne visuelle par `\r\n`) et un TXT dur-wrappé
        // insèrent entre les mots, rendant le filtre inopérant sur ces
        // deux formats précisément.
        val lastWord = segment.takeLastWhile { !it.isWhitespace() }
            .trimEnd('.', ')', '»', '"', '\'')
        if (lastWord.isEmpty()) return false
        if (lastWord in abbreviations.titles) return true
        if (lastWord !in abbreviations.contextual) return false
        val nextChar = text.drop(nextStart).firstOrNull { !it.isWhitespace() } ?: return false
        return nextChar.isDigit() || nextChar.isLowerCase()
    }
}
