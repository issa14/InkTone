package com.inktone.domain.service

import com.inktone.domain.model.SeriesStatus
import java.text.Normalizer
import java.util.Locale

/** Résultat de l'extraction du tome : le nom sans son suffixe, le tome, et si le suffixe était explicite. */
data class SeriesParsed(
    val baseName: String,
    val index: Float?,
    val isExplicitVolume: Boolean,
)

/**
 * Forme canonique d'une série, dérivée de la donnée brute sans jamais la remplacer :
 * [displayName] garde casse et accents d'origine (sans le tome), [normalizedKey] sert au
 * regroupement, [index] ordonne les tomes, [status] oriente l'affichage.
 */
data class SeriesCanonical(
    val raw: String,
    val displayName: String,
    val normalizedKey: String,
    val index: Float?,
    val status: SeriesStatus,
)

/**
 * Série déclarée par le fichier, nettoyée et filtrée. [garbage] vrai = la métadonnée ne
 * désigne pas une œuvre (catégorie, index de catalogue, étiquette) : le résolveur peut alors
 * chercher mieux dans le titre, et ne la retient que si rien d'autre n'existe.
 */
data class DeclaredSeries(
    val raw: String,
    val displayName: String,
    val key: String,
    val index: Float?,
    val status: SeriesStatus,
    val garbage: Boolean,
)

/**
 * Normalisation et extraction du tome d'une série, pures et déterministes.
 *
 * Le but est de **regrouper des variantes**, pas de les fusionner à l'aveugle : la clé
 * est volontairement conservatrice (pas de suppression d'article, pas de stemmatisation,
 * pas de numéro romain nu). Les cas ambigus vont en [SeriesStatus.SUSPICIOUS], jamais
 * vers une fusion silencieuse.
 */
object SeriesNormalizer {

    /**
     * Version des règles de dérivation. L'incrémenter fait recalculer, à la passe globale suivante,
     * toutes les formes dérivées — jamais une surcharge manuelle.
     *
     * 2 : ajoute la déduction d'une série absente des métadonnées.
     * 3 : résolution globale déterministe (`SeriesResolver`), sources explicites, fin de la
     * déduction par sujet. Sans changement de version, les livres déjà marqués traités à la
     * version 2 n'auraient jamais été recalculés.
     */
    const val DERIVATION_VERSION = 3

