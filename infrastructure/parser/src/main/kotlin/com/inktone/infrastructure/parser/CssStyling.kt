package com.inktone.infrastructure.parser

import com.inktone.domain.model.BlockAlignment
import com.inktone.domain.model.BlockDirection
import com.inktone.domain.model.ListMarkerStyle
import org.jsoup.nodes.Element
import org.jsoup.select.Evaluator
import org.jsoup.select.QueryParser
import org.jsoup.select.Selector
import kotlin.math.roundToInt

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
    /** `text-indent` ; `null` = non précisé, 0 = aucun retrait. */
    val indent: CssLength? = null,
    /** `list-style-type`, ou le type de `list-style` ; `null` = non précisé. */
    val listStyle: CssListStyle? = null,
    /** `font-variant` : petites capitales, ou `false` pour `normal`. */
    val smallCaps: Boolean? = null,
    /** `font-family` qui nomme une police à chasse fixe ; jamais `false` : une autre famille ne retire rien. */
    val monospace: Boolean? = null,
    val textTransform: CssTextTransform? = null,
    val fontSize: CssFontSize? = null,
    /**
     * Marges et retraits intérieurs de côté ; négatifs permis. Gauche et droite
     * sont physiques ; `*-inline-start` suit le sens d'écriture. Le parseur en tire le retrait de
     * début de l'élément selon son sens.
     */
    val marginLeft: CssLength? = null,
    val marginRight: CssLength? = null,
    val marginInlineStart: CssLength? = null,
    val paddingLeft: CssLength? = null,
    val paddingRight: CssLength? = null,
    val paddingInlineStart: CssLength? = null,
    /** `direction` ; `null` = non précisé. */
    val direction: BlockDirection? = null,
    /** `margin-top` et `margin-bottom` : un pourcentage s'y rapporte aussi à la largeur. */
    val marginTop: CssLength? = null,
    val marginBottom: CssLength? = null,
    /** `padding-top` et `padding-bottom`. */
    val paddingTop: CssLength? = null,
    val paddingBottom: CssLength? = null,
    /** `font-family` : ses noms dans l'ordre, en minuscules et sans guillemets. */
    val fontFamilies: List<String>? = null,
    /** `color` en `0xRRGGBB` ; `initial` vaut le noir d'un navigateur. */
    val color: Int? = null,
    /** `vertical-align` d'un texte : au-dessus (`true`) ou au-dessous (`false`) de sa ligne. */
    val raised: Boolean? = null,
) {
    /** [other] l'emporte là où il précise quelque chose. */
    fun overriddenBy(other: CssEffect) = CssEffect(
        italic = other.italic ?: italic,
        bold = other.bold ?: bold,
        hidden = other.hidden ?: hidden,
        align = other.align ?: align,
        indent = other.indent ?: indent,
        listStyle = other.listStyle ?: listStyle,
        smallCaps = other.smallCaps ?: smallCaps,
        monospace = other.monospace ?: monospace,
        textTransform = other.textTransform ?: textTransform,
        fontSize = other.fontSize ?: fontSize,
        marginLeft = other.marginLeft ?: marginLeft,
        marginRight = other.marginRight ?: marginRight,
        marginInlineStart = other.marginInlineStart ?: marginInlineStart,
        paddingLeft = other.paddingLeft ?: paddingLeft,
        paddingRight = other.paddingRight ?: paddingRight,
        paddingInlineStart = other.paddingInlineStart ?: paddingInlineStart,
        direction = other.direction ?: direction,
        marginTop = other.marginTop ?: marginTop,
        marginBottom = other.marginBottom ?: marginBottom,
        paddingTop = other.paddingTop ?: paddingTop,
        paddingBottom = other.paddingBottom ?: paddingBottom,
        fontFamilies = other.fontFamilies ?: fontFamilies,
        color = other.color ?: color,
        raised = other.raised ?: raised,
    )

    val isEmpty get() = this == EMPTY

    private companion object {
        val EMPTY = CssEffect()
    }
}

/**
 * `font-size` : [value] fois la taille du parent si [relative] (`em`, `%`, `smaller`), sinon fois
 * le texte courant d'un navigateur, 16 px (`rem`, `px`, `pt`, mots-clés absolus).
 */
