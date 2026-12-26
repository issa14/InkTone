package com.inktone.infrastructure.parser

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.BlockAlignment
import com.inktone.domain.model.BlockDirection
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.BookLength
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.EmbeddedFont
import com.inktone.domain.model.InlineImage
import com.inktone.domain.model.ListMarker
import com.inktone.domain.model.ListMarkerStyle
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.SpaceBefore
import com.inktone.domain.model.Span
import com.inktone.domain.model.SpanStyles
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.TableRow
import com.inktone.domain.model.TableCell
import com.inktone.domain.service.SentenceSplitter
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.InputStream

/**
 * Parseur HTML→[BookBlock] basé sur Jsoup.
 *
 * ## Responsabilités
 *
 * 1. **Parsing HTML** : Jsoup parse le XHTML (y compris malformé, courant
 *    dans les EPUB). Le DOM complet est chargé en mémoire — coût I/O O(n)
 *    sur la taille du fichier, pas d'optimisation de streaming.
 *
 * 2. **Normalisation des spans** : Les balises HTML imbriquées
 *    (`<b><i>texte</i></b>`) sont converties en [Span] non-chevauchants
 *    avec [SpanStyles] bitmask. Algorithme : collecter les spans bruts →
 *    trier les points de transition → découper en segments atomiques →
 *    assigner le masque de styles actif.
 *
 * 3. **Extraction par fragment** : Quand un fragment (`#prologue`) est
 *    spécifié, le DOM complet est chargé (coût I/O inchangé) mais seuls
 *    les nœuds à partir du fragment sont convertis en [BookBlock].
 *
 * 4. **Construction des offsets globaux** : Un `runningOffset` global est
 *    maintenu pendant l'extraction. Chaque [BookBlock.ParagraphBlock] et
 *    [BookBlock.HeadingBlock] reçoit son [BookBlock.globalOffsetRange].
 *    Les [Sentence] reçoivent leur [Sentence.blockIndex] par recherche
 *    dichotomique sur les `globalOffsetRange`.
 *
 * ## Éléments HTML traités
 *
 * | Élément          | BookBlock produit        |
 * |------------------|--------------------------|
 * | `<p>`, `<div>`   | ParagraphBlock           |
 * | `<h1>`–`<h6>`    | HeadingBlock(level)      |
 * | `<blockquote>`   | ParagraphBlock           |
 * | `<li>`, `<dd>`   | ParagraphBlock en retrait, marqué pour `<li>` |
 * | `<img>`          | ImageBlock               |
 * | `<hr>`           | SeparatorBlock           |
 * | `<b>`, `<strong>`| SpanStyles.STRONG        |
 * | `<i>`, `<em>`    | SpanStyles.EMPHASIS      |
 * | `<u>`, `<ins>`   | SpanStyles.INSERTED      |
 * | `<s>`, `<del>`   | SpanStyles.DELETED       |
 * | `<sup>`          | SpanStyles.SUPERSCRIPT   |
 * | `<sub>`          | SpanStyles.SUBSCRIPT     |
 * | `<a href>`       | SpanStyles.REFERENCE     |
 *
 * ## Éléments ignorés (v1)
 *
 * `<figure>` (image et légende structurées), `<math>`, `<script>`, `<style>`,
 * `<head>`, `<br>` (saut de ligne).
 */
class JsoupChapterParser {

    /**
     * Parse un flux XHTML en [Chapter] avec contenu riche.
     *
     * @param inputStream Flux du fichier XHTML dans l'archive EPUB.
     * @param baseUrl URL de base pour la résolution des ressources (href
     *   du chapitre dans le spine).
     * @param chapterIndex Index du chapitre dans le spine.
     * @param chapterHref Href du chapitre.
     * @param fragment Fragment optionnel (ex: "#prologue").
     * @param loadImageSize Taille en pixels d'une image de la publication (href relatif à la
     *   racine), pour reconnaître une figurine écrite dans la phrase ; sans elle, toute image
     *   reste un bloc.
     */
    fun parse(
        inputStream: InputStream,
        baseUrl: String,
        chapterIndex: Int,
        chapterHref: String,
        fragment: String? = null,
        loadStyleSheet: ((String) -> String?)? = null,
        language: ContentLanguage = ContentLanguage.FRENCH,
        loadImageSize: ((String) -> ImageSize?)? = null,
    ): Chapter {
        val document = Jsoup.parse(inputStream, "UTF-8", baseUrl)
        val body = document.body()
        limitNesting(body)
        val fonts = applyStyles(document, chapterHref, loadStyleSheet, fragment)

        // Ancres collectées seulement pour un chapitre entier : un fragment fait repartir les offsets de 0.
        val anchors = if (fragment == null) mutableMapOf<String, Int>() else null
        anchorSink.set(anchors)
        imageSizeSource.set(loadImageSize)
        val margins = mutableMapOf<Any, BlockMargins>()
        marginSink.set(margins)
        val blocks = try {
            normalizeSpacing(normalizeEndIndents(normalizeStartIndents(normalizeFontScales(normalizeTextColor(extractBlocks(body, fragment, chapterHref))))), margins)
        } finally {
            marginSink.remove()
            anchorSink.remove()
            imageSizeSource.remove()
        }
        val sentences = tokenizeSentences(blocks, language)

        return Chapter(
            index = chapterIndex,
            href = chapterHref,
            title = document.title().takeIf { it.isNotBlank() },
            content = ChapterContent.Rich(blocks = blocks),
            sentences = sentences,
            anchors = anchors.orEmpty(),
            fonts = fonts,
        )
    }