    /** Clé canonique d'un nom : minuscules, sans accents ni ligatures, ponctuation repliée en espaces. */
    fun normalize(value: String): String {
        // NFKD éclate é → e + accent combinant ; on retire ces marques. œ/æ ne se
        // décomposent PAS en NFKD (vérifié), d'où le repli explicite des ligatures.
        val nfkd = Normalizer.normalize(value, Normalizer.Form.NFKD)
        val folded = nfkd
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
            // NFKD ne décompose ni ø/ß/ł/đ : « Jo Nesbø » ne rejoindrait jamais « Jo Nesbo ».
            .replace("ø", "o")
            .replace("ß", "ss")
            .replace("ł", "l")
            .replace("đ", "d")
            // Après la minuscule, Œ/Æ sont déjà repliés ; œ/æ le sont ici.
            .replace("œ", "oe")
            .replace("æ", "ae")
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('ʼ', '\'')
        val lettersAndDigits = folded.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        return lettersAndDigits.trim().split(WHITESPACE).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /**
     * Retire le suffixe de tome s'il est fiable et le renvoie.
     *
     * Règles (volontairement prudentes) :
     * - suffixe explicite (`tome`, `vol(ume)`, `livre`, `book`, `#`, `n°`) : toujours retiré,
     *   en chiffres ou en romains ;
     * - chiffres nus en fin de chaîne (1 à 3 chiffres) : retirés SEULEMENT si le nom restant
     *   comporte au moins deux mots — protège « Secteur 7 », « Réservoir 13 », « 1984 » ;
     *   une année plausible (1000 à 2100) n'est jamais un tome ;
     * - romains nus : jamais retirés (« Star Wars V » n'est pas un tome).
     */
    fun extractIndex(value: String): SeriesParsed {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return SeriesParsed(trimmed, null, isExplicitVolume = false)

        NumeroToken.find(trimmed)?.let { match ->
            return SeriesParsed(
                baseName = match.groupValues[1].trim(),
                index = parseVolumeToken(match.groupValues[2]),
                isExplicitVolume = true,
            )
        }
        ExplicitVolume.find(trimmed)?.let { match ->
            return SeriesParsed(
                baseName = match.groupValues[1].trim(),
                index = parseVolumeToken(match.groupValues[2]),
                isExplicitVolume = true,
            )
        }
        // Marqueur de tome AU MILIEU du nom (« Harry Potter - Tome 1 : L'école des sorciers ») :
        // fréquent dans les EPUB français. Le nom de série est ce qui précède le marqueur.
        VolumeMarkerAnywhere.find(trimmed)?.let { match ->
            val base = match.groupValues[1].trim().trimEnd('-', '–', '—', ':', ',', ';', '~').trim()
            val number = parseVolumeToken(match.groupValues[2])
            if (base.isNotEmpty() && number != null && base.split(WHITESPACE).any { it.isNotEmpty() }) {
                return SeriesParsed(baseName = base, index = number, isExplicitVolume = true)
            }
        }
        BareDigits.find(trimmed)?.let { match ->
            val base = match.groupValues[1].trim()
            val digits = match.groupValues[2]
            val number = digits.replace(',', '.').toFloatOrNull()
            // Un zéro de tête (« 01 », « 02 ») est le signal d'un numéro de tome, même après un
            // nom d'un seul mot (« Zodiaque 01 »). Sans lui, il faut au moins deux mots, pour
            // ne pas découper « Secteur 7 » ni « Réservoir 13 ».
            val strongSignal = digits.length >= 2 && digits.startsWith("0")
            val enoughWords = base.split(WHITESPACE).count { it.isNotEmpty() } >= 2
            if (number != null && !isYear(number) && (strongSignal || enoughWords)) {
                return SeriesParsed(baseName = base, index = number, isExplicitVolume = false)
            }
        }
        return SeriesParsed(trimmed, null, isExplicitVolume = false)
    }

    /**
     * Classe le nom (sans son tome) en pur regard de sa forme et des auteurs du livre :
     * - [SeriesStatus.IGNORED] : catégorie générique connue, jamais une vraie série ;
     * - [SeriesStatus.SUSPICIOUS] : nom qui reprend celui d'un auteur du livre (Calibre range
     *   souvent l'auteur en série) — à confirmer, jamais supprimé.
     * Une forme de prénom-nom n'est pas un indice : Harry Bosch, Mila Vasquez, Black Wings sont
     * de vraies séries.
     */
    fun classify(displayName: String, authors: List<String>): SeriesStatus {
        if (SeriesVocabulary.isGenericKey(normalize(displayName))) return SeriesStatus.IGNORED
        if (matchesAuthor(displayName, authors)) return SeriesStatus.SUSPICIOUS
        return SeriesStatus.VALID
    }

    /**
     * Forme canonique complète, ou `null` si le nom brut est vide. L'index explicite écrit dans
     * le nom corrige l'index Calibre laissé à sa valeur par défaut (1.0) — voir [correctedIndex].
     */
    fun canonicalize(
        raw: String?,
        metadataIndex: Float? = null,
        authors: List<String> = emptyList(),
    ): SeriesCanonical? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val parsed = extractIndex(trimmed)
        return SeriesCanonical(
            raw = trimmed,
            displayName = parsed.baseName,
            normalizedKey = normalize(parsed.baseName),
            index = correctedIndex(metadataIndex, parsed.index),
            status = classify(parsed.baseName, authors),
        )
    }

    /**
     * Lit la série déclarée par le fichier. Le numéro écrit dans le nom de série, ou à défaut
     * dans le titre quand il nomme la même série, l'emporte sur un index Calibre à 1.0
     * (« Les Immortels 02 » déclaré tome 1).
     */
    fun declaredSeries(
        rawSeriesName: String?,
        metadataIndex: Float?,
        title: String,
        authors: List<String>,
    ): DeclaredSeries? {
        val trimmed = rawSeriesName?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val parsed = extractIndex(trimmed)
        val display = parsed.baseName
            .trim()
            .trim('-', '–', '—', ':', ',', ';', '.', '(', ')', ' ')
            .trim()
            .ifEmpty { trimmed }
        val key = normalize(display)
        if (SeriesVocabulary.isGarbage(trimmed, metadataIndex) || key.isEmpty()) {
            return DeclaredSeries(trimmed, display, key, null, SeriesStatus.IGNORED, garbage = true)
        }
        val explicitFromTitle = if (parsed.index == null) {
            TitleSeriesParser.parse(title)
                .firstOrNull { normalize(it.seriesName) == key }
                ?.index
        } else {
            null
        }
        return DeclaredSeries(
            raw = trimmed,
            displayName = display,
            key = key,
            index = correctedIndex(metadataIndex, parsed.index ?: explicitFromTitle),
            status = classify(display, authors),
            garbage = false,
        )
    }

