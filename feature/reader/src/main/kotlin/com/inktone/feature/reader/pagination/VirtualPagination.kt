package com.inktone.feature.reader.pagination

/**
 * Contrat du moteur de pagination virtuelle (Tâche 3a.1). Indépendant du
 * mode de rendu — défilement ou pagé (Blueprint, décision actée en amont
 * du lot 3a) : ce moteur calcule des frontières de page à partir du
 * texte, du style et des dimensions du viewport, sans savoir comment le
 * résultat sera affiché.
 *
 * `pageIndexAt` est la seule opération qui compte pour l'ancrage de la
 * position de lecture : la position persistée reste toujours l'index de
 * phrase (`Locator`), jamais un index de page — ce dernier n'a de sens
 * que pour un couple (style, viewport) donné.
 */
interface VirtualPagination {
    fun pageCount(chapterIndex: Int): Int
    fun pageIndexAt(chapterIndex: Int, sentenceIndex: Int): Int
    fun sentenceRangeOf(chapterIndex: Int, pageIndex: Int): IntRange
}

/**
 * Géométrie réelle d'une ligne de texte layoutée — issue de
 * `TextLayoutResult.getLineTop`/`getLineBottom`/`getLineStart`/`getLineEnd`
 * côté production (voir `ChapterTextMeasurer`), mais sans dépendance
 * Compose ici : c'est ce qui permet au moteur de pagination de rester
 * testable en JVM pur (Tâche 3a.4).
 */
data class LineGeometry(
    val top: Float,
    val bottom: Float,
    val startOffset: Int,
    val endOffset: Int,
)

/**
 * Clé d'invalidation du cache de pagination (Tâche 3a.1). Recalculer si
 * et seulement si l'une de ces valeurs change. Le thème est
 * délibérément absent : les couleurs ne déplacent pas le texte.
 */
data class PaginationStyleKey(
    val fontSizeSp: Int,
    val lineHeightSp: Int,
    val fontFamilyKey: String,
    val viewportWidthPx: Int,
    val viewportHeightPx: Int,
    val paddingPx: Int,
    /** P4 — la césure (solidaire de la justification) change les coupures de ligne. */
    val justified: Boolean = false,
    /** Langue de césure du texte justifié : elle déplace aussi les coupures de ligne. */
    val hyphenationLanguage: String = "fr",
    /** Colonnes par page : 2 pour une double page, chacune mesurée à sa largeur. */
    val columns: Int = 1,
    /** Écart entre deux colonnes, en px. */
    val columnGapPx: Int = 0,
    /** Espacement supplémentaire entre paragraphes, en em. */
    val paragraphSpacingEm: Float = 0f,
    /** Espacement des lettres en em (0 = défaut). */
    val letterSpacingEm: Float = 0f,
    /** Graisse numérique du texte (`FontWeight.weight`), `null` = défaut. */
    val fontWeight: Int? = null,
) {
    init {
        require(columns >= 1) { "au moins une colonne par page, reçu: $columns" }
    }

    /** Largeur du texte d'une colonne : la page sans ses marges ni ses écarts, partagée. */
    val columnWidthPx: Int get() = (viewportWidthPx - paddingPx * 2 - columnGapPx * (columns - 1)) / columns
}

/**
 * Colonne d'une page : sa plage de texte et son contenu, comme une page à elle seule, sous
 * [topSpacePx] laissés vides en haut (l'espace en tête du chapitre, sur sa première colonne).
 */
data class PageColumn(val offsetRange: IntRange, val segments: List<PageContentSegment>, val topSpacePx: Float = 0f)

/**
 * Image placée avant le texte qui commence à [textOffset] (repère de
 * l'`AnnotatedString` mesuré ; la longueur du texte pour une image en fin de
 * chapitre). [imageIndex] désigne l'image dans `ChapterMeasurement.images`.
 * Une légende de figure est mesurée comme texte et reste associée à l'image ;
 * l'image peut partager sa page avec le texte qui la précède ou la suit.
 */
data class ImageAnchor(
    val textOffset: Int,
    val imageIndex: Int,
    val aspectRatio: Float = 1f,
    val captionOffsetRange: IntRange? = null,
    val captionBeforeImage: Boolean = false,
    /** Espaces propres du livre au-dessus de l'image et entre elle et le texte qui la suit. */
    val spaceBeforePx: Float = 0f,
    val spaceAfterPx: Float = 0f,
)

/** Ordered content laid out inside one virtual page. */
sealed interface PageContentSegment {
    data class Text(val offsetRange: IntRange) : PageContentSegment

    data class Figure(
        val imageIndex: Int,
        val imageHeightPx: Float,
        val captionOffsetRange: IntRange?,
        val captionBeforeImage: Boolean,
        val gapBeforePx: Float,
        val captionGapPx: Float,
        val gapAfterPx: Float,
    ) : PageContentSegment
}
