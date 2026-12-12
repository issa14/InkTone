package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.SeriesSource
import com.inktone.domain.model.SeriesStatus

/** Série effective d'un livre, calculée sur la bibliothèque entière. */
data class SeriesAssignment(
    val displayName: String,
    val key: String,
    val status: SeriesStatus,
    val source: SeriesSource,
    val index: Float?,
)

/**
 * Calcule la série effective de chaque livre à partir de la bibliothèque entière.
 *
 * Fonction pure, globale et déterministe : elle ne dépend pas de l'ordre de la collection
 * (testé en mélangeant le corpus) et ne lit jamais la base. Sources, par ordre de confiance :
 * [SeriesSource.MANUAL], [SeriesSource.METADATA] (après filtre poubelle),
 * [SeriesSource.TITLE_MARKER], [SeriesSource.KNOWN_SERIES], [SeriesSource.TITLE_PREFIX].
 *
 * La déduction par sujet DC est absente : sur le corpus réel, elle ne produisait aucun vrai
 * positif pour une vingtaine de faux groupes. Les sujets restent des genres.
 */
object SeriesResolver {

    fun resolve(publications: List<Publication>): Map<String, SeriesAssignment> {
        if (publications.isEmpty()) return emptyMap()
        val books = publications.sortedBy { it.id }
        val byId = books.associateBy { it.id }
        val authorTokens = books.associate { it.id to SeriesAuthors.tokens(it.authors) }

        val assignments = LinkedHashMap<String, SeriesAssignment>()
        val garbageDeclared = LinkedHashMap<String, SeriesAssignment>()
        val declaredRefs = LinkedHashMap<String, MutableList<BookRef>>()

        // 1. Surcharges manuelles : décision de l'utilisateur, jamais recalculée.
        for (book in books) {
            if (!book.seriesManualOverride) continue
            val key = book.seriesNormalizedKey?.takeIf { it.isNotBlank() } ?: continue
            if (book.seriesStatus == SeriesStatus.IGNORED) continue
            declaredRefs.getOrPut(key) { mutableListOf() }.add(
                BookRef(
                    id = book.id,
                    titles = setOf(SeriesNormalizer.normalize(book.title)),
                    index = book.seriesEffectiveIndex,
                    tokens = authorTokens[book.id].orEmpty(),
                    display = book.seriesDisplayName ?: key,
                    status = book.seriesStatus ?: SeriesStatus.VALID,
                    manual = true,
                    source = SeriesSource.MANUAL,
                ),
            )
        }

        // 2. Métadonnées déclarées par les fichiers.
        for (book in books) {
            if (book.seriesManualOverride) continue
            val declared = SeriesNormalizer.declaredSeries(book.seriesName, book.seriesIndex, book.title, book.authors)
                ?: continue
            if (declared.garbage) {
                garbageDeclared[book.id] = SeriesAssignment(
                    declared.displayName, declared.key, SeriesStatus.IGNORED, SeriesSource.METADATA, null,
                )
                continue
            }
            assignments[book.id] = SeriesAssignment(
                declared.displayName, declared.key, declared.status, SeriesSource.METADATA, declared.index,
            )
            declaredRefs.getOrPut(declared.key) { mutableListOf() }.add(
                BookRef(
                    id = book.id,
                    titles = setOf(SeriesNormalizer.normalize(book.title)),
                    index = declared.index,
                    tokens = authorTokens[book.id].orEmpty(),
                    display = declared.displayName,
                    status = declared.status,
                    manual = false,
                    source = SeriesSource.METADATA,
                ),
            )
        }

        // 3. Candidats lus dans le titre, pour les livres sans métadonnée exploitable.
        val candidates = LinkedHashMap<String, List<ParsedTitleSeries>>()
        for (book in books) {
            if (book.seriesManualOverride || book.id in assignments) continue
            val parsed = TitleSeriesParser.parse(book.title)
            if (parsed.isNotEmpty()) candidates[book.id] = parsed
        }

        val titleRefs = LinkedHashMap<String, MutableList<BookRef>>()
        for ((id, parsed) in candidates) {
            val title = SeriesNormalizer.normalize(byId.getValue(id).title)
            for (candidate in parsed) {
                val key = SeriesNormalizer.normalize(candidate.seriesName)
                if (key.isEmpty()) continue
                titleRefs.getOrPut(key) { mutableListOf() }.add(
                    BookRef(
                        id = id,
                        titles = setOf(title),
                        index = candidate.index,
                        tokens = authorTokens[id].orEmpty(),
                        display = candidate.seriesName,
                        status = statusOf(candidate),
                        manual = false,
                        source = SeriesSource.TITLE_MARKER,
                    ),
                )
            }
        }
        val established = titleRefs.filterValues { refs -> refs.size >= 2 && hasCommonAuthorPair(refs) }

        // 3a. Séries connues : métadonnées, surcharges, et clés de titre portées par ≥ 2 livres.
        val known = LinkedHashMap<String, KnownSeries>()
        for ((key, refs) in declaredRefs) {
            if (refs.isEmpty()) continue
            known[key] = KnownSeries(
                key = key,
                displayName = pickDisplayName(refs),
                status = if (refs.any { it.status == SeriesStatus.SUSPICIOUS }) SeriesStatus.SUSPICIOUS else SeriesStatus.VALID,
                authors = refs.flatMap { it.tokens }.toSet(),
            )
        }
        for ((key, refs) in established) {
            known.getOrPut(key) {
                KnownSeries(
                    key = key,
                    displayName = pickDisplayName(refs),
                    status = if (refs.any { it.status == SeriesStatus.SUSPICIOUS }) SeriesStatus.SUSPICIOUS else SeriesStatus.VALID,
                    authors = refs.flatMap { it.tokens }.toSet(),
                )
            }
        }

        // 3b. Choix du candidat : la série déjà connue d'abord, puis le mieux soutenu.
        for ((id, parsed) in candidates) {
            val tokens = authorTokens[id].orEmpty()
            val chosen = chooseCandidate(parsed, known, titleRefs, id, tokens) ?: continue
            val key = SeriesNormalizer.normalize(chosen.seriesName)
            val target = known[key]?.takeIf { SeriesAuthors.haveCommon(tokens, it.authors) }
            assignments[id] = SeriesAssignment(
                displayName = chosen.seriesName,
                key = key,
                status = target?.status ?: statusOf(chosen),
                source = SeriesSource.TITLE_MARKER,
                index = chosen.index,
            )
        }

        // 4. Rattachement à une série déjà établie (intégrales, tomes sans motif explicite).
        for (book in books) {
            if (book.seriesManualOverride || book.id in assignments) continue
            val match = findKnown(book, known, authorTokens[book.id].orEmpty()) ?: continue
            assignments[book.id] = SeriesAssignment(
                match.displayName, match.key, match.status, SeriesSource.KNOWN_SERIES, null,
            )
        }

        // 5. Préfixe de titre : dernier recours, jamais un groupe d'un seul livre.
        assignments.putAll(
            resolvePrefixes(books.filter { it.id !in assignments && !it.seriesManualOverride }, authorTokens),
        )

        // 6. Métadonnée poubelle sans meilleure source : groupe masqué, jamais un faux positif visible.
        for ((id, garbage) in garbageDeclared) {
            if (id !in assignments) assignments[id] = garbage
        }

        return finalize(assignments, books, authorTokens, declaredRefs)
    }