    /**
     * Index effectif d'une série déclarée. Calibre écrit `1.0` quand aucun tome n'est saisi :
     * un numéro explicite différent dans le nom ou le titre le corrige. `0.0` vaut « pas de
     * tome » (intégrale), jamais un tome zéro.
     */
    internal fun correctedIndex(metadataIndex: Float?, explicitIndex: Float?): Float? {
        val metadata = metadataIndex?.takeIf { it > 0f }
        val explicit = explicitIndex?.takeIf { it > 0f }
        return when {
            metadata == null -> explicit
            metadata == 1f && explicit != null && explicit != 1f -> explicit
            else -> metadata
        }
    }

    // ─── Extraction ────────────────────────────────────────────────────────────────────────────

    private val ExplicitVolume = Regex(
        """(?i)^(.*?)\s+(?:tome|vol\.?|volume|livre|book|#)\s*(?:num[ée]ro\s*)?(${SeriesPatterns.TOKEN})\s*$""",
    )
    private val NumeroToken = Regex(
        """(?i)^(.*?)\s+n[°º]\s*(?:num[ée]ro\s*)?(${SeriesPatterns.TOKEN})\s*$""",
    )
    private val VolumeMarkerAnywhere = Regex(
        """(?i)^(.*?)\s*[-–—:;,~=]?\s*\b${SeriesPatterns.MARKER}\s*\.?\s*(?:num[ée]ro\s*)?(${SeriesPatterns.TOKEN})\b""",
    )
    private val BareDigits = Regex("""^(.*?)\s+(\d{1,3})\s*$""")

    /** Lit un jeton de tome : chiffres, romains derrière un marqueur, ou nombres écrits. */
    internal fun parseVolumeToken(token: String): Float? {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return null
        trimmed.replace(',', '.').toFloatOrNull()?.let { return it }
        val word = normalize(trimmed).replace('-', ' ').trim()
        NUMBER_WORDS[word]?.let { return it }
        val roman = romanToInt(trimmed)
        return roman?.takeIf { it in 1f..39f }
    }

    /** Une année plausible n'est jamais un numéro de tome. */
    private fun isYear(number: Float): Boolean = number == number.toInt().toFloat() && number in 1000f..2100f

    private fun romanToInt(token: String): Float? {
        val upper = token.uppercase(Locale.ROOT)
        if (!ROMAN.matches(upper)) return null
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        var total = 0
        var previous = 0
        for (char in upper) {
            val current = values[char] ?: return null
            total += if (current > previous) current - 2 * previous else current
            previous = current
        }
        return if (total > 0) total.toFloat() else null
    }

    // ─── Classification ─────────────────────────────────────────────────────────────────────────

    private fun matchesAuthor(name: String, authors: List<String>): Boolean {
        if (authors.isEmpty()) return false
        val seriesKey = normalize(name)
        if (authors.any { normalize(it) == seriesKey }) return true
        val seriesTokens = seriesKey.split(WHITESPACE).toSet()
        return authors.any { author ->
            val tokens = normalize(author).split(WHITESPACE).filter { it.isNotEmpty() }
            tokens.lastOrNull()?.let { it.length >= 4 && it in seriesTokens } == true
        }
    }

    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val WHITESPACE = Regex("\\s+")
    private val ROMAN = Regex("[IVXLCDM]+")


    /** Nombres écrits en français, jusqu'à vingt (la forme est déjà normalisée). */
    private val NUMBER_WORDS: Map<String, Float> = mapOf(
        "un" to 1f, "une" to 1f, "premier" to 1f, "premiere" to 1f,
        "deux" to 2f, "deuxieme" to 2f, "second" to 2f, "seconde" to 2f,
        "trois" to 3f, "quatre" to 4f, "cinq" to 5f, "six" to 6f, "sept" to 7f, "huit" to 8f,
        "neuf" to 9f, "dix" to 10f, "onze" to 11f, "douze" to 12f, "treize" to 13f,
        "quatorze" to 14f, "quinze" to 15f, "seize" to 16f, "dix sept" to 17f,
        "dix huit" to 18f, "dix neuf" to 19f, "vingt" to 20f,
    )
}
