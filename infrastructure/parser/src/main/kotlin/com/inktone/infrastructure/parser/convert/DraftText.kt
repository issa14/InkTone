package com.inktone.infrastructure.parser.convert

import org.jsoup.nodes.Element

/** Mise en forme d'un passage, dans l'ordre où ses balises s'emboîtent. */
internal data class TextFormat(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val underline: Boolean = false,
    /** Au-dessus (`true`) ou au-dessous (`false`) de la ligne. */
    val raised: Boolean? = null,
    val link: String? = null,
) {
    /** Élément où écrire un passage de ce style : [out] lui-même s'il est sans mise en forme. */
    fun openIn(out: Element): Element {
        val tags = listOfNotNull(
            "strong".takeIf { bold },
            "em".takeIf { italic },
            "s".takeIf { strike },
            "u".takeIf { underline && link == null },
            when (raised) {
                true -> "sup"
                false -> "sub"
                null -> null
            },
        )
        val start = if (link == null) out else out.appendElement("a").attr("href", link)
        return tags.fold(start) { target, tag -> target.appendElement(tag) }
    }
}

/** Listes ouvertes, de la plus haute à la plus profonde, pour un format qui n'écrit que des paragraphes numérotés. */
internal class OpenLists {
    private class OpenList(val level: Int, val element: Element)

    private val lists = ArrayDeque<OpenList>()

    fun close() = lists.clear()

    /**
     * Nouvel élément de niveau [level], dans une liste [tag] qui s'ouvre au besoin dans [out]. Un
     * niveau sauté n'ouvre qu'une liste : un document peut commencer au deuxième niveau.
     */
    fun appendItem(level: Int, tag: String, out: Element): Element {
        while (lists.isNotEmpty() && lists.last().level > level) lists.removeLast()
        if (lists.lastOrNull()?.level == level && lists.last().element.normalName() != tag) lists.removeLast()
        if (lists.lastOrNull()?.level != level) {
            val parent = lists.lastOrNull()?.element?.children()?.last() ?: out
            lists.addLast(OpenList(level, parent.appendElement(tag)))
        }
        return lists.last().element.appendElement("li")
    }
}

/** Notes citées, numérotées dans l'ordre de leurs appels. */
internal class DraftNotes(private val prefix: String) {
    private val out = Element("div")

    /** Pose l'appel dans [target] et rend le paragraphe où écrire la note. */
    fun cite(target: Element): Element {
        val number = out.childrenSize() + 1
        target.appendElement("sup").appendElement("a").attr("href", "#$prefix-$number").attr("epub:type", "noteref").text("$number")
        return out.appendElement("p").id("$prefix-$number").appendText("$number. ")
    }

    fun toElement(): Element? = out.takeIf { it.childrenSize() > 0 }
}

/** Un seul paragraphe dans la cellule, le cas courant : son texte directement, la grille s'affiche alors. */
internal fun Element.unwrapSingleParagraph() {
    children().singleOrNull()?.takeIf { it.normalName() == "p" }?.unwrap()
}