    // ─── Sources ────────────────────────────────────────────────────────────────────────────────

    private fun chooseCandidate(
        candidates: List<ParsedTitleSeries>,
        known: Map<String, KnownSeries>,
        titleRefs: Map<String, List<BookRef>>,
        bookId: String,
        tokens: Set<String>,
    ): ParsedTitleSeries? {
        if (candidates.isEmpty()) return null

        // Une clé déjà établie et portée par un auteur commun : la lecture la plus fiable.
        candidates.firstOrNull { candidate ->
            val target = known[SeriesNormalizer.normalize(candidate.seriesName)]
            target != null && SeriesAuthors.haveCommon(tokens, target.authors)
        }?.let { return it }

        // Sinon, le candidat que le plus d'autres livres du même auteur reconnaissent.
        var best: ParsedTitleSeries? = null
        var bestSupport = -1
        for (candidate in candidates) {
            val key = SeriesNormalizer.normalize(candidate.seriesName)
            val support = titleRefs[key].orEmpty().count { ref ->
                ref.id != bookId && SeriesAuthors.haveCommon(tokens, ref.tokens)
            }
            if (support > bestSupport) {
                best = candidate
                bestSupport = support
            }
        }
        return best
    }

    private fun findKnown(book: Publication, known: Map<String, KnownSeries>, tokens: Set<String>): KnownSeries? {
        if (known.isEmpty() || tokens.isEmpty()) return null
        val titleKey = SeriesNormalizer.normalize(TitleSeriesParser.clean(book.title))
        val segments = TitleSeriesParser.bracketSegments(book.title)
        val matches = known.values.filter { series ->
            series.key.split(' ').size >= 2 &&
                SeriesAuthors.haveCommon(tokens, series.authors) &&
                (
                    titleKey == series.key ||
                        titleKey.startsWith("${series.key} ") ||
                        segments.any { it.containsWordSequence(series.key) }
                    )
        }
        return matches.maxWithOrNull(compareBy<KnownSeries> { it.key.length }.thenBy { it.key })
    }

