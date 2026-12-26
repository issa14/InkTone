package com.inktone.domain.model

import com.inktone.domain.valueobject.ContentLanguage

/** Langue des mots d'un dictionnaire et langue qui les explique, en étiquettes BCP 47. */
data class DictionaryLanguages(val source: String, val target: String) {
    /** Un dictionnaire d'une langue à une autre traduit ; il ne définit pas. */
    val isTranslation: Boolean get() = source != target

    companion object {
        /** StarDict ne déclare pas les langues : les sources proposées par l'app les écrivent à la fin du nom. */
        fun ofName(name: String): DictionaryLanguages? {
            FREEDICT_NAME.find(name)?.destructured?.let { (source, target) -> return DictionaryLanguages(source, target) }
            val (source, target) = READER_DICT_NAME.find(name)?.destructured ?: return null
            return DictionaryLanguages(source.lowercase(), target.lowercase().ifEmpty { source.lowercase() })
        }

        private val FREEDICT_NAME = Regex("""FreeDict.*\(([a-z]{2,3})-([a-z]{2,3})\)\s*$""")
        private val READER_DICT_NAME = Regex("""^reader\.dict ([A-Z]{2,3})(?:-([A-Z]{2,3}))?\s*$""")
    }
}

/** Dictionnaire hors ligne importé par le lecteur. */
data class InstalledDictionary(
    val id: String,
    val name: String,
    val wordCount: Int,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
        require(name.isNotBlank()) { "name ne peut pas être vide" }
        require(wordCount >= 0) { "wordCount doit être positif ou nul" }
    }

    /** `null` pour un dictionnaire ajouté par fichier dont le nom ne dit rien : il passe pour un dictionnaire de définitions. */
    val languages: DictionaryLanguages? get() = DictionaryLanguages.ofName(name)

    /** Vrai si ce dictionnaire peut répondre à un mot de [language] ; une langue inconnue n'écarte rien. */
    fun covers(language: String?): Boolean = language == null || languages.let { it == null || it.source == language }

    fun defines(language: String?): Boolean = covers(language) && languages?.isTranslation != true
}

/** Article d'un dictionnaire. [headword] est la forme du dictionnaire, pas toujours celle cherchée. */
data class DictionaryEntry(
    val headword: String,
    val dictionaryName: String,
    val definition: String,
    val isHtml: Boolean = false,
    /** Le mot dans une autre langue, et non son sens. */
    val isTranslation: Boolean = false,
)

/**
 * Formes à essayer pour trouver [term], de la plus fidèle à la plus éloignée : le mot tel quel, sans
 * son élision (« l'arbre »), en minuscules, puis au singulier. L'appelant s'arrête à la première
 * trouvée et affiche l'article sous son propre mot-vedette : le lecteur voit quelle forme a répondu.
 */
fun dictionaryLookupForms(term: String, language: ContentLanguage): List<String> {
    val word = term.asDictionaryWord()
    if (word.isEmpty()) return emptyList()

    val forms = LinkedHashSet<String>()
    fun add(form: String) {
        if (form.isEmpty()) return
        listOf(form, form.lowercase()).forEach { cased ->
            forms += cased
            if ('\'' in cased) forms += cased.replace('\'', '’')
        }
    }
    add(word)
    val bare = word.withoutElision(language)
    add(bare)
    val lower = bare.lowercase()
    when (language) {
        ContentLanguage.FRENCH -> {
            if (lower.endsWith("aux") && lower.length > 4) add(lower.dropLast(2) + "l")
            if (lower.length > 3 && (lower.endsWith("s") || lower.endsWith("x"))) add(lower.dropLast(1))
            if (lower.length > 4 && lower.endsWith("es")) add(lower.dropLast(2))
            if (lower.length > 3 && lower.endsWith("e")) add(lower.dropLast(1))
        }
        else -> {
            if (lower.length > 4 && lower.endsWith("ies")) add(lower.dropLast(3) + "y")
            if (lower.length > 3 && lower.endsWith("s") && !lower.endsWith("ss")) add(lower.dropLast(1))
            if (lower.length > 4 && lower.endsWith("es")) add(lower.dropLast(2))
        }
    }
    return forms.toList()
}

/** Mot tel que le lecteur l'a sous les yeux, sans son élision : de quoi le retenir quand aucun article ne donne sa forme de base. */
fun bareDictionaryWord(term: String, language: ContentLanguage): String = term.asDictionaryWord().withoutElision(language)

private fun String.asDictionaryWord(): String = trim { !it.isLetterOrDigit() }
    .replace(Regex("\\s+"), " ")
    .replace('’', '\'')
    .replace('ʼ', '\'')

private fun String.withoutElision(language: ContentLanguage): String = when (language) {
    ContentLanguage.FRENCH -> replaceFirst(FRENCH_ELISION, "")
    else -> removeSuffix("'s")
}

private val FRENCH_ELISION = Regex("^(?:[ldjmtsnc]|qu|jusqu|lorsqu|puisqu|quoiqu)'(?=.)", RegexOption.IGNORE_CASE)
