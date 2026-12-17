package com.inktone.domain.model

/**
 * Bloc de contenu dans un chapitre — unité de rendu atomique.
 *
 * Chaque bloc est rendu par un composable dédié dans [BookBlockItem].
 * L'ordre des blocs dans [ChapterContent.Rich.blocks] est l'ordre d'affichage
 * dans le flux de lecture.
 *
 * ## Pont TTS ↔ UI
 *
 * Les blocs de texte ([ParagraphBlock], [HeadingBlock]) exposent
 * [globalOffsetRange] : l'intervalle d'offsets dans le texte concaténé du
 * chapitre. Ceci permet une recherche dichotomique O(log n) pour trouver le
 * bloc contenant un offset TTS donné (voir [BookBlockItem]).
 *
 * Les blocs non-texte ([ImageBlock], [SeparatorBlock]) ont
 * `globalOffsetRange = null` — ils ne participent pas au flux TTS.
 *
 * @property approxByteSize Taille mémoire approximative en octets, utilisée
 *   par le cache LRU pour l'éviction.
 * @property globalOffsetRange Intervalle [début, fin[ dans le texte concaténé
 *   du chapitre, ou null pour les blocs non-texte.
 */
sealed class BookBlock {
    abstract val approxByteSize: Int
    abstract val globalOffsetRange: IntRange?

    /** Alignement posé par le livre ; [BlockAlignment.START] pour les blocs sans texte (audit UX D16). */
    open val alignment: BlockAlignment get() = BlockAlignment.START

    /** Retrait de première ligne posé par le livre, en em ; 0 = aucun (audit UX D16). */
    open val firstLineIndentEm: Float get() = 0f

    /** Retrait de tout le bloc depuis le bord de début, en em ; 0 = aucun. */
    open val startIndentEm: Float get() = 0f

    /** Part du retrait de première ligne posée en pourcentage, en fraction de la largeur du texte ; s'ajoute à [firstLineIndentEm]. */
    open val firstLineIndentFraction: Float get() = 0f

    /** Part du retrait de début posée en pourcentage, en fraction de la largeur du texte ; s'ajoute à [startIndentEm]. */
    open val startIndentFraction: Float get() = 0f

    /** Retrait de tout le bloc depuis le bord de fin, en em ; 0 = aucun. */
    open val endIndentEm: Float get() = 0f

    /** Part du retrait de fin posée en pourcentage, en fraction de la largeur du texte ; s'ajoute à [endIndentEm]. */
    open val endIndentFraction: Float get() = 0f

    /** Taille du texte du bloc rapportée au texte courant, réglé par le lecteur ; 1 = la même. */
    open val fontScale: Float get() = 1f

    /** Sens d'écriture posé par le livre (`dir`, `direction`) ; sinon son texte en décide. */
    open val direction: BlockDirection get() = BlockDirection.AUTO

    /**
     * Espace propre au-dessus du bloc, au-delà de l'écart que le lecteur y met : saut de scène,
     * début de section, titre descendu. Au-dessus du premier bloc, c'est l'espace en tête du chapitre.
     */
    open val spaceBefore: SpaceBefore? get() = null