    private fun resolvePrefixes(
        pool: List<Publication>,
        authorTokens: Map<String, Set<String>>,
    ): Map<String, SeriesAssignment> {
        if (pool.size < 2) return emptyMap()
        val entries = pool.mapNotNull { book ->
            val parsed = SeriesNormalizer.extractIndex(book.title)
            val base = TitleSeriesParser.clean(parsed.baseName)
            val words = SeriesNormalizer.normalize(base).split(' ').filter { it.isNotEmpty() }
            if (words.size < 2) return@mapNotNull null
            PrefixEntry(
                book = book,
                words = words,
                displayWords = base.split(Regex("""\s+""")).filter { it.isNotEmpty() },
                index = parsed.index,
                tokens = authorTokens[book.id].orEmpty(),
            )
        }

        val byPrefix = LinkedHashMap<String, MutableList<PrefixEntry>>()
        for (entry in entries) {
            for (size in 2..entry.words.size) {
                byPrefix.getOrPut(entry.words.take(size).joinToString(" ")) { mutableListOf() }.add(entry)
            }
        }
        val valid = LinkedHashMap<String, List<PrefixEntry>>()
        for ((prefix, group) in byPrefix) {
            if (!isAcceptablePrefix(prefix)) continue
            val connected = group.filter { entry ->
                group.any { other -> other.book.id != entry.book.id && SeriesAuthors.haveCommon(entry.tokens, other.tokens) }
            }
            val distinctTitles = connected.map { it.words.joinToString(" ") }.toSet()
            if (connected.size >= 2 && distinctTitles.size >= 2) valid[prefix] = connected
        }
        if (valid.isEmpty()) return emptyMap()

        val result = LinkedHashMap<String, SeriesAssignment>()
        for (entry in entries) {
            val prefixes = valid.filterValues { group -> group.any { it.book.id == entry.book.id } }.keys
            val best = prefixes.sortedWith(compareByDescending<String> { it.length }.thenBy { it }).firstOrNull()
                ?: continue
            val display = displayPrefix(entry.displayWords, best.split(' ').size)
            result[entry.book.id] = SeriesAssignment(
                displayName = display.ifBlank { best },
                key = best,
                status = SeriesStatus.SUSPICIOUS,
                source = SeriesSource.TITLE_PREFIX,
                index = entry.index,
            )
        }
        return result
    }

    // ─── Fusion et statut ───────────────────────────────────────────────────────────────────────

