package com.inktone.domain.service

import com.inktone.domain.model.Genre
import com.inktone.domain.model.Publication
import java.util.Locale

/** Série devinée pour un livre sans métadonnée : le nom retenu et la source de la déduction. */
data class InferredSeries(
    val displayName: String,
    val key: String,
    val source: Source,
    /** Tome lu dans le titre (« T04 », « Tome 4 »), quand le fichier n'en déclare aucun. */
    val index: Float? = null,
) {
    enum class Source {
        /** Un sujet DC commun à plusieurs livres (« Harry Potter »). */
        SUBJECT,

        /** Un préfixe de titre commun à plusieurs livres (« Harry Potter et … »). */
        TITLE_PREFIX,
    }
}

/**
 * Retrouve une série là où le fichier n'en déclare aucune :
 *
 * 1. un **sujet DC** porté par plusieurs livres, d'un à quatre mots (« Harry Potter ») ;
 * 2. à défaut, un **préfixe de titre** commun à plusieurs livres (« Harry Potter et … »).
 *
 * Prudence assumée : le résultat est toujours [com.inktone.domain.model.SeriesStatus.SUSPICIOUS],
 * jamais écrit dans `seriesName`. Une déduction ne remplace pas une métadonnée : elle propose une
 * entrée « à vérifier », que l'utilisateur peut corriger.
 *
 * Ne devine rien pour un livre qui porte déjà une série (métadonnée ou surcharge manuelle), et
 * ignore les sujets génériques (genres, catégories) — sans quoi « Fantasy » deviendrait une saga.
 */
object SeriesInference {

    /** Longueur maximale, en mots, d'un sujet retenu comme nom de série. */
    private const val MAX_SUBJECT_WORDS = 4

    /** Préfixe de titre : au moins deux mots, au plus quatre. */
    private const val MIN_PREFIX_WORDS = 2
    private const val MAX_PREFIX_WORDS = 4

    private val ARTICLES = setOf(
        "le", "la", "les", "un", "une", "des", "du", "de", "l", "d", "et", "the", "a", "an", "of",
    )

    private val GENERIC = buildSet {
        Genre.entries.forEach { add(SeriesNormalizer.normalize(it.name)) }
        addAll(
            listOf(
                "roman", "romans", "nouvelle", "nouvelles", "fiction", "litterature",
                "litterature francaise", "litterature etrangere", "litterature classique",
                "classique", "classiques", "jeunesse", "policier", "thriller", "fantasy",
                "fantastique", "science fiction", "aventure", "aventures", "historique",
                "romance", "poesie", "theatre", "essai", "essais", "biographie", "jeune adulte",
                "young adult", "ados", "humour", "drame", "epouvante", "horreur",
            ),
        )
    }

    /**
     * [candidates] : livres pouvant recevoir une déduction (sans série connue). [all] sert au
     * décompte — un sujet ou un préfixe n'est retenu que s'il apparaît sur au moins deux livres,
     * y compris parmi ceux qui ont déjà une vraie série.
     */
    fun infer(candidates: List<Publication>, all: List<Publication> = candidates): Map<String, InferredSeries> {
        if (candidates.isEmpty()) return emptyMap()
        val subjectIndex = indexSubjects(all)
        val prefixIndex = indexTitlePrefixes(all)

        return candidates.mapNotNull { publication ->
            val subject = subjectIndex.decideFromSubjects(publication)
            val prefix = if (subject == null) prefixIndex.decideFromPrefixes(publication) else null
            val inferred = subject ?: prefix ?: return@mapNotNull null
            publication.id to inferred
        }.toMap()
    }

    // ─── Sujets DC ───────────────────────────────────────────────────────────────────────────────

