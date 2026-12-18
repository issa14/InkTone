package com.inktone.domain.model

import java.text.Normalizer
import java.util.Locale

/**
 * Genres de la bibliothèque, déduits des étiquettes brutes des EPUB ([Publication.subjects]).
 *
 * Déduits à la lecture et non à l'import, comme [cleanedForDisplay] : la valeur d'origine reste en
 * base, la table vaut pour les livres déjà importés et se corrige sans migration. Une étiquette
 * absente de la table ne donne aucun genre : jamais un genre au hasard.
 */
enum class Genre {
    FANTASY,
    SCIENCE_FICTION,
    FANTASTIQUE,
    HORREUR,
    POLICIER,
    THRILLER,
    AVENTURES,
    HISTORIQUE,
    ROMANCE,
    JEUNESSE,
    NOUVELLES,
    THEATRE,
    POESIE,
    CLASSIQUES,
    ESSAIS,
    PRATIQUE,

    /** Repli : un livre n'y entre que sans genre plus précis, sinon presque toute la fiction s'y trouverait. */
    ROMANS,
}

/**
 * Genres du livre, dans l'ordre de [Genre] : ceux choisis par le lecteur s'il en a choisi, sinon
 * ceux que désignent ses sujets, sinon ceux des autres tomes de sa série ; vide si aucun. Un choix
 * vide est une décision : le livre ne reprend rien de sa série.
 */
val Publication.genres: Set<Genre> get() = chosenGenres?.toSortedSet() ?: genresOf(subjects).ifEmpty { seriesGenres }

/** Le livre n'a de genres que ceux repris de sa série. */
val Publication.hasSeriesGenresOnly: Boolean
    get() = chosenGenres == null && seriesGenres.isNotEmpty() && genresOf(subjects).isEmpty()

/**
 * Pose sur chaque livre sans genre propre ([Publication.seriesGenres]) les genres des autres tomes
 * de sa série présents dans la liste. La liste doit contenir toute la série : un dépôt l'appelle
 * sur la bibliothèque entière, puis filtre.
 */
fun List<Publication>.withSeriesGenres(): List<Publication> {
    val bySeries = seriesGenresOf(this)
    return map { publication ->
        val inherited = if (publication.chosenGenres == null && genresOf(publication.subjects).isEmpty()) {
            SeriesGrouping.keyOf(publication)?.let(bySeries::get).orEmpty()
        } else {
            emptySet()
        }
        if (inherited == publication.seriesGenres) publication else publication.copy(seriesGenres = inherited)
    }
}

/**
 * Genres propres des tomes de chaque série, réunis par clé de série ([SeriesGrouping.keyOf]).
 * « Romans » n'est qu'un repli : il tombe dès qu'un tome porte un genre plus précis.
 */
private fun seriesGenresOf(publications: List<Publication>): Map<String, Set<Genre>> {
    val bySeries = mutableMapOf<String, MutableSet<Genre>>()
    publications.forEach { publication ->
        val key = SeriesGrouping.keyOf(publication) ?: return@forEach
        val own = publication.chosenGenres ?: genresOf(publication.subjects)
        if (own.isNotEmpty()) bySeries.getOrPut(key) { sortedSetOf() } += own
    }
    bySeries.values.forEach { genres -> if (genres.size > 1) genres -= Genre.ROMANS }
    return bySeries
}

/** [value] : nom d'un [Genre] ; toute autre valeur, `null` compris, désigne les livres sans genre. */
fun Publication.isInGenre(value: String?): Boolean {
    val genre = Genre.entries.firstOrNull { it.name == value } ?: return genres.isEmpty()
    return genre in genres
}

fun genresOf(subjects: List<String>): Set<Genre> {
    val found = sortedSetOf<Genre>()
    var isNovel = false
    subjects.forEach { subject ->
        val key = subject.genreKey()
        val mapped = GENRES_BY_SUBJECT[key]
        when {
            mapped != null -> found += mapped
            // Vedettes de bibliothèque anglo-saxonnes : « Orphans -- Fiction », « Britons -- Drama ».
            subject.contains("--") && key.endsWith(" drama") -> found += Genre.THEATRE
            subject.contains("--") && key.endsWith(" fiction") -> isNovel = true
        }
        if (key in NOVEL_SUBJECTS) isNovel = true
    }
    if (found.isEmpty() && isNovel) found += Genre.ROMANS
    return found
}

