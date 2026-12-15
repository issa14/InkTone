package com.inktone.domain.model

import java.text.Normalizer
import java.util.Locale

/**
 * Étiquettes posées par le lecteur sur ses livres (« À lire cet été », « Club de lecture ») :
 * un classement personnel, à côté des genres déduits des fichiers.
 *
 * Une étiquette n'existe que par les livres qui la portent, sans table à part : la renommer ou la
 * retirer réécrit les livres concernés. Deux noms qui ne diffèrent que par la casse, les accents
 * ou les espaces désignent la même étiquette ([tagKey]) ; la graphie retenue est la première.
 */
object Tags {
    /** Au-delà, une étiquette ne tient plus sur une pilule ni dans une ligne de liste. */
    const val MAX_LENGTH = 40

    /** Nom saisi rendu présentable : espaces superflus retirés, longueur bornée ; `null` s'il est vide. */
    fun clean(raw: String): String? =
        raw.replace(WHITESPACE, " ").trim().take(MAX_LENGTH).trim().takeIf { it.isNotEmpty() }

    /**
     * Liste d'étiquettes valide : noms nettoyés, sans doublon au sens de [tagKey], dans l'ordre de
     * première apparition. Appliquée à tout ce qui vient de la base ou d'un autre appareil.
     */
    fun normalize(names: List<String>): List<String> =
        names.mapNotNull(::clean).distinctBy(::tagKey)
}

/** Forme de comparaison d'une étiquette : sans casse, sans accents, espaces réduits. */
fun tagKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(WHITESPACE, " ")
        .trim()

fun Publication.hasTag(name: String): Boolean {
    val key = tagKey(name)
    return tags.any { tagKey(it) == key }
}

/** [this] avec l'étiquette [name] en plus ; inchangée si elle y est déjà. */
fun List<String>.withTag(name: String): List<String> {
    val cleaned = Tags.clean(name) ?: return this
    val key = tagKey(cleaned)
    return if (any { tagKey(it) == key }) this else this + cleaned
}

/** [this] sans l'étiquette [name]. */
fun List<String>.withoutTag(name: String): List<String> {
    val key = tagKey(name)
    return filterNot { tagKey(it) == key }
}

/**
 * [this] où l'étiquette [from] devient [to], à la même place. Si [to] y est déjà, les deux
 * fusionnent : renommer « SF » en « Science-fiction » réunit les deux étiquettes.
 */
fun List<String>.withTagRenamed(from: String, to: String): List<String> {
    val target = Tags.clean(to) ?: return this
    val fromKey = tagKey(from)
    if (none { tagKey(it) == fromKey }) return this
    return Tags.normalize(map { if (tagKey(it) == fromKey) target else it })
}

/** Une étiquette de la bibliothèque et le nombre de livres qui la portent. */
data class TagSummary(val name: String, val count: Int) {
    init {
        require(name.isNotBlank()) { "name ne peut pas être vide" }
        require(count > 0) { "une étiquette n'existe que par ses livres" }
    }
}

/**
 * Étiquettes de [publications], chacune avec son nombre de livres, dans l'ordre de [tagKey] ;
 * l'écran les range dans l'ordre alphabétique de sa langue. La graphie retenue est celle du livre
 * importé le premier, pour qu'elle ne change pas d'un affichage à l'autre.
 */
fun tagSummaries(publications: List<Publication>): List<TagSummary> {
    val names = sortedMapOf<String, String>()
    val counts = mutableMapOf<String, Int>()
    publications.sortedBy { it.importDate }.forEach { publication ->
        publication.tags.forEach { name ->
            val key = tagKey(name)
            names.putIfAbsent(key, name)
            counts[key] = (counts[key] ?: 0) + 1
        }
    }
    return names.map { (key, name) -> TagSummary(name, counts.getValue(key)) }
}

/** Part des livres d'une sélection qui portent une étiquette. */
enum class TagCoverage { NONE, SOME, ALL }

/** [TagCoverage] de l'étiquette [name] sur [publications] ; [TagCoverage.NONE] si la liste est vide. */
fun tagCoverage(name: String, publications: Collection<Publication>): TagCoverage {
    val tagged = publications.count { it.hasTag(name) }
    return when {
        tagged == 0 -> TagCoverage.NONE
        tagged == publications.size -> TagCoverage.ALL
        else -> TagCoverage.SOME
    }
}

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val WHITESPACE = Regex("\\s+")