internal data class CssFontSize(val relative: Boolean, val value: Float)

/**
 * Règle `@font-face` dont le fichier est lisible par Android (TrueType ou OpenType) : [src]
 * tel qu'écrit, relatif à la feuille qui le déclare.
 */
internal data class CssFontFace(val family: String, val src: String, val weight: Int, val italic: Boolean)

/** `text-transform` que le lecteur sait rendre. */
internal enum class CssTextTransform { NONE, UPPERCASE, LOWERCASE, CAPITALIZE }

/** Type de marque de liste demandé par le CSS ; [style] `null` : `none`, aucune marque. */
internal data class CssListStyle(val style: ListMarkerStyle?)

/**
 * Règle compilée : son sélecteur évalué par Jsoup, sa spécificité et son rang dans la feuille,
 * qui départagent deux règles qui s'appliquent au même élément.
 */
private class CssRule(val evaluator: Evaluator, val key: RuleKey, val specificity: Int, val order: Int, val effect: CssEffect)

/** Dernier maillon qu'un élément doit porter pour qu'une règle puisse le viser. */
private sealed interface RuleKey {
    data class Id(val id: String) : RuleKey
    data class Class(val name: String) : RuleKey
    data class Tag(val name: String) : RuleKey
    data object Any : RuleKey
}

/**
 * Feuille de style : sélecteurs de Jsoup (descendant, enfant, frères, attributs, pseudo-classes
 * structurelles), cascade par spécificité puis par ordre. Une règle qui vise un pseudo-élément
 * (`::first-letter`, `:before`…) ou un état (`:hover`) ne s'applique pas au contenu ; un sélecteur
 * que Jsoup ne sait pas lire est ignoré.
 *
 * Les règles sont indexées par le dernier maillon de leur sélecteur (id, classe, balise) : un
 * élément n'évalue que celles qui peuvent le viser, quelle que soit la taille de la feuille.
 */
