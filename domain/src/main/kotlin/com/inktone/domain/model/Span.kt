package com.inktone.domain.model

/**
 * Portion de texte avec un style sémantique.
 *
 * Les spans sont NON-chevauchants par construction : deux spans sur le même
 * intervalle de caractères utilisent [SpanStyles] bitmask pour représenter
 * la combinaison (ex: `STRONG | EMPHASIS` pour du gras-italique).
 *
 * Cette garantie est assurée par l'algorithme de normalisation dans
 * [JsoupChapterParser], pas par un `init {}` ici — la validation structurelle
 * est faite au niveau du [StyledText] parent.
 *
 * @param styles Masque de styles sémantiques actifs sur ce segment.
 * @param start Offset de début (inclusif) dans le [StyledText.plainText].
 * @param end Offset de fin (exclusif) dans le [StyledText.plainText].
 * @param href URL cible si [styles] contient [SpanStyles.REFERENCE], null sinon.
 * @param sizeEm taille du segment rapportée à celle de son bloc (CSS `font-size`, `<small>`).
 * @param fontFamily famille d'une police intégrée au livre ([EmbeddedFont.family]) que le CSS
 *   demande pour ce segment ; `null` : la police du lecteur.
 * @param color couleur que le livre donne au segment, en `0xRRGGBB` ; `null` : celle du thème.
 *   Le lecteur l'ajuste au fond du thème pour qu'elle s'y lise.
 */
data class Span(
    val styles: SpanStyles,
    val start: Int,
    val end: Int,
    val href: String? = null,
    val sizeEm: Float = 1f,
    val fontFamily: String? = null,
    val color: Int? = null,
) {
    init {
        require(end > start) {
            "Span end ($end) doit être strictement supérieur à start ($start)"
        }
        require(start >= 0) { "Span start ($start) doit être positif ou nul" }
        require(sizeEm > 0f) { "Span sizeEm ($sizeEm) doit être strictement positif" }
        require(color == null || color in 0..0xFFFFFF) { "Span color doit être une couleur 0xRRGGBB" }
    }
}
