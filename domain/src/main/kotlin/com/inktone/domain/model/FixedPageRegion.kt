package com.inktone.domain.model

/** Dimensions d'une page à pagination fixe, en points typographiques. */
data class FixedPageSize(val widthPt: Int, val heightPt: Int) {
    init {
        require(widthPt > 0) { "widthPt doit être strictement positif" }
        require(heightPt > 0) { "heightPt doit être strictement positif" }
    }

    /** Largeur rapportée à la hauteur. */
    val aspect: Float get() = widthPt.toFloat() / heightPt
}

/**
 * Rectangle ([left], [top], [widthPx], [heightPx]) d'une page rendue, entière, en
 * [pageWidthPx] × [pageHeightPx]. Toujours contenu dans la page.
 */
data class FixedPageRegion(
    val pageWidthPx: Int,
    val pageHeightPx: Int,
    val left: Int,
    val top: Int,
    val widthPx: Int,
    val heightPx: Int,
) {
    init {
        require(widthPx > 0 && heightPx > 0) { "région vide" }
        require(left >= 0 && top >= 0) { "région hors de la page" }
        require(left + widthPx <= pageWidthPx && top + heightPx <= pageHeightPx) { "région hors de la page" }
    }

    /** Taille d'un tampon RVBA 8 bits qui reçoit la région. */
    val byteCount: Int get() = widthPx * heightPx * BYTES_PER_PIXEL

    companion object {
        const val BYTES_PER_PIXEL = 4

        fun wholePage(widthPx: Int, heightPx: Int) = FixedPageRegion(widthPx, heightPx, 0, 0, widthPx, heightPx)
    }
}

/**
 * Lien d'une page : un rectangle en fractions de la page (origine en haut à
 * gauche) qui mène à une autre page du document ([targetPage]) ou à une adresse
 * extérieure ([uri]).
 */
data class FixedPageLink(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val targetPage: Int? = null,
    val uri: String? = null,
) {
    init {
        require(left < right && top < bottom) { "lien vide" }
        require((targetPage == null) != (uri == null)) { "un lien mène soit à une page, soit à une adresse" }
        require(targetPage == null || targetPage >= 0) { "page cible négative" }
    }

    /** Vrai si le point ([x], [y]), en fractions de la page, tombe dans le lien élargi de [slopX], [slopY]. */
    fun contains(x: Float, y: Float, slopX: Float = 0f, slopY: Float = 0f): Boolean =
        x >= left - slopX && x <= right + slopX && y >= top - slopY && y <= bottom + slopY
}

/** Rectangle d'une page en fractions de sa largeur et de sa hauteur, origine en haut à gauche. */
data class PageArea(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left <= right && top <= bottom) { "rectangle inversé" }
    }
}
