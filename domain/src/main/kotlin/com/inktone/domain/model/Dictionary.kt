package com.inktone.domain.model

import com.inktone.domain.valueobject.ContentLanguage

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
}

/** Article d'un dictionnaire. [headword] est la forme du dictionnaire, pas toujours celle cherchée. */
data class DictionaryEntry(
    val headword: String,
    val dictionaryName: String,
    val definition: String,
    val isHtml: Boolean = false,
)

/**
 * Formes à essayer pour trouver [term], de la plus fidèle à la plus éloignée : le mot tel quel, sans
 * son élision (« l'arbre »), en minuscules, puis au singulier. L'appelant s'arrête à la première
 * trouvée et affiche l'article sous son propre mot-vedette : le lecteur voit quelle forme a répondu.
 */
fun dictionaryLookupForms(term: String, language: ContentLanguage): List<String> {
    val word = term.trim { !it.isLetterOrDigit() }
        .replace(Regex("\\s+"), " ")
        .replace('’', '\'')
        .replace('ʼ', '\'')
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
    val bare = when (language) {
        ContentLanguage.FRENCH -> word.replaceFirst(FRENCH_ELISION, "")
        else -> word.removeSuffix("'s")
    }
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

private val FRENCH_ELISION = Regex("^(?:[ldjmtsnc]|qu|jusqu|lorsqu|puisqu|quoiqu)'(?=.)", RegexOption.IGNORE_CASE)