    /**
     * Feuilles déjà analysées, par texte : un livre lie la même feuille à chacun de ses
     * chapitres, qu'il ne faut analyser qu'une fois (mesure d'import, 2026-11-24).
     */
    private val styleSheets = object : LinkedHashMap<String, StyleSheet>(MAX_CACHED_STYLE_SHEETS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, StyleSheet>) = size > MAX_CACHED_STYLE_SHEETS
    }

    private fun styleSheetOf(css: String): StyleSheet {
        synchronized(styleSheets) { styleSheets[css] }?.let { return it }
        val sheet = StyleSheet.parse(css)
        synchronized(styleSheets) { styleSheets[css] = sheet }
        return sheet
    }

    /**
     * Applique au DOM ce que le CSS (blocs `<style>`, feuilles liées, attribut `style`) dit de
     * l'italique, du gras et du contenu masqué : l'italique et le gras déclarés sont notés sur
     * l'élément ([ITALIC_ATTRIBUTE], [BOLD_ATTRIBUTE]) et lus à l'extraction du texte, qui les
     * hérite ([cssStyles]) ; le contenu masqué est retiré (audit UX D16). Le centrage
     * (`text-align`, `<center>`, `align`) et le retrait de première ligne (`text-indent`) sont notés
     * sur l'élément ([ALIGN_ATTRIBUTE], [INDENT_ATTRIBUTE]) et hérités par ses descendants ; le reste
     * du CSS est ignoré : le modèle de texte ne le porte pas.
     */
    private fun applyStyles(
        document: org.jsoup.nodes.Document,
        chapterHref: String,
        loadStyleSheet: ((String) -> String?)?,
        fragment: String?,
    ): List<EmbeddedFont> {
        var sheet = StyleSheet.EMPTY
        val fonts = mutableListOf<EmbeddedFont>()
        // Le fichier d'une police est relatif à la feuille qui la déclare.
        fun add(added: StyleSheet, sheetHref: String) {
            sheet += added
            added.fontFaces.mapNotNullTo(fonts) { face ->
                val href = resolveHref(sheetHref, face.src).takeUnless { it.contains("://") } ?: return@mapNotNullTo null
                EmbeddedFont(face.family, href, face.weight, face.italic)
            }
        }
        document.select("style").forEach { add(styleSheetOf(it.data()), chapterHref) }
        if (loadStyleSheet != null) {
            document.select("link[href]").filter { it.attr("rel").contains("stylesheet", ignoreCase = true) }.forEach { link ->
                val href = resolveHref(chapterHref, link.attr("href"))
                runCatching { loadStyleSheet(href) }.getOrNull()?.let { add(styleSheetOf(it), href) }
            }
        }
        val families = fonts.mapTo(HashSet()) { it.family }
        fun applyFontFamily(element: Element, effect: CssEffect) {
            val names = effect.fontFamilies ?: return
            element.attr(FONT_FAMILY_ATTRIBUTE, names.firstOrNull { it in families } ?: NO_EMBEDDED_FONT)
        }
        val body = document.body()
        val hidden = mutableListOf<Element>()
        val requested = fragment?.let { findFragmentAnchor(body, it) }?.let { it.parents() + it }.orEmpty()
        for (element in body.allElements) {
            if (element === body) {
                // Le sens d'écriture et la police d'un livre se posent souvent sur le corps : eux seuls y sont lus.
                var bodyEffect = sheet.effectFor(element)
                element.attr("style").takeIf { it.isNotBlank() }?.let { bodyEffect = bodyEffect.overriddenBy(parseDeclarations(it)) }
                bodyEffect.direction?.let { element.attr(DIRECTION_ATTRIBUTE, it.name) }
                applyFontFamily(element, bodyEffect)
                continue
            }
            var effect = sheet.effectFor(element)
            element.attr("style").takeIf { it.isNotBlank() }?.let { effect = effect.overriddenBy(parseDeclarations(it)) }
            applyFontFamily(element, effect)
            if (effect.hidden == true || element.hasAttr("hidden") || isMachineNavigation(element)) {
                hidden += element
                continue
            }
            val name = element.normalName()
            val align = effect.align ?: when {
                name == "center" -> BlockAlignment.CENTER
                element.attr("align").equals("center", ignoreCase = true) -> BlockAlignment.CENTER
                element.attr("align").equals("right", ignoreCase = true) -> BlockAlignment.END
                else -> null
            }
            if (align != null) element.attr(ALIGN_ATTRIBUTE, align.name)
            effect.indent?.let { element.attr(INDENT_ATTRIBUTE, it.encode()) }
            effect.listStyle?.let { element.attr(LIST_STYLE_ATTRIBUTE, it.style?.name ?: LIST_STYLE_NONE) }
            effect.italic?.let { element.attr(ITALIC_ATTRIBUTE, it.toString()) }
            effect.bold?.let { element.attr(BOLD_ATTRIBUTE, it.toString()) }
            effect.smallCaps?.let { element.attr(SMALL_CAPS_ATTRIBUTE, it.toString()) }
            // Sur un bloc, une cellule ou une image, `vertical-align` ne place pas un texte dans sa ligne.
            if (name !in BLOCK_LEVEL_TAGS) effect.raised?.let { element.attr(RAISED_ATTRIBUTE, it.toString()) }
            effect.monospace?.let { element.attr(MONOSPACE_ATTRIBUTE, it.toString()) }
            effect.textTransform?.let { element.attr(TRANSFORM_ATTRIBUTE, it.name) }
            effect.fontSize?.let { element.attr(FONT_SIZE_ATTRIBUTE, (if (it.relative) "r" else "a") + it.value) }
            effect.marginLeft?.let { element.attr(MARGIN_LEFT_ATTRIBUTE, it.encode()) }
            effect.marginRight?.let { element.attr(MARGIN_RIGHT_ATTRIBUTE, it.encode()) }
            effect.marginInlineStart?.let { element.attr(MARGIN_INLINE_START_ATTRIBUTE, it.encode()) }
            effect.paddingLeft?.let { element.attr(PADDING_LEFT_ATTRIBUTE, it.encode()) }
            effect.paddingRight?.let { element.attr(PADDING_RIGHT_ATTRIBUTE, it.encode()) }
            effect.paddingInlineStart?.let { element.attr(PADDING_INLINE_START_ATTRIBUTE, it.encode()) }
            effect.direction?.let { element.attr(DIRECTION_ATTRIBUTE, it.name) }
            effect.marginTop?.let { element.attr(MARGIN_TOP_ATTRIBUTE, it.encode()) }
            effect.marginBottom?.let { element.attr(MARGIN_BOTTOM_ATTRIBUTE, it.encode()) }
            effect.paddingTop?.let { element.attr(PADDING_TOP_ATTRIBUTE, it.encode()) }
            effect.paddingBottom?.let { element.attr(PADDING_BOTTOM_ATTRIBUTE, it.encode()) }
            (effect.color ?: element.takeIf { name == "font" }?.attr("color")?.let { parseColor(it) })?.let { color ->
                element.attr(COLOR_ATTRIBUTE, if (isNeutral(color)) NO_COLOR else "%06x".format(color))
            }
        }
        // Une note masquée dans la page (`<aside>` d'un EPUB 3) reste lisible quand son appel la demande.
        hidden.filter { it !in requested }.forEach { it.remove() }
        numberListItems(body)
        return fonts.distinct()
    }

    /**
     * Note sur chaque `<li>` d'une `<ol>` son rang ([ORDINAL_ATTRIBUTE]), comme le compte un
     * navigateur : `start`, `reversed`, `value` d'un élément qui relance le compte. Après le
     * retrait du contenu masqué, qui ne compte pas.
     */
    private fun numberListItems(body: Element) {
        for (list in body.select("ol")) {
            val items = list.children().filter { it.normalName() == "li" }
            val reversed = list.hasAttr("reversed")
            var value = list.attr("start").trim().toIntOrNull() ?: if (reversed) items.size else 1
            for (item in items) {
                item.attr("value").trim().toIntOrNull()?.let { value = it }
                item.attr(ORDINAL_ATTRIBUTE, value.toString())
                value += if (reversed) -1 else 1
            }
        }
    }

    /** Collecteur d'ancres de l'analyse en cours, propre au thread : le parseur est partagé. */
    private val anchorSink = ThreadLocal<MutableMap<String, Int>?>()

    /** Marges verticales des paragraphes pendant [parse], en em du texte courant, par offset de début. */
    private val marginSink = ThreadLocal<MutableMap<Any, BlockMargins>?>()

    /** Lecteur de taille d'image du chapitre en cours, par fil comme [anchorSink]. */
    private val imageSizeSource = ThreadLocal<((String) -> ImageSize?)?>()

    /**
     * Note l'offset de l'`id` et du `name` de [node] (et de ses descendants si [withDescendants]),
     * sans écraser une ancre déjà notée avec un offset plus précis. Borné pour les chapitres
     * très chargés en ancres (audit UX B5).
     */
    private fun recordAnchors(node: Node, offset: Int, withDescendants: Boolean) {
        val sink = anchorSink.get() ?: return
        val element = node as? Element ?: return
        fun note(e: Element) {
            if (sink.size >= MAX_ANCHORS) return
            e.id().takeIf { it.isNotBlank() }?.let { sink.putIfAbsent(it, offset) }
            if (e.normalName() == "a") e.attr("name").takeIf { it.isNotBlank() }?.let { sink.putIfAbsent(it, offset) }
        }
        note(element)
        if (withDescendants) element.select("[id], a[name]").forEach(::note)
    }

    /**
     * Extrait la liste des [BookBlock] depuis le corps du document.
     *
     * @param body Élément `<body>` du DOM Jsoup.
     * @param fragment Fragment optionnel : si présent, seul le passage ciblé est extrait ([passageOf]).
     */
    private fun extractBlocks(body: Element, fragment: String?, chapterHref: String): List<BookBlock> {
        val anchor = fragment?.let { findFragmentAnchor(body, it) } ?: return extractBlocksFromChildren(body.childNodes(), body, 0, chapterHref)
        val passage = passageOf(anchor)
        return extractBlocksFromChildren(passage, passage.first().parent() as? Element ?: body, 0, chapterHref)
    }

    /**
     * Nœuds du passage que désigne [anchor], une note le plus souvent : son bloc entier, et les
     * suivants tant qu'il n'y a rien à lire (ancre vide, numéro de note seul dans son paragraphe).
     */
    private fun passageOf(anchor: Element): List<Node> {
        var start = anchor
        // L'ancre ouvre souvent la note sans l'entourer : son paragraphe, puis l'élément qui réunit la note.
        if (!isBlock(start)) start.closest(NOTE_PARAGRAPHS)?.let { start = it }
        while (!isBlock(start) && start.parent()?.let { it.normalName() != "body" && !isBlock(it) } == true) start = start.parent()!!
        while (start.parent()?.normalName() in NOTE_HOLDERS && start.previousElementSibling() == null) start = start.parent()!!

        val passage = mutableListOf<Node>()
        var hasText = false
        for (node in generateSequence<Node>(start) { it.nextSibling() }) {
            // Des notes en ligne, séparées par de simples sauts, s'arrêtent à l'ancre de la suivante.
            if (hasText && (isBlock(start) || node is Element && (isBlock(node) || node.selectFirst("a[id], a[name]") != null))) break
            passage += node
            val text = if (node is Element) node.text() else (node as? TextNode)?.text().orEmpty()
            hasText = hasText || text.any { it.isLetter() }
        }
        return passage
    }

    /**
     * Extrait les [BookBlock] d'une liste de nœuds enfants (corps du
     * document ou conteneur structurel), en groupant les nœuds inline
     * consécutifs (texte nu, `<b>`/`<i>`/…) en UN SEUL paragraphe implicite
     * — comme le ferait un `<p>` — plutôt que d'émettre un bloc isolé par
     * nœud enfant. Seuls les nœuds de niveau bloc ([isStandaloneBlockNode])
     * interrompent ce regroupement et sont dispatchés individuellement.
     *
     * Base commune à [extractBlocks] (racine du document) et
     * [extractContainerBlocks] (conteneur structurel) : mêmes règles
     * d'accumulation d'offset ([BLOCK_SEPARATOR]) dans les deux cas, un
     * seul endroit à faire évoluer si cette convention change.
     */
    private fun extractBlocksFromChildren(children: List<Node>, container: Element, startOffset: Int, chapterHref: String): List<BookBlock> {
        val blocks = mutableListOf<BookBlock>()
        var runningOffset = startOffset
        val inlineBuffer = mutableListOf<Node>()

        fun flushInlineBuffer() {
            if (inlineBuffer.isEmpty()) return
            // Les ancres du texte en ligne pointent le début du paragraphe qu'il va former.
            inlineBuffer.forEach { recordAnchors(it, runningOffset, withDescendants = true) }
            val containerScale = computedScale(container)
            val richText = extractRichTextFromNodes(inlineBuffer, containerScale)
            inlineBuffer.clear()
            if (richText.plainText.isBlank()) return
            val startIndent = startIndentOf(container)
            val endIndent = endIndentOf(container)
            val block = BookBlock.ParagraphBlock(
                richText = richText,
                globalOffsetRange = runningOffset until (runningOffset + richText.plainText.length),
                startIndentEm = startIndent.em,
                startIndentFraction = startIndent.fraction,
                endIndentEm = endIndent.em,
                endIndentFraction = endIndent.fraction,
                fontScale = containerScale,
                direction = directionOf(container),
            )
            blocks.add(block)
            // +1 pour la fin exclusive de la plage, +BLOCK_SEPARATOR.length
            // pour réserver le caractère séparateur inséré entre blocs par
            // tokenizeSentences — sans ce décalage, le texte de deux
            // paragraphes consécutifs seraient fusionnés sans espace.
            runningOffset = block.globalOffsetRange!!.last + 1 + BLOCK_SEPARATOR.length
        }

        for (child in children) {
            if (!isStandaloneBlockNode(child)) {
                inlineBuffer.add(child)
                continue
            }
            flushInlineBuffer()
            val offsetBefore = runningOffset
            // Son propre id d'abord ; ses descendants après, pour que les blocs imbriqués
            // déjà notés avec leur offset précis l'emportent sur l'offset du conteneur.
            recordAnchors(child, offsetBefore, withDescendants = false)
            for (block in extractBlocksFromNode(child, runningOffset, chapterHref)) {
                blocks.add(block)
                if (block is BookBlock.ParagraphBlock || block is BookBlock.HeadingBlock) {
                    runningOffset = block.globalOffsetRange!!.last + 1 + BLOCK_SEPARATOR.length
                }
            }
            recordAnchors(child, offsetBefore, withDescendants = true)
        }
        flushInlineBuffer()

        return blocks
    }

    /**
     * Résout un href relatif (attribut `src`/`href` d'un élément du
     * chapitre) contre le href du chapitre lui-même, pour obtenir un href
     * relatif à la racine de la publication — le référentiel utilisé par
     * `Publication.readingOrder`/`resources` (K6, CLAUDE.md).
     *
     * Résolution par segments de chemin (pas d'URI absolue : les hrefs
     * EPUB sont toujours des chemins relatifs POSIX, jamais un schéma
     * `http://`/`file://`). Le percent-encoding est normalisé plus tard,
     * à la résolution effective de la ressource (`resourceWithHref`).
     */
    private fun resolveHref(chapterHref: String, relativeHref: String): String {
        if (relativeHref.contains("://") || relativeHref.startsWith("data:")) return relativeHref
        val baseDir = chapterHref.substringBeforeLast('/', "")
        val combined = if (baseDir.isEmpty()) relativeHref else "$baseDir/$relativeHref"

        val resolved = mutableListOf<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> {}
                ".." -> if (resolved.isNotEmpty()) resolved.removeAt(resolved.size - 1)
                else -> resolved.add(segment)
            }
        }
        return resolved.joinToString("/")
    }

    /** Listes d'un sommaire EPUB 3 faites pour les machines : numéros de page du livre imprimé, repères. */
    private fun isMachineNavigation(element: Element): Boolean =
        element.normalName() == "nav" && element.attr("epub:type") in setOf("page-list", "landmarks")

    /**
     * Trouve l'élément cible d'un fragment (ancre `id` ou `a[name]`).
     */
    private fun findFragmentAnchor(body: Element, fragment: String): Element? {
        val targetId = fragment.removePrefix("#")
        // Chercher par id
        body.getElementById(targetId)?.let { return it }
        // Chercher par <a name="...">
        return body.getElementsByAttributeValue("name", targetId).firstOrNull { it.normalName() == "a" }
    }

    /**
     * Extrait les [BookBlock] depuis un nœud DOM.
     *
     * @param node Nœud DOM à traiter.
     * @param runningOffset Offset global courant (début du premier bloc).
     * @return Les blocs extraits (vide si le nœud ne produit aucun bloc :
     *   commentaire, script, etc.).
     */
    private fun extractBlocksFromNode(node: Node, runningOffset: Int, chapterHref: String): List<BookBlock> {
        return when {
            node is Element -> extractBlocksFromElement(node, runningOffset, chapterHref)
            node is TextNode -> {
                val text = node.wholeText.trim()
                if (text.isBlank()) emptyList()
                else listOf(
                    // Texte hors balise de bloc : on le traite comme un
                    // paragraphe implicite.
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain(text),
                        globalOffsetRange = runningOffset until (runningOffset + text.length),
                    ),
                )
            }
            else -> emptyList() // Commentaires, etc.
        }
    }

    /**
     * Extrait les [BookBlock] depuis un élément DOM.
     *
     * Un élément de paragraphe contenant des images inline (`<img>`/`<svg>`)
     * est scindé en segments texte/image/texte par [extractInlineBlocks] —
     * voir cette méthode pour la continuité des [BookBlock.globalOffsetRange].
     */
    private fun extractBlocksFromElement(element: Element, runningOffset: Int, chapterHref: String): List<BookBlock> {
        val blocks = extractBlocksFromElementUnaligned(element, runningOffset, chapterHref)
        // Un conteneur laisse alignement et retrait à ses enfants, qui les lisent chacun sur leurs ancêtres.
        if (blocks.isEmpty() || element.normalName() in STRUCTURAL_TAGS || hasBlockLevelChild(element)) {
            if (element.normalName() !in STRUCTURAL_TAGS) recordVerticalMargins(element, blocks)
            return withListLayout(element, blocks)
        }
        val alignment = alignmentOf(element)
        val indent = indentOf(element)
        // Taille du bloc : celle dont l'extraction de son texte est partie ([extractRichText]).
        val scale = computedScale(element)
        val startIndent = startIndentOf(element)
        val endIndent = endIndentOf(element)
        val direction = directionOf(element)
        recordVerticalMargins(element, blocks)
        return withListLayout(element, blocks.map {
            when (it) {
                is BookBlock.ParagraphBlock -> it.copy(
                    alignment = alignment,
                    direction = direction,
                    startIndentEm = startIndent.em,
                    startIndentFraction = startIndent.fraction,
                    endIndentEm = endIndent.em,
                    endIndentFraction = endIndent.fraction,
                    // Un retrait suspendu ne remonte pas au-delà du bord de début.
                    firstLineIndentEm = indent.em.coerceAtLeast(-startIndent.em),
                    firstLineIndentFraction = indent.fraction.coerceAtLeast(-startIndent.fraction),
                    fontScale = scale,
                )
                is BookBlock.HeadingBlock -> {
                    // Le rendu met un titre à sa propre taille : ses retraits restent en em du texte courant.
                    val box = horizontalBoxOf(element)
                    val start = ownIndent(box.start, scale = 1f)
                    val end = ownIndent(box.end, scale = 1f)
                    it.copy(
                        alignment = alignment,
                        direction = direction,
                        startIndentEm = start.em,
                        startIndentFraction = start.fraction,
                        endIndentEm = end.em,
                        endIndentFraction = end.fraction,
                    )
                }
                else -> it
            }
        })
    }

    /**
     * Marque du premier paragraphe d'un `<li>`, qui reçoit au besoin le retrait où la dessiner. Un
     * premier paragraphe qui porte déjà la marque d'un élément imbriqué la garde.
     */
    private fun withListLayout(element: Element, blocks: List<BookBlock>): List<BookBlock> {
        if (element.normalName() != "li") return blocks
        val marker = listMarkerOf(element) ?: return blocks
        val first = blocks.indexOfFirst { it is BookBlock.ParagraphBlock }
        if (first < 0) return blocks
        val block = blocks[first] as BookBlock.ParagraphBlock
        if (block.listMarker != null) return blocks
        val gutter = maxOf(block.startIndentEm, MIN_MARKER_GUTTER_EM)
        return blocks.toMutableList().also {
            it[first] = block.copy(
                listMarker = marker,
                startIndentEm = gutter,
                firstLineIndentEm = block.firstLineIndentEm.coerceAtLeast(-gutter),
            )
        }
    }

    /**
     * Retrait de début de [element] : marges et marges intérieures de début de lui-même et de ses
     * ancêtres sous le corps. Sans CSS, celles d'un navigateur : listes, définitions, citations.
     * Part en em de sa propre taille, part en fraction de la largeur du texte.
     */
    private fun startIndentOf(element: Element): CssLength = horizontalBoxOf(element).let { ownIndent(it.start, it.scale) }

    /**
     * Retrait de fin de [element] : marges et marges intérieures de fin de lui-même et de ses
     * ancêtres sous le corps, comme [startIndentOf] celles de début. La fin d'une ligne écrite de
     * droite à gauche est à gauche.
     */
    private fun endIndentOf(element: Element): CssLength = horizontalBoxOf(element).let { ownIndent(it.end, it.scale) }

    /**
     * Retrait [indent], en em du texte courant, rapporté à la taille [scale] de l'élément, au dixième
     * d'em et au millième de largeur : un écart plus fin ne se voit pas, et ne doit pas couper le
     * texte en paragraphes distincts.
     */
    private fun ownIndent(indent: CssLength, scale: Float) = CssLength(
        (Math.round(indent.em / scale * 10f) / 10f).coerceIn(0f, MAX_SIDE_INDENT_EM),
        round3(indent.fraction).coerceIn(0f, MAX_SIDE_INDENT_FRACTION),
    )

    /**
     * Boîte horizontale d'un élément, en em du texte courant et en fraction de la largeur du
     * texte : ses retraits de début et de fin, la largeur de son contenu, et sa taille.
     */
    private class HorizontalBox(val start: CssLength, val end: CssLength, val width: CssLength, val scale: Float)

    /**
     * Boîte horizontale de [element]. Un pourcentage se rapporte, comme dans un navigateur, à la
     * largeur que lui laissent ses ancêtres : chaque longueur reste ainsi exacte, une somme d'em et
     * de fraction de largeur.
     */
    private fun horizontalBoxOf(element: Element): HorizontalBox {
        var scale = 1f
        var start = CssLength.ZERO
        var end = CssLength.ZERO
        var width = CssLength(0f, 1f)
        for (e in ancestorsFromTop(element)) {
            scale = scaleOf(e, scale)
            // Le début d'une ligne écrite de droite à gauche est à droite : la marge de droite le retire.
            val rtl = directionOf(e) == BlockDirection.RTL
            fun length(attribute: String): CssLength? = e.attr(attribute).takeIf { it.isNotEmpty() }?.let { CssLength.decode(it) }
            fun side(inlineStart: String, left: String, right: String, start: Boolean): CssLength? =
                (if (start) length(inlineStart) else null) ?: length(if (rtl == start) right else left)
            // Les em d'un titre sont ceux de sa taille : celle de son CSS, sinon celle d'un navigateur.
            val emScale = headingLevelOf(e)?.takeUnless { e.hasAttr(FONT_SIZE_ATTRIBUTE) }?.let { scale * UA_HEADING_SIZES[it - 1] } ?: scale
            fun resolved(length: CssLength) = CssLength(length.em * emScale) + width * length.fraction
            val name = e.normalName()
            val startSide = resolved(
                (side(MARGIN_INLINE_START_ATTRIBUTE, MARGIN_LEFT_ATTRIBUTE, MARGIN_RIGHT_ATTRIBUTE, start = true) ?: CssLength(defaultMarginStart(name))) +
                    (side(PADDING_INLINE_START_ATTRIBUTE, PADDING_LEFT_ATTRIBUTE, PADDING_RIGHT_ATTRIBUTE, start = true) ?: CssLength(defaultPaddingStart(name))),
            )
            val endSide = resolved(
                (side(MARGIN_INLINE_START_ATTRIBUTE, MARGIN_LEFT_ATTRIBUTE, MARGIN_RIGHT_ATTRIBUTE, start = false) ?: CssLength(defaultMarginEnd(name))) +
                    (side(PADDING_INLINE_START_ATTRIBUTE, PADDING_LEFT_ATTRIBUTE, PADDING_RIGHT_ATTRIBUTE, start = false) ?: CssLength.ZERO),
            )
            start += startSide
            end += endSide
            width = width - startSide - endSide
        }
        return HorizontalBox(start, end, width, scale)
    }

    private fun defaultMarginStart(tagName: String): Float = when (tagName) {
        "blockquote", "dd" -> LIST_INDENT_EM
        else -> 0f
    }

    private fun defaultMarginEnd(tagName: String): Float = when (tagName) {
        "blockquote" -> LIST_INDENT_EM
        else -> 0f
    }

    private fun defaultPaddingStart(tagName: String): Float = when (tagName) {
        "ul", "ol" -> LIST_INDENT_EM
        else -> 0f
    }

    /** Marges verticales notées sur un bloc : celles qui le touchent en haut et en bas. */
    private class BlockMargins {
        val top = Edge()
        val bottom = Edge()
    }

    /**
     * Bord d'un bloc vu de l'extérieur. Les marges qui le touchent fusionnent ([open]) jusqu'à ce
     * qu'une marge intérieure les sépare de celles d'au-delà : elles s'ajoutent alors à elle, et le
     * tout ne fusionne plus ([sealed]).
     */
    private class Edge {
        val open = mutableListOf<CssLength>()
        var sealed: List<CssLength> = listOf(CssLength.ZERO)

        fun seal(padding: CssLength) {
            sealed = sums(sums(sealed, open.ifEmpty { listOf(CssLength.ZERO) }), listOf(padding))
            open.clear()
        }
    }

    /** Clé des marges d'un bloc : ses offsets pour un bloc de texte, qui se recopie ; l'objet même pour une image. */
    private fun marginKeyOf(block: BookBlock): Any? = when (block) {
        is BookBlock.ParagraphBlock, is BookBlock.HeadingBlock -> block.globalOffsetRange?.first
        is BookBlock.ImageBlock -> IdentityKey(block)
        BookBlock.SeparatorBlock -> null
    }

    private class IdentityKey(val block: BookBlock) {
        override fun equals(other: Any?) = other is IdentityKey && other.block === block
        override fun hashCode() = System.identityHashCode(block)
    }

    /**
     * Note les marges verticales de [element], dans la taille du texte courant : celles du haut sur
     * son premier bloc, celles du bas sur le dernier. Sans CSS, celles d'un navigateur. Celles d'un
     * conteneur fusionnent avec celles de son premier et de son dernier enfant, sauf à en être
     * séparées par une marge intérieure. Un pourcentage se rapporte, comme dans un navigateur, à la
     * largeur du bloc conteneur.
     */
    private fun recordVerticalMargins(element: Element, blocks: List<BookBlock>) {
        val sink = marginSink.get() ?: return
        val keyed = blocks.mapNotNull { marginKeyOf(it) }
        if (keyed.isEmpty()) return
        val name = element.normalName()
        val headingLevel = headingLevelOf(element)
        // Les em d'un titre sont ceux de sa taille : celle de son CSS, sinon celle d'un navigateur.
        val scale = if (headingLevel != null && !element.hasAttr(FONT_SIZE_ATTRIBUTE)) {
            computedScale(element) * UA_HEADING_SIZES[headingLevel - 1]
        } else {
            computedScale(element)
        }
        val default = CssLength(
            when {
                headingLevel != null -> UA_HEADING_MARGINS[headingLevel - 1]
                name in DEFAULT_VERTICAL_MARGIN_TAGS -> 1f
                else -> 0f
            },
        )
        val containerWidth = element.parent()?.let { horizontalBoxOf(it).width } ?: CssLength(0f, 1f)
        fun length(attribute: String, fallback: CssLength): CssLength {
            val declared = CssLength.decode(element.attr(attribute)) ?: fallback
            val resolved = CssLength(declared.em * scale) + containerWidth * declared.fraction
            return CssLength(Math.round(resolved.em * 10f) / 10f, round3(resolved.fraction))
        }
        val top = sink.getOrPut(keyed.first()) { BlockMargins() }.top
        length(PADDING_TOP_ATTRIBUTE, CssLength.ZERO).takeIf { it != CssLength.ZERO }?.let { top.seal(it) }
        top.open.collapse(length(MARGIN_TOP_ATTRIBUTE, default))
        val bottom = sink.getOrPut(keyed.last()) { BlockMargins() }.bottom
        length(PADDING_BOTTOM_ATTRIBUTE, CssLength.ZERO).takeIf { it != CssLength.ZERO }?.let { bottom.seal(it) }
        bottom.open.collapse(length(MARGIN_BOTTOM_ATTRIBUTE, default))
    }

    /**
     * Ajoute [margin] aux marges qui se touchent : la plus grande l'emporte. Une marge en em et une en
     * pourcentage ne se départagent qu'à une largeur donnée : elles restent alors toutes deux.
     */
    private fun MutableList<CssLength>.collapse(margin: CssLength) {
        if (any { it.em >= margin.em && it.fraction >= margin.fraction }) return
        removeAll { margin.em >= it.em && margin.fraction >= it.fraction }
        add(margin)
        sortWith(compareBy({ it.em }, { it.fraction }))
    }

    /**
     * Espace au-dessus de chaque bloc : les marges qui le séparent du précédent, fusionnées comme
     * dans un navigateur, moins l'écart que le lecteur y met déjà. Entre deux paragraphes, c'est
     * l'écart le plus courant du chapitre ; autour d'un titre, au moins ce qu'un navigateur y met,
     * le lecteur ayant le sien. Reste ce que le livre marque d'un écart propre : saut de scène,
     * début de section, titre descendu. Le premier bloc reçoit l'espace de tête du chapitre.
     */
    /**
     * Couleur du texte courant retirée : un livre qui écrit tout son texte en bleu nuit a choisi
     * sa couleur de texte, que le thème du lecteur remplace par la sienne. Restent les passages
     * qu'il distingue.
     */
    private fun normalizeTextColor(blocks: List<BookBlock>): List<BookBlock> {
        val chars = HashMap<Int?, Int>()
        blocks.filterIsInstance<BookBlock.ParagraphBlock>().forEach { block ->
            var colored = 0
            block.richText.spans.forEach { span ->
                if (span.color != null) {
                    chars.merge(span.color, span.end - span.start, Int::plus)
                    colored += span.end - span.start
                }
            }
            chars.merge(null, block.richText.plainText.length - colored, Int::plus)
        }
        val body = chars.maxByOrNull { it.value }?.key ?: return blocks
        fun StyledText.withoutBody() = copy(
            spans = mergeAdjacentSpans(
                spans.map { if (it.color == body) it.copy(color = null) else it }
                    .filter { it.color != null || !it.styles.isEmpty() || it.href != null || it.sizeEm != 1f || it.fontFamily != null },
            ),
        )
        return blocks.map { block ->
            when (block) {
                is BookBlock.ParagraphBlock -> block.copy(richText = block.richText.withoutBody())
                is BookBlock.HeadingBlock -> block.copy(richText = block.richText.withoutBody())
                else -> block
            }
        }
    }

    private fun normalizeSpacing(blocks: List<BookBlock>, margins: Map<Any, BlockMargins>): List<BookBlock> {
        if (margins.isEmpty()) return blocks
        fun marginsOf(block: BookBlock) = marginKeyOf(block)?.let { margins[it] }
        fun gapBetween(previous: BookBlock?, current: BookBlock): List<CssLength> {
            val above = previous?.let { marginsOf(it)?.bottom }
            val below = marginsOf(current)?.top
            val open = mutableListOf(CssLength.ZERO)
            (above?.open.orEmpty() + below?.open.orEmpty()).forEach { open.collapse(it) }
            return sums(sums(above?.sealed ?: listOf(CssLength.ZERO), open), below?.sealed ?: listOf(CssLength.ZERO))
        }
        val gaps = blocks.indices.mapNotNull { index ->
            val current = blocks[index]
            if (marginKeyOf(current) == null) return@mapNotNull null
            val previous = blocks.getOrNull(index - 1)
            if (previous != null && marginKeyOf(previous) == null) return@mapNotNull null
            index to gapBetween(previous, current)
        }
        val paragraphGaps = gaps.filter { (index, _) -> index > 0 && blocks[index] is BookBlock.ParagraphBlock && blocks[index - 1] is BookBlock.ParagraphBlock }
        val usual = paragraphGaps.groupBy({ it.second }, { (blocks[it.first] as BookBlock.ParagraphBlock).richText.plainText.length })
            .maxByOrNull { (_, lengths) -> lengths.sum() }?.key ?: listOf(CssLength.ZERO)
        val result = blocks.toMutableList()
        for ((index, gap) in gaps) {
            val baseline = usual.toMutableList()
            (blocks[index] as? BookBlock.HeadingBlock)?.let { baseline.collapse(CssLength(uaHeadingMarginEm(it.level))) }
            (blocks.getOrNull(index - 1) as? BookBlock.HeadingBlock)?.let { baseline.collapse(CssLength(uaHeadingMarginEm(it.level))) }
            if (gap == baseline) continue
            val space = SpaceBefore(gap.map { BookLength(it.em, it.fraction) }, baseline.map { BookLength(it.em, it.fraction) }, atChapterStart = index == 0)
            // Sans pourcentage, l'espace ne dépend pas de la largeur : inutile de garder ce qui ne se verra pas.
            val widthDependent = (gap + baseline).any { it.fraction != 0f }
            if (!widthDependent && space.inEm(0f) <= 0f) continue
            result[index] = when (val block = result[index]) {
                is BookBlock.ParagraphBlock -> block.copy(spaceBefore = space)
                is BookBlock.HeadingBlock -> block.copy(spaceBefore = space)
                is BookBlock.ImageBlock -> block.copy(spaceBefore = space)
                BookBlock.SeparatorBlock -> block
            }
        }
        return result
    }

    /** Marge qu'un navigateur met autour d'un titre de niveau [level], en em du texte courant. */
    private fun uaHeadingMarginEm(level: Int): Float = Math.round(UA_HEADING_MARGINS[level - 1] * UA_HEADING_SIZES[level - 1] * 10f) / 10f

    /**
     * Retraits rapportés à celui du texte courant du chapitre, titres compris : une marge commune à
     * tout le texte relève de la page, dont les marges sont celles du lecteur ; restent les retraits
     * du livre (listes, citations, vers).
     */
    private fun normalizeStartIndents(blocks: List<BookBlock>): List<BookBlock> {
        val paragraphs = blocks.filterIsInstance<BookBlock.ParagraphBlock>()
        if (paragraphs.isEmpty()) return blocks
        val body = paragraphs.groupBy { round2(it.startIndentEm) to round3(it.startIndentFraction) }
            .maxBy { (_, group) -> group.sumOf { it.richText.plainText.length } }.key
        if (body == 0f to 0f) return blocks
        return blocks.map { block ->
            if (block is BookBlock.HeadingBlock) {
                return@map block.copy(
                    startIndentEm = round2((round2(block.startIndentEm) - body.first).coerceAtLeast(0f)),
                    startIndentFraction = round3((round3(block.startIndentFraction) - body.second).coerceAtLeast(0f)),
                )
            }
            if (block !is BookBlock.ParagraphBlock) return@map block
            val indent = round2((round2(block.startIndentEm) - body.first).coerceAtLeast(0f))
            val fraction = round3((round3(block.startIndentFraction) - body.second).coerceAtLeast(0f))
            val gutter = if (block.listMarker != null) maxOf(indent, MIN_MARKER_GUTTER_EM) else indent
            block.copy(
                startIndentEm = gutter,
                firstLineIndentEm = block.firstLineIndentEm.coerceAtLeast(-gutter),
                startIndentFraction = fraction,
                firstLineIndentFraction = block.firstLineIndentFraction.coerceAtLeast(-fraction),
            )
        }
    }

    /** Retraits de fin rapportés à celui du texte courant, titres compris, comme [normalizeStartIndents] ceux de début. */
    private fun normalizeEndIndents(blocks: List<BookBlock>): List<BookBlock> {
        val paragraphs = blocks.filterIsInstance<BookBlock.ParagraphBlock>()
        if (paragraphs.isEmpty()) return blocks
        val body = paragraphs.groupBy { round2(it.endIndentEm) to round3(it.endIndentFraction) }
            .maxBy { (_, group) -> group.sumOf { it.richText.plainText.length } }.key
        if (body == 0f to 0f) return blocks
        fun em(block: BookBlock) = round2((round2(block.endIndentEm) - body.first).coerceAtLeast(0f))
        fun fraction(block: BookBlock) = round3((round3(block.endIndentFraction) - body.second).coerceAtLeast(0f))
        return blocks.map { block ->
            when (block) {
                is BookBlock.ParagraphBlock -> block.copy(endIndentEm = em(block), endIndentFraction = fraction(block))
                is BookBlock.HeadingBlock -> block.copy(endIndentEm = em(block), endIndentFraction = fraction(block))
                else -> block
            }
        }
    }

    /** Niveau de [element] s'il est un titre `h1` à `h6`. */
    private fun headingLevelOf(element: Element): Int? =
        element.normalName().takeIf { it.length == 2 && it[0] == 'h' }?.get(1)?.digitToIntOrNull()?.takeIf { it in 1..6 }

    /**
     * Marque d'un `<li>`, comme la choisit un navigateur : le CSS de l'élément ou de sa liste,
     * puis l'attribut `type`, puis le style par défaut de la liste. Le CSS d'un conteneur plus
     * haut ne descend pas jusqu'ici : le style par défaut de `<ul>` et `<ol>` l'emporte sur lui.
     * `null` pour `list-style: none`.
     */
    private fun listMarkerOf(item: Element): ListMarker? {
        val list = item.parent()?.takeIf { it.normalName() == "ol" || it.normalName() == "ul" }
        val css = listOfNotNull(item, list).firstOrNull { it.hasAttr(LIST_STYLE_ATTRIBUTE) }?.attr(LIST_STYLE_ATTRIBUTE)
        val style = when {
            css == LIST_STYLE_NONE -> return null
            css != null -> ListMarkerStyle.valueOf(css)
            else -> typeAttributeStyle(item.attr("type")) ?: list?.let { typeAttributeStyle(it.attr("type")) }
                ?: if (list?.normalName() == "ol") ListMarkerStyle.DECIMAL else bulletAtDepth(item)
        }
        val ordinal = item.attr(ORDINAL_ATTRIBUTE).toIntOrNull() ?: 1
        return ListMarker(style, if (style.isOrdered) ordinal else 1)
    }

    /** Style désigné par l'attribut HTML `type` d'une liste ou d'un élément ; la casse distingue `a` de `A`. */
    private fun typeAttributeStyle(type: String): ListMarkerStyle? = when (type.trim()) {
        "1" -> ListMarkerStyle.DECIMAL
        "a" -> ListMarkerStyle.LOWER_ALPHA
        "A" -> ListMarkerStyle.UPPER_ALPHA
        "i" -> ListMarkerStyle.LOWER_ROMAN
        "I" -> ListMarkerStyle.UPPER_ROMAN
        else -> when (type.trim().lowercase()) {
            "disc" -> ListMarkerStyle.DISC
            "circle" -> ListMarkerStyle.CIRCLE
            "square" -> ListMarkerStyle.SQUARE
            else -> null
        }
    }

    /** Puce par défaut d'une liste non numérotée : disque, cercle puis carré au fil de l'imbrication. */
    private fun bulletAtDepth(item: Element): ListMarkerStyle =
        when (item.parents().count { it.normalName() == "ul" || it.normalName() == "ol" }) {
            0, 1 -> ListMarkerStyle.DISC
            2 -> ListMarkerStyle.CIRCLE
            else -> ListMarkerStyle.SQUARE
        }

    /** Alignement de [element] : le sien, ou celui de l'ancêtre le plus proche qui en précise un. */
    private fun alignmentOf(element: Element): BlockAlignment =
        generateSequence(element) { it.parent() }.firstOrNull { it.hasAttr(ALIGN_ATTRIBUTE) }
            ?.let { node -> BlockAlignment.entries.firstOrNull { it.name == node.attr(ALIGN_ATTRIBUTE) } }
            ?: BlockAlignment.START

    /**
     * Sens d'écriture de [element] : celui que pose le CSS ou l'attribut `dir` de lui-même ou de
     * l'ancêtre le plus proche qui en déclare un, jusqu'à `<html>` ; `dir="auto"` rend la main au texte.
     */
    private fun directionOf(element: Element): BlockDirection {
        for (node in generateSequence(element) { it.parent() }) {
            BlockDirection.entries.firstOrNull { it.name == node.attr(DIRECTION_ATTRIBUTE) }?.let { return it }
            when (node.attr("dir").lowercase()) {
                "rtl" -> return BlockDirection.RTL
                "ltr" -> return BlockDirection.LTR
                "auto" -> return BlockDirection.AUTO
            }
        }
        return BlockDirection.AUTO
    }

    /** Retrait de première ligne de [element], en em : le sien, ou celui de l'ancêtre le plus proche. */
    /**
     * Retrait de première ligne de [element], hérité de l'ancêtre qui le pose ; un pourcentage se
     * rapporte à la largeur du contenu de [element].
     */
    private fun indentOf(element: Element): CssLength {
        val indent = generateSequence(element) { it.parent() }.firstOrNull { it.hasAttr(INDENT_ATTRIBUTE) }
            ?.attr(INDENT_ATTRIBUTE)?.let { CssLength.decode(it) } ?: return CssLength.ZERO
        if (indent.fraction == 0f) return indent
        val box = horizontalBoxOf(element)
        return CssLength(round2(indent.em + box.width.em * indent.fraction / box.scale), round3(box.width.fraction * indent.fraction))
    }

    private fun extractBlocksFromElementUnaligned(element: Element, runningOffset: Int, chapterHref: String): List<BookBlock> {
        val tagName = element.normalName()

        return when (tagName) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val level = tagName[1].digitToInt()
                val richText = extractRichText(element)
                if (richText.plainText.isBlank()) emptyList()
                else listOf(
                    BookBlock.HeadingBlock(
                        level = level,
                        richText = richText,
                        globalOffsetRange = runningOffset until (runningOffset + richText.plainText.length),
                    ),
                )
            }
            "figcaption" -> {
                val richText = extractRichText(element)
                if (richText.plainText.isBlank()) emptyList()
                else listOf(
                    BookBlock.ParagraphBlock(
                        richText = richText,
                        globalOffsetRange = runningOffset until (runningOffset + richText.plainText.length),
                        isFigureCaption = true,
                    ),
                )
            }
            "figure" -> extractContainerBlocks(element, runningOffset, chapterHref)
            "table" -> gridTableBlocks(element, runningOffset, chapterHref)
                ?: extractContainerBlocks(element, runningOffset, chapterHref)
            "tr" -> listOfNotNull(tableRowBlock(element, runningOffset))
                .ifEmpty { extractContainerBlocks(element, runningOffset, chapterHref) }
            // Listes, tableaux hors grille : chaque élément devient son propre bloc (audit UX D13).
            "ul", "ol", "dl", "thead", "tbody", "tfoot" ->
                extractContainerBlocks(element, runningOffset, chapterHref)
            "p", "blockquote", "li", "td", "th" -> {
                if (tagName != "p" && hasBlockLevelChild(element)) {
                    // Citation à plusieurs paragraphes, élément de liste ou cellule contenant
                    // des paragraphes ou une sous-liste : un bloc par enfant.
                    extractContainerBlocks(element, runningOffset, chapterHref)
                } else if (element.selectFirst("img, svg") != null) {
                    // Image inline (ou conteneur d'image) : scinder le flux
                    // en segments texte/image/texte.
                    extractInlineBlocks(element, runningOffset, chapterHref)
                } else {
                    val richText = extractRichText(element)
                    if (richText.plainText.isBlank()) emptyList()
                    else listOf(
                        BookBlock.ParagraphBlock(
                            richText = richText,
                            globalOffsetRange = runningOffset until (runningOffset + richText.plainText.length),
                        ),
                    )
                }
            }
            // Conteneurs structurels : descendre dans leurs enfants de
            // niveau bloc pour préserver la granularité des paragraphes.
            // Sans cette récursion, un chapitre entièrement enveloppé dans
            // un <div> (motif courant des EPUB du commerce) était aplati en
            // UN SEUL ParagraphBlock — gelant le compteur de page du mode
            // SCROLL (qui dérive la position du premier bloc visible).
            "div", "section", "article", "main", "center" -> {
                if (hasBlockLevelChild(element)) {
                    extractContainerBlocks(element, runningOffset, chapterHref)
                } else if (element.selectFirst("img, svg") != null) {
                    extractInlineBlocks(element, runningOffset, chapterHref)
                } else {
                    val richText = extractRichText(element)
                    if (richText.plainText.isBlank()) emptyList()
                    else listOf(
                        BookBlock.ParagraphBlock(
                            richText = richText,
                            globalOffsetRange = runningOffset until (runningOffset + richText.plainText.length),
                        ),
                    )
                }
            }
            "img" -> {
                val src = element.attr("src").ifBlank { null }
                if (src == null) {
                    emptyList()
                } else {
                    val href = resolveHref(chapterHref, src)
                    val dimensions = intrinsicSize(
                        href,
                        element.attr("width").toIntOrNull(),
                        element.attr("height").toIntOrNull(),
                    )
                    listOf(
                    BookBlock.ImageBlock(
                        // K6, CLAUDE.md : `src` est relatif au chapitre (ex.
                        // "../Images/x.jpg"), pas à la racine de la publication
                        // — résolu ici pour matcher les hrefs de
                        // Publication.resourceWithHref (ReadiumResourceResolver),
                        // qui sont eux relatifs à la racine.
                        href = href,
                        alt = element.attr("alt").takeIf { it.isNotBlank() },
                        intrinsicWidth = dimensions.first,
                        intrinsicHeight = dimensions.second,
                    ),
                    )
                }
            }
            "svg" -> listOfNotNull(extractSvgImageBlock(element, chapterHref))
            "hr" -> listOf(BookBlock.SeparatorBlock)
            // Éléments ignorés : on extrait le texte des enfants comme
            // paragraphes (ex: <pre>, <code>, etc.)
            else -> {
                // Vérifier si l'élément contient du texte significatif
                if (element.ownText().isBlank() && element.children().isEmpty()) emptyList()
                // `<aside>`, `<header>`, `<dd>`… à plusieurs paragraphes : un bloc par enfant.
                else if (hasBlockLevelChild(element)) extractContainerBlocks(element, runningOffset, chapterHref)
                else if (element.selectFirst("img, svg") != null) {
                    // <figure><img/></figure>, <pre> avec image, etc.
                    extractInlineBlocks(element, runningOffset, chapterHref)
                } else {
                    val richText = extractRichText(element)
                    if (richText.plainText.isBlank()) emptyList()
                    else listOf(
                        BookBlock.ParagraphBlock(
                            richText = richText,
                            globalOffsetRange = runningOffset until (runningOffset + richText.plainText.length),
                        ),
                    )
                }
            }
        }
    }

    /**
     * Vrai si [element] contient au moins un enfant de niveau bloc — auquel
     * cas il est traité comme conteneur structurel (ses enfants deviennent
     * des [BookBlock] distincts) plutôt que comme paragraphe aplati.
     */
    private fun hasBlockLevelChild(element: Element): Boolean =
        element.children().any(::isBlock)

    /** Vrai pour un bloc, et pour une balise en ligne qui en entoure (`<font><p>…`, `<a><h2>…`), courante dans les vieux livres. */
    private fun isBlock(element: Element): Boolean =
        element.normalName() in BLOCK_LEVEL_TAGS || (element.normalName() in INLINE_WRAPPER_TAGS && hasBlockLevelChild(element))

    /**
     * Vrai si [node] doit être dispatché comme son propre bloc plutôt que
     * regroupé avec le texte inline environnant — un enfant de niveau bloc
     * ([BLOCK_LEVEL_TAGS]) ou une image (`<img>`/`<svg>`, volontairement
     * hors de [BLOCK_LEVEL_TAGS] — voir sa KDoc — mais qui doit tout de
     * même produire son propre [BookBlock.ImageBlock] plutôt que d'être
     * silencieusement avalée par [extractRichTextFromNodes], qui ignore
     * les images).
     */
    private fun isStandaloneBlockNode(node: Node): Boolean =
        node is Element && (node.normalName() in STANDALONE_IMAGE_TAGS || isBlock(node))

    /**
     * Extrait les blocs d'un conteneur structurel (`<div>`, `<section>`,
     * `<article>`, `<main>`) en descendant récursivement dans ses enfants,
     * en ordre de document — voir [extractBlocksFromChildren], base commune
     * avec [extractBlocks].
     */
    private fun extractContainerBlocks(container: Element, startOffset: Int, chapterHref: String): List<BookBlock> =
        extractBlocksFromChildren(container.childNodes(), container, startOffset, chapterHref)

    /**
     * Une rangée de tableau en un paragraphe, cellules côte à côte (« x  captures ») ; `null`
     * si une cellule porte des blocs ou des images, la rangée se découpant alors par cellule.
     */
    private fun tableRowBlock(row: Element, offset: Int): BookBlock.ParagraphBlock? {
        val cells = row.children()
        val inlineOnly = cells.all { it.normalName() in TABLE_CELL_TAGS && !hasBlockLevelChild(it) && it.selectFirst("img, svg") == null }
        if (cells.isEmpty() || !inlineOnly) return null
        val texts = cells.map { extractRichText(it, computedScale(row)) }.filter { it.plainText.isNotBlank() }
        if (texts.isEmpty()) return null
        val text = StringBuilder()
        val spans = mutableListOf<Span>()
        texts.forEachIndexed { index, cell ->
            if (index > 0) text.append(TABLE_CELL_SEPARATOR)
            val base = text.length
            text.append(cell.plainText)
            cell.spans.mapTo(spans) { it.copy(start = it.start + base, end = it.end + base) }
        }
        val richText = StyledText(text.toString(), spans)
        return BookBlock.ParagraphBlock(
            richText = richText,
            globalOffsetRange = offset until (offset + richText.plainText.length),
            fontScale = computedScale(row),
        )
    }

    /**
     * Un tableau en grille : sa légende, puis une rangée par `<tr>`, chacune un paragraphe dont les
     * cellules sont des plages ([TableRow]). Une cellule fusionnée sur plusieurs rangées est posée
     * dans la première. `null` pour ce qu'une grille rendrait mal : une seule colonne (tableau de
     * mise en page), ou une cellule qui porte un tableau, une liste ou une illustration.
     */
    private fun gridTableBlocks(table: Element, startOffset: Int, chapterHref: String): List<BookBlock>? {
        val rows = table.children().flatMap { child ->
            when (child.normalName()) {
                "tr" -> listOf(child)
                "thead", "tbody", "tfoot" -> child.children().filter { it.normalName() == "tr" }
                else -> emptyList()
            }
        }
        val cellsByRow = rows.map { row -> row.children().filter { it.normalName() in TABLE_CELL_TAGS } }
        // Colonnes de chaque cellule, en sautant celles qu'une cellule fusionnée d'une rangée
        // précédente occupe encore ; et, sous chaque rangée, les colonnes qui continuent.
        val occupied = List(rows.size) { HashSet<Int>() }
        val continued = List(rows.size) { sortedSetOf<Int>() }
        val cellColumns = cellsByRow.mapIndexed { rowIndex, cells ->
            var column = 0
            cells.map { cell ->
                while (column in occupied[rowIndex]) column++
                val span = columnSpanOf(cell)
                val rowSpan = rowSpanOf(cell, rows.size - rowIndex)
                for (below in rowIndex + 1 until rowIndex + rowSpan) {
                    for (c in column until column + span) occupied[below] += c
                }
                for (r in rowIndex until rowIndex + rowSpan - 1) {
                    for (c in column until column + span) continued[r] += c
                }
                column.also { column += span }
            }
        }
        val columnCount = maxOf(
            cellsByRow.indices.maxOfOrNull { r -> cellsByRow[r].indices.maxOfOrNull { i -> cellColumns[r][i] + columnSpanOf(cellsByRow[r][i]) } ?: 0 } ?: 0,
            occupied.maxOfOrNull { (it.maxOrNull() ?: -1) + 1 } ?: 0,
        )
        if (columnCount < 2) return null
        val cellTexts = cellsByRow.mapIndexed { index, cells ->
            val scale = computedScale(rows[index])
            cells.map { cellRichText(it, scale, chapterHref) ?: return null }
        }

        val blocks = mutableListOf<BookBlock>()
        var offset = startOffset
        table.children().firstOrNull { it.normalName() == "caption" }?.let { caption ->
            val text = extractRichText(caption)
            if (text.plainText.isNotBlank()) {
                blocks += BookBlock.ParagraphBlock(
                    richText = text,
                    globalOffsetRange = offset until (offset + text.plainText.length),
                    alignment = BlockAlignment.CENTER,
                    fontScale = computedScale(caption),
                    direction = directionOf(caption),
                )
                offset += text.plainText.length + BLOCK_SEPARATOR.length
            }
        }
        rows.forEachIndexed { rowIndex, row ->
            val text = StringBuilder()
            val spans = mutableListOf<Span>()
            val images = mutableListOf<InlineImage>()
            val cells = mutableListOf<TableCell>()
            cellsByRow[rowIndex].forEachIndexed { cellIndex, cell ->
                val content = cellTexts[rowIndex][cellIndex]
                if (content.plainText.isNotEmpty() && text.isNotEmpty()) text.append(TABLE_CELL_SEPARATOR)
                val start = text.length
                text.append(content.plainText)
                content.spans.mapTo(spans) { it.copy(start = it.start + start, end = it.end + start) }
                content.inlineImages.mapTo(images) { it.copy(offset = it.offset + start) }
                cells += TableCell(start, text.length, cellColumns[rowIndex][cellIndex], columnSpanOf(cell), cellAlignmentOf(cell))
            }
            if (text.isBlank()) return@forEachIndexed
            val richText = StyledText(text.toString(), spans, images)
            blocks += BookBlock.ParagraphBlock(
                richText = richText,
                globalOffsetRange = offset until (offset + richText.plainText.length),
                fontScale = computedScale(row),
                tableRow = TableRow(
                    tableId = startOffset,
                    columnCount = columnCount,
                    cells = cells,
                    continuedColumns = columnRanges(continued[rowIndex]),
                ),
                direction = directionOf(row),
            )
            offset += richText.plainText.length + BLOCK_SEPARATOR.length
        }
        return blocks
    }

    private fun columnSpanOf(cell: Element): Int = (cell.attr("colspan").toIntOrNull() ?: 1).coerceIn(1, MAX_COLUMN_SPAN)

    /** Rangées que couvre [cell], dans la limite des [remaining] rangées du tableau ; `0` les prend toutes, comme en HTML. */
    private fun rowSpanOf(cell: Element, remaining: Int): Int = when (val span = cell.attr("rowspan").trim().toIntOrNull() ?: 1) {
        0 -> remaining
        else -> span.coerceIn(1, remaining)
    }

    /** Colonnes [columns] regroupées en plages contiguës. */
    private fun columnRanges(columns: Set<Int>): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        for (c in columns.sorted()) {
            val last = ranges.lastOrNull()
            if (last != null && last.last + 1 == c) ranges[ranges.lastIndex] = last.first..c else ranges += c..c
        }
        return ranges
    }

    /** Alignement d'une cellule : son CSS, puis l'attribut `align` des anciens tableaux, puis la rangée. */
    private fun cellAlignmentOf(cell: Element): BlockAlignment {
        if (cell.hasAttr(ALIGN_ATTRIBUTE)) return alignmentOf(cell)
        return when (cell.attr("align").lowercase()) {
            "center" -> BlockAlignment.CENTER
            "right" -> BlockAlignment.END
            else -> alignmentOf(cell)
        }
    }

    /**
     * Texte d'une cellule, ses paragraphes séparés par un saut de ligne ; `null` si elle porte ce
     * qu'une cellule de grille ne sait pas dessiner (voir [gridTableBlocks]). Ses images de la
     * taille d'une lettre restent dans le texte.
     */
    private fun cellRichText(cell: Element, rowScale: Float, chapterHref: String): StyledText? {
        if (cell.selectFirst("table, ul, ol, dl, svg, figure, math, pre") != null) return null
        val glyphs = imagesWithinText(cell, chapterHref)
        if (cell.select("img").any { it !in glyphs }) return null

        val parts = mutableListOf<StyledText>()
        val inline = mutableListOf<Node>()
        fun flush() {
            if (inline.isEmpty()) return
            val text = StringBuilder()
            val rawSpans = mutableListOf<RawSpan>()
            val images = mutableListOf<InlineImage>()
            val inherited = inheritedContextOf(inline.first())
            for (node in inline) {
                collectInlineContent(node, inherited, rowScale, text, rawSpans) { image ->
                    val src = image.attr("src")
                    if (src.isNotBlank()) {
                        images += InlineImage(text.length, resolveHref(chapterHref, src), image.attr("alt").takeIf { it.isNotBlank() })
                        text.append(StyledText.IMAGE_PLACEHOLDER)
                    }
                }
            }
            inline.clear()
            trimTrailingWhitespace(text, rawSpans)
            if (text.isNotBlank()) parts += StyledText(text.toString(), normalizeSpans(text.toString(), rawSpans), images)
        }
        fun walk(parent: Element) {
            for (child in parent.childNodes()) {
                if (child is Element && isBlock(child)) {
                    flush()
                    walk(child)
                    flush()
                } else {
                    inline += child
                }
            }
        }
        walk(cell)
        flush()

        val text = StringBuilder()
        val spans = mutableListOf<Span>()
        val images = mutableListOf<InlineImage>()
        parts.forEach { part ->
            if (text.isNotEmpty()) text.append('\n')
            val start = text.length
            text.append(part.plainText)
            part.spans.mapTo(spans) { it.copy(start = it.start + start, end = it.end + start) }
            part.inlineImages.mapTo(images) { it.copy(offset = it.offset + start) }
        }
        return if (text.isEmpty()) StyledText.plain("") else StyledText(text.toString(), spans, images)
    }

    /**
     * Extrait un [BookBlock.ImageBlock] depuis un `<svg><image xlink:href="…"/></svg>`
     * — motif standard EPUB3 pour les pages de couverture/illustrations
     * pleine page (généré par Calibre, Sigil, etc.), utilisé à la place
     * d'un simple `<img>` pour préserver le ratio d'aspect via `viewBox`.
     * Jsoup (parseur HTML, pas XML) traite `xlink:href` comme un nom
     * d'attribut littéral — pas de résolution d'espace de noms nécessaire.
     *
     * @return null si [container] (ou lui-même s'il est déjà un `<svg>`)
     *   ne contient aucun `<image>` avec un href exploitable.
     */
    private fun extractSvgImageBlock(container: Element, chapterHref: String): BookBlock.ImageBlock? {
        val svg = if (container.normalName() == "svg") container else container.selectFirst("svg")
        val imageEl = svg?.selectFirst("image") ?: return null
        val src = imageEl.attr("xlink:href").ifBlank { imageEl.attr("href") }.ifBlank { null } ?: return null
        val href = resolveHref(chapterHref, src)
        val dimensions = intrinsicSize(
            href,
            imageEl.attr("width").toIntOrNull() ?: svg.attr("width").toIntOrNull(),
            imageEl.attr("height").toIntOrNull() ?: svg.attr("height").toIntOrNull(),
        )
        return BookBlock.ImageBlock(
            href = href,
            alt = imageEl.attr("aria-label").takeIf { it.isNotBlank() }
                ?: svg.attr("aria-label").takeIf { it.isNotBlank() },
            intrinsicWidth = dimensions.first,
            intrinsicHeight = dimensions.second,
        )
    }

    /**
     * Extrait un [BookBlock.ImageBlock] depuis un conteneur qui n'a produit
     * aucun texte exploitable. Gère deux motifs d'image embarquée :
     *
     * 1. `<svg><image xlink:href="…"/></svg>` (couverture EPUB3 Calibre/Sigil) ;
     * 2. un `<img>` descendant — cas des cartes/illustrations enveloppées
     *    dans un `<div>`, `<p>` ou `<figure>`, auparavant silencieusement
     *    abandonnées (bug réel « L'arcane des épées »).
     *
     * @return null si [container] ne contient aucune image exploitable.
     */
    private fun extractImageBlock(container: Element, chapterHref: String): BookBlock.ImageBlock? {
        extractSvgImageBlock(container, chapterHref)?.let { return it }

        val img = container.selectFirst("img") ?: return null
        val src = img.attr("src").ifBlank { null } ?: return null
        val href = resolveHref(chapterHref, src)
        val dimensions = intrinsicSize(href, img.attr("width").toIntOrNull(), img.attr("height").toIntOrNull())
        return BookBlock.ImageBlock(
            href = href,
            alt = img.attr("alt").takeIf { it.isNotBlank() },
            intrinsicWidth = dimensions.first,
            intrinsicHeight = dimensions.second,
        )
    }

    private fun intrinsicSize(href: String, width: Int?, height: Int?): Pair<Int?, Int?> {
        val decoded = if (width == null || height == null) imageSizeSource.get()?.invoke(href) else null
        return (width ?: decoded?.width) to (height ?: decoded?.height)
    }

    /**
     * Extrait les blocs d'un élément de paragraphe contenant des images
     * inline. Une image entourée de texte sur sa ligne reste dans le
     * paragraphe ([InlineImage]) ; les autres scindent le flux
     * en [BookBlock.ParagraphBlock] autour des [BookBlock.ImageBlock], avec
     * des [BookBlock.globalOffsetRange] consécutifs — même convention de
     * séparateur ([BLOCK_SEPARATOR]) que [tokenizeSentences] et
     * [extractBlocks], pour ne pas désynchroniser les offsets TTS/sélection.
     */
    private fun extractInlineBlocks(
        element: Element,
        startOffset: Int,
        chapterHref: String,
    ): List<BookBlock> {
        val blocks = mutableListOf<BookBlock>()
        val textBuilder = StringBuilder()
        val rawSpans = mutableListOf<RawSpan>()
        val inlineImages = mutableListOf<InlineImage>()
        val withinText = imagesWithinText(element, chapterHref)
        var runningOffset = startOffset

        fun flushText() {
            trimTrailingWhitespace(textBuilder, rawSpans)
            val plainText = textBuilder.toString()
            if (plainText.isNotBlank()) {
                blocks.add(
                    BookBlock.ParagraphBlock(
                        richText = StyledText(plainText, normalizeSpans(plainText, rawSpans), inlineImages.toList()),
                        globalOffsetRange = runningOffset until (runningOffset + plainText.length),
                    ),
                )
                runningOffset = runningOffset + plainText.length + BLOCK_SEPARATOR.length
            }
            textBuilder.setLength(0)
            rawSpans.clear()
            inlineImages.clear()
        }

        collectInlineContent(element, inheritedContextOf(element), computedScale(element), textBuilder, rawSpans) { imageEl ->
            val src = imageEl.attr("src").takeIf { imageEl in withinText && it.isNotBlank() }
            if (src != null) {
                inlineImages.add(InlineImage(textBuilder.length, resolveHref(chapterHref, src), imageEl.attr("alt").takeIf { it.isNotBlank() }))
                textBuilder.append(StyledText.IMAGE_PLACEHOLDER)
            } else {
                flushText()
                extractImageBlock(imageEl, chapterHref)?.let { blocks.add(it) }
            }
        }
        flushText()

        return blocks
    }

    /**
     * Les `<img>` de [element] écrits dans la phrase, figurines et symboles : du texte avant
     * ou après eux sur la même ligne (pas de `<br>` entre les deux), et une taille de lettre,
     * déclarée ou lue dans l'image. Une illustration glissée dans une phrase reste un bloc,
     * comme une image dont la taille est inconnue.
     */
    private fun imagesWithinText(element: Element, chapterHref: String): Set<Element> {
        val tokens = mutableListOf<Any>()
        fun walk(node: Node) {
            when (node) {
                is TextNode -> if (node.wholeText.isNotBlank()) tokens.add(TEXT_TOKEN)
                is Element -> when (node.normalName()) {
                    "img" -> tokens.add(node)
                    "svg", "script", "style" -> Unit
                    "br" -> tokens.add(LINE_BREAK_TOKEN)
                    else -> node.childNodes().forEach(::walk)
                }
            }
        }
        element.childNodes().forEach(::walk)

        fun textOnLine(from: Int, step: Int): Boolean {
            var i = from + step
            while (i in tokens.indices && tokens[i] !== LINE_BREAK_TOKEN) {
                if (tokens[i] === TEXT_TOKEN) return true
                i += step
            }
            return false
        }
        return tokens.indices
            .filter { i ->
                val image = tokens[i] as? Element ?: return@filter false
                (textOnLine(i, -1) || textOnLine(i, +1)) && isGlyphSized(image, chapterHref)
            }
            .mapTo(mutableSetOf()) { tokens[it] as Element }
    }

    private fun isGlyphSized(image: Element, chapterHref: String): Boolean {
        val declared = listOfNotNull(image.attr("width").toIntOrNull(), image.attr("height").toIntOrNull()).maxOrNull()
        val side = declared ?: image.attr("src").takeIf { it.isNotBlank() }
            ?.let { imageSizeSource.get()?.invoke(resolveHref(chapterHref, it)) }
            ?.let { maxOf(it.width, it.height) }
        return side != null && side <= MAX_INLINE_IMAGE_PX
    }

    /**
     * Extrait le [StyledText] d'un sous-arbre DOM.
     *
     * Parcourt récursivement les nœuds enfants, accumule le texte brut et
     * les spans bruts, puis normalise (split aux frontières → bitmask).
     */
    fun extractRichText(node: Node, blockScale: Float = (node as? Element ?: node.parent() as? Element)?.let(::computedScale) ?: 1f): StyledText =
        extractRichTextFromNodes(listOf(node), blockScale)

    /**
     * Comme [extractRichText], mais accumule le texte et les spans de
     * PLUSIEURS nœuds frères dans un même [StyledText] continu — utilisé
     * par [extractBlocksFromChildren] pour regrouper du texte inline
     * consécutif (texte nu, `<b>`/`<i>`/…) en un seul paragraphe implicite,
     * exactement comme si ces nœuds étaient les enfants d'un `<p>` commun.
     */
    private fun extractRichTextFromNodes(nodes: List<Node>, blockScale: Float): StyledText {
        val rawSpans = mutableListOf<RawSpan>()
        val textBuilder = StringBuilder()

        val inherited = nodes.firstOrNull()?.let { inheritedContextOf(it) } ?: InlineContext.ROOT
        for (node in nodes) {
            collectInlineContent(node, inherited, blockScale, textBuilder, rawSpans) {}
        }

        trimTrailingWhitespace(textBuilder, rawSpans)
        val plainText = textBuilder.toString()
        if (plainText.isEmpty()) return StyledText.plain("")

        // Normalisation : split aux frontières → segments atomiques
        val normalized = normalizeSpans(plainText, rawSpans)
        return StyledText(plainText, normalized)
    }

    /**
     * Span brut collecté pendant le parcours DOM, avant normalisation.
     */
    private data class RawSpan(
        val styles: SpanStyles,
        val start: Int,
        val end: Int,
        val href: String? = null,
        val sizeEm: Float = 1f,
        val fontFamily: String? = null,
        val color: Int? = null,
    )

    /**
     * Ce qu'un nœud hérite pendant l'extraction : styles, lien, taille de police absolue
     * ([computedScale], texte courant du navigateur = 1), police intégrée au livre et couleur.
     */
    private data class InlineContext(
        val styles: SpanStyles,
        val href: String?,
        val scale: Float,
        val fontFamily: String? = null,
        val color: Int? = null,
    ) {
        companion object {
            val ROOT = InlineContext(SpanStyles.NONE, null, 1f)
        }
    }

    /** Police intégrée que [element] demande à son contenu, ou celle qu'il hérite ([inherited]). */
    private fun fontFamilyOf(element: Element, inherited: String?): String? = when (val family = element.attr(FONT_FAMILY_ATTRIBUTE)) {
        "" -> inherited
        NO_EMBEDDED_FONT -> null
        else -> family
    }

    /** Couleur que [element] donne à son contenu, ou celle qu'il hérite ([inherited]). */
    private fun colorOf(element: Element, inherited: Int?): Int? = when (val color = element.attr(COLOR_ATTRIBUTE)) {
        "" -> inherited
        NO_COLOR -> null
        else -> color.toIntOrNull(16) ?: inherited
    }

    /**
     * Couleur sans teinte : celle du texte courant que le livre a choisie pour son propre fond
     * (noir, gris, brun très sombre). Le thème du lecteur la remplace par la sienne.
     */
    private fun isNeutral(color: Int): Boolean {
        val r = color shr 16 and 0xFF
        val g = color shr 8 and 0xFF
        val b = color and 0xFF
        return maxOf(r, g, b) - minOf(r, g, b) < MIN_COLOR_CHROMA
    }

    /**
     * Parcourt récursivement le DOM en ordre de document et accumule le
     * texte + les spans bruts, en signalant chaque image inline via
     * [onImage] (sans descendre dans celle-ci). Base commune de
     * [extractRichTextFromNodes] (callback no-op) et de [extractInlineBlocks]
     * (callback qui émet un [BookBlock.ImageBlock]).
     */
    private fun collectInlineContent(
        node: Node,
        inherited: InlineContext,
        blockScale: Float,
        textBuilder: StringBuilder,
        rawSpans: MutableList<RawSpan>,
        onImage: (Element) -> Unit,
    ) {
        when (node) {
            is TextNode -> {
                val preserve = node.isInsidePre()
                val wrapped = node.wholeText.softWrapsToSpaces(preserve = preserve)
                // Espaces regroupées comme le fait le HTML : un XHTML indenté ne produit plus
                // de suites d'espaces visibles (audit UX D14). `<pre>` garde les siennes.
                val text = if (preserve) wrapped else wrapped.collapseSpaces(after = textBuilder.lastOrNull())
                if (text.isNotEmpty()) {
                    val start = textBuilder.length
                    textBuilder.append(text)
                    val size = relativeSize(inherited.scale, blockScale)
                    if (!inherited.styles.isEmpty() || inherited.href != null || size != 1f || inherited.fontFamily != null || inherited.color != null) {
                        rawSpans.add(
                            RawSpan(
                                styles = inherited.styles,
                                start = start,
                                end = start + text.length,
                                href = inherited.href,
                                sizeEm = size,
                                fontFamily = inherited.fontFamily,
                                color = inherited.color,
                            ),
                        )
                    }
                }
            }
            is Element -> {
                val tagName = node.normalName()
                when (tagName) {
                    // Image inline : signaler et ne pas descendre dedans
                    // (aucun texte à en extraire).
                    "img", "svg" -> {
                        onImage(node)
                        return
                    }
                    // Éléments à ignorer entièrement
                    "script", "style", "head", "meta", "link" -> return
                }
                if (tagName.substringAfter(':') == "math") {
                    collectMath(node, inherited, blockScale, textBuilder, rawSpans)
                    return
                }
                // <br> → saut de ligne : vers, adresses et dialogues en ligne ne sont
                // plus fondus en un paragraphe (audit UX D12). Un caractère comme
                // avant (l'espace) : aucun offset ne se décale.
                if (tagName == "br") {
                    textBuilder.append('\n')
                    return
                }
                val context = InlineContext(
                    styles = cssStyles(node, inherited.styles + tagStyles(tagName)),
                    href = if (tagName == "a") node.attr("href").takeIf { it.isNotBlank() } ?: inherited.href else inherited.href,
                    scale = scaleOf(node, inherited.scale),
                    fontFamily = fontFamilyOf(node, inherited.fontFamily),
                    color = colorOf(node, inherited.color),
                )
                for (child in node.childNodes()) {
                    collectInlineContent(child, context, blockScale, textBuilder, rawSpans, onImage)
                }
            }
        }
    }

    /**
     * Formule MathML écrite en ligne, comme la lit un lecteur d'écran : exposants et indices en
     * styles, fraction en « a/b » (parenthèses autour d'un terme composé), racine en « √ ». Le
     * texte reste lisible par la narration. Une formule sans contenu rend son `alttext`.
     */
    private fun collectMath(
        math: Element,
        inherited: InlineContext,
        blockScale: Float,
        textBuilder: StringBuilder,
        rawSpans: MutableList<RawSpan>,
    ) {
        val context = InlineContext(
            cssStyles(math, inherited.styles),
            inherited.href,
            scaleOf(math, inherited.scale),
            fontFamilyOf(math, inherited.fontFamily),
            colorOf(math, inherited.color),
        )
        fun emit(text: String, extra: SpanStyles) {
            var value = text
            if (value.startsWith(' ') && (textBuilder.isEmpty() || textBuilder.last() == ' ' || textBuilder.last() == '\n')) {
                value = value.trimStart(' ')
            }
            if (value.isEmpty()) return
            val start = textBuilder.length
            textBuilder.append(value)
            val styles = context.styles + extra
            val size = relativeSize(context.scale, blockScale)
            if (!styles.isEmpty() || context.href != null || size != 1f || context.fontFamily != null || context.color != null) {
                rawSpans.add(RawSpan(styles, start, start + value.length, context.href, size, context.fontFamily, context.color))
            }
        }
        fun local(element: Element) = element.normalName().substringAfter(':')
        fun isCompound(node: Element): Boolean {
            val name = local(node)
            if (name in MATH_TOKENS) return false
            val parts = node.children().filter { local(it) !in MATH_IGNORED }
            return parts.size > 1 || parts.singleOrNull()?.let(::isCompound) == true
        }

        fun walk(node: Node, extra: SpanStyles) {
            if (node is TextNode) {
                node.text().trim().takeIf { it.isNotEmpty() }?.let { emit(it, extra) }
                return
            }
            val element = node as? Element ?: return
            val children = element.children().filter { local(it) !in MATH_IGNORED }
            fun grouped(child: Element?, style: SpanStyles = extra) {
                if (child == null) return
                if (isCompound(child)) {
                    emit("(", style)
                    walk(child, style)
                    emit(")", style)
                } else {
                    walk(child, style)
                }
            }
            when (local(element)) {
                "mi", "mn", "ms" -> emit(element.text().trim(), extra)
                "mtext" -> emit(element.text(), extra)
                "mo" -> {
                    val operator = element.text().trim()
                    emit(if (operator in SPACED_OPERATORS) " $operator " else operator, extra)
                }
                "mspace" -> emit(" ", extra)
                "msup" -> {
                    walk(children.getOrNull(0) ?: return, extra)
                    grouped(children.getOrNull(1), extra + SpanStyles.SUPERSCRIPT)
                }
                "msub" -> {
                    walk(children.getOrNull(0) ?: return, extra)
                    grouped(children.getOrNull(1), extra + SpanStyles.SUBSCRIPT)
                }
                "msubsup", "munderover" -> {
                    walk(children.getOrNull(0) ?: return, extra)
                    grouped(children.getOrNull(1), extra + SpanStyles.SUBSCRIPT)
                    grouped(children.getOrNull(2), extra + SpanStyles.SUPERSCRIPT)
                }
                "munder" -> {
                    walk(children.getOrNull(0) ?: return, extra)
                    grouped(children.getOrNull(1), extra + SpanStyles.SUBSCRIPT)
                }
                "mover" -> {
                    walk(children.getOrNull(0) ?: return, extra)
                    grouped(children.getOrNull(1), extra + SpanStyles.SUPERSCRIPT)
                }
                "mfrac" -> {
                    grouped(children.getOrNull(0))
                    emit("/", extra)
                    grouped(children.getOrNull(1))
                }
                "msqrt" -> {
                    emit("\u221A", extra)
                    if (children.size == 1 && !isCompound(children[0])) {
                        walk(children[0], extra)
                    } else {
                        emit("(", extra)
                        children.forEach { walk(it, extra) }
                        emit(")", extra)
                    }
                }
                "mroot" -> {
                    grouped(children.getOrNull(1), extra + SpanStyles.SUPERSCRIPT)
                    emit("\u221A", extra)
                    grouped(children.getOrNull(0))
                }
                "mfenced" -> {
                    val separators = element.attr("separators").ifEmpty { "," }.filterNot { it.isWhitespace() }
                    emit(element.attr("open").ifEmpty { "(" }, extra)
                    children.forEachIndexed { index, child ->
                        if (index > 0) emit(separators.getOrElse(index - 1) { separators.lastOrNull() ?: ',' }.toString() + " ", extra)
                        walk(child, extra)
                    }
                    emit(element.attr("close").ifEmpty { ")" }, extra)
                }
                "mtable" -> children.forEachIndexed { rowIndex, row ->
                    if (rowIndex > 0) emit("; ", extra)
                    row.children().forEachIndexed { cellIndex, cell ->
                        if (cellIndex > 0) emit(", ", extra)
                        walk(cell, extra)
                    }
                }
                "semantics" -> children.firstOrNull()?.let { walk(it, extra) }
                "mphantom" -> Unit
                else -> element.childNodes().forEach { walk(it, extra) }
            }
        }

        val before = textBuilder.length
        walk(math, SpanStyles.NONE)
        if (textBuilder.length == before) {
            math.attr("alttext").trim().takeIf { it.isNotEmpty() }?.let { emit(it, SpanStyles.NONE) }
        }
    }

    /** Styles qu'une balise donne à son contenu. */
    private fun tagStyles(tagName: String): SpanStyles = when (tagName) {
        "b", "strong" -> SpanStyles.STRONG
        "i", "em" -> SpanStyles.EMPHASIS
        "u", "ins" -> SpanStyles.INSERTED
        "s", "del", "strike" -> SpanStyles.DELETED
        "sup" -> SpanStyles.SUPERSCRIPT
        "sub" -> SpanStyles.SUBSCRIPT
        "a" -> SpanStyles.REFERENCE
        "code", "pre", "kbd", "samp", "tt" -> SpanStyles.MONOSPACE
        "th" -> SpanStyles.STRONG
        else -> SpanStyles.NONE
    }

    /** [styles] corrigés de ce que le CSS déclare sur [element] : ajout, ou retrait (`normal`). */
    private fun cssStyles(element: Element, styles: SpanStyles): SpanStyles {
        var result = styles
        fun apply(attribute: String, style: SpanStyles) {
            when (element.attr(attribute)) {
                "true" -> result += style
                "false" -> result -= style
            }
        }
        apply(ITALIC_ATTRIBUTE, SpanStyles.EMPHASIS)
        apply(BOLD_ATTRIBUTE, SpanStyles.STRONG)
        apply(SMALL_CAPS_ATTRIBUTE, SpanStyles.SMALL_CAPS)
        apply(MONOSPACE_ATTRIBUTE, SpanStyles.MONOSPACE)
        when (element.attr(RAISED_ATTRIBUTE)) {
            "true" -> result = result - SpanStyles.SUBSCRIPT + SpanStyles.SUPERSCRIPT
            "false" -> result = result - SpanStyles.SUPERSCRIPT + SpanStyles.SUBSCRIPT
        }
        val transform = when (element.attr(TRANSFORM_ATTRIBUTE)) {
            CssTextTransform.UPPERCASE.name -> SpanStyles.UPPERCASE
            CssTextTransform.LOWERCASE.name -> SpanStyles.LOWERCASE
            CssTextTransform.CAPITALIZE.name -> SpanStyles.CAPITALIZE
            CssTextTransform.NONE.name -> SpanStyles.NONE
            else -> null
        }
        if (transform != null) result = result - SpanStyles.CASE_TRANSFORMS + transform
        return result
    }

    /**
     * Ce que [node] hérite de ses ancêtres, balises et CSS, jusqu'au corps : l'extraction d'un
     * bloc part de lui, pas de la racine.
     */
    private fun inheritedContextOf(node: Node): InlineContext {
        // Le corps n'est pas un ancêtre parcouru : sa police, la plus souvent posée, est lue à part.
        val root = node.ownerDocument()?.body()?.let { InlineContext.ROOT.copy(fontFamily = fontFamilyOf(it, null), color = colorOf(it, null)) }
            ?: InlineContext.ROOT
        return ancestorsFromTop(node.parent()).fold(root) { context, ancestor ->
            val href = ancestor.takeIf { it.normalName() == "a" }?.attr("href")?.takeIf { it.isNotBlank() } ?: context.href
            val styles = cssStyles(ancestor, context.styles + tagStyles(ancestor.normalName()))
            InlineContext(
                styles = if (href == null) styles - SpanStyles.REFERENCE else styles,
                href = href,
                scale = scaleOf(ancestor, context.scale),
                fontFamily = fontFamilyOf(ancestor, context.fontFamily),
                color = colorOf(ancestor, context.color),
            )
        }
    }

    /** [element] et ses ancêtres sous le corps, du plus haut au plus proche ; vide pour le corps. */
    private fun ancestorsFromTop(element: Node?): List<Element> =
        generateSequence(element) { it.parent() }
            .filterIsInstance<Element>()
            .takeWhile { it.normalName() != "body" && it.normalName() != "html" && it.normalName() != "#root" }
            .toList()
            .asReversed()

    /** Taille de police absolue de [element] : produit des tailles relatives depuis la dernière absolue. */
    private fun computedScale(element: Element): Float =
        ancestorsFromTop(element).fold(1f) { scale, e -> scaleOf(e, scale) }

    /** Taille de [element] dans un parent de taille [parentScale] : son CSS, ou `<small>` et `<big>`. */
    private fun scaleOf(element: Element, parentScale: Float): Float {
        val declared = element.attr(FONT_SIZE_ATTRIBUTE)
        if (declared.length > 1) {
            val value = declared.substring(1).toFloatOrNull() ?: return parentScale
            return if (declared[0] == 'r') parentScale * value else value
        }
        return when (element.normalName()) {
            "small" -> parentScale * SMALLER
            "big" -> parentScale * LARGER
            else -> parentScale
        }
    }

    /**
     * Taille d'un passage dans son bloc, arrondie au centième. Bornée à celle du bloc : l'interligne
     * est fixé par le réglage du lecteur, un passage plus grand mordrait sur la ligne voisine.
     */
    private fun relativeSize(scale: Float, blockScale: Float): Float {
        if (blockScale <= 0f) return 1f
        return round2((scale / blockScale).coerceIn(MIN_INLINE_SIZE, 1f))
    }

    /**
     * Tailles des paragraphes rapportées au texte courant du chapitre, la taille qui porte le plus
     * de texte : elle reste celle que règle le lecteur, et seuls les écarts du livre subsistent
     * (notes, épigraphes, titres en paragraphe). Bornées pour rester lisibles sur un téléphone.
     */
    private fun normalizeFontScales(blocks: List<BookBlock>): List<BookBlock> {
        val paragraphs = blocks.filterIsInstance<BookBlock.ParagraphBlock>()
        if (paragraphs.isEmpty()) return blocks
        val body = paragraphs.groupBy { round2(it.fontScale) }
            .maxBy { (_, group) -> group.sumOf { it.richText.plainText.length } }.key
        if (body <= 0f) return blocks
        return blocks.map { block ->
            if (block !is BookBlock.ParagraphBlock) return@map block
            // Arrondie comme la clé du texte courant : celui-ci revient exactement à 1.
            val scale = round2((round2(block.fontScale) / body).coerceIn(MIN_BLOCK_SCALE, MAX_BLOCK_SCALE))
            if (scale == block.fontScale) block else block.copy(fontScale = scale)
        }
    }

    private fun round2(value: Float): Float = Math.round(value * 100f) / 100f

    private fun round3(value: Float): Float = Math.round(value * 1000f) / 1000f

    /**
     * Normalise les spans bruts en spans non-chevauchants avec bitmask.
     *
     * ## Algorithme (split aux frontières) :
     *
     * 1. Collecter tous les points de transition (start/end de chaque span brut)
     * 2. Trier les points de transition
     * 3. Pour chaque segment [transition[i], transition[i+1]) :
     *    - Calculer le masque = OR de tous les RawSpan couvrant ce segment
     *    - Si masque != NONE, émettre Span(masque, segment)
     *
     * ## Exemple :
     * `<b>bold <i>bold-italic</i></b>`
     * → RawSpan(STRONG, 0, 5), RawSpan(STRONG|EMPHASIS, 5, 15)
     * → Span(STRONG, 0, 5), Span(STRONG|EMPHASIS, 5, 15)
     */
    private fun normalizeSpans(plainText: String, rawSpans: List<RawSpan>): List<Span> {
        if (rawSpans.isEmpty()) return emptyList()

        // 1. Collecter tous les points de transition
        val transitions = sortedSetOf<Int>()
        for (span in rawSpans) {
            transitions.add(span.start)
            transitions.add(span.end)
        }

        if (transitions.size < 2) return emptyList()

        // 2. Pour chaque segment, calculer le masque de styles actif
        val transitionList = transitions.toList()
        val result = mutableListOf<Span>()

        for (i in 0 until transitionList.size - 1) {
            val segStart = transitionList[i]
            val segEnd = transitionList[i + 1]

            // OR de tous les RawSpan qui couvrent ce segment
            var mask = SpanStyles.NONE
            var href: String? = null
            var size = 1f
            var family: String? = null
            var color: Int? = null
            for (raw in rawSpans) {
                if (raw.start <= segStart && raw.end >= segEnd) {
                    mask = mask + raw.styles
                    if (raw.href != null) href = raw.href
                    if (raw.sizeEm != 1f) size = raw.sizeEm
                    if (raw.fontFamily != null) family = raw.fontFamily
                    if (raw.color != null) color = raw.color
                }
            }

            if (!mask.isEmpty() || size != 1f || family != null || color != null) {
                result.add(
                    Span(
                        styles = mask,
                        start = segStart,
                        end = segEnd,
                        href = href,
                        sizeEm = size,
                        fontFamily = family,
                        color = color,
                    ),
                )
            }
        }

        // 3. Fusionner les spans adjacents de même style (optionnel mais
        //    réduit le nombre de spans pour le rendu)
        return mergeAdjacentSpans(result)
    }

    /**
     * Fusionne les spans adjacents qui ont exactement le même style.
     */
    private fun mergeAdjacentSpans(spans: List<Span>): List<Span> {
        if (spans.isEmpty()) return spans

        val merged = mutableListOf<Span>()
        var current = spans[0]

        for (i in 1 until spans.size) {
            val next = spans[i]
            if (current.styles == next.styles &&
                current.href == next.href &&
                current.sizeEm == next.sizeEm &&
                current.fontFamily == next.fontFamily &&
                current.color == next.color &&
                current.end == next.start
            ) {
                // Fusionner
                current = current.copy(end = next.end)
            } else {
                merged.add(current)
                current = next
            }
        }
        merged.add(current)
        return merged
    }

    /**
     * Tokenise les phrases à partir des blocs extraits.
     *
     * Concatène le [StyledText.plainText] de tous les blocs de texte (séparés
     * par [BLOCK_SEPARATOR], comme [extractBlocks] réserve l'espace
     * correspondant dans les `globalOffsetRange`), applique le
     * [SentenceSplitter] dans [language], puis assigne à chaque [Sentence] son
     * [Sentence.blockIndex] par recherche dichotomique sur les
     * [BookBlock.globalOffsetRange].
     *
     * [Sentence.blockIndex] doit être l'index du bloc dans la liste
     * COMPLÈTE [blocks] (celle que `ReaderScreen` affiche telle quelle dans
     * son `LazyColumn`, images/séparateurs compris) — jamais l'index dans
     * la sous-liste filtrée des blocs de texte, qui ne correspond à rien
     * côté rendu dès qu'un chapitre contient une image ou un `<hr>`.
     */
    private fun tokenizeSentences(blocks: List<BookBlock>, language: ContentLanguage): List<Sentence> {
        val textBlocks = blocks.withIndex().filter { it.value.globalOffsetRange != null }
        if (textBlocks.isEmpty()) return emptyList()

        val fullText = buildString {
            textBlocks.forEachIndexed { position, (_, block) ->
                if (position > 0) append(BLOCK_SEPARATOR)
                when (block) {
                    is BookBlock.ParagraphBlock -> append(block.richText.plainText)
                    is BookBlock.HeadingBlock -> append(block.richText.plainText)
                    else -> {}
                }
            }
        }

        if (fullText.isBlank()) return emptyList()

        val rawSentences = SentenceSplitter.split(fullText, language)
        return rawSentences.mapIndexed { index, (text, startOffset, endOffset) ->
            // Trouver le bloc contenant cet offset par recherche dichotomique
            val blockIdx = findBlockIndex(textBlocks, startOffset)
            Sentence(
                index = index,
                text = text,
                startOffset = startOffset,
                endOffset = endOffset,
                blockIndex = blockIdx,
            )
        }
    }

    /**
     * Trouve l'index du bloc contenant [charOffset] par recherche
     * dichotomique sur les [BookBlock.globalOffsetRange].
     *
     * @return L'index ORIGINAL du bloc dans la liste complète des blocs du
     *   chapitre (pas dans [textBlocks]), ou -1 si non trouvé.
     */
    private fun findBlockIndex(textBlocks: List<IndexedValue<BookBlock>>, charOffset: Int): Int {
        var low = 0
        var high = textBlocks.size - 1
        while (low <= high) {
            val mid = (low + high) / 2
            val range = textBlocks[mid].value.globalOffsetRange!! // filtré en amont : jamais null ici
            when {
                charOffset < range.first -> high = mid - 1
                charOffset > range.last -> low = mid + 1
                else -> return textBlocks[mid].index // charOffset est dans ce bloc
            }
        }
        return -1
    }

    /**
     * Un saut de ligne dans le SOURCE HTML n'est qu'une espace (règle de
     * collapse du HTML) : seul `<br>` ou un nouveau bloc coupe une ligne.
     * Conservé tel quel, il produit deux défauts : Compose l'affiche en saut
     * de ligne dur, et le `BreakIterator` ICU d'Android coupe la phrase après
     * un `\n` (UAX#29, SB4) — la phrase est alors lue en plusieurs morceaux,
     * avec une pause audible à chaque retour à la ligne du source.
     *
     * Remplacement **un caractère pour un caractère** : la longueur du texte
     * ne change pas, donc aucun offset (`Locator`, annotations, signets déjà
     * enregistrés — K3) ne se décale. `<pre>` garde ses sauts de ligne.
     */
    private fun String.softWrapsToSpaces(preserve: Boolean): String {
        if (preserve || none { it == '\n' || it == '\r' || it == '\t' || it == '\u000C' }) return this
        val chars = toCharArray()
        for (i in chars.indices) {
            if (chars[i] == '\n' || chars[i] == '\r' || chars[i] == '\t' || chars[i] == '\u000C') chars[i] = ' '
        }
        return String(chars)
    }

    /**
     * Regroupe les suites d'espaces en une seule, et retire celle qui suit déjà une
     * espace ou un saut de ligne (ou ouvre le bloc), comme le HTML. Les espaces
     * insécables ne sont pas touchées.
     */
    private fun String.collapseSpaces(after: Char?): String {
        val out = StringBuilder(length)
        var previous = after
        for (c in this) {
            if (c == ' ' && (previous == null || previous == ' ' || previous == '\n')) continue
            out.append(c)
            previous = c
        }
        return out.toString()
    }

    /** Retire les blancs de fin d'un bloc et recale les spans sur le texte raccourci. */
    private fun trimTrailingWhitespace(textBuilder: StringBuilder, rawSpans: MutableList<RawSpan>) {
        while (textBuilder.isNotEmpty() && (textBuilder.last() == ' ' || textBuilder.last() == '\n')) {
            textBuilder.setLength(textBuilder.length - 1)
        }
        val length = textBuilder.length
        val clipped = rawSpans.mapNotNull { if (it.start >= length) null else it.copy(end = minOf(it.end, length)) }
        rawSpans.clear()
        rawSpans.addAll(clipped)
    }

    private fun TextNode.isInsidePre(): Boolean {
        var ancestor: Node? = parent()
        while (ancestor != null) {
            if (ancestor is Element && ancestor.normalName() == "pre") return true
            ancestor = ancestor.parent()
        }
        return false
    }

    private companion object {
        /** Séparateur inséré entre deux blocs de texte consécutifs (offsets ET tokenisation). */
        const val BLOCK_SEPARATOR = "\n"

        private val TABLE_CELL_TAGS = setOf("td", "th")

        /** Espace cadratin entre deux cellules d'une rangée : un écart net, lu comme un blanc. */
        private const val TABLE_CELL_SEPARATOR = '\u2003'

        /** Côté au-delà duquel une image entourée de texte reste une illustration. */
        private const val MAX_INLINE_IMAGE_PX = 96
        private val TEXT_TOKEN = Any()
        private val LINE_BREAK_TOKEN = Any()

        /**
         * Éléments de niveau bloc déclenchant la récursion d'un conteneur
         * (`<div>`, `<section>`, …). `<img>`/`<svg>` en sont exclus
         * volontairement : un conteneur qui ne contient que du texte et des
         * images inline est traité par [extractInlineBlocks], pas découpé en
         * blocs (cela préserverait mal les spans d'un flux inline).
         */
        val BLOCK_LEVEL_TAGS = setOf(
            "p", "h1", "h2", "h3", "h4", "h5", "h6",
            "div", "section", "article", "main", "header", "footer", "nav", "aside",
            "blockquote", "ul", "ol", "li", "table", "figure", "figcaption", "hr",
            "pre", "address", "details", "summary", "dl", "dt", "dd", "fieldset",
            "form", "center",
            "tbody", "thead", "tfoot", "tr", "td", "th",
        )

        /** Cf. [isStandaloneBlockNode] — exclues de [BLOCK_LEVEL_TAGS] mais jamais fondues dans du texte inline. */
        val STANDALONE_IMAGE_TAGS = setOf("img", "svg")

        /** Balises en ligne qui entourent des blocs quand un livre s'écarte du HTML strict. */
        private val INLINE_WRAPPER_TAGS = setOf(
            "a", "abbr", "b", "big", "cite", "del", "em", "font", "i", "ins", "mark", "q", "s", "small",
            "span", "strike", "strong", "tt", "u",
        )
        private const val NOTE_PARAGRAPHS = "p, li, dt, dd, td, th, h1, h2, h3, h4, h5, h6, blockquote, aside"
        private val NOTE_HOLDERS = setOf("li", "aside", "dd", "td", "th", "tr", "blockquote")

        private const val MAX_ANCHORS = 5000

        /** Attributs posés par [applyStyles] : italique, gras déclarés par le CSS (`true`, ou `false` pour `normal`). */
        private const val ITALIC_ATTRIBUTE = "data-inktone-italic"
        private const val BOLD_ATTRIBUTE = "data-inktone-bold"
        private const val RAISED_ATTRIBUTE = "data-inktone-raised"
        private const val SMALL_CAPS_ATTRIBUTE = "data-inktone-small-caps"
        private const val MONOSPACE_ATTRIBUTE = "data-inktone-monospace"

        /** Attribut posé par [applyStyles] : taille déclarée, `r` relative au parent ou `a` absolue, suivie de sa valeur. */
        private const val FONT_SIZE_ATTRIBUTE = "data-inktone-font-size"

        /** `smaller` et `larger` des navigateurs, aussi pour `<small>` et `<big>`. */
        const val SMALLER = 0.83f
        const val LARGER = 1.2f

        /** Bornes d'un paragraphe rapporté au texte courant, et d'un passage rapporté à son paragraphe. */
        private const val MIN_BLOCK_SCALE = 0.6f
        private const val MAX_BLOCK_SCALE = 2f
        private const val MIN_INLINE_SIZE = 0.5f

        /** Attribut posé par [applyStyles] : le nom d'un [CssTextTransform]. */
        private const val TRANSFORM_ATTRIBUTE = "data-inktone-text-transform"

        /** Attribut posé par [applyStyles] : le nom d'un [BlockAlignment]. */
        private const val ALIGN_ATTRIBUTE = "data-inktone-align"

        /** Attribut posé par [applyStyles] : retrait de première ligne en em. */
        private const val INDENT_ATTRIBUTE = "data-inktone-indent"

        /** Attribut posé par [applyStyles] : le nom d'un [ListMarkerStyle], ou [LIST_STYLE_NONE]. */
        private const val LIST_STYLE_ATTRIBUTE = "data-inktone-list-style"
        private const val LIST_STYLE_NONE = "NONE"

        /** Attribut posé par [numberListItems] : rang d'un élément de liste numérotée. */
        private const val ORDINAL_ATTRIBUTE = "data-inktone-ordinal"

        /**
         * Marge par défaut d'une liste, d'une définition ou d'une citation, en em : moins que les
         * 40 px d'un navigateur, trop pour un téléphone, mais la place d'un numéro à deux chiffres.
         */
        private const val LIST_INDENT_EM = 2f

        /** Retrait minimal d'un élément de liste marqué, sans quoi sa marque sortirait de la page. */
        private const val MIN_MARKER_GUTTER_EM = 1.5f

        /** Jetons MathML : un terme simple, jamais mis entre parenthèses. */
        private val MATH_TOKENS = setOf("mi", "mn", "mo", "mtext", "ms", "mspace")

        /** Annotations d'une formule (LaTeX, contenu sémantique) : jamais lues avec elle. */
        private val MATH_IGNORED = setOf("annotation", "annotation-xml", "none", "mprescripts")

        /** Opérateurs entourés d'espaces, comme les écrit la typographie et les lit la narration. */
        private val SPACED_OPERATORS = setOf(
            "=", "+", "-", "\u2212", "\u00D7", "\u00F7", "<", ">", "\u2264", "\u2265", "\u2260",
            "\u00B1", "\u2192", "\u21D2", "\u21D4", "\u2248", "\u2261", "\u2208", "\u2209", "\u2282", "\u222A", "\u2229",
        )

        /** Fusion de colonnes la plus large retenue : au-delà, l'attribut `colspan` est aberrant. */
        private const val MAX_COLUMN_SPAN = 50

        /** Retrait de début ou de fin le plus grand : au-delà, la ligne d'un téléphone n'a plus de place. */
        private const val MAX_SIDE_INDENT_EM = 6f
        private const val MAX_SIDE_INDENT_FRACTION = 0.5f

        /** Attributs posés par [applyStyles] : marge et marge intérieure de début, en em. */
        private const val MARGIN_LEFT_ATTRIBUTE = "data-inktone-margin-left"
        private const val MARGIN_RIGHT_ATTRIBUTE = "data-inktone-margin-right"
        private const val MARGIN_INLINE_START_ATTRIBUTE = "data-inktone-margin-inline-start"
        private const val PADDING_LEFT_ATTRIBUTE = "data-inktone-padding-left"
        private const val PADDING_RIGHT_ATTRIBUTE = "data-inktone-padding-right"
        private const val PADDING_INLINE_START_ATTRIBUTE = "data-inktone-padding-inline-start"

        /**
         * Attribut posé par [applyStyles] : la police intégrée que `font-family` choisit, ou
         * [NO_EMBEDDED_FONT] quand elle n'en nomme aucune (celle du lecteur reprend alors).
         */
        private const val FONT_FAMILY_ATTRIBUTE = "data-inktone-font-family"

        /** Couleur du contenu en hexadécimal, ou [NO_COLOR] pour celle du thème. */
        private const val COLOR_ATTRIBUTE = "data-inktone-color"
        private const val NO_COLOR = "none"

        /** Écart minimal entre canaux d'une couleur qui a une teinte, sur 255. */
        private const val MIN_COLOR_CHROMA = 40
        private const val NO_EMBEDDED_FONT = "-"

        /** Attributs posés par [applyStyles] : marges et marges intérieures du haut et du bas, en [CssLength.encode]. */
        private const val MARGIN_TOP_ATTRIBUTE = "data-inktone-margin-top"
        private const val MARGIN_BOTTOM_ATTRIBUTE = "data-inktone-margin-bottom"
        private const val PADDING_TOP_ATTRIBUTE = "data-inktone-padding-top"
        private const val PADDING_BOTTOM_ATTRIBUTE = "data-inktone-padding-bottom"

        /** Taille d'un titre `h1` à `h6` chez un navigateur, en em du texte courant. */
        private val UA_HEADING_SIZES = floatArrayOf(2f, 1.5f, 1.17f, 1f, 0.83f, 0.67f)

        /** Marges du haut et du bas d'un titre `h1` à `h6` chez un navigateur, en em du titre. */
        private val UA_HEADING_MARGINS = floatArrayOf(0.67f, 0.83f, 1f, 1.33f, 1.67f, 2.33f)

        /** Éléments qu'un navigateur sépare d'une ligne vide (1 em) quand le CSS n'en dit rien. */
        private val DEFAULT_VERTICAL_MARGIN_TAGS = setOf("p", "blockquote", "pre", "figure")

        /** Attribut posé par [applyStyles] : `direction` du CSS, nom d'un [BlockDirection]. */
        private const val DIRECTION_ATTRIBUTE = "data-inktone-direction"

        /** Conteneurs dont les enfants deviennent des blocs distincts : ils lisent leur centrage eux-mêmes. */
        private val STRUCTURAL_TAGS = setOf("ul", "ol", "dl", "table", "thead", "tbody", "tfoot", "tr")

        /** Quelques feuilles par livre suffisent : au-delà, c'est qu'on a changé de livre. */
        private const val MAX_CACHED_STYLE_SHEETS = 16
    }
}

/** Taille en pixels d'une image de la publication. */
data class ImageSize(val width: Int, val height: Int)

/** Sommes possibles d'une longueur de [a] et d'une de [b], sans celles qu'une autre dépasse partout. */
private fun sums(a: List<CssLength>, b: List<CssLength>): List<CssLength> {
    // Arrondies comme les marges notées : une somme flottante ne doit pas sembler différer d'une marge égale.
    val all = a.flatMap { x -> b.map { y -> (x + y).let { CssLength(Math.round(it.em * 100f) / 100f, Math.round(it.fraction * 1000f) / 1000f) } } }
    return all.filter { candidate -> all.none { it != candidate && it.em >= candidate.em && it.fraction >= candidate.fraction } }
        .distinct()
        .sortedWith(compareBy({ it.em }, { it.fraction }))
}
