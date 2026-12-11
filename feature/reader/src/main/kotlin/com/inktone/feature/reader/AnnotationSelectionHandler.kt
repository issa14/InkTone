package com.inktone.feature.reader

import com.inktone.domain.model.BookBlock
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorText

/**
 * Résout une sélection libre au mot (offsets de caractère absolus au
 * chapitre, déjà calés sur des bornes de mot par l'appelant — sélection
 * native de `BasicTextField`, voir `PagedChapterContent.PageBlock`/
 * `ReaderScreen.ParagraphText`) en `Locator` de début/fin.
 */
class AnnotationSelectionHandler {

    /**
     * Lot 21, tâche 6 — `paragraphIndex` renseigné quand les [blocks] du
     * chapitre sont fournis. `charOffset` reste l'ancre de vérité (jamais
     * un second système d'adressage) ; `paragraphIndex` renforce la
     * robustesse (recherche, FTS, reprise partielle). `blocks` vide (ou
     * paramètre omis) → `paragraphIndex = null`, comportement inchangé
     * pour les annotations existantes.
     */
    fun resolveCharRange(
        startOffset: Int,
        endOffsetExclusive: Int,
        chapterIndex: Int,
        resourceHref: String,
        blocks: List<BookBlock> = emptyList(),
        // Texte du chapitre (Chapter.plainText) : les deux bornes portent alors leur contexte (ADR-027).
        chapterText: String? = null,
    ): Pair<Locator, Locator>? {
        if (endOffsetExclusive <= startOffset) return null
        val startParagraphIndex = blocks.findBlockIndex(startOffset)
        // Le dernier caractère sélectionné (endOffsetExclusive - 1) : une
        // sélection à cheval sur deux blocs renseigne le bloc de FIN sur le
        // Locator de fin, pas celui du début.
        val endParagraphIndex = blocks.findBlockIndex((endOffsetExclusive - 1).coerceAtLeast(startOffset))
        val startLocator = Locator(
            resourceHref = resourceHref, chapterIndex = chapterIndex,
            charOffset = startOffset, paragraphIndex = startParagraphIndex,
            text = chapterText?.let { LocatorText.capture(it, startOffset) },
        )
        // Convention à connaître avant de consommer `endLocator.paragraphIndex` :
        // `charOffset` reste EXCLUSIF (fin de la sélection), mais
        // `paragraphIndex` désigne le bloc du DERNIER CARACTÈRE
        // sélectionné — pas nécessairement le bloc qui contient
        // `charOffset` lui-même (qui peut être le séparateur inter-blocs
        // ou le début du bloc suivant si la sélection s'arrête pile à la
        // frontière). C'est la sémantique voulue pour une sélection
        // (« quel bloc ai-je sélectionné ? »), pas un bug : ne pas
        // supposer que `charOffset` tombe dans le bloc `paragraphIndex`.
        val endLocator = Locator(
            resourceHref = resourceHref, chapterIndex = chapterIndex,
            charOffset = endOffsetExclusive, paragraphIndex = endParagraphIndex,
            text = chapterText?.let { LocatorText.capture(it, endOffsetExclusive) },
        )
        return startLocator to endLocator
    }
}

/**
 * Lot 21, tâche 6 — index du bloc de texte contenant [charOffset], dans
 * la liste COMPLÈTE des blocs (même règle que
 * `JsoupChapterParser.findBlockIndex` : un bloc image/séparateur sans
 * `globalOffsetRange` ne contient jamais de texte, il est ignoré).
 * `null` si aucun bloc ne contient l'offset.
 */
private fun List<BookBlock>.findBlockIndex(charOffset: Int): Int? {
    forEachIndexed { index, block ->
        val range = block.globalOffsetRange
        if (range != null && charOffset in range) return index
    }
    return null
}
