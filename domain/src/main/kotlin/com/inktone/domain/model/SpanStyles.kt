package com.inktone.domain.model

/**
 * Masque de bits pour les styles de texte inline.
 *
 * Chaque bit représente un style sémantique indépendant. L'utilisation d'un
 * bitmask plutôt que d'une `Set<Style>` ou d'une sealed class évite
 * l'allocation par span et permet le test de combinaison en O(1) via
 * `styles.contains(STRONG)`.
 *
 * ## Mapping sémantique → visuel
 *
 * Le mapping de ces styles vers des [androidx.compose.ui.text.SpanStyle]
 * (gras, italique, soulignement, etc.) est UNIQUEMENT fait dans la couche
 * présentation (`BookBlockStyleMapper`). Le domaine reste pur.
 *
 * ## Correspondance HTML
 *
 * | Style       | Éléments HTML        |
 * |-------------|---------------------|
 * | STRONG      | `<strong>`, `<b>`    |
 * | EMPHASIS    | `<em>`, `<i>`        |
 * | INSERTED    | `<ins>`, `<u>`       |
 * | DELETED     | `<del>`, `<s>`       |
 * | SUPERSCRIPT | `<sup>`              |
 * | SUBSCRIPT   | `<sub>`              |
 * | REFERENCE   | `<a href>`           |
 * | SMALL_CAPS  | CSS `font-variant: small-caps` |
 * | MONOSPACE   | `<code>`, `<pre>`, `<kbd>`, `<samp>`, `<tt>`, CSS `font-family: monospace` |
 * | UPPERCASE, LOWERCASE, CAPITALIZE | CSS `text-transform` |
 *
 * Petites capitales et casse ne changent que l'affichage : le texte, lu par la narration et la
 * recherche, reste celui du livre.
 */
@JvmInline
value class SpanStyles(val mask: Int) {
    companion object {
        val NONE = SpanStyles(0)
        val STRONG = SpanStyles(1 shl 0)
        val EMPHASIS = SpanStyles(1 shl 1)
        val INSERTED = SpanStyles(1 shl 2)
        val DELETED = SpanStyles(1 shl 3)
        val SUPERSCRIPT = SpanStyles(1 shl 4)
        val SUBSCRIPT = SpanStyles(1 shl 5)
        val REFERENCE = SpanStyles(1 shl 6)
        val SMALL_CAPS = SpanStyles(1 shl 7)
        val MONOSPACE = SpanStyles(1 shl 8)
        val UPPERCASE = SpanStyles(1 shl 9)
        val LOWERCASE = SpanStyles(1 shl 10)
        val CAPITALIZE = SpanStyles(1 shl 11)

        /** Les trois casses exclusives de `text-transform`. */
        val CASE_TRANSFORMS = UPPERCASE + LOWERCASE + CAPITALIZE
    }

    /** Combine deux masques (OU binaire). */
    operator fun plus(other: SpanStyles): SpanStyles = SpanStyles(mask or other.mask)

    /** Retire les styles de [other] : un style annulé par le CSS (`font-style: normal`). */
    operator fun minus(other: SpanStyles): SpanStyles = SpanStyles(mask and other.mask.inv())

    /** Vérifie si ce masque contient [other]. */
    operator fun contains(other: SpanStyles): Boolean = (mask and other.mask) == other.mask

    /** Vrai si aucun style n'est actif. */
    fun isEmpty(): Boolean = mask == 0

    override fun toString(): String = buildString {
        append("SpanStyles(")
        val parts = mutableListOf<String>()
        if (STRONG in this@SpanStyles) parts += "STRONG"
        if (EMPHASIS in this@SpanStyles) parts += "EMPHASIS"
        if (INSERTED in this@SpanStyles) parts += "INSERTED"
        if (DELETED in this@SpanStyles) parts += "DELETED"
        if (SUPERSCRIPT in this@SpanStyles) parts += "SUPERSCRIPT"
        if (SUBSCRIPT in this@SpanStyles) parts += "SUBSCRIPT"
        if (REFERENCE in this@SpanStyles) parts += "REFERENCE"
        if (SMALL_CAPS in this@SpanStyles) parts += "SMALL_CAPS"
        if (MONOSPACE in this@SpanStyles) parts += "MONOSPACE"
        if (UPPERCASE in this@SpanStyles) parts += "UPPERCASE"
        if (LOWERCASE in this@SpanStyles) parts += "LOWERCASE"
        if (CAPITALIZE in this@SpanStyles) parts += "CAPITALIZE"
        append(parts.joinToString("|"))
        append(")")
    }
}
