package com.inktone.feature.reader.navigation

import com.inktone.domain.valueobject.Locator

/**
 * Phrase affichée : chapitre et index de phrase dans ce chapitre. [charOffset] précise le
 * caractère en haut de l'écran, dans cette phrase ; `null` = son début.
 */
data class ViewportPosition(val chapterIndex: Int, val sentenceIndex: Int, val charOffset: Int? = null)

/**
 * Mode de navigation du Lecteur (lot Détour). En [Detour], la position affichée n'est jamais
 * écrite : la position engagée reste [Detour.returnAnchor] jusqu'au retour ou à une adoption.
 */
sealed interface NavigationMode {
    data object Normal : NavigationMode

    /**
     * [target] : position de référence des 3 pages d'adoption ; [returnAnchor] : position engagée.
     * [openedFromOutside] : ouvert hors du Lecteur (onglet Notes, citation d'une note libre) ;
     * le Retour système ramène alors d'où l'on vient, pas à l'ancre.
     */
    data class Detour(
        val returnAnchor: Locator,
        val target: ViewportPosition,
        val openedFromOutside: Boolean = false,
    ) : NavigationMode
}

enum class ExplicitNavigationKind {
    /** Restauration de la position engagée à l'ouverture : déjà en base. */
    RESTORE,

    /** Retour à l'ancre d'un détour : déjà en base. */
    RETURN_TO_ANCHOR,
    NEXT_CHAPTER,
    PREVIOUS_CHAPTER,
    TOC,
    SEARCH,
    SKIP_SENTENCE,

    /** « Lire d'ici » sur une annotation : la narration part de son passage. */
    READ_ALOUD_FROM,
}

sealed interface NavigationEvent {
    /**
     * Ouverture d'une note, d'un surlignage, d'un signet ou d'un renvoi interne.
     * [current] : position affichée en mode Normal, engagée avant d'entrer en détour ; `null` à
     * l'ouverture du livre. [committed] : l'ancre, ignorée si un détour est déjà en cours, comme
     * [openedFromOutside] : un détour garde son origine.
     */
    data class OpenDetour(
        val target: ViewportPosition,
        val current: ViewportPosition?,
        val committed: Locator,
        val openedFromOutside: Boolean = false,
    ) : NavigationEvent

    /**
     * Défilement ou page tournée. [pageIndex] et [detourTargetPageIndex] viennent de la pagination
     * mesurée (`ChapterPaginationState.pageIndexAt`), `null` tant qu'elle ne l'est pas — jamais estimés.
     * [isFixedPage] : PDF, où une page est un chapitre.
     */
    data class ViewportMoved(
        val position: ViewportPosition,
        val pageIndex: Int?,
        val detourTargetPageIndex: Int?,
        val isFixedPage: Boolean,
    ) : NavigationEvent

    data class ExplicitNavigation(val position: ViewportPosition, val kind: ExplicitNavigationKind) : NavigationEvent

    data object ReturnToAnchor : NavigationEvent

    data class TtsStarted(val position: ViewportPosition) : NavigationEvent
}

/**
 * Décision du réducteur : nouveau mode, position à écrire ([persist], `null` = rien) et
 * navigation à effectuer ([navigateTo]). [persistImmediately] faux = débounce du défilement.
 */
data class NavigationTransition(
    val mode: NavigationMode,
    val persist: ViewportPosition? = null,
    val persistImmediately: Boolean = true,
    val creditVisualProgress: Boolean = false,
    val navigateTo: Locator? = null,
)

/**
 * Seul arbitre de l'écriture de la position du Lecteur : aucun chemin n'écrit sans qu'une
 * transition ne le demande, et aucune transition depuis un détour ne le demande hors adoption.
 */
object ReadingNavigationReducer {

    /** Progression vers l'avant, au-delà de la cible du détour, qui vaut reprise de lecture. */
    const val ADOPTION_PAGES = 3

    fun reduce(mode: NavigationMode, event: NavigationEvent): NavigationTransition = when (mode) {
        NavigationMode.Normal -> reduceNormal(event)
        is NavigationMode.Detour -> reduceDetour(mode, event)
    }

    private fun reduceNormal(event: NavigationEvent): NavigationTransition = when (event) {
        is NavigationEvent.OpenDetour -> NavigationTransition(
            mode = NavigationMode.Detour(
                returnAnchor = event.committed,
                target = event.target,
                openedFromOutside = event.openedFromOutside,
            ),
            persist = event.current,
        )
        is NavigationEvent.ViewportMoved -> NavigationTransition(
            mode = NavigationMode.Normal,
            persist = event.position,
            persistImmediately = false,
            creditVisualProgress = true,
        )
        is NavigationEvent.ExplicitNavigation -> when (event.kind) {
            ExplicitNavigationKind.RESTORE, ExplicitNavigationKind.RETURN_TO_ANCHOR ->
                NavigationTransition(NavigationMode.Normal)
            else -> NavigationTransition(NavigationMode.Normal, persist = event.position)
        }
        NavigationEvent.ReturnToAnchor -> NavigationTransition(NavigationMode.Normal)
        // Pendant la narration, l'ordonnanceur est le seul écrivain (K3).
        is NavigationEvent.TtsStarted -> NavigationTransition(NavigationMode.Normal)
    }

    private fun reduceDetour(mode: NavigationMode.Detour, event: NavigationEvent): NavigationTransition = when (event) {
        is NavigationEvent.OpenDetour -> NavigationTransition(mode.copy(target = event.target))
        is NavigationEvent.ViewportMoved ->
            if (adopts(mode.target, event)) NavigationTransition(NavigationMode.Normal, persist = event.position)
            else NavigationTransition(mode)
        is NavigationEvent.ExplicitNavigation -> when (event.kind) {
            ExplicitNavigationKind.NEXT_CHAPTER -> NavigationTransition(NavigationMode.Normal, persist = event.position)
            ExplicitNavigationKind.RESTORE, ExplicitNavigationKind.RETURN_TO_ANCHOR -> NavigationTransition(mode)
            ExplicitNavigationKind.PREVIOUS_CHAPTER, ExplicitNavigationKind.TOC,
            ExplicitNavigationKind.SEARCH, ExplicitNavigationKind.SKIP_SENTENCE,
            ExplicitNavigationKind.READ_ALOUD_FROM,
            -> NavigationTransition(mode.copy(target = event.position))
        }
        NavigationEvent.ReturnToAnchor -> NavigationTransition(NavigationMode.Normal, navigateTo = mode.returnAnchor)
        is NavigationEvent.TtsStarted -> NavigationTransition(NavigationMode.Normal, persist = event.position)
    }

    private fun adopts(target: ViewportPosition, event: NavigationEvent.ViewportMoved): Boolean {
        val position = event.position
        if (event.isFixedPage) return position.chapterIndex >= target.chapterIndex + ADOPTION_PAGES
        if (position.chapterIndex > target.chapterIndex) return true
        if (position.chapterIndex < target.chapterIndex) return false
        val page = event.pageIndex ?: return false
        val targetPage = event.detourTargetPageIndex ?: return false
        return page - targetPage >= ADOPTION_PAGES
    }
}