    private fun finalize(
        assignments: Map<String, SeriesAssignment>,
        books: List<Publication>,
        authorTokens: Map<String, Set<String>>,
        manualRefs: Map<String, List<BookRef>>,
    ): Map<String, SeriesAssignment> {
        val keyRefs = LinkedHashMap<String, MutableList<BookRef>>()
        val titleById = books.associate { it.id to SeriesNormalizer.normalize(it.title) }
        for ((id, assignment) in assignments) {
            keyRefs.getOrPut(assignment.key) { mutableListOf() }.add(
                BookRef(
                    id = id,
                    titles = setOf(titleById.getValue(id)),
                    index = assignment.index,
                    tokens = authorTokens[id].orEmpty(),
                    display = assignment.displayName,
                    status = assignment.status,
                    manual = false,
                    source = assignment.source,
                ),
            )
        }
        for ((key, refs) in manualRefs) {
            keyRefs.getOrPut(key) { mutableListOf() }.addAll(refs)
        }
        if (keyRefs.isEmpty()) return emptyMap()

        val keys = keyRefs.keys.sorted()
        val parent = keys.associateWith { it }.toMutableMap()

        fun find(key: String): String {
            var current = key
            while (parent.getValue(current) != current) {
                parent[current] = parent.getValue(parent.getValue(current))
                current = parent.getValue(current)
            }
            return current
        }
        fun union(a: String, b: String) {
            val rootA = find(a)
            val rootB = find(b)
            if (rootA != rootB) parent[maxOf(rootA, rootB)] = minOf(rootA, rootB)
        }
        fun shareAuthor(a: String, b: String): Boolean {
            val refsA = keyRefs[a].orEmpty()
            val refsB = keyRefs[b].orEmpty()
            return refsA.any { left -> refsB.any { right -> SeriesAuthors.haveCommon(left.tokens, right.tokens) } }
        }

        // Article de tête : « Roue du Temps » rejoint « La Roue du Temps ».
        for (group in keys.groupBy { SeriesVocabulary.withoutLeadingArticle(it) }.values) {
            if (group.size < 2) continue
            for (i in group.indices) {
                for (j in i + 1 until group.size) {
                    if (shareAuthor(group[i], group[j])) union(group[i], group[j])
                }
            }
        }

        // Clé qui se termine par une autre : « … de May Moore » rejoint « May Moore ».
        val reliable = keys.filter { key ->
            keyRefs[key].orEmpty().any { it.source in RELIABLE_SOURCES }
        }
        for (key in keys) {
            val target = reliable
                .asSequence()
                .filter { other ->
                    other != key &&
                        other.split(' ').size >= 2 &&
                        key.endsWith(" $other") &&
                        shareAuthor(key, other)
                }
                .minWithOrNull(compareBy<String> { it.length }.thenBy { it })
            if (target != null) union(key, target)
        }

        val groups = keys.groupBy { find(it) }
        val canonicalKey = mutableMapOf<String, String>()
        val groupDisplay = mutableMapOf<String, String>()
        val groupStatus = mutableMapOf<String, SeriesStatus>()
        for ((_, members) in groups) {
            val refs = members.flatMap { keyRefs[it].orEmpty() }
            val chosen = members.sortedWith(
                compareByDescending<String> { key -> keyRefs[key].orEmpty().count { it.manual } }
                    .thenByDescending { key -> keyRefs[key].orEmpty().size }
                    .thenBy { it.length }
                    .thenBy { it },
            ).first()
            members.forEach { canonicalKey[it] = chosen }
            groupDisplay[chosen] = pickDisplayName(refs)
            val volumeCount = volumeCount(refs)
            val statuses = refs.map { it.status }
            // Un seul livre établi suffit à établir le groupe : un tome au marqueur explicite ne
            // redevient pas douteux parce qu'un autre exemplaire n'en porte pas.
            val worst = when {
                statuses.isNotEmpty() && statuses.all { it == SeriesStatus.IGNORED } -> SeriesStatus.IGNORED
                statuses.any { it == SeriesStatus.VALID } -> SeriesStatus.VALID
                statuses.any { it == SeriesStatus.SUSPICIOUS } -> SeriesStatus.SUSPICIOUS
                else -> SeriesStatus.VALID
            }
            groupStatus[chosen] = if (worst == SeriesStatus.SUSPICIOUS && volumeCount >= 2) SeriesStatus.VALID else worst
        }

        return assignments.mapValues { (_, assignment) ->
            val key = canonicalKey[assignment.key] ?: assignment.key
            assignment.copy(
                key = key,
                displayName = groupDisplay[key] ?: assignment.displayName,
                status = groupStatus[key] ?: assignment.status,
            )
        }
    }

