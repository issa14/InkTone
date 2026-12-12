package com.inktone.domain.service

/**
 * Vocabulaire partagé de la chaîne des séries : catégories génériques, mots outils et
 * règles de rejet des métadonnées poubelle. Une seule liste, utilisée par la normalisation,
 * le parseur de titre et le résolveur — deux listes divergentes sont un défaut du passé.
 */
object SeriesVocabulary {

    /**
     * Catégories, genres et étiquettes qui ne sont jamais des séries, en forme normalisée.
     * Volontairement explicite : ajouter un mot ici est une décision, pas une heuristique.
     */
    val GENERIC: Set<String> = setOf(
        // Catégories de bibliothèque et étiquettes Calibre
        "litterature", "litterature classique", "litterature francaise", "litterature etrangere",
        "litterature jeunesse", "litterature americaine", "classique", "classiques", "roman", "romans",
        "nouvelle", "nouvelles", "nouvelles contes", "fiction", "saga", "serie", "series", "collection",
        "general", "divers", "diverses", "inconnu", "inconnue", "aucune", "hors collection",
        "epub commercial", "a lire", "non lu", "integrale", "oeuvres completes", "bit lit",
        // Genres
        "thriller", "policier", "policier mystere", "fantasy", "fantastique", "fantastique sf",
        "science fiction", "sci fi", "sf", "aventure", "aventures", "action adventure",
        "action et adventure", "historique", "romance", "poesie", "theatre", "essai", "essais",
        "documents essais", "biographie", "jeunesse", "jeune adulte", "young adult", "ados",
        "humour", "drame", "epouvante", "horreur", "philosophie", "xixe siecle", "xxe siecle",
    )

    /** Auteurs qui n'identifient personne : jamais un « auteur commun ». */
    private val GENERIC_AUTHORS: Set<String> = setOf(
        "inconnu", "inconnu e", "inconnue", "unknown", "anonyme", "collectif", "divers",
        "non renseigne", "auteur inconnu", "auteur anonyme",
    )

    /** Articles et déterminants de tête, retirés pour comparer deux clés. */
    val LEADING_ARTICLES: Set<String> = setOf(
        "le", "la", "les", "l", "un", "une", "des", "du", "de", "d", "the", "a", "an", "of",
    )

    /** Mots outils : jamais en première ni en dernière position d'un nom de série déduit. */
    val FUNCTION_WORDS: Set<String> = setOf(
        "le", "la", "les", "l", "un", "une", "des", "du", "de", "d", "et", "the", "a", "an", "of", "and",
        "en", "dans", "sur", "sous", "au", "aux", "par", "pour", "avec", "sans", "avant", "apres",
        "chez", "vers", "entre", "je", "tu", "il", "elle", "on", "nous", "vous", "ils", "elles",
        "ce", "cet", "cette", "ces", "mon", "ma", "mes", "ton", "ta", "tes", "son", "sa", "ses",
        "qui", "que", "quoi", "dont", "ou",
    )

    fun isGenericKey(normalizedKey: String): Boolean = normalizedKey in GENERIC

    fun isGenericAuthor(author: String): Boolean {
        val key = SeriesNormalizer.normalize(author)
        return key.isBlank() || key in GENERIC_AUTHORS || key.startsWith("inconnu") || key.startsWith("unknown")
    }

    /**
     * Une métadonnée de série est poubelle quand elle ne peut pas désigner une œuvre :
     * catégorie générique, index de catalogue Calibre (≥ 1000), nom réduit à des symboles,
     * ou étiquette terminée par `***` (« A lire*** »).
     */
    fun isGarbage(rawName: String, index: Float?): Boolean {
        if (index != null && index >= 1000f) return true
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.endsWith("***")) return true
        if (trimmed.none { it.isLetterOrDigit() }) return true
        return isGenericKey(SeriesNormalizer.normalize(trimmed))
    }

    /** Clé sans son article de tête : « La Roue du Temps » et « Roue du Temps » se comparent. */
    fun withoutLeadingArticle(key: String): String {
        val words = key.split(' ').filter { it.isNotEmpty() }
        if (words.size <= 1) return key
        return if (words.first() in LEADING_ARTICLES) words.drop(1).joinToString(" ") else key
    }
}
