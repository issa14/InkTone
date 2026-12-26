package com.inktone.feature.reader.rendering

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.AnnotatedString.Builder
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.inktone.feature.reader.justifiedBoundingBox

/** Étiquette de l'annotation portant l'adresse d'un lien dans un [AnnotatedString] (audit UX D15). */
internal const val LINK_ANNOTATION_TAG = "href"

/** Adresse du lien posé au caractère [offset] du texte, ou null. */
internal fun AnnotatedString.linkAt(offset: Int): String? =
    getStringAnnotations(LINK_ANNOTATION_TAG, offset, offset).firstOrNull()?.item

/**
 * Lien le plus proche de [position] (coordonnées de [layout]), à [slopX] et [slopY] près de
 * ses glyphes : un appel de note en exposant fait quelques millimètres, plus étroit qu'un doigt.
 */
internal fun AnnotatedString.linkNear(layout: TextLayoutResult, position: Offset, slopX: Float, slopY: Float): String? {
    val laidOut = layout.layoutInput.text.length
    var best: String? = null
    var bestDistance = Float.MAX_VALUE
    for (link in getStringAnnotations(LINK_ANNOTATION_TAG, 0, length)) {
        for (offset in link.start until minOf(link.end, laidOut)) {
            val box = layout.justifiedBoundingBox(offset)
            val dx = maxOf(box.left - position.x, 0f, position.x - box.right)
            val dy = maxOf(box.top - position.y, 0f, position.y - box.bottom)
            if (dx > slopX || dy > slopY) continue
            if (dx + dy < bestDistance) {
                bestDistance = dx + dy
                best = link.item
            }
        }
    }
    return best
}

/** Marge d'appui autour d'un lien : avec un exposant de 12 dp, une cible d'environ 44 dp de large. */
internal val LINK_SLOP_X = 16.dp
internal val LINK_SLOP_Y = 12.dp

/** Couleur des liens du texte, fournie par l'écran du Lecteur selon son thème. */
val LocalLinkColor = staticCompositionLocalOf { Color.Unspecified }

/** Ajoute [text] en l'annotant de l'adresse [href] quand elle existe. */
internal inline fun Builder.appendLinkable(href: String?, block: () -> Unit) {
    if (href == null) {
        block()
        return
    }
    pushStringAnnotation(LINK_ANNOTATION_TAG, href)
    try {
        block()
    } finally {
        pop()
    }
}

/** Texte dont les liens se touchent d'eux-mêmes : pour un texte simple, hors de la page et de ses gestes. */
internal fun AnnotatedString.withClickableLinks(onTap: (String) -> Unit): AnnotatedString {
    val links = getStringAnnotations(LINK_ANNOTATION_TAG, 0, length)
    if (links.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withClickableLinks)
        links.forEach { link -> addLink(LinkAnnotation.Clickable(LINK_ANNOTATION_TAG) { onTap(link.item) }, link.start, link.end) }
    }
}

/** Action d'un tap sur un lien ; fournie par l'écran du Lecteur, sans effet par défaut. */
val LocalLinkTapHandler = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Cible d'un lien : un chapitre du livre, une adresse extérieure, ou rien de résoluble. */
sealed interface LinkTarget {
    /** Un chapitre du livre, et son ancre [fragment] quand le lien en vise une (audit UX D15). */
    data class Chapter(val index: Int, val fragment: String? = null) : LinkTarget
    data class External(val url: String) : LinkTarget

    /** Ressource du livre hors de la liste des chapitres (une note de bas de page hors lecture linéaire). */
    data class Resource(val path: String, val fragment: String) : LinkTarget
    data object None : LinkTarget
}

/**
 * Résout [href] (tel qu'écrit dans le livre) par rapport au chapitre courant. Les adresses
 * `http`, `https` et `mailto` sont extérieures ; les autres sont des chemins relatifs à
 * [currentChapterHref], comparés aux chapitres sans fragment ni encodage pour cent. Le fragment est
 * gardé : le Lecteur l'ouvre à son ancre quand le chapitre la connaît.
 */
fun resolveLinkTarget(href: String, currentChapterHref: String, chapterHrefs: List<String>): LinkTarget {
    val raw = href.trim()
    if (raw.isEmpty()) return LinkTarget.None
    val lower = raw.lowercase()
    if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
        return LinkTarget.External(raw)
    }
    if (raw.contains("://")) return LinkTarget.None
    val fragment = percentDecode(raw.substringAfter('#', "")).takeIf { it.isNotEmpty() }
    // Un fragment seul vise une ancre du chapitre courant.
    if (raw.startsWith("#")) {
        val current = chapterHrefs.indexOfFirst { percentDecode(it).substringBefore('#').trimStart('/') == percentDecode(currentChapterHref).substringBefore('#').trimStart('/') }
        return if (current >= 0 && fragment != null) LinkTarget.Chapter(current, fragment) else LinkTarget.None
    }
    val path = percentDecode(raw.substringBefore('#'))
    val baseDir = percentDecode(currentChapterHref).substringBeforeLast('/', "")
    val combined = if (baseDir.isEmpty() || path.startsWith("/")) path.removePrefix("/") else "$baseDir/$path"
    val resolved = mutableListOf<String>()
    for (segment in combined.split('/')) {
        when (segment) {
            "", "." -> {}
            ".." -> if (resolved.isNotEmpty()) resolved.removeAt(resolved.size - 1)
            else -> resolved.add(segment)
        }
    }
    val target = resolved.joinToString("/")
    val index = chapterHrefs.indexOfFirst { percentDecode(it).substringBefore('#').trimStart('/') == target }
    if (index >= 0) return LinkTarget.Chapter(index, fragment)
    // Hors des chapitres (ex. `footnotes.xml` en `linear="no"`) : une note ciblée par un fragment
    // s'affiche dans une fenêtre, sans changer de chapitre (audit UX D15).
    return if (fragment != null && target.isNotEmpty()) LinkTarget.Resource(target, fragment) else LinkTarget.None
}

private fun percentDecode(value: String): String =
    runCatching { java.net.URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)