internal class StyleSheet private constructor(
    private val rules: List<CssRule>,
    /** Polices déclarées par `@font-face`, dans l'ordre de la feuille. */
    val fontFaces: List<CssFontFace> = emptyList(),
) {

    private val byId = HashMap<String, MutableList<CssRule>>()
    private val byClass = HashMap<String, MutableList<CssRule>>()
    private val byTag = HashMap<String, MutableList<CssRule>>()
    private val universal = mutableListOf<CssRule>()

    init {
        for (rule in rules) {
            when (val key = rule.key) {
                is RuleKey.Id -> byId.getOrPut(key.id) { mutableListOf() }.add(rule)
                is RuleKey.Class -> byClass.getOrPut(key.name) { mutableListOf() }.add(rule)
                is RuleKey.Tag -> byTag.getOrPut(key.name) { mutableListOf() }.add(rule)
                RuleKey.Any -> universal.add(rule)
            }
        }
    }

    fun effectFor(element: Element): CssEffect {
        if (rules.isEmpty()) return CssEffect()
        val candidates = ArrayList<CssRule>()
        element.id().takeIf { it.isNotEmpty() }?.let { byId[it] }?.let(candidates::addAll)
        // Lues une fois par élément : classNames() recrée un ensemble à chaque appel.
        for (name in element.classNames()) byClass[name]?.let(candidates::addAll)
        byTag[element.normalName()]?.let(candidates::addAll)
        candidates.addAll(universal)
        if (candidates.isEmpty()) return CssEffect()
        return candidates
            .filter { element.`is`(it.evaluator) }
            .sortedWith(compareBy<CssRule>({ it.specificity }, { it.order }))
            .fold(CssEffect()) { result, rule -> result.overriddenBy(rule.effect) }
    }

    /** Règles de [this] puis de [other], dans cet ordre : à spécificité égale, la dernière l'emporte. */
    operator fun plus(other: StyleSheet): StyleSheet = when {
        other.rules.isEmpty() && other.fontFaces.isEmpty() -> this
        rules.isEmpty() && fontFaces.isEmpty() -> other
        else -> StyleSheet(
            rules + other.rules.map { CssRule(it.evaluator, it.key, it.specificity, it.order + rules.size, it.effect) },
            fontFaces + other.fontFaces,
        )
    }

    companion object {
        val EMPTY = StyleSheet(emptyList())

        fun parse(css: String): StyleSheet {
            val rules = mutableListOf<CssRule>()
            val uncommented = css.replace(COMMENT, "")
            val fontFaces = FONT_FACE.findAll(uncommented).mapNotNull { fontFaceOf(it.groupValues[1]) }.toList()
            val text = stripAtRules(uncommented)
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
                        compile(selector.trim(), rules.size, effect)?.let(rules::add)
                    }
                }
                start = close + 1
            }
            return StyleSheet(rules, fontFaces)
        }

        private val COMMENT = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)

        private val FONT_FACE = Regex("@font-face\\s*\\{([^}]*)\\}", RegexOption.IGNORE_CASE)

        /** `url(...)` d'un `src`, suivie de son éventuel `format(...)`. */
        private val FONT_SOURCE = Regex("url\\(\\s*['\"]?([^'\")]+?)['\"]?\\s*\\)\\s*(?:format\\(\\s*['\"]?([^'\")]+)['\"]?\\s*\\))?", RegexOption.IGNORE_CASE)

        /** Formats que le Lecteur sait charger : TrueType et OpenType, et WOFF 1 et 2 qu'il décompresse. */
        private val READABLE_FONT_FORMATS = setOf("truetype", "opentype", "woff", "woff2")
        private val READABLE_FONT_EXTENSIONS = setOf("ttf", "otf", "woff", "woff2")

        private fun fontFaceOf(body: String): CssFontFace? {
            var family: String? = null
            var src: String? = null
            var weight = 400
            var italic = false
            for (declaration in body.split(';')) {
                val name = declaration.substringBefore(':', "").trim().lowercase()
                val value = declaration.substringAfter(':', "").trim()
                when (name) {
                    "font-family" -> family = fontFamilyNames(value).firstOrNull()
                    "src" -> src = FONT_SOURCE.findAll(value).firstOrNull { source ->
                        val format = source.groupValues[2].lowercase()
                        if (format.isNotEmpty()) {
                            format in READABLE_FONT_FORMATS
                        } else {
                            source.groupValues[1].substringBefore('?').substringAfterLast('.').lowercase() in READABLE_FONT_EXTENSIONS
                        }
                    }?.groupValues?.get(1)?.trim()
                    "font-weight" -> weight = when (val w = value.lowercase()) {
                        "bold", "bolder" -> 700
                        "normal" -> 400
                        else -> w.toIntOrNull()?.coerceIn(1, 1000) ?: 400
                    }
                    "font-style" -> italic = value.lowercase().let { it.startsWith("italic") || it.startsWith("oblique") }
                }
            }
            if (family.isNullOrBlank() || src.isNullOrBlank() || src.startsWith("data:")) return null
            return CssFontFace(family, src, weight, italic)
        }

        /** Pseudo-éléments et états : ils ne visent pas le contenu d'un livre affiché. */
        private val NON_CONTENT = Regex(
            "::|:(before|after|first-letter|first-line|marker|selection|hover|active|focus|visited|link)\\b",
            RegexOption.IGNORE_CASE,
        )

        private fun compile(selector: String, order: Int, effect: CssEffect): CssRule? {
            if (selector.isEmpty() || NON_CONTENT.containsMatchIn(selector)) return null
            val evaluator = try {
                QueryParser.parse(selector)
            } catch (_: Selector.SelectorParseException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
            return CssRule(evaluator, keyOf(selector), specificityOf(selector), order, effect)
        }

        /** Dernier maillon d'un sélecteur, après le dernier combinateur hors crochets et parenthèses. */
        private fun lastCompound(selector: String): String {
            var depth = 0
            var cut = 0
            for ((i, c) in selector.withIndex()) {
                when (c) {
                    '[', '(' -> depth++
                    ']', ')' -> depth--
                    ' ', '>', '+', '~' -> if (depth == 0) cut = i + 1
                }
            }
            return selector.substring(cut)
        }

        /** Sans parenthèses ni crochets : `p:not(.a)` ne doit pas indexer la règle sous `a`. */
        private fun withoutArguments(compound: String): String =
            compound.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), "")

        private fun keyOf(selector: String): RuleKey {
            val compound = withoutArguments(lastCompound(selector))
            Regex("#([\\w-]+)").find(compound)?.let { return RuleKey.Id(it.groupValues[1]) }
            Regex("\\.([\\w-]+)").find(compound)?.let { return RuleKey.Class(it.groupValues[1]) }
            Regex("^([a-zA-Z][\\w-]*)").find(compound)?.let { return RuleKey.Tag(it.groupValues[1].lowercase()) }
            return RuleKey.Any
        }

        /** Spécificité CSS (a, b, c) ramenée à un entier : ids, puis classes, attributs et pseudo-classes, puis balises. */
        private fun specificityOf(selector: String): Int {
            val bare = selector.replace(Regex(":not\\(([^)]*)\\)"), " $1")
            val ids = Regex("#[\\w-]+").findAll(bare).count()
            val classes = Regex("\\.[\\w-]+|\\[[^\\]]*\\]|:[\\w-]+").findAll(bare).count()
            val tags = Regex("(?:^|[\\s>+~])([a-zA-Z][\\w-]*)").findAll(bare).count()
            return ids * 10_000 + classes * 100 + tags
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
                // Négatif : retrait suspendu des vers et des bibliographies, sous une marge de début.
                "text-indent" -> CssEffect(indent = parseLength(value)?.let {
                    CssLength(it.em.coerceIn(-MAX_INDENT_EM, MAX_INDENT_EM), it.fraction.coerceIn(-MAX_INDENT_FRACTION, MAX_INDENT_FRACTION))
                })
                "margin-left" -> CssEffect(marginLeft = parseLength(value))
                "margin-right" -> CssEffect(marginRight = parseLength(value))
                "margin-inline-start" -> CssEffect(marginInlineStart = parseLength(value))
                "padding-left" -> CssEffect(paddingLeft = parseLength(value))
                "padding-right" -> CssEffect(paddingRight = parseLength(value))
                "padding-inline-start" -> CssEffect(paddingInlineStart = parseLength(value))
                "margin" -> CssEffect(
                    marginLeft = sideOfShorthand(value, LEFT),
                    marginRight = sideOfShorthand(value, RIGHT),
                    marginTop = sideOfShorthand(value, TOP),
                    marginBottom = sideOfShorthand(value, BOTTOM),
                )
                "margin-top" -> CssEffect(marginTop = parseLength(value))
                "margin-bottom" -> CssEffect(marginBottom = parseLength(value))
                "padding" -> CssEffect(
                    paddingLeft = sideOfShorthand(value, LEFT),
                    paddingRight = sideOfShorthand(value, RIGHT),
                    paddingTop = sideOfShorthand(value, TOP),
                    paddingBottom = sideOfShorthand(value, BOTTOM),
                )
                "padding-top" -> CssEffect(paddingTop = parseLength(value))
                "padding-bottom" -> CssEffect(paddingBottom = parseLength(value))
                "visibility" -> if (value == "hidden") CssEffect(hidden = true) else CssEffect()
                "font-variant", "font-variant-caps" -> when (value) {
                    "small-caps", "all-small-caps" -> CssEffect(smallCaps = true)
                    "normal" -> CssEffect(smallCaps = false)
                    else -> CssEffect()
                }
                // `baseline` ne dit rien : une feuille courante le pose sur `<sup>` et le remonte autrement.
                "vertical-align" -> when (value) {
                    "super" -> CssEffect(raised = true)
                    "sub" -> CssEffect(raised = false)
                    // L'un des deux est toujours nul.
                    else -> parseLength(value)?.let { it.em + it.fraction }?.takeIf { it != 0f }?.let { CssEffect(raised = it > 0f) } ?: CssEffect()
                }
                "font-family" -> fontFamilyNames(value).let { names ->
                    CssEffect(monospace = if (names.any { it in MONOSPACE_FAMILIES }) true else null, fontFamilies = names)
                }
                "font-size" -> fontSizeOf(value)?.let { CssEffect(fontSize = it) } ?: CssEffect()
                "direction" -> when (value) {
                    "rtl" -> CssEffect(direction = BlockDirection.RTL)
                    "ltr" -> CssEffect(direction = BlockDirection.LTR)
                    else -> CssEffect()
                }
                "text-transform" -> when (value) {
                    "uppercase" -> CssEffect(textTransform = CssTextTransform.UPPERCASE)
                    "lowercase" -> CssEffect(textTransform = CssTextTransform.LOWERCASE)
                    "capitalize" -> CssEffect(textTransform = CssTextTransform.CAPITALIZE)
                    "none" -> CssEffect(textTransform = CssTextTransform.NONE)
                    else -> CssEffect()
                }
                "color" -> CssEffect(color = parseColor(value))
                "list-style-type" -> listStyleOf(value)?.let { CssEffect(listStyle = it) } ?: CssEffect()
                // Raccourci : le premier mot qui nomme un type ; une image (`url(...)`) seule n'en change rien.
                "list-style" -> value.split(' ').firstNotNullOfOrNull { listStyleOf(it) }?.let { CssEffect(listStyle = it) } ?: CssEffect()
                else -> CssEffect()
            },
        )
    }
    return effect
}

