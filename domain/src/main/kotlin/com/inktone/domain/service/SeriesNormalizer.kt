package com.inktone.domain.service

import java.text.Normalizer
import java.util.Locale

/**
 * Statut d'une série, décidé au regroupement. `IGNORED` est retiré de l'écran
 * principal Séries ; `SUSPICIOUS` y est montré à part (« À vérifier ») sans être
 * supprimé de la base. Jamais destructif : la donnée brute reste dans `Publication`.
 */
enum class SeriesStatus { VALID, SUSPICIOUS, IGNORED }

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
 * Normalisation et extraction du tome d'une série, pures et déterministes.
 *
 * Le but est de **regrouper des variantes**, pas de les fusionner à l'aveugle : la clé
 * est volontairement conservatrice (pas de suppression d'article, pas de stemmatisation,
 * pas de numéro romain nu). Les cas ambigus vont en [SeriesStatus.SUSPICIOUS], jamais
 * vers une fusion silencieuse.
 */
object SeriesNormalizer {

    /** Clé canonique d'un nom : minuscules, sans accents ni ligatures, ponctuation repliée en espaces. */
    fun normalize(value: String): String {
        // NFKD éclate é → e + accent combinant ; on retire ces marques. œ/æ ne se
        // décomposent PAS en NFKD (vérifié), d'où le repli explicite des ligatures.
        val nfkd = Normalizer.normalize(value, Normalizer.Form.NFKD)
        val folded = nfkd
            .replace(COMBINING_MARKS, "")
            .lowercase(Locale.ROOT)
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
     * - romains nus : jamais retirés (« Star Wars V » n'est pas un tome).
     */
    fun extractIndex(value: String): SeriesParsed {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return SeriesParsed(trimmed, null, isExplicitVolume = false)

        NumeroToken.find(trimmed)?.let { match ->
            return SeriesParsed(
                baseName = match.groupValues[1].trim(),
                index = parseNumber(match.groupValues[2]),
                isExplicitVolume = true,
            )
        }
        ExplicitVolume.find(trimmed)?.let { match ->
            return SeriesParsed(
                baseName = match.groupValues[1].trim(),
                index = parseNumber(match.groupValues[2]) ?: romanToInt(match.groupValues[2]),
                isExplicitVolume = true,
            )
        }
        BareDigits.find(trimmed)?.let { match ->
            val base = match.groupValues[1].trim()
            if (base.split(WHITESPACE).count { it.isNotEmpty() } >= 2) {
                return SeriesParsed(baseName = base, index = parseNumber(match.groupValues[2]), isExplicitVolume = false)
            }
        }
        return SeriesParsed(trimmed, null, isExplicitVolume = false)
    }

    /**
     * Classe le nom (sans son tome) en pur regard de sa forme et des auteurs du livre :
     * - [SeriesStatus.IGNORED] : catégorie générique connue, jamais une vraie série ;
     * - [SeriesStatus.SUSPICIOUS] : forme de nom de personne (2 mots, initiales capitales, sans
     *   article ni tome) ou nom identique à un auteur — à confirmer, jamais supprimé.
     * Le cas « 2 mots en initiales capitales » est un simple indice : le regroupement peut le
     * requalifier en VALID quand la série compte plusieurs tomes (cf. couche de regroupement).
     */
    fun classify(displayName: String, authors: List<String>): SeriesStatus {
        if (normalize(displayName) in GENERIC_KEYS) return SeriesStatus.IGNORED
        if (looksLikePersonName(displayName) || matchesAuthor(displayName, authors)) return SeriesStatus.SUSPICIOUS
        return SeriesStatus.VALID
    }

    /** Forme canonique complète, ou `null` si le nom brut est vide. [metadataIndex] prime sur le suffixe. */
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
            index = metadataIndex ?: parsed.index,
            status = classify(parsed.baseName, authors),
        )
    }

    // ─── Extraction ────────────────────────────────────────────────────────────────────────────

    private val ExplicitVolume = Regex(
        """(?i)^(.*?)\s+(?:tome|vol\.?|volume|livre|book|#)\s*([ivxlcdm]+|\d+(?:[.,]\d+)?)\s*$""",
    )
    private val NumeroToken = Regex("""(?i)^(.*?)\s+n[°º]\s*(\d+(?:[.,]\d+)?)\s*$""")
    private val BareDigits = Regex("""^(.*?)\s+(\d{1,3})\s*$""")

    private fun parseNumber(token: String): Float? = token.replace(',', '.').toFloatOrNull()

    private fun romanToInt(token: String): Float? {
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        val upper = token.uppercase(Locale.ROOT)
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

    private fun looksLikePersonName(name: String): Boolean {
        val tokens = name.split(WHITESPACE).filter { it.isNotEmpty() }
        if (tokens.size != 2) return false
        return tokens.all { token ->
            token.length >= 3 &&
                token.first().isUpperCase() &&
                token.drop(1).all { it.isLowerCase() } &&
                token.lowercase(Locale.ROOT) !in ARTICLES
        }
    }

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

    private val ARTICLES = setOf("le", "la", "les", "un", "une", "des", "du", "de", "et", "the", "a", "an")

    private val GENERIC_KEYS = setOf(
        "litterature",
        "litterature classique",
        "litterature francaise",
        "litterature etrangere",
        "litterature jeunesse",
        "roman",
        "romans",
        "saga",
        "serie",
        "fiction",
        "collection",
        "classiques",
        "classique",
        "general",
        "divers",
        "diverses",
        "inconnu",
        "aucune",
        "hors collection",
    )
}