    /**
     * Paragraphe de texte avec styles inline.
     *
     * @param richText Texte enrichi du paragraphe.
     * @param globalOffsetRange Offsets [début, fin[ dans le texte concaténé
     *   du chapitre. Jamais null pour un bloc de texte.
     * @param isFigureCaption `true` pour le texte d'un `<figcaption>`, associé à l'image voisine en mode Pages.
     * @param alignment centrage ou alignement à droite posé par le livre (CSS `text-align`,
     *   `<center>`, `align`) ; le reste suit le réglage « Texte justifié » du Lecteur (audit UX D16).
     * @param firstLineIndentEm retrait de première ligne posé par `text-indent`, en em ; négatif pour
     *   un retrait suspendu (vers, bibliographie), jamais au-delà de [startIndentEm].
     * @param startIndentEm retrait de tout le bloc depuis le bord de début, en em : niveau
     *   d'imbrication d'une liste ou d'une définition.
     * @param listMarker puce ou numéro d'un élément de liste, dessiné dans le retrait : il ne fait
     *   pas partie du texte, dont les offsets restent ceux du livre.
     * @param fontScale taille posée par le CSS du livre, rapportée au texte courant du chapitre.
     * @param tableRow rangée d'un tableau dessinée en grille : ses cellules sont des plages de
     *   [richText], le texte et ses offsets restant ceux d'une rangée lue d'un trait.
     * @param direction sens d'écriture posé par le livre.
     * @param spaceBefore espace au-dessus du paragraphe, au-delà de l'écart courant entre deux
     *   paragraphes du chapitre : saut de scène, début de section.
     * @param firstLineIndentFraction et [startIndentFraction] : parts des deux retraits posées en
     *   pourcentage par le livre, en fraction de la largeur du texte, que seul le rendu connaît.
     * @param endIndentEm et [endIndentFraction] : retrait de tout le bloc depuis le bord de fin
     *   (citation resserrée des deux côtés, signature), en em et en fraction de la largeur du texte.
     */
    data class ParagraphBlock(
        val richText: StyledText,
        override val globalOffsetRange: IntRange,
        val isFigureCaption: Boolean = false,
        override val alignment: BlockAlignment = BlockAlignment.START,
        override val firstLineIndentEm: Float = 0f,
        override val startIndentEm: Float = 0f,
        val listMarker: ListMarker? = null,
        override val fontScale: Float = 1f,
        val tableRow: TableRow? = null,
        override val direction: BlockDirection = BlockDirection.AUTO,
        override val spaceBefore: SpaceBefore? = null,
        override val firstLineIndentFraction: Float = 0f,
        override val startIndentFraction: Float = 0f,
        override val endIndentEm: Float = 0f,
        override val endIndentFraction: Float = 0f,
    ) : BookBlock() {
        override val approxByteSize: Int
            get() = richText.approxByteSize + 16 + (tableRow?.cells?.size ?: 0) * 16

        init {
            require(!globalOffsetRange.isEmpty()) {
                "globalOffsetRange ne peut pas être vide pour un ParagraphBlock"
            }
            require(startIndentEm >= 0f) { "startIndentEm ne peut pas être négatif, reçu: $startIndentEm" }
            require(fontScale > 0f) { "fontScale doit être strictement positif, reçu: $fontScale" }
            require(startIndentEm + firstLineIndentEm >= 0f) {
                "un retrait suspendu ne remonte pas au-delà du bord de début : $firstLineIndentEm sous $startIndentEm"
            }
            require(listMarker == null || startIndentEm > 0f) {
                "un élément de liste a besoin d'un retrait où dessiner sa marque"
            }
            require(tableRow == null || tableRow.cells.all { it.end <= richText.plainText.length }) {
                "une cellule de tableau sort du texte de sa rangée"
            }
            require(tableRow == null || listMarker == null) { "une rangée de tableau ne porte pas de marque de liste" }
            require(startIndentFraction in 0f..1f) { "startIndentFraction hors de [0, 1], reçu: $startIndentFraction" }
            require(startIndentFraction + firstLineIndentFraction >= 0f) {
                "un retrait suspendu ne remonte pas au-delà du bord de début : $firstLineIndentFraction sous $startIndentFraction"
            }
            require(endIndentEm >= 0f) { "endIndentEm ne peut pas être négatif, reçu: $endIndentEm" }
            require(endIndentFraction in 0f..1f) { "endIndentFraction hors de [0, 1], reçu: $endIndentFraction" }
        }
    }

