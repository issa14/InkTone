package com.inktone.domain.model

/**
 * Début d'un fichier du livre, lu sans l'analyser en entier : son premier titre ([heading]), le
 * début de son texte ([leadText]) et la longueur de ce texte. De quoi titrer un sommaire de
 * remplacement quand celui du livre ne guide pas ([replacementTableOfContents]).
 */
data class ChapterOpening(
    val heading: String?,
    val leadText: String,
    val textLength: Int,
) {
    init {
        require(heading == null || heading.isNotBlank()) { "heading ne peut pas être vide" }
        require(textLength >= 0) { "textLength ne peut pas être négatif" }
        require(leadText.length <= textLength) { "leadText ne peut pas dépasser le texte" }
    }

    companion object {
        val EMPTY = ChapterOpening(heading = null, leadText = "", textLength = 0)
    }
}

/** Fichiers au moins, et texte par fichier, au-delà desquels un sommaire visant 1 ou 2 fichiers ne guide pas. */
private const val MIN_CONTENT_CHAPTERS = 8
private const val CONTENT_CHAPTER_LENGTH = 1_500
private const val MAX_TARGETED_FILES = 2

/** Texte au-delà duquel un fichier n'est pas une simple annonce de partie. */
private const val PART_MAX_LENGTH = 60
private const val EXCERPT_LENGTH = 40

/**
 * Vrai quand le sommaire du livre mérite d'être vérifié par [replacementTableOfContents] : quelques
 * entrées seulement, visant au plus deux fichiers d'un livre qui en compte au moins huit (des
 * renvois de notes, un lien vers la seule page de titre). Un sommaire d'au moins huit entrées est
 * voulu, même quand ses cibles sont fausses, et reste. Ne lit aucun fichier.
 */
fun isTableOfContentsSuspect(tableOfContents: List<TableOfContentsEntry>, chapterCount: Int): Boolean {
    val targets = tableOfContents.flatEntries()
    return chapterCount >= MIN_CONTENT_CHAPTERS &&
        targets.size < MIN_CONTENT_CHAPTERS &&
        targets.mapTo(mutableSetOf()) { it.chapterIndex }.size <= MAX_TARGETED_FILES
}

/**
 * Sommaire tiré des fichiers du livre ([openings], dans l'ordre des chapitres), ou null quand le
 * sommaire du livre guide assez ou que les fichiers n'en donnent pas de meilleur.
 *
 * Chaque fichier devient une entrée titrée par son premier titre (« 1. » devient « Chapitre 1 »),
 * ou par le début de son texte. Un fichier qui ne contient qu'une annonce de partie
 * (« Deuxième partie ») devient le parent des fichiers titrés qui le suivent. Les fichiers vides
 * (couverture en image) sont omis.
 */
fun replacementTableOfContents(
    tableOfContents: List<TableOfContentsEntry>,
    openings: List<ChapterOpening>,
    bookTitle: String?,
): List<TableOfContentsEntry>? {
    if (!isTableOfContentsSuspect(tableOfContents, openings.size)) return null
    if (openings.count { it.textLength >= CONTENT_CHAPTER_LENGTH } < MIN_CONTENT_CHAPTERS) return null

    val top = mutableListOf<TableOfContentsEntry>()
    var part: PartBuilder? = null
    fun closePart() {
        val built = part ?: return
        // Les fichiers sans titre après le dernier chapitre de la partie (notes, publicité de
        // l'éditeur) n'en font pas partie.
        val lastHeaded = built.children.indexOfLast { it.second }
        top += TableOfContentsEntry(built.title, built.chapterIndex, built.children.take(lastHeaded + 1).map { it.first })
        top += built.children.drop(lastHeaded + 1).map { it.first }
        part = null
    }
    openings.forEachIndexed { index, opening ->
        if (opening.textLength == 0) return@forEachIndexed
        val partTitle = opening.takeIf { it.textLength <= PART_MAX_LENGTH }
            ?.let { partTitleOf(it.heading ?: it.leadText) }
        if (partTitle != null) {
            closePart()
            part = PartBuilder(partTitle, index)
            return@forEachIndexed
        }
        val heading = opening.heading?.cleanedForDisplay()
            ?.takeIf { it.isNotBlank() && !it.equals(bookTitle?.cleanedForDisplay(), ignoreCase = true) }
        val numbered = if (heading == null) LEADING_NUMBER.find(opening.leadText)?.groupValues?.get(1) else null
        val title = heading?.let(::chapterTitleOf) ?: numbered?.let { "Chapitre $it" } ?: excerptOf(opening.leadText)
        part?.children?.add(TableOfContentsEntry(title, index) to (heading != null || numbered != null))
            ?: top.add(TableOfContentsEntry(title, index))
    }
    closePart()
    return top.takeIf { it.isNotEmpty() }
}

