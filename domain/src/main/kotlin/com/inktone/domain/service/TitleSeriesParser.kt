package com.inktone.domain.service

/** Série et tome lus dans un titre, avec le motif qui a permis de les reconnaître. */
data class ParsedTitleSeries(
    val seriesName: String,
    val index: Float?,
    val pattern: Pattern,
) {
    enum class Pattern { BRACKET_SUFFIX, BRACKET_PREFIX, COLON_SUFFIX, PREFIX_MARKER, SEGMENT, BARE_NUMBER }
}

/**
 * Lit `(série, tome)` dans un titre, sans jamais deviner un tome absent.
 *
 * Les motifs reconnus sont ceux des EPUB réels : « Série - T04 - Œuvre », « Série Tome 4 »,
 * « Série, Tome IV », « Série Vol.2- Œuvre », « Série 03 Œuvre », « Œuvre (Série — Tome 5) »,
 * « Œuvre: Série, T8 » et « [Série, T1] Œuvre ». Plusieurs lectures sont proposées : le
 * résolveur choisit celle qui rejoint une série déjà connue, ce qui évite de couper
 * « Knox - Les dieux du campus 4 » en une série « Knox ».
 *
 * Garde-fous : un nombre nu n'est un tome que précédé d'un zéro (« 03 ») ou suivi d'un
 * séparateur ; un romain nu n'est un tome que dans un emplacement explicite (crochets,
 * parenthèses, derrière `tome`/`vol`) ; une année n'est jamais un tome.
 */
object TitleSeriesParser {

    fun parse(title: String): List<ParsedTitleSeries> {
        val cleaned = clean(title)
        if (cleaned.isEmpty()) return emptyList()
        val candidates = mutableListOf<ParsedTitleSeries>()
        candidates += parseBrackets(cleaned)
        // Un marqueur en tête (« Éducation meurtrière T2 : … ») décrit mieux la série qu'un
        // suffixe après deux-points. Un marqueur situé après les deux-points, à l'inverse,
        // laisse la série dans le dernier segment (« Œuvre: Série, T8 »).
        val prefix = parsePrefixMarker(cleaned)
        val colon = parseColonSuffix(cleaned)
        if (prefix != null && ':' !in prefix.seriesName) {
            candidates += prefix
            candidates += colon
        } else {
            candidates += colon
            prefix?.let(candidates::add)
        }
        candidates += parseSegments(cleaned)
        parseWholeBareNumber(cleaned)?.let(candidates::add)
        return candidates
            .filter { isPlausibleSeries(it.seriesName) }
            .distinctBy { SeriesNormalizer.normalize(it.seriesName) }
    }

    /** Motif retenu en premier pour un titre, pour le rapport de diagnostic. */
    fun motif(title: String): String? = parse(title).firstOrNull()?.pattern?.name

    /** Retire le bruit d'édition qui peut contenir un faux marqueur de tome. */
    internal fun clean(title: String): String {
        var text = title
        text = text.replace(Regex("""(?i)\(\s*french edition\s*\)"""), " ")
        text = text.replace(Regex("""(?i)\(\s*cal[-–—]l[ée]vy[^)]*\)"""), " ")
        text = text.replace(Regex("""(?i)\(\s*bra[^)]*\)"""), " ")
        text = text.replace(Regex("""(?i)\.ocr\b"""), " ")
        text = text.replace(Regex("""(?i)\[\s*alt\.?\s*\]"""), " ")
        text = text.replace(Regex("""(?i)\(\s*(?:ISBN\s*[:\-]?\s*)?\d[\d\s\-]{8,}\d\s*\)"""), " ")
        return text.replace(WHITESPACE, " ").trim()
    }

    /** Contenus des parenthèses et crochets, normalisés : « la contient dans un segment ». */
    internal fun bracketSegments(title: String): List<String> =
        BracketGroup.findAll(clean(title)).map { SeriesNormalizer.normalize(it.groupValues[1]) }.toList()

    // ─── Crochets et parenthèses ────────────────────────────────────────────────────────────────