/**
 * Couleur CSS en `0xRRGGBB` : hexadécimale, `rgb()`/`rgba()` ou nommée ; l'opacité est ignorée.
 * `null` pour `inherit`, `currentcolor` ou une valeur illisible, qui ne changent rien.
 */
internal fun parseColor(value: String): Int? {
    val v = value.trim().lowercase()
    if (v.startsWith('#')) {
        val hex = v.substring(1)
        if (hex.any { Character.digit(it, 16) < 0 }) return null
        return when (hex.length) {
            3, 4 -> hex.take(3).fold(0) { acc, c -> (acc shl 8) or (Character.digit(c, 16) * 0x11) }
            6, 8 -> hex.take(6).toInt(16)
            else -> null
        }
    }
    if (v.startsWith("rgb")) {
        val parts = v.substringAfter('(', "").substringBefore(')').split(',', ' ', '/').filter { it.isNotBlank() }
        if (parts.size < 3) return null
        val channels = parts.take(3).map { part ->
            val number = part.removeSuffix("%").toFloatOrNull() ?: return null
            (if (part.endsWith('%')) number * 2.55f else number).roundToInt().coerceIn(0, 255)
        }
        return (channels[0] shl 16) or (channels[1] shl 8) or channels[2]
    }
    return when (v) {
        "initial", "unset", "revert" -> 0
        else -> NAMED_COLORS[v]
    }
}