    // ─── Aides ──────────────────────────────────────────────────────────────────────────────────

    /**
     * Un marqueur explicite (« Tome 4 », « T01 », « [Série, T1] », « (tomes 1 à 8) ») suffit à
     * établir la série, même pour un livre seul. Un nombre nu (« Zombie Story 1 ») reste à
     * confirmer par un deuxième tome.
     */
    private fun statusOf(candidate: ParsedTitleSeries): SeriesStatus =
        if (candidate.pattern == ParsedTitleSeries.Pattern.BARE_NUMBER) SeriesStatus.SUSPICIOUS else SeriesStatus.VALID

    private fun hasCommonAuthorPair(refs: List<BookRef>): Boolean {
        for (i in refs.indices) {
            for (j in i + 1 until refs.size) {
                if (SeriesAuthors.haveCommon(refs[i].tokens, refs[j].tokens)) return true
            }
        }
        return false
    }

    private fun pickDisplayName(refs: List<BookRef>): String {
        refs.firstOrNull { it.manual }?.let { return it.display }
        val names = refs.map { it.display }.filter { it.isNotBlank() }
        return names
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenByDescending { spellingQuality(it.key) }
                    .thenByDescending { it.key.length }
                    .thenBy { it.key },
            )
            .firstOrNull()
            ?.key
            ?: refs.firstOrNull()?.display.orEmpty()
    }

    /** Fidélité d'une orthographe : initiale majuscule et diacritiques conservés. */
    private fun spellingQuality(name: String): Int {
        val capital = name.firstOrNull()?.isUpperCase() == true
        val keepsDiacritics = name.any { it.isLetter() && it.code > 127 }
        return (if (capital) 2 else 0) + (if (keepsDiacritics) 1 else 0)
    }

    private fun volumeCount(refs: List<BookRef>): Int {
        val indexes = refs.mapNotNull { it.index }.distinct()
        if (indexes.isNotEmpty()) return indexes.size
        return refs.flatMap { it.titles }.distinct().size
    }

    private fun isAcceptablePrefix(prefix: String): Boolean {
        val words = prefix.split(' ').filter { it.isNotEmpty() }
        if (words.size < 2) return false
        if (SeriesVocabulary.isGenericKey(prefix)) return false
        val meaningful = words.dropWhile { it in SeriesVocabulary.LEADING_ARTICLES }
        if (meaningful.size < 2) return false
        if (meaningful.first() in SeriesVocabulary.FUNCTION_WORDS) return false
        if (meaningful.last() in SeriesVocabulary.FUNCTION_WORDS) return false
        return meaningful.count { it !in SeriesVocabulary.FUNCTION_WORDS } >= 2
    }

    private fun displayPrefix(displayWords: List<String>, normalizedCount: Int): String {
        val out = mutableListOf<String>()
        var count = 0
        for (word in displayWords) {
            if (count >= normalizedCount) break
            out += word
            count += SeriesNormalizer.normalize(word).split(' ').count { it.isNotEmpty() }
        }
        return out.joinToString(" ")
    }

    private fun String.containsWordSequence(sequence: String): Boolean =
        this == sequence || startsWith("$sequence ") || endsWith(" $sequence") || contains(" $sequence ")

    private data class BookRef(
        val id: String,
        val titles: Set<String>,
        val index: Float?,
        val tokens: Set<String>,
        val display: String,
        val status: SeriesStatus,
        val manual: Boolean,
        val source: SeriesSource,
    )

    private data class KnownSeries(
        val key: String,
        val displayName: String,
        val status: SeriesStatus,
        val authors: Set<String>,
    )

    private data class PrefixEntry(
        val book: Publication,
        val words: List<String>,
        val displayWords: List<String>,
        val index: Float?,
        val tokens: Set<String>,
    )

    private val RELIABLE_SOURCES = setOf(
        SeriesSource.MANUAL, SeriesSource.METADATA, SeriesSource.TITLE_MARKER, SeriesSource.KNOWN_SERIES,
    )
}
