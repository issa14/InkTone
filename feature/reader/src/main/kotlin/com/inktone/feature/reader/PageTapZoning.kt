package com.inktone.feature.reader

import com.inktone.domain.model.PageTapZones

/**
 * Tour de page voulu par un appui en ([x], [y]) sur une page de [width] × [height] : +1 suivante,
 * -1 précédente, `null` quand l'appui revient au menu. Dans un livre de droite à gauche
 * ([rightToLeft]), les zones sont en miroir : la page suivante est à gauche.
 */
internal fun pageTurnDeltaAtTap(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    zones: PageTapZones = PageTapZones.EDGES,
    rightToLeft: Boolean = false,
): Int? {
    if (width <= 0f || x < 0f || x > width) return null
    val fromStart = if (rightToLeft) width - x else x
    return when (zones) {
        PageTapZones.EDGES -> edgeDelta(fromStart, width, EDGE_TAP_FRACTION)
        PageTapZones.WIDE_EDGES -> edgeDelta(fromStart, width, WIDE_EDGE_TAP_FRACTION)
        PageTapZones.ONE_HANDED -> when {
            // Le menu n'a plus de centre où s'ouvrir : il prend le haut de la page.
            height > 0f && y in 0f..(height * ONE_HANDED_MENU_FRACTION) -> null
            fromStart < width * EDGE_TAP_FRACTION -> -1
            else -> 1
        }
    }
}

/**
 * Zones qui tournent la page même sur un surlignage, souvent posé sur des lignes entières. En
 * lecture à une main, seuls les bords tournent la page : un surlignage reste ouvrable.
 */
internal fun PageTapZones.overAnnotation(): PageTapZones =
    if (this == PageTapZones.ONE_HANDED) PageTapZones.EDGES else this

private fun edgeDelta(fromStart: Float, width: Float, fraction: Float): Int? = when {
    fromStart < width * fraction -> -1
    fromStart >= width * (1f - fraction) -> 1
    else -> null
}

private const val EDGE_TAP_FRACTION = 0.20f
private const val WIDE_EDGE_TAP_FRACTION = 1f / 3f

/** Part haute de la page qui ouvre le menu en lecture à une main. */
private const val ONE_HANDED_MENU_FRACTION = 0.15f