/** Couleurs nommées que les livres emploient ; les autres restent à la couleur du thème. */
private val NAMED_COLORS = mapOf(
    "black" to 0x000000, "white" to 0xFFFFFF, "gray" to 0x808080, "grey" to 0x808080, "silver" to 0xC0C0C0,
    "dimgray" to 0x696969, "dimgrey" to 0x696969, "darkgray" to 0xA9A9A9, "darkgrey" to 0xA9A9A9,
    "red" to 0xFF0000, "darkred" to 0x8B0000, "maroon" to 0x800000, "firebrick" to 0xB22222, "crimson" to 0xDC143C,
    "brown" to 0xA52A2A, "saddlebrown" to 0x8B4513, "sienna" to 0xA0522D, "chocolate" to 0xD2691E,
    "orange" to 0xFFA500, "darkorange" to 0xFF8C00, "goldenrod" to 0xDAA520, "darkgoldenrod" to 0xB8860B,
    "gold" to 0xFFD700, "yellow" to 0xFFFF00, "olive" to 0x808000,
    "green" to 0x008000, "darkgreen" to 0x006400, "forestgreen" to 0x228B22, "seagreen" to 0x2E8B57, "lime" to 0x00FF00,
    "teal" to 0x008080, "darkcyan" to 0x008B8B, "aqua" to 0x00FFFF, "cyan" to 0x00FFFF,
    "blue" to 0x0000FF, "navy" to 0x000080, "darkblue" to 0x00008B, "mediumblue" to 0x0000CD,
    "royalblue" to 0x4169E1, "steelblue" to 0x4682B4, "midnightblue" to 0x191970,
    "purple" to 0x800080, "indigo" to 0x4B0082, "darkviolet" to 0x9400D3, "darkmagenta" to 0x8B008B,
    "fuchsia" to 0xFF00FF, "magenta" to 0xFF00FF,
)

