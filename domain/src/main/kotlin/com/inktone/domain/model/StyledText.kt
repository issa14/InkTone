package com.inktone.domain.model

/**
 * Texte enrichi avec des annotations de style inline.
 *
 * Invariant : les [spans] sont triés par [Span.start], non-chevauchants, et
 * tous dans les bornes de [plainText]. Ces invariants sont vérifiés dans
 * [init] pour les données venant du parsing Jsoup.
 *
 * @param plainText Le texte brut, sans balises. Source de vérité pour les
 *   offsets TTS, FTS, signets et annotations. Les [Span] sont purement
 *   décoratifs et n'affectent jamais les offsets.
 * @param spans Liste des portions de texte avec un style sémantique.
 * @param inlineImages Images placées dans la ligne, chacune sur un caractère
 *   [IMAGE_PLACEHOLDER] du texte : les offsets du texte affiché et du texte
 *   lu restent ainsi les mêmes.
 */
data class StyledText(
    val plainText: String,
    val spans: List<Span> = emptyList(),
    val inlineImages: List<InlineImage> = emptyList(),
) {
    init {
        require(plainText.isNotEmpty() || spans.isEmpty()) {
            "Un StyledText vide ne peut pas avoir de spans"
        }
        require(spans.all { it.start >= 0 && it.end <= plainText.length }) {
            "Tous les spans doivent être dans les bornes [0, ${plainText.length}]"
        }
        require(spans.all { it.end > it.start }) {
            "Tous les spans doivent avoir end > start"
        }
        // Vérification du non-chevauchement (les spans sont triés par construction,
        // mais on vérifie l'invariant pour les données externes)
        for (i in 1 until spans.size) {
            require(spans[i].start >= spans[i - 1].end) {
                "Spans chevauchants : span[$i].start=${spans[i].start} < span[${i - 1}].end=${spans[i - 1].end}"
            }
        }
        require(inlineImages.all { it.offset in plainText.indices && plainText[it.offset] == IMAGE_PLACEHOLDER }) {
            "Chaque image en ligne doit occuper un caractère IMAGE_PLACEHOLDER du texte"
        }
        for (i in 1 until inlineImages.size) {
            require(inlineImages[i].offset > inlineImages[i - 1].offset) { "Images en ligne non triées par offset" }
        }
    }

    /** Taille mémoire approximative (2 octets par char + 20 octets par span ou image). */
    val approxByteSize: Int
        get() = plainText.length * 2 + (spans.size + inlineImages.size) * 20

    companion object {
        /**
         * Caractère qui tient la place d'une image en ligne : l'espace « chiffre », insécable,
         * que la justification n'étire pas et qu'une fin de ligne ne rejette pas dans la marge,
         * lue comme un blanc par la narration et la recherche.
         */
        const val IMAGE_PLACEHOLDER = '\u2007'

        /** Construit un [StyledText] sans style à partir d'un texte brut. */
        fun plain(text: String): StyledText = StyledText(text, emptyList())
    }
}

/**
 * Image placée dans la ligne du texte, à la hauteur des lettres : figurine d'échecs,
 * symbole, lettrine. Une illustration reste un [BookBlock.ImageBlock].
 *
 * @param offset Position, dans [StyledText.plainText], du caractère qui la remplace.
 * @param href Ressource de l'image, relative à la racine de la publication.
 */
data class InlineImage(
    val offset: Int,
    val href: String,
    val alt: String? = null,
)