    /**
     * Titre de section.
     *
     * @param level Niveau hiérarchique (1 = titre principal, 2 = sous-titre, etc.)
     * @param richText Texte enrichi du titre.
     * @param globalOffsetRange Offsets dans le texte concaténé du chapitre.
     * @param alignment centrage ou alignement à droite posé par le livre (audit UX D16).
     * @param spaceBefore espace au-dessus du titre, au-delà de celui que le lecteur met avant un titre.
     * @param startIndentEm, [startIndentFraction], [endIndentEm] et [endIndentFraction] : retraits du
     *   titre depuis ses deux bords, en em du texte courant et en fraction de la largeur du texte.
     */
    data class HeadingBlock(
        val level: Int,
        val richText: StyledText,
        override val globalOffsetRange: IntRange,
        override val alignment: BlockAlignment = BlockAlignment.START,
        override val direction: BlockDirection = BlockDirection.AUTO,
        override val spaceBefore: SpaceBefore? = null,
        override val startIndentEm: Float = 0f,
        override val startIndentFraction: Float = 0f,
        override val endIndentEm: Float = 0f,
        override val endIndentFraction: Float = 0f,
    ) : BookBlock() {
        override val approxByteSize: Int
            get() = richText.approxByteSize + 20

        init {
            require(level in 1..6) { "Heading level doit être entre 1 et 6, reçu: $level" }
            require(!globalOffsetRange.isEmpty()) {
                "globalOffsetRange ne peut pas être vide pour un HeadingBlock"
            }
            require(startIndentEm >= 0f && endIndentEm >= 0f) { "un retrait de titre ne peut pas être négatif" }
            require(startIndentFraction in 0f..1f && endIndentFraction in 0f..1f) { "un retrait de titre en pourcentage sort de [0, 1]" }
        }
    }

    /**
     * Image inline dans le flux de lecture.
     *
     * @param href Chemin de la ressource image dans l'archive EPUB.
     * @param alt Texte alternatif pour l'accessibilité.
     * @param intrinsicWidth Largeur intrinsèque en px, déclarée ou décodée, ou null.
     * @param intrinsicHeight Hauteur intrinsèque en px, déclarée ou décodée, ou null.
     * @param spaceBefore espace au-dessus de l'image, au-delà de celui que le lecteur met autour d'une image.
     */
    data class ImageBlock(
        val href: String,
        val alt: String? = null,
        val intrinsicWidth: Int? = null,
        val intrinsicHeight: Int? = null,
        override val spaceBefore: SpaceBefore? = null,
    ) : BookBlock() {
        override val approxByteSize: Int = (href.length * 2) + (alt?.length?.times(2) ?: 0) + 32
        override val globalOffsetRange: IntRange? = null
    }

    /**
     * Séparateur horizontal (ligne, `* * *`, etc.).
     */
    data object SeparatorBlock : BookBlock() {
        override val approxByteSize: Int = 8
        override val globalOffsetRange: IntRange? = null
    }
}

/**
 * Alignement d'un bloc de texte posé par le livre. Le justifié n'y figure pas : il relève du réglage
 * « Texte justifié » du lecteur, qui s'applique à tout le texte courant ([START]).
 */
enum class BlockAlignment { START, CENTER, END }

/**
 * Sens d'écriture d'un bloc. [AUTO] : celui de son premier caractère fort, comme un texte sans
 * attribut `dir` ; [LTR] et [RTL] l'imposent, y compris au début et à la fin de ses lignes.
 */
enum class BlockDirection { AUTO, LTR, RTL }

/**
 * Longueur posée par le livre : [em] du texte courant plus [fraction] de la largeur du texte, que
 * seul le rendu connaît (un pourcentage CSS).
 */
data class BookLength(val em: Float, val fraction: Float = 0f) {
    fun inEm(columnWidthEm: Float): Float = em + fraction * columnWidthEm
}

/**
 * Espace propre au-dessus d'un bloc : l'écart que le livre y pose, moins l'écart que le lecteur y
 * met déjà ([usual] : l'écart courant entre deux paragraphes du chapitre, ou ce qu'un navigateur
 * met autour d'un titre). Chacun est la plus grande de ses longueurs, marges fusionnées comme dans
 * un navigateur : une marge en em et une en pourcentage ne se départagent qu'à une largeur donnée.
 */
