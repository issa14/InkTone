package com.inktone.domain.model

import com.inktone.domain.service.SeriesNormalizer

/**
 * Une série regroupée : toutes les variantes d'orthographe qui partagent [key].
 *
 * [bookCount] compte les **livres** ; [volumeCount] les **tomes distincts** (index de tome
 * distincts, à défaut titres distincts). Les deux diffèrent quand un même tome existe en
 * double (réimport, édition révisée) : c'est exactement ce que l'heuristique de
 * requalification doit distinguer d'une vraie série.
 *
 * [mainAuthor] est l'auteur le plus fréquent sur **tous** les auteurs de tous les livres
 * du groupe (pas seulement le premier de chaque livre) — un co-auteur récurrent ne peut
 * donc pas battre l'auteur principal. Égalité départagée par l'ordre binaire, pour un
 * résultat totalement déterministe ; `null` quand aucun livre ne porte d'auteur.
 */
data class SeriesGroup(
    val key: String,
    val displayName: String,
    val bookCount: Int,
    val volumeCount: Int,
    val status: SeriesStatus,
    val hasExplicitIndexes: Boolean,
    val mainAuthor: String? = null,
)

/**
 * Regroupement déterministe des séries : le résultat ne dépend ni de l'ordre de la requête
 * ni de celui de la collection fournie.
 */
object SeriesGrouping {

    /**
 * Clé de regroupement d'un livre : la valeur calculée par la résolution globale
 * ([com.inktone.domain.service.SeriesResolver]). Aucun repli sur le nom brut : une métadonnée
 * poubelle écartée par le calcul ne doit jamais réapparaître à l'écran sous une autre forme.
 */
    fun keyOf(publication: Publication): String? =
        publication.seriesNormalizedKey?.takeIf { it.isNotEmpty() }

    /** Nom affiché d'un livre : la valeur calculée (ou surchargée), sans repli sur le nom brut. */
    fun displayNameOf(publication: Publication): String? =
        publication.seriesDisplayName?.trim()?.takeIf { it.isNotEmpty() }

    fun group(publications: List<Publication>): List<SeriesGroup> =
        publications
            .mapNotNull { publication ->
                val key = keyOf(publication)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                key to publication
            }
            .groupBy({ it.first }, { it.second })
            .mapNotNull { (key, books) -> groupOf(key, books) }
            // Ordre neutre et déterministe (par clé) : la collation d'affichage appartient à l'écran.
            .sortedBy { it.key }

    private fun groupOf(key: String, books: List<Publication>): SeriesGroup? {
        val names = books.mapNotNull { displayNameOf(it)?.trim()?.takeIf { name -> name.isNotEmpty() } }
        if (names.isEmpty()) return null
        val indexes = books.mapNotNull { it.seriesEffectiveIndex }
        val volumeCount = if (indexes.isNotEmpty()) {
            indexes.distinct().size
        } else {
            books.map { SeriesNormalizer.normalize(it.title) }.distinct().size
        }
        return SeriesGroup(
            key = key,
            displayName = pickDisplayName(books, names),
            bookCount = books.size,
            volumeCount = volumeCount,
            status = statusOf(books, volumeCount),
            hasExplicitIndexes = indexes.isNotEmpty(),
            mainAuthor = pickMainAuthor(books),
        )
    }

    /**
     * Nom affiché, jamais dépendant de l'ordre d'arrivée :
     * 1. une surcharge manuelle ([Publication.seriesManualOverride]) l'emporte d'office ;
     * 2. sinon l'orthographe la plus fréquente du groupe ;
     * 3. à égalité, la plus fidèle : diacritiques conservés et initiale majuscule ;
     * 4. puis la plus longue (la plus complète) ;
     * 5. enfin l'ordre binaire, pour un départage totalement déterministe.
     */
    private fun pickDisplayName(books: List<Publication>, names: List<String>): String {
        books.firstOrNull { it.seriesManualOverride && it.seriesDisplayName != null }
            ?.seriesDisplayName
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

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
            .first()
            .key
    }

    /**
     * Auteur principal, indépendant de l'ordre d'arrivée : l'auteur le plus fréquent sur
     * l'ensemble des auteurs de tous les livres, égalités par ordre binaire. Ne normalise
     * pas la casse : deux orthographes du même nom comptent séparément, et la plus
     * fréquente gagne — même principe que [pickDisplayName], sans préférence esthétique.
     */
    private fun pickMainAuthor(books: List<Publication>): String? =
        books
            .flatMap { it.authors }
            .filter { it.isNotBlank() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .firstOrNull()
            ?.key

    /** Fidélité d'une orthographe : initiale majuscule et diacritiques conservés. */
    private fun spellingQuality(name: String): Int {
        val capital = name.firstOrNull()?.isUpperCase() == true
        val keepsDiacritics = name.any { it.isLetter() && it.code > 127 }
        return (if (capital) 2 else 0) + (if (keepsDiacritics) 1 else 0)
    }

    private fun statusOf(books: List<Publication>, volumeCount: Int): SeriesStatus {
        // Une surcharge manuelle est la décision de l'utilisateur : elle prime sur toute heuristique.
        books.firstOrNull { it.seriesManualOverride && it.seriesStatus != null }
            ?.seriesStatus
            ?.let { return it }

        val derived = books.mapNotNull { it.seriesStatus }.let { stored ->
            when {
                stored.isEmpty() -> books.map { SeriesStatus.VALID }
                else -> stored
            }
        }
        val worst = when {
            derived.all { it == SeriesStatus.IGNORED } -> SeriesStatus.IGNORED
            derived.any { it == SeriesStatus.SUSPICIOUS } -> SeriesStatus.SUSPICIOUS
            else -> SeriesStatus.VALID
        }
        // Un nom de personne qui porte plusieurs tomes distincts est une vraie série.
        return if (worst == SeriesStatus.SUSPICIOUS && volumeCount >= 2) SeriesStatus.VALID else worst
    }
}