    private fun parseBrackets(text: String): List<ParsedTitleSeries> {
        val out = mutableListOf<ParsedTitleSeries>()

        BracketStart.findAll(text).forEach { match ->
            series(match.groupValues[1], match.groupValues[2], ParsedTitleSeries.Pattern.BRACKET_PREFIX)?.let(out::add)
        }

        for (group in BracketGroup.findAll(text).toList().reversed()) {
            // Certains fichiers séparent les mots du crochet par des points
            // (« [Jack.Reacher.10] ») : ils jouent le rôle d'espaces, pas de marqueur.
            val content = group.groupValues[1].trim().replace(Regex("""[._]+"""), " ")
            val before = text.substring(0, group.range.first).trim()
            val after = text.substring(group.range.last + 1).trim()
            val outside = if (before.isNotEmpty()) before else after

            // 1. Contenu porteur d'un nom et d'un marqueur : « (Une enquête de Maya Gray – Tome 1) ».
            val withBase = MarkerWithBase.find(content)
            if (withBase != null) {
                val base = withBase.groupValues[1]
                val token = withBase.groupValues[2]
                if (isIntegralOnly(base)) {
                    outsideSeries(outside, SeriesNormalizer.parseVolumeToken(token))?.let(out::add)
                } else {
                    series(base, token, ParsedTitleSeries.Pattern.BRACKET_SUFFIX)?.let(out::add)
                }
                continue
            }

            // 2. Intégrale en plusieurs tomes : « (tomes 1 à 8) » — pas de tome unique.
            if (RangeMarker.containsMatchIn(content)) {
                outsideSeries(outside, null)?.let(out::add)
                continue
            }

            // 3. Contenu terminé par un nombre ou un romain : « [Rougon-Macquart XI] ».
            val bare = BareSuffix.find(content)
            if (bare != null && !isMarkerWord(bare.groupValues[1])) {
                series(bare.groupValues[1], bare.groupValues[2], ParsedTitleSeries.Pattern.BRACKET_SUFFIX)?.let(out::add)
                continue
            }

            // 4. Contenu réduit à un marqueur : « (Volume II) ». La série est le titre qui précède.
            val markerOnly = MarkerOnly.find(content)
            if (markerOnly != null) {
                outsideSeries(outside, SeriesNormalizer.parseVolumeToken(markerOnly.groupValues[1]))?.let(out::add)
            }
        }

        // Crochet imbriqué des fichiers réels : « … [Jack Reacher [02] ».
        NestedBracket.find(text)?.let { match ->
            series(match.groupValues[1], match.groupValues[2], ParsedTitleSeries.Pattern.BRACKET_SUFFIX)?.let(out::add)
        }
        return out
    }

    private fun outsideSeries(outside: String, index: Float?): ParsedTitleSeries? {
        if (outside.isBlank()) return null
        val parsed = parsePrefixMarker(outside)
        val name = parsed?.seriesName ?: trimSeriesBase(outside)
        val idx = parsed?.index ?: index
        if (!isPlausibleSeries(name)) return null
        return ParsedTitleSeries(name, idx, ParsedTitleSeries.Pattern.BRACKET_SUFFIX)
    }

    // ─── Deux-points et segments ────────────────────────────────────────────────────────────────

    private fun parseColonSuffix(text: String): List<ParsedTitleSeries> {
        val colon = text.lastIndexOf(':')
        if (colon < 0) return emptyList()
        val tail = text.substring(colon + 1).trim()
        val parsed = parsePrefixMarker(tail) ?: parseWholeBareNumber(tail) ?: return emptyList()
        return listOf(parsed.copy(pattern = ParsedTitleSeries.Pattern.COLON_SUFFIX))
    }