    /** Sujet normalisé → orthographes rencontrées. Un livre compte une fois par sujet. */
    private fun indexSubjects(publications: List<Publication>): Map<String, MutableSet<String>> {
        val index = mutableMapOf<String, MutableSet<String>>()
        val booksByKey = mutableMapOf<String, MutableSet<String>>()
        publications.forEach { publication ->
            val seen = HashSet<String>()
            publication.subjects.forEach { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) return@forEach
                val key = SeriesNormalizer.normalize(trimmed)
                if (!seen.add(key)) return@forEach
                index.getOrPut(key) { mutableSetOf() }.add(trimmed)
                booksByKey.getOrPut(key) { mutableSetOf() }.add(publication.id)
            }
        }
        return index.filterKeys { key -> isPlausibleName(key) && (booksByKey[key]?.size ?: 0) >= 2 }
    }

    private fun Map<String, MutableSet<String>>.decideFromSubjects(publication: Publication): InferredSeries? {
        val matches = publication.subjects
            .map { SeriesNormalizer.normalize(it) }
            .filter { it in keys }
            .distinct()
        if (matches.isEmpty()) return null
        // Le plus spécifique : le sujet le plus long (« harry potter et la chambre des secrets »
        // ne doit pas l'emporter sur « harry potter », mais un sujet plus précis vaut mieux qu'un
        // mot isolé).
        val best = matches.minBy { it.split(' ').size }
        val display = this[best]?.mostFrequent() ?: return null
        return InferredSeries(display, best, InferredSeries.Source.SUBJECT)
    }

    // ─── Préfixes de titre ──────────────────────────────────────────────────────────────────────

    private fun indexTitlePrefixes(publications: List<Publication>): Map<String, MutableSet<String>> {
        val index = mutableMapOf<String, MutableSet<String>>()
        val booksByKey = mutableMapOf<String, MutableSet<String>>()
        publications.forEach { publication ->
            val tokens = SeriesNormalizer.normalize(publication.title).split(' ').filter { it.isNotEmpty() }
            if (tokens.size <= MIN_PREFIX_WORDS) return@forEach
            for (size in MIN_PREFIX_WORDS..minOf(MAX_PREFIX_WORDS, tokens.size - 1)) {
                val key = tokens.take(size).joinToString(" ")
                if (key.split(' ').first() in ARTICLES) continue
                if (key in GENERIC) continue
                val display = publication.title.trim().split(Regex("\\s+")).take(size).joinToString(" ")
                index.getOrPut(key) { mutableSetOf() }.add(stripTrailingPunctuation(display))
                booksByKey.getOrPut(key) { mutableSetOf() }.add(publication.id)
            }
        }
        return index.filterKeys { key -> (booksByKey[key]?.size ?: 0) >= 2 }
    }

    private fun Map<String, MutableSet<String>>.decideFromPrefixes(publication: Publication): InferredSeries? {
        val tokens = SeriesNormalizer.normalize(publication.title).split(' ').filter { it.isNotEmpty() }
        if (tokens.size <= MIN_PREFIX_WORDS) return null
        val best = (minOf(MAX_PREFIX_WORDS, tokens.size - 1) downTo MIN_PREFIX_WORDS)
            .map { tokens.take(it).joinToString(" ") }
            .firstOrNull { it in keys } ?: return null
        val display = this[best]?.mostFrequent() ?: return null
        return InferredSeries(
            displayName = display,
            key = best,
            source = InferredSeries.Source.TITLE_PREFIX,
            index = volumeFromTitle(publication.title),
        )
    }

    // ─── Aides ──────────────────────────────────────────────────────────────────────────────────

    private fun isPlausibleName(key: String): Boolean {
        if (key.isBlank() || key in GENERIC) return false
        val words = key.split(' ')
        if (words.size > MAX_SUBJECT_WORDS) return false
        // Un mot isolé n'est pas un nom de série : c'est un genre, un thème, un auteur.
        if (words.size == 1 && words.first().length < 5) return false
        return words.none { it.all { char -> char.isDigit() } }
    }

    /**
     * Tome écrit dans le titre, forme courante des EPUB français : « Titre - T04 - … »,
     * « Titre, Tome 4 », « Titre, T4 ». Jamais deviné s'il n'est pas écrit.
     */
    internal fun volumeFromTitle(title: String): Float? {
        VolumeInTitle.find(title)?.let { match ->
            return match.groupValues[1].replace(',', '.').toFloatOrNull()
        }
        return null
    }

    private val VolumeInTitle = Regex(
        """(?i)(?:\bT(?:ome)?\s*\.?\s*|\bvol(?:ume)?\s*\.?\s*|\bbook\s*)(\d{1,3}(?:[.,]\d+)?)\b""",
    )

    private fun MutableSet<String>.mostFrequent(): String =
        groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key.length }.thenBy { it.key })
            .first().key

    private fun stripTrailingPunctuation(value: String): String =
        value.trim().trimEnd(',', ';', ':', '.', '!', '?', '–', '-', '—').trim().let {
            if (it.isEmpty() || it.lowercase(Locale.ROOT) == "the") value.trim() else it
        }
}
