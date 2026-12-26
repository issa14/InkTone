package com.inktone.domain.model

import com.inktone.domain.valueobject.Locator

/** Mot cherché dans un dictionnaire hors ligne et retenu, avec l'endroit où le lecteur l'a rencontré. */
data class VocabularyWord(
    /** Mot-vedette de l'article : « chevaux » se retient sous « cheval ». */
    val headword: String,
    val definition: String,
    /** Phrase où le mot a été cherché, `null` si elle est inconnue. */
    val sentence: String?,
    /** Gardé à part : le mot survit à son livre. */
    val bookTitle: String?,
    val publicationId: String?,
    val locator: Locator?,
    val lookedUpAt: Long,
    /** Un mot cherché de nouveau était oublié : ses rappels repartent du début. */
    val review: VocabularyReview = VocabularyReview(),
) {
    init {
        require(headword.isNotBlank()) { "headword ne peut pas être vide" }
    }

    /**
     * Ce qu'il faut garder quand le même mot arrive d'un autre appareil. La dernière recherche
     * l'emporte ; à recherche égale, la dernière réponse, qui repousse toujours la révision plus loin.
     */
    fun mergedWith(other: VocabularyWord): VocabularyWord = when {
        other.lookedUpAt > lookedUpAt -> other
        other.lookedUpAt == lookedUpAt && other.review.nextAt > review.nextAt -> copy(review = other.review)
        else -> this
    }

    companion object {
        /** Identifiant de la [SyncTombstone] d'un mot, distinct de ceux des signets et des notes. */
        fun tombstoneId(headword: String): String = "word:$headword"
    }
}

/** Définition en une ligne de texte simple, coupée entre deux mots : de quoi se rappeler le sens. */
fun DictionaryEntry.definitionExcerpt(maxLength: Int = 240): String {
    val text = if (isHtml) definition.trimStart().replace(PRONUNCIATION, "").replace(NEXT_ITEM, " · ").replace(INLINE_TAG, "").replace(HTML_TAG, " ").replaceHtmlEntities() else definition
    val line = text.replace(BLANKS, " ").trim().removePrefix(headword).trimStart(' ', ',', ':', '-', '–', '—')
    if (line.length <= maxLength) return line
    return line.take(maxLength).substringBeforeLast(' ').trimEnd(',', ';', ':', ' ') + "…"
}

private fun String.replaceHtmlEntities(): String = HTML_ENTITY.replace(this) { match ->
    val name = match.groupValues[1]
    when {
        name.startsWith("#x") -> name.drop(2).toIntOrNull(16)?.asCharacter()
        name.startsWith("#") -> name.drop(1).toIntOrNull()?.asCharacter()
        else -> NAMED_ENTITIES[name]
    } ?: match.value
}

private fun Int.asCharacter(): String? = takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) }

// Une balise de mise en forme ne sépare pas deux mots, une balise de bloc si.
private val INLINE_TAG = Regex("</?(?:a|abbr|b|em|font|i|small|span|strong|sub|sup|u)(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE)
private val NEXT_ITEM = Regex("</li>(?:\\s|</?[ou]l\\b[^>]*>)*<li>", RegexOption.IGNORE_CASE)

// Ligne « \dɔʁ.miʁ\ » ou « UK: /wɒz/ », en tête des articles tirés du Wiktionnaire : elle n'aide pas à se rappeler le sens.
private val PRONUNCIATION = Regex("^[^<\\n]*[/\\\\]\\s*(?=<p>)")
private val HTML_TAG = Regex("<[^>]*>")
private val HTML_ENTITY = Regex("&(#x[0-9A-Fa-f]+|#\\d+|[a-z]+);")
private val BLANKS = Regex("\\s+")
private val NAMED_ENTITIES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")