    private fun parseSegments(text: String): List<ParsedTitleSeries> {
        val segments = text.split(SEGMENT_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.size < 2) return emptyList()
        val out = mutableListOf<ParsedTitleSeries>()
        for (i in 1 until segments.size) {
            val segment = segments[i]
            val parsed = parsePrefixMarker(segment) ?: parseWholeBareNumber(segment) ?: parseSegmentIndexOnly(segment)
                ?: continue

            parsed.seriesName.takeIf { it.isNotBlank() }?.let {
                series(it, tokenOf(parsed.index), ParsedTitleSeries.Pattern.SEGMENT)?.let(out::add)
            }
            val first = trimSeriesBase(segments[0])
            seriesWithIndex(first, parsed.index, ParsedTitleSeries.Pattern.SEGMENT)?.let(out::add)
            if (i > 1) {
                val joined = trimSeriesBase(segments.take(i).joinToString(" - "))
                if (SeriesNormalizer.normalize(joined) != SeriesNormalizer.normalize(first)) {
                    seriesWithIndex(joined, parsed.index, ParsedTitleSeries.Pattern.SEGMENT)?.let(out::add)
                }
            }
        }
        return out
    }

    /** « T01 », « 09 », « Tome 6 » : un segment qui ne porte que le tome. */
    private fun parseSegmentIndexOnly(segment: String): ParsedTitleSeries? {
        val match = SegmentIndexOnly.find(segment) ?: return null
        val index = SeriesNormalizer.parseVolumeToken(match.groupValues[1]) ?: return null
        return ParsedTitleSeries(seriesName = "", index = index, pattern = ParsedTitleSeries.Pattern.SEGMENT)
    }

    // ─── Marqueur en tête et nombre nu ──────────────────────────────────────────────────────────

    private fun parsePrefixMarker(text: String): ParsedTitleSeries? {
        val match = PrefixMarker.find(text) ?: return null
        return series(match.groupValues[1], match.groupValues[2], ParsedTitleSeries.Pattern.PREFIX_MARKER)
    }

    private fun parseWholeBareNumber(text: String): ParsedTitleSeries? {
        // « 001-003 », « 1-3 » : une plage (intégrale) ; « 5-Book Bundle » : un compte de livres.
        // Ni l'un ni l'autre n'est un numéro de tome.
        if (RangeOrCount.containsMatchIn(text)) return null
        LeadingZero.find(text)?.let { match ->
            candidate(match.groupValues[1], match.groupValues[2].toFloatOrNull())?.let { return it }
        }
        NumberSeparator.find(text)?.let { match ->
            val number = match.groupValues[2].toFloatOrNull()
            if (number != null && !isYear(number) && hasEnoughWords(match.groupValues[1])) {
                candidate(match.groupValues[1], number)?.let { return it }
            }
        }
        TrailingNumber.find(text)?.let { match ->
            val number = match.groupValues[2].toFloatOrNull()
            if (number != null && !isYear(number) && hasEnoughWords(match.groupValues[1])) {
                candidate(match.groupValues[1], number)?.let { return it }
            }
        }
        return null
    }

    private fun candidate(base: String, index: Float?): ParsedTitleSeries? {
        val name = trimSeriesBase(base)
        if (!isPlausibleSeries(name)) return null
        return ParsedTitleSeries(name, index, ParsedTitleSeries.Pattern.BARE_NUMBER)
    }

    private fun series(base: String, token: String, pattern: ParsedTitleSeries.Pattern): ParsedTitleSeries? =
        seriesWithIndex(base, SeriesNormalizer.parseVolumeToken(token), pattern)

    private fun seriesWithIndex(base: String, index: Float?, pattern: ParsedTitleSeries.Pattern): ParsedTitleSeries? {
        val name = trimSeriesBase(base)
        if (!isPlausibleSeries(name)) return null
        return ParsedTitleSeries(name, index, pattern)
    }

    private fun tokenOf(index: Float?): String = index?.toString() ?: ""

    // ─── Nettoyage et garde-fous ────────────────────────────────────────────────────────────────

    /**
     * Nettoie un nom de série lu dans un titre : parenthèse ouverte non fermée, guillemets,
     * séparateurs de fin, et segment « intégrale » qui n'est pas le nom de la série.
     */
    internal fun trimSeriesBase(raw: String): String {
        var text = raw.trim()
        val open = text.lastIndexOf('(')
        if (open >= 0 && text.indexOf(')', open) < 0) text = text.substring(0, open)
        val bracket = text.lastIndexOf('[')
        if (bracket >= 0 && text.indexOf(']', bracket) < 0) text = text.substring(0, bracket)
        text = text.trim().trim('"', '«', '»', '“', '”', '\'')
        text = text.trimEnd('-', '–', '—', ':', ';', ',', '.', '~', '(', '[', ' ')
        text = text.replace(Regex("""(?i)\s*(?:[-–—:(]\s*)?(?:l['’])?int[ée]grale\s*$"""), "")
        return text.trim().trimEnd('-', '–', '—', ':', ';', ',', '.', '~', '(', '[').trim()
    }