data class SpaceBefore(
    val gap: List<BookLength>,
    val usual: List<BookLength> = listOf(BookLength(0f)),
    /** Espace en tête de chapitre, où un livre descend volontiers son titre d'un tiers de page. */
    val atChapterStart: Boolean = false,
) {
    init {
        require(gap.isNotEmpty()) { "un écart a au moins une marge" }
        require(usual.isNotEmpty()) { "l'écart courant a au moins une marge" }
    }

    /** Espace en em du texte courant dans une colonne de [columnWidthEm] em ; `0` quand il ne se distingue pas de l'écart courant. */
    fun inEm(columnWidthEm: Float): Float {
        val space = Math.round((gap.maxOf { it.inEm(columnWidthEm) } - usual.maxOf { it.inEm(columnWidthEm) }) * 10f) / 10f
        return if (space < MIN_EM) 0f else minOf(space, if (atChapterStart) MAX_CHAPTER_START_EM else MAX_EM)
    }

    companion object {
        /** Écart en dessous duquel un espace propre ne se distingue pas de l'écart courant. */
        const val MIN_EM = 0.5f

        /** Espace le plus grand dans le texte : au-delà, une page de téléphone se viderait. */
        const val MAX_EM = 4f

        /** Espace le plus grand en tête de chapitre : un tiers de page de téléphone environ. */
        const val MAX_CHAPTER_START_EM = 10f
    }
}

/**
 * Rangée d'un tableau dessiné en grille. Les rangées d'un même tableau partagent [tableId] et
 * [columnCount] : le rendu en déduit des colonnes communes.
 *
 * Une cellule fusionnée sur plusieurs rangées (`rowspan`) est posée dans la première ; les
 * suivantes laissent ses colonnes vides.
 *
 * @param tableId identifiant du tableau dans son chapitre.
 * @param columnCount nombre de colonnes du tableau, fusions comprises.
 * @param cells cellules de la rangée, de gauche à droite, sans chevauchement.
 * @param continuedColumns colonnes qu'une cellule fusionnée sur plusieurs rangées couvre encore
 *   dans la rangée suivante : aucun filet ne les sépare.
 */
data class TableRow(
    val tableId: Int,
    val columnCount: Int,
    val cells: List<TableCell>,
    val continuedColumns: List<IntRange> = emptyList(),
) {
    init {
        require(cells.isNotEmpty()) { "une rangée de tableau a au moins une cellule" }
        require(cells.zipWithNext().all { (a, b) -> a.end <= b.start && a.column + a.columnSpan <= b.column }) {
            "les cellules d'une rangée se suivent sans se chevaucher"
        }
        require(cells.last().column + cells.last().columnSpan <= columnCount) {
            "une cellule dépasse les $columnCount colonnes du tableau"
        }
        require(continuedColumns.all { !it.isEmpty() && it.first >= 0 && it.last < columnCount }) {
            "colonnes continuées hors des $columnCount colonnes du tableau : $continuedColumns"
        }
    }
}

/**
 * Cellule d'une [TableRow] : la plage `[start, end[` du texte de la rangée, vide pour une cellule
 * vide, posée à partir de la colonne [column] sur [columnSpan] colonnes.
 */
data class TableCell(
    val start: Int,
    val end: Int,
    val column: Int,
    val columnSpan: Int = 1,
    val alignment: BlockAlignment = BlockAlignment.START,
) {
    init {
        require(start in 0..end) { "plage de cellule invalide : [$start, $end[" }
        require(column >= 0 && columnSpan >= 1) { "colonne invalide : $column sur $columnSpan" }
    }
}

/**
 * Marque d'un élément de liste : puce ou numéro. [ordinal] est le rang que le livre lui donne
 * (`start`, `value`, `reversed`), sans effet pour une puce ; il peut être nul ou négatif, comme
 * en HTML.
 */
data class ListMarker(val style: ListMarkerStyle, val ordinal: Int = 1)

/** Styles de `list-style-type` que le lecteur sait dessiner. */
enum class ListMarkerStyle {
    DISC, CIRCLE, SQUARE, DECIMAL, LOWER_ALPHA, UPPER_ALPHA, LOWER_ROMAN, UPPER_ROMAN;

    val isOrdered: Boolean get() = this != DISC && this != CIRCLE && this != SQUARE
}