private const val TOP = 0
private const val RIGHT = 1
private const val BOTTOM = 2
private const val LEFT = 3

/** Côté [side] (haut, droite, bas, gauche) d'un raccourci de une à quatre valeurs. */
private fun sideOfShorthand(value: String, side: Int): CssLength? {
    val parts = value.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val index = when (parts.size) {
        1 -> 0
        2 -> side % 2
        3 -> if (side == LEFT) 1 else side
        4 -> side
        else -> return null
    }
    return parseLength(parts[index])
}

/** Taille nommée par [value] ; `null` pour une valeur que le lecteur ne rend pas (`calc`, `vw`...). */
private fun fontSizeOf(value: String): CssFontSize? {
    FONT_SIZE_KEYWORDS[value]?.let { return it }
    val match = Regex("^([0-9]*\\.?[0-9]+)\\s*(em|%|rem|px|pt|ex)$").matchEntire(value) ?: return null
    val number = match.groupValues[1].toFloatOrNull()?.takeIf { it > 0f } ?: return null
    return when (match.groupValues[2]) {
        "em" -> CssFontSize(relative = true, number)
        "ex" -> CssFontSize(relative = true, number / 2f)
        "%" -> CssFontSize(relative = true, number / 100f)
        "rem" -> CssFontSize(relative = false, number)
        "px" -> CssFontSize(relative = false, number / 16f)
        else -> CssFontSize(relative = false, number / 12f)
    }
}

/** Mots-clés de `font-size`, aux tailles qu'en donnent les navigateurs. */
private val FONT_SIZE_KEYWORDS = mapOf(
    "xx-small" to CssFontSize(relative = false, 0.6f),
    "x-small" to CssFontSize(relative = false, 0.75f),
    "small" to CssFontSize(relative = false, 0.89f),
    "medium" to CssFontSize(relative = false, 1f),
    "large" to CssFontSize(relative = false, 1.2f),
    "x-large" to CssFontSize(relative = false, 1.5f),
    "xx-large" to CssFontSize(relative = false, 2f),
    "xxx-large" to CssFontSize(relative = false, 3f),
    "smaller" to CssFontSize(relative = true, 0.83f),
    "larger" to CssFontSize(relative = true, 1.2f),
    "inherit" to CssFontSize(relative = true, 1f),
    "initial" to CssFontSize(relative = false, 1f),
)

/** Noms d'une liste `font-family`, dans l'ordre, en minuscules et sans guillemets. */
internal fun fontFamilyNames(value: String): List<String> =
    value.split(',').map { it.trim().trim('"', '\'').trim().lowercase() }.filter { it.isNotEmpty() }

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

/** Même borne pour un retrait de première ligne en pourcentage, en fraction de la largeur. */
private const val MAX_INDENT_FRACTION = 0.2f

/**
 * Longueur horizontale : [em] de l'élément plus [fraction] de la largeur de son bloc conteneur
 * (`5%` donne 0,05), que seul le rendu connaît.
 */
internal data class CssLength(val em: Float, val fraction: Float = 0f) {
    operator fun plus(other: CssLength) = CssLength(em + other.em, fraction + other.fraction)
    operator fun minus(other: CssLength) = CssLength(em - other.em, fraction - other.fraction)
    operator fun times(factor: Float) = CssLength(em * factor, fraction * factor)

    /** Forme écrite dans un attribut de l'élément, relue par [decode]. */
    fun encode(): String = "$em;$fraction"

    companion object {
        val ZERO = CssLength(0f)

        fun decode(value: String): CssLength? {
            val parts = value.split(';')
            val em = parts.getOrNull(0)?.toFloatOrNull() ?: return null
            return CssLength(em, parts.getOrNull(1)?.toFloatOrNull() ?: 0f)
        }
    }
}

/** Longueur CSS (`1.5em`, `16px`, `5%`) ; `null` pour un mot-clé ou un format inconnu. */
internal fun parseLength(value: String): CssLength? {
    val trimmed = value.trim()
    if (trimmed.endsWith('%')) {
        val percent = trimmed.dropLast(1).trim().toFloatOrNull() ?: return null
        return CssLength(0f, percent / 100f)
    }
    return parseEmLength(trimmed)?.let { CssLength(it) }
}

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
