package com.inktone.infrastructure.parser

import com.inktone.domain.model.BlockAlignment
import com.inktone.domain.model.ListMarkerStyle
import org.jsoup.nodes.Element

/**
 * Effet du CSS sur un élément, limité à ce que le modèle de texte sait rendre : italique, gras,
 * centrage et contenu masqué (audit UX D16). `null` = non précisé.
 */
internal data class CssEffect(
    val italic: Boolean? = null,
    val bold: Boolean? = null,
    val hidden: Boolean? = null,
    /** `text-align` : centre, fin (droite), début pour tout autre valeur (le justifié relève du réglage du lecteur). */
    val align: BlockAlignment? = null,
    /** `text-indent` en em ; `null` = non précisé, 0 = aucun retrait. */
    val indentEm: Float? = null,
    /** `list-style-type`, ou le type de `list-style` ; `null` = non précisé. */
    val listStyle: CssListStyle? = null,
    /** `font-variant` : petites capitales, ou `false` pour `normal`. */
    val smallCaps: Boolean? = null,
    /** `font-family` qui nomme une police à chasse fixe ; jamais `false` : une autre famille ne retire rien. */
    val monospace: Boolean? = null,
    val textTransform: CssTextTransform? = null,
) {
    /** [other] l'emporte là où il précise quelque chose. */
    fun overriddenBy(other: CssEffect) = CssEffect(
        italic = other.italic ?: italic,
        bold = other.bold ?: bold,
        hidden = other.hidden ?: hidden,
        align = other.align ?: align,
        indentEm = other.indentEm ?: indentEm,
        listStyle = other.listStyle ?: listStyle,
        smallCaps = other.smallCaps ?: smallCaps,
        monospace = other.monospace ?: monospace,
        textTransform = other.textTransform ?: textTransform,
    )

    val isEmpty get() = this == EMPTY

    private companion object {
        val EMPTY = CssEffect()
    }
}

/** `text-transform` que le lecteur sait rendre. */
internal enum class CssTextTransform { NONE, UPPERCASE, LOWERCASE, CAPITALIZE }

/** Type de marque de liste demandé par le CSS ; [style] `null` : `none`, aucune marque. */
internal data class CssListStyle(val style: ListMarkerStyle?)

private data class CssRule(val tag: String?, val classes: Set<String>, val id: String?, val effect: CssEffect)

/** Feuille de style réduite aux sélecteurs simples ; tout autre sélecteur est ignoré. */
internal class StyleSheet private constructor(private val rules: List<CssRule>) {

    fun effectFor(element: Element): CssEffect {
        if (rules.isEmpty()) return CssEffect()
        // Lus une fois par élément : classNames() recrée un ensemble à chaque appel.
        val name = element.normalName()
        val id = element.id()
        val classes = element.classNames()
        var result = CssEffect()
        for (rule in rules) {
            if (rule.tag != null && rule.tag != name) continue
            if (rule.id != null && rule.id != id) continue
            if (!classes.containsAll(rule.classes)) continue
            result = result.overriddenBy(rule.effect)
        }
        return result
    }

    /** Règles de [this] puis de [other], dans cet ordre : la dernière qui s'applique l'emporte. */
    operator fun plus(other: StyleSheet): StyleSheet = when {
        other.rules.isEmpty() -> this
        rules.isEmpty() -> other
        else -> StyleSheet(rules + other.rules)
    }

    companion object {
        val EMPTY = StyleSheet(emptyList())

        fun parse(css: String): StyleSheet {
            val rules = mutableListOf<CssRule>()
            val text = stripAtRules(css.replace(COMMENT, ""))
            // Parcours par position, sans recopier le reste de la feuille à chaque règle.
            var start = 0
            while (true) {
                val open = text.indexOf('{', start)
                if (open < 0) break
                val close = text.indexOf('}', open)
                if (close < 0) break
                val effect = parseDeclarations(text.substring(open + 1, close))
                if (!effect.isEmpty) {
                    for (selector in text.substring(start, open).split(',')) {
                        simpleRule(selector.trim(), effect)?.let(rules::add)
                    }
                }
                start = close + 1
            }
            return StyleSheet(rules)
        }

        private val COMMENT = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        private val SIMPLE = Regex("^([a-zA-Z][a-zA-Z0-9]*)?((?:\\.[\\w-]+)*)(?:#([\\w-]+))?$")

        private fun simpleRule(selector: String, effect: CssEffect): CssRule? {
            if (selector.isEmpty()) return null
            val match = SIMPLE.matchEntire(selector) ?: return null
            val tag = match.groupValues[1].lowercase().ifEmpty { null }
            val classes = match.groupValues[2].split('.').filter { it.isNotEmpty() }.toSet()
            val id = match.groupValues[3].ifEmpty { null }
            if (tag == null && classes.isEmpty() && id == null) return null
            return CssRule(tag, classes, id, effect)
        }

        /** Retire les règles `@...` (`@media`, `@font-face`, `@page`), accolades imbriquées comprises. */
        private fun stripAtRules(css: String): String {
            val out = StringBuilder()
            var i = 0
            while (i < css.length) {
                if (css[i] == '@') {
                    val open = css.indexOf('{', i)
                    val semi = css.indexOf(';', i)
                    if (open < 0 || (semi in 0 until open)) {
                        i = if (semi < 0) css.length else semi + 1
                        continue
                    }
                    var depth = 0
                    var j = open
                    while (j < css.length) {
                        if (css[j] == '{') depth++
                        if (css[j] == '}') { depth--; if (depth == 0) break }
                        j++
                    }
                    i = j + 1
                } else {
                    out.append(css[i]); i++
                }
            }
            return out.toString()
        }
    }
}