    private fun isIntegralOnly(base: String): Boolean =
        SeriesNormalizer.normalize(trimSeriesBase(base)) in setOf("integrale", "l integrale")

    private fun isMarkerWord(base: String): Boolean =
        SeriesNormalizer.normalize(base) in setOf("tome", "tomes", "volume", "vol", "livre", "book", "t")

    internal fun isPlausibleSeries(name: String): Boolean {
        val key = SeriesNormalizer.normalize(name)
        if (key.isBlank() || SeriesVocabulary.isGenericKey(key)) return false
        val words = key.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        if (words.all { it.toFloatOrNull() != null }) return false
        if (words.size == 1 && words.first() in SeriesVocabulary.FUNCTION_WORDS) return false
        if (words.last() in SeriesVocabulary.FUNCTION_WORDS) return false
        return true
    }

    private fun hasEnoughWords(base: String): Boolean =
        SeriesNormalizer.normalize(base).split(' ').count { it.isNotEmpty() } >= 2

    private fun isYear(number: Float): Boolean = number == number.toInt().toFloat() && number in 1000f..2100f

    // ─── Motifs ─────────────────────────────────────────────────────────────────────────────────

    private val TOKEN = SeriesPatterns.TOKEN
    private val MARKER = SeriesPatterns.MARKER
    private val WHITESPACE = Regex("""\s+""")
    private val SEGMENT_SEPARATOR = Regex("""\s+[-–—]\s+""")

    private val BracketGroup = Regex("""[\(\[]([^\(\)\[\]]*)[\)\]]""")

    private val BracketStart = Regex(
        """(?i)^\[\s*(.+?)\s*(?:[,;:—–\-~]\s*|\s+)$MARKER\s*\.?\s*(?:num[ée]ro\s*)?($TOKEN)\s*\]""",
    )

    private val MarkerWithBase = Regex(
        """(?i)^(.+?)\s*(?:[,;:—–\-~]\s*|\s+)$MARKER\s*\.?\s*(?:num[ée]ro\s*)?($TOKEN)\b.*""",
    )

    private val BareSuffix = Regex("""(?i)^(.+?)\s+([ivxlcdm]+|\d{1,3})\s*$""")

    private val MarkerOnly = Regex(
        """(?i)^$MARKER\s*\.?\s*(?:num[ée]ro\s*)?($TOKEN)$""",
    )

    private val RangeMarker = Regex("""(?i)^(?:tomes?|volumes?)\s+\d+\s*(?:à|-|–|—|et)\s*\d+""")

    private val NestedBracket = Regex("""(?i)\[\s*([^\[\]]+?)\s*\[\s*(\d{1,3})\s*\]?\s*\]?\s*$""")

    private val PrefixMarker = Regex(
        """(?i)^(.{2,140}?)\s*(?:[,;:—–\-~]\s*|\s+|\()$MARKER\s*\.?\s*(?:num[ée]ro\s*)?($TOKEN)\b""",
    )

    private val SegmentIndexOnly = Regex(
        """(?i)^(?:(?:tome|vol(?:ume)?|livre|book|#)\s*\.?\s*|t\s*\.?\s*|n[°º]\s*)?($TOKEN)$""",
    )

    private val LeadingZero = Regex("""^(.+?)\s+0(\d{1,2})\s*(?:[-–—:;,.~]\s*|\s+)(.+)$""")

    private val NumberSeparator = Regex("""^(.+?)\s+(\d{1,3})\s*[-–—:;.~]\s*(.+)$""")

    private val RangeOrCount = Regex("""(?i)\b\d{1,3}[-–](?:\d{1,3}\b|(?:books?|livres?|tomes?|volumes?)\b)""")

    private val TrailingNumber = Regex("""^(.+?)\s+(\d{1,3})$""")
}