/** Casse, accents et ponctuation ignorés : « SCIENCE-FICTION » et « Science Fiction » ne font qu'un. */
private fun String.genreKey(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase(Locale.ROOT)
        .replace(NON_ALPHANUMERIC, " ")
        .trim()

private val COMBINING_MARKS = Regex("\\p{Mn}+")
private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{Nd}]+")

private val GENRES_BY_SUBJECT: Map<String, Set<Genre>> = buildMap<String, MutableSet<Genre>> {
    fun put(genre: Genre, vararg subjects: String) =
        subjects.forEach { getOrPut(it) { mutableSetOf() } += genre }

    put(
        Genre.FANTASY,
        "fantasy", "heroic fantasy", "fantasy high", "bib fantasy", "fantasy fiction", "fiction fantasy",
        "fiction fantasy contemporary", "fiction fantasy urban life", "fiction fantasy epic",
        "fiction fantasy general", "epic adventure fantasy", "epic", "bit lit",
    )
    put(
        Genre.SCIENCE_FICTION,
        "sf", "science fiction", "sf contemporain", "anticipation", "anticipation utopique",
        "nouvelle anticipation politique", "time travel",
    )
    put(Genre.FANTASTIQUE, "fantastique", "roman fantastique", "paranormal", "paranormal fiction")
    // Rayon commun des libraires : rien ne dit lequel des deux, le livre est dans les deux.
    listOf(Genre.FANTASTIQUE, Genre.SCIENCE_FICTION).forEach {
        put(it, "fantastique sf", "romans fantastique sf", "nouvelles contes fantastique sf")
    }
    put(Genre.HORREUR, "horreur")
    put(
        Genre.POLICIER,
        "policier", "policier crime mystere", "policier mystere crime", "crime policier mystere",
        "policier mystere", "policiers mysteres", "policier thriller", "suspense thriller policier",
        "mystery thriller suspense", "enquete", "paranormal action investigations",
    )
    put(
        Genre.THRILLER,
        "thriller", "thrillers", "thrillers tous genres", "policier thriller", "suspense thriller policier",
        "mystery thriller suspense", "suspense", "suspense fiction", "aventures espionnage",
    )
    put(
        Genre.AVENTURES,
        "romans aventures", "aventures", "aventure", "action adventure", "action aventure",
        "fiction action adventure", "girl adventure", "paranormal action adenture",
        "epic adventure magical adventure mystical adventure", "epic adventure fantasy",
        "aventures historique", "aventures espionnage", "nouvelles aventures",
    )
    put(Genre.HISTORIQUE, "historique", "historiques", "roman historique", "aventures historique", "documents essais historique")
    put(Genre.ROMANCE, "romance", "love stories")
    put(Genre.JEUNESSE, "jeunesse", "juvenile fiction", "childrens fiction", "young adult", "ya", "teen fiction")
    put(
        Genre.NOUVELLES,
        "nouvelle", "nouvelles", "nouvelles contes", "nouvelles aventures", "nouvelles contes fantastique sf",
        "nouvelle anticipation politique", "romans et nouvelles", "folklore",
    )
    put(Genre.THEATRE, "theatre", "tragicomedy")
    put(Genre.POESIE, "poesie")
    put(Genre.CLASSIQUES, "classique", "classiques", "xixe siecle")
    put(
        Genre.ESSAIS,
        "documents essais", "documents et essais", "documents essais historique", "essai", "essais",
        "non fiction", "biographies memoirs", "true accounts", "serial killers", "murder mayhem",
        "sciences humaines", "sciences humaines et sociales", "philosophie", "psychologie",
        "developpement personnel", "arts et spectacles",
    )
    // Les deux premières : une même étiquette coupée à ses virgules par le fichier.
    put(Genre.PRATIQUE, "internet gestion de la messagerie", "navigateur", "bureautique", "dictionnaires de langage")
}

private val NOVEL_SUBJECTS = setOf(
    "roman", "romans", "fiction", "genre fiction", "litterature", "literature fiction",
    "litterature americaine", "litterature francaise", "litterature anglaise", "litterature italienne",
    "litterature russe", "litterature danoise", "litt sud americaine", "russie", "etranger",
    "roman psychologique", "psychological fiction", "bildungsromans", "fable politique",
    "gay lesbian", "lesbian", "foreign language fiction",
)
