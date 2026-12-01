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