/** Déclarations CSS (`font-style: italic; ...`), du `style` d'un élément ou du corps d'une règle. */
internal fun parseDeclarations(block: String): CssEffect {
    var effect = CssEffect()
    for (declaration in block.split(';')) {
        val name = declaration.substringBefore(':', "").trim().lowercase()
        val value = declaration.substringAfter(':', "").substringBefore("!important").trim().lowercase()
        if (name.isEmpty() || value.isEmpty()) continue
        effect = effect.overriddenBy(
            when (name) {
                "font-style" -> when {
                    value.startsWith("italic") || value.startsWith("oblique") -> CssEffect(italic = true)
                    value == "normal" -> CssEffect(italic = false)
                    else -> CssEffect()
                }
                "font-weight" -> when {
                    value == "bold" || value == "bolder" || (value.toIntOrNull() ?: 0) >= 600 -> CssEffect(bold = true)
                    value == "normal" || value == "lighter" || (value.toIntOrNull() ?: 1000) < 600 -> CssEffect(bold = false)
                    else -> CssEffect()
                }
                "display" -> if (value == "none") CssEffect(hidden = true) else CssEffect(hidden = false)
                "text-align" -> CssEffect(
                    align = when (value) {
                        "center", "-webkit-center" -> BlockAlignment.CENTER
                        "right", "end", "-webkit-right" -> BlockAlignment.END
                        else -> BlockAlignment.START
                    },
                )
                "text-indent" -> parseEmLength(value)?.let { CssEffect(indentEm = it.coerceIn(0f, MAX_INDENT_EM)) } ?: CssEffect()
                "visibility" -> if (value == "hidden") CssEffect(hidden = true) else CssEffect()
                "font-variant", "font-variant-caps" -> when (value) {
                    "small-caps", "all-small-caps" -> CssEffect(smallCaps = true)
                    "normal" -> CssEffect(smallCaps = false)
                    else -> CssEffect()
                }
                "font-family" -> if (value.split(',').any { it.trim().trim('"', '\'') in MONOSPACE_FAMILIES }) {
                    CssEffect(monospace = true)
                } else {
                    CssEffect()
                }
                "text-transform" -> when (value) {
                    "uppercase" -> CssEffect(textTransform = CssTextTransform.UPPERCASE)
                    "lowercase" -> CssEffect(textTransform = CssTextTransform.LOWERCASE)
                    "capitalize" -> CssEffect(textTransform = CssTextTransform.CAPITALIZE)
                    "none" -> CssEffect(textTransform = CssTextTransform.NONE)
                    else -> CssEffect()
                }
                "list-style-type" -> listStyleOf(value)?.let { CssEffect(listStyle = it) } ?: CssEffect()
                // Raccourci : le premier mot qui nomme un type ; une image (`url(...)`) seule n'en change rien.
                "list-style" -> value.split(' ').firstNotNullOfOrNull { listStyleOf(it) }?.let { CssEffect(listStyle = it) } ?: CssEffect()
                else -> CssEffect()
            },
        )
    }
    return effect
}

/** Familles à chasse fixe : le générique `monospace`, et les polices de code les plus citées sans lui. */
private val MONOSPACE_FAMILIES = setOf("monospace", "courier", "courier new", "consolas", "menlo", "monaco", "lucida console")

/** Type de liste nommé par [keyword] ; `null` pour un type que le lecteur ne dessine pas (grec, chaîne...). */
private fun listStyleOf(keyword: String): CssListStyle? = when (keyword.trim()) {
    "none" -> CssListStyle(null)
    "disc" -> CssListStyle(ListMarkerStyle.DISC)
    "circle" -> CssListStyle(ListMarkerStyle.CIRCLE)
    "square" -> CssListStyle(ListMarkerStyle.SQUARE)
    "decimal", "decimal-leading-zero" -> CssListStyle(ListMarkerStyle.DECIMAL)
    "lower-alpha", "lower-latin" -> CssListStyle(ListMarkerStyle.LOWER_ALPHA)
    "upper-alpha", "upper-latin" -> CssListStyle(ListMarkerStyle.UPPER_ALPHA)
    "lower-roman" -> CssListStyle(ListMarkerStyle.LOWER_ROMAN)
    "upper-roman" -> CssListStyle(ListMarkerStyle.UPPER_ROMAN)
    else -> null
}

/** Plus grand retrait de première ligne retenu : au-delà, c'est une mise en page, pas un retrait de paragraphe. */
private const val MAX_INDENT_EM = 3f

/** Longueur CSS en em (`1.5em`, `1rem`, `16px`, `12pt`) ; `null` pour un pourcentage, un mot-clé ou un format inconnu. */
internal fun parseEmLength(value: String): Float? {
    val match = Regex("^(-?[0-9]*\\.?[0-9]+)\\s*(em|rem|px|pt|)$").matchEntire(value.trim()) ?: return null
    val number = match.groupValues[1].toFloatOrNull() ?: return null
    return when (match.groupValues[2]) {
        "em", "rem" -> number
        "px" -> number / 16f
        "pt" -> number / 12f
        else -> if (number == 0f) 0f else null
    }
}