private val NUMBERED_CHAPTER = Regex("""Chapitre \S+""")

/**
 * Titre qui situe [title] dans le livre : « Chapitre 1 » revient dans chaque partie et, seul, ne dit
 * pas où l'on est ; il est alors précédé du titre de son parent (« Deuxième partie · Chapitre 1 »).
 */
fun situatedChapterTitle(parentTitle: String?, title: String): String {
    val parent = parentTitle?.trim()?.takeIf { it.isNotEmpty() && NUMBERED_CHAPTER.matches(title) }
    return parent?.let { "$it · $title" } ?: title
}

/** Sommaire dont chaque titre est situé par [situatedChapterTitle], pour un titre lu hors du sommaire. */
fun List<TableOfContentsEntry>.withSituatedTitles(parentTitle: String? = null): List<TableOfContentsEntry> =
    map { entry ->
        entry.copy(
            title = situatedChapterTitle(parentTitle, entry.title.trim()),
            children = entry.children.withSituatedTitles(entry.title),
        )
    }

private class PartBuilder(val title: String, val chapterIndex: Int) {
    /** Entrées de la partie, avec vrai pour celles titrées par le livre. */
    val children = mutableListOf<Pair<TableOfContentsEntry, Boolean>>()
}

private fun List<TableOfContentsEntry>.flatEntries(): List<TableOfContentsEntry> =
    flatMap { listOf(it) + it.children.flatEntries() }

/** Numéro de chapitre posé en tête du texte, hors titre (« 1 Noire était la mer… »). */
private val LEADING_NUMBER = Regex("""^(\d{1,3})\.?\s+\p{Lu}""")

private val BARE_NUMBER = Regex("""^(\d{1,3}|[IVXLC]{1,7})\.?$""")

/** Un titre réduit à un numéro (« 1. », « XIII ») ne dit rien seul : il devient « Chapitre N ». */
private fun chapterTitleOf(heading: String): String =
    if (BARE_NUMBER.matches(heading)) "Chapitre ${heading.removeSuffix(".")}" else heading

private fun excerptOf(text: String): String {
    val clean = text.cleanedForDisplay()
    if (clean.length <= EXCERPT_LENGTH) return clean
    val cut = clean.lastIndexOf(' ', EXCERPT_LENGTH).takeIf { it > EXCERPT_LENGTH / 2 } ?: EXCERPT_LENGTH
    return clean.take(cut).trimEnd(',', ';', ':', '.', ' ') + "…"
}

private val PART_WORD = Regex("""partie|livre|tome|acte""", RegexOption.IGNORE_CASE)
private val ORDINAL = Regex(
    """premi(er|[eè]re)|seconde?|deuxi[eè]me|troisi[eè]me|quatri[eè]me|cinqui[eè]me|sixi[eè]me|septi[eè]me|""" +
        """huiti[eè]me|neuvi[eè]me|dixi[eè]me|derni[eè]re?|\d{1,2}(e|re|er|ème)?|[ivx]{1,5}|un|une|deux|trois|""" +
        """quatre|cinq|six|sept|huit|neuf|dix""",
    RegexOption.IGNORE_CASE,
)

/**
 * Titre d'une annonce de partie (« Première partie », « Livre II »), ou null. Les espaces sont
 * ignorés pour la reconnaître, puis remis entre le mot et son rang : une numérisation coupe parfois
 * les mots (« TR OISIÈME PA RTIE »).
 */
private fun partTitleOf(text: String): String? {
    val compact = text.cleanedForDisplay().replace(Regex("""\s+"""), "")
    val word = PART_WORD.find(compact) ?: return null
    val before = compact.substring(0, word.range.first)
    val after = compact.substring(word.range.last + 1)
    val title = when {
        before.isEmpty() && ORDINAL.matches(after) -> "${word.value} $after"
        after.isEmpty() && ORDINAL.matches(before) -> "$before ${word.value}"
        else -> return null
    }
    return if (title == title.uppercase()) title.lowercase().replaceFirstChar { it.titlecase() } else title
}
