package com.inktone.feature.reader

import com.inktone.feature.reader.pagination.PageColumn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import com.inktone.feature.reader.pagination.pageParts
import com.inktone.feature.reader.pagination.separatorSpaces
import com.inktone.feature.reader.pagination.PagePart
import com.inktone.feature.reader.rendering.forTableCell
import com.inktone.feature.reader.rendering.drawTableRules
import com.inktone.feature.reader.rendering.LocalTableViewer
import com.inktone.feature.reader.rendering.TABLE_RULE_ALPHA
import com.inktone.feature.reader.rendering.cutTableEdge
import com.inktone.feature.reader.rendering.emPx
import kotlin.math.roundToInt
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.key
import com.inktone.core.designsystem.Motion
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerDefaults
import com.inktone.feature.reader.selection.SelectionHandlesOverlay
import com.inktone.feature.reader.selection.VisibleTextRegistry
import com.inktone.feature.reader.selection.LocalVisibleTextRegistry
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.text.BasicText
import com.inktone.feature.reader.rendering.bookImageGestures
import com.inktone.feature.reader.rendering.NoteMarkSize
import com.inktone.feature.reader.rendering.drawNoteMarks
import com.inktone.feature.reader.rendering.rememberNoteMarkPainter
import com.inktone.feature.reader.rendering.noteMarkOffsets
import com.inktone.feature.reader.rendering.addNoteMark
import com.inktone.feature.reader.rendering.LocalReaderImageFilter

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import com.inktone.core.designsystem.rememberAppHaptics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.inktone.domain.model.PageTapZones
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.Chapter
import com.inktone.feature.reader.pagination.ChapterPaginationState
import com.inktone.feature.reader.pagination.ChapterMeasurement
import com.inktone.feature.reader.pagination.ChapterTextMeasurer
import com.inktone.feature.reader.pagination.PageContentSegment
import com.inktone.feature.reader.rendering.EpubImageKey
import com.inktone.feature.reader.rendering.LocalLinkTapHandler
import com.inktone.feature.reader.rendering.annotationAtOffset
import com.inktone.feature.reader.rendering.LINK_SLOP_X
import com.inktone.feature.reader.rendering.LINK_SLOP_Y
import com.inktone.feature.reader.rendering.LocalBookTextColors
import com.inktone.feature.reader.rendering.LocalLinkColor
import com.inktone.feature.reader.rendering.withTextColors
import com.inktone.feature.reader.rendering.linkNear
import com.inktone.domain.model.BookBlock
import coil.compose.AsyncImage
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import com.inktone.feature.reader.rendering.drawInlineImages
import com.inktone.feature.reader.rendering.drawListMarkers
import com.inktone.feature.reader.rendering.listMarkerSlots
import com.inktone.feature.reader.rendering.inlineImageSlots
import com.inktone.feature.reader.rendering.rememberInlineImagePainters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * 3a.2/3b.1 — Contenu paginé par swipe horizontal, rendu depuis le
 * moteur de pagination réelle (3a.1). Chaque page est **un seul bloc de
 * texte** tranché depuis l'`AnnotatedString` du chapitre — plus le
 * `FlowRow` de composables `SentenceText` séparés de l'ancienne
 * implémentation, qui empêchait toute mesure fidèle et recherchait
 * chaque phrase par `indexOf` (O(n²) par page).
 *
 * **Consommateur, pas producteur, de la pagination (3b.1)** : la mesure
 * et le `VirtualPaginationEngine` vivent désormais au-dessus du choix de
 * mode de rendu (`ChapterPaginationState`, construit par
 * `rememberChapterPaginationState` sous `ReaderScreen`), pour que la
 * ligne de statut (3b.4, tous modes) et ce rendu partagent le même
 * calcul. Ce composable ne mesure plus lui-même et ne connaît plus le
 * viewport — sa taille lui vient du `Box` parent, déjà mesuré au même
 * endroit pour les deux modes.
 *
 * **Isolation du surlignage (contrainte structurante de 3a.2)** : le mot
 * en cours et la sélection sont lus **au plus tard**, via `State` capturé
 * en phase de dessin (`drawWithCache`, dont le `Path` est mis en cache),
 * jamais passés en paramètre du bloc de page — un changement de mot
 * prononcé ne déclenche donc qu'un redessin, jamais une remesure ni un
 * replacement de la page.
 *
 * **Phrase à cheval sur deux pages** (design validé avant implémentation,
 * voir revue du lot 3a) : une phrase appartient entièrement, pour
 * l'indexation (`sentenceRangeOf`/`pageIndexAt`), à la page où elle
 * commence — même si son rendu déborde visuellement sur la suivante.
 * Le pager suit alors l'offset absolu du mot en cours (pas seulement
 * l'index de phrase) pour basculer automatiquement de page quand ce mot
 * est physiquement rendu sur la page suivante.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PagedChapterContent(
    chapter: Chapter?,
    pagination: ChapterPaginationState,
    currentSentenceIndex: () -> Int,
    /** Caractère en haut de l'écran (`ReaderUiState.viewportCharOffset`) : la page à montrer. */
    currentCharOffset: () -> Int? = { null },
    /**
     * Mot prononcé, relatif à la phrase courante. Un `State`, jamais une
     * valeur : il change 3 à 5 fois par seconde pendant le TTS, et n'est lu
     * qu'en dessin et dans des collecteurs — ce composable ne se recompose
     * donc plus à chaque mot.
     */
    highlightedWordRange: State<IntRange?>,
    annotations: List<Annotation>,
    currentChapterIndex: Int,
    textColor: Color,
    isReadingRulerEnabled: Boolean,
    /** Phrase en cours de narration, offsets absolus du chapitre ; teinte douce sous le mot. */
    narratedSentenceRange: State<IntRange?> = rememberUpdatedState(null),
    narrationColors: NarrationColors = NarrationColors.None,
    /**
     * P4 — marge de page. Doit être la MÊME valeur que le `paddingPx` remis à
     * `rememberChapterPaginationState` : mesurer une page plus large que celle
     * dessinée ferait déborder la dernière ligne hors de l'écran. Défaut égal
     * à l'ancienne valeur en dur, pour que tout appelant non migré rende comme
     * avant.
     */
    contentPadding: Dp = 16.dp,
    onClick: () -> Unit,
    onNextChapter: () -> Unit,
    onPreviousChapter: () -> Unit = {},
    hasPreviousChapter: Boolean = false,
    hasNextChapter: Boolean = false,
    reduceMotion: Boolean = false,
    onCurrentLineY: (Dp) -> Unit,
    onPageChanged: (Int) -> Unit = {},
    /** Page posée à la main : phrase et caractère de son début, ou `null` (page d'image). */
    onManualPageChange: (sentenceIndex: Int, charOffset: Int?) -> Unit = { _, _ -> },
    // Sélection libre au mot, offsets de caractère absolus dans le
    // chapitre.
    freeSelectedRange: IntRange? = null,
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit = { _, _ -> },
    onFreeSelectionCleared: () -> Unit = {},
    // Toucher sur une annotation posée : sa carte, comme en mode défilement.
    onAnnotationTapped: (Annotation, Rect?) -> Unit = { _, _ -> },
    // Moteur de sélection commun au défilement (ADR-029) : la page affichée s'y inscrit,
    // les poignées et les bornes du popup en sont tirées. Null : pas de sélection (tests).
    selectionRegistry: VisibleTextRegistry? = null,
    // Vrai pendant un glissement de poignée ou de page : le popup se masque.
    onSelectionGestureChanged: (Boolean) -> Unit = {},
    // Audit UX D50 (partie page) : appui long sur une page alors qu'une sélection
    // reste sur une autre ; le Lecteur propose de l'étendre jusqu'au mot visé.
    onSelectionStartedAwayFrom: (previous: IntRange) -> Unit = {},
    /** Demandes de changement de page venues d'ailleurs (touches de volume) : +1 suivante, -1 précédente. */
    pageTurnRequests: kotlinx.coroutines.flow.Flow<Int> = kotlinx.coroutines.flow.emptyFlow(),
    /** Pages d'un livre de droite à gauche : la suivante vient de la gauche, la double page s'ouvre à droite. */
    pagesRightToLeft: Boolean = false,
    /** Zones d'appui qui tournent la page (réglage du lecteur). */
    tapZones: PageTapZones = PageTapZones.EDGES,
    /** Publication ouverte, pour charger les images EPUB (`EpubImageKey`) ; `null` hors EPUB. */
    publicationId: String? = null,
    modifier: Modifier = Modifier,
) {
    val renderTextStyle = remember(pagination.baseTextStyle, textColor) {
        pagination.baseTextStyle.copy(color = textColor)
    }

    val pageCount = if (chapter != null) pagination.pageCount(chapter.index) else 1

    // Pages de seuil : la dernière page du chapitre précédent en tête, la première du suivant en
    // queue. Passer d'un chapitre à l'autre est un tour de page comme un autre ; s'y poser change
    // de chapitre. Présentes dès que le voisin existe, mesuré ou non, pour que le nombre de pages
    // ne change pas sous le doigt.
    val previousIndex = chapter?.index?.minus(1)?.takeIf { hasPreviousChapter && it >= 0 }
    val nextIndex = chapter?.index?.plus(1)?.takeIf { hasNextChapter }
    val leading = if (previousIndex != null) 1 else 0
    val totalPages = leading + pageCount + if (nextIndex != null) 1 else 0

    var pendingChapterLanding by remember { mutableStateOf<PendingChapterLanding?>(null) }

    // Un pager par chapitre, créé directement sur la bonne page : la page de seuil où l'on
    // s'est posé et la page d'arrivée sont la même, sans image intermédiaire.
    val pagerState = key(chapter?.index) {
        val landingPage = pendingChapterLanding
            ?.takeIf { it.chapterIndex == chapter?.index }
            ?.page
        val hasCompleteMeasurement = chapter != null && pagination.completeMeasurement(chapter.index) != null
        rememberPagerState(
            initialPage = leading + initialPageForLanding(landingPage, pageCount, hasCompleteMeasurement),
        ) { totalPages }
    }

    val latestOnPrevious = rememberUpdatedState(onPreviousChapter)
    val latestOnNext = rememberUpdatedState(onNextChapter)

    // P5 — échelle haptique de l'app (core:designsystem), jamais une
    // vibration fabriquée sur place.
    val haptics = rememberAppHaptics()

    // 3c.1bis — bug réel trouvé sur appareil pendant la vérification du
    // lot 3c : le compteur de PAGE suit déjà le swipe manuel
    // (onPageChanged ci-dessous, corrigé au lot 3b), mais le POURCENTAGE
    // de progression (ReaderUiState.bookProgression) dérive de
    // currentSentenceIndex, jamais mis à jour par un swipe — seuls le TTS
    // ou une navigation explicite l'avancent. Même antipattern que celui
    // corrigé en mode SCROLL (3c.1), pour le mode PAGED. Même garde
    // anti-boucle : distinguer les défilements programmatiques du pager
    // (restauration de position, suivi du mot prononcé, retour en page 0 au
    // changement de chapitre — tous via `scrollToPageProgrammatically`) d'un
    // swipe manuel, jamais via isScrollInProgress qui ne fait pas la
    // différence.
    //
    // Discriminant : la page VISÉE par le dernier défilement programmatique,
    // plutôt qu'un drapeau levé autour de l'appel (version précédente). La page n'est validée
    // qu'une fois posée (`settledPage`, voir l'effet plus bas) — donc APRÈS
    // le retour de `scrollToPage`/`animateScrollToPage`, quand un drapeau
    // serait déjà retombé. Une page posée qui n'est pas la page visée vient
    // d'un geste (y compris un geste qui interrompt une animation), quel que
    // soit l'ordre d'exécution des coroutines.
    var programmaticTargetPage by remember { mutableStateOf<Int?>(null) }

    /** Va à la page [page] du chapitre (hors pages de seuil). */
    suspend fun scrollToPageProgrammatically(page: Int, animate: Boolean) {
        val pagerPage = page + leading
        programmaticTargetPage = pagerPage
        if (animate) pagerState.animateScrollToPage(pagerPage) else pagerState.scrollToPage(pagerPage)
    }

    // Bug réel trouvé sur appareil (clignotement frénétique après 2-3
    // swipes) : `onManualPageChange` pousse `sentenceRangeOf(page).first`
    // vers `currentSentenceIndex`, qui redéclenche aussitôt l'effet
    // d'ancrage ci-dessous (`pageIndexAt`, keyé sur currentSentenceIndex).
    // Si `pageIndexAt(sentenceRangeOf(page).first)` ne redonne pas
    // exactement `page` (une phrase à cheval sur deux pages, notamment),
    // l'ancrage rescrolle vers une page légèrement différente, ce qui
    // redéclenche `onManualPageChange` sur CETTE nouvelle page — boucle.
    // Mémorise le dernier index émis PAR ce composable lui-même : quand
    // `currentSentenceIndex` revient exactement à cette valeur, c'est cet
    // écho, pas une navigation externe (TTS, signet, chapitre) — l'effet
    // d'ancrage ne doit alors PAS re-scroller, il doit faire confiance au
    // pager plutôt que de le contredire.
    var lastManuallyEmittedSentenceIndex by remember { mutableStateOf<Int?>(null) }

    /**
     * Remonte le début de la page [page] : son premier caractère, pas la première phrase de sa
     * plage, qui commence souvent sur la page d'avant et y ramenait à la bascule de mode. La
     * garde anti-écho n'est armée que si la phrase change : sinon aucun ancrage ne suit.
     */
    fun emitPageStart(page: Int) {
        val shown = chapter ?: return
        val offsets = pagination.pageOffsetRange(shown.index, page)
        val start = if (offsets.isEmpty()) null else shown.sentenceAtOffset(offsets.first)
        val sentenceIndex = start?.first
            ?: pagination.sentenceRangeOf(shown.index, page).takeUnless { it.isEmpty() }?.first
            ?: return
        if (sentenceIndex != currentSentenceIndex()) lastManuallyEmittedSentenceIndex = sentenceIndex
        onManualPageChange(sentenceIndex, start?.second)
    }

    // Bug réel trouvé sur appareil (chapitre sauté après un swipe en fin
    // de chapitre, ex. "Chapitre 2" → "Chapitre 4") : au swipe au-delà de
    // la dernière page (page fantôme ci-dessus), onNextChapter() fait
    // avancer le chapitre côté parent, mais rien ne remettait
    // `pagerState` à la page 0 — contrairement au mode SCROLL
    // (ReaderScreen, `scrollState.scrollToItem(0)` sur changement de
    // chapitre). Une première version de ce correctif utilisait un
    // `LaunchedEffect(chapter?.index)` SÉPARÉ pour ce reset : le
    // changement de chapitre pouvait alors faire recomposer/relancer cet
    // effet-ci (`pagerState.currentPage, pageCount`) AVANT que l'effet de
    // reset n'ait eu la main (deux coroutines distinctes, ordre non
    // garanti) — avec `pageCount` déjà celui du NOUVEAU chapitre mais
    // `pagerState.currentPage` encore l'ancien index (page fantôme de
    // l'ancien chapitre), `currentPage >= pageCount` pouvait redevenir
    // vrai et redéclencher onNextChapter() une seconde fois, sautant le
    // chapitre qui vient tout juste de s'ouvrir. Le détecteur de
    // changement de chapitre est donc fusionné dans CET effet, comme
    // première instruction séquentielle d'une seule et même coroutine :
    // aucune autre branche de cet effet ne peut s'exécuter avant que le
    // reset n'ait eu lieu.
    //
    // Bug réel trouvé sur appareil (clignotement frénétique après un long
    // défilement puis bascule SCROLL → PAGED) : `previousChapterIndex`
    // était initialisé à `chapter?.index`, donc la TOUTE PREMIÈRE
    // composition du pager n'était PAS traitée comme un changement de
    // chapitre — l'effet émettait alors `onManualPageChange` pour la page
    // 0 (ramenant `currentSentenceIndex`, hérité du défilement, à la
    // première phrase) DANS LA MÊME phase que l'effet d'ancrage qui, lui,
    // scrolle vers la page de la position profonde. Deux coroutines aux
    // objectifs contraires (page 0 vs page profonde) s'invalidaient
    // mutuellement en boucle : le clignotement observé. En partant de
    // `null`, la première composition emprunte la branche « changement de
    // chapitre » (reset du pager, AUCUNE émission) et laisse l'effet
    // d'ancrage positionner seul le pager — même chemin, déjà éprouvé,
    // que le changement de chapitre réel.
    var previousChapterIndex by remember { mutableStateOf<Int?>(null) }
    // Même correctif, second versant : quand la mesure COMPLÈTE arrive
    // (mesure progressive 3a.3), `pageCount` change sans que l'utilisateur
    // n'ait swipé. Sans cette garde, l'effet émettait alors
    // `onManualPageChange` pour la page courante — ce qui écrasait la
    // position de reprise (`currentSentenceIndex` profond) AVANT que
    // l'effet d'ancrage n'ait pu positionner le pager. Un changement de
    // `pageCount` n'est jamais un swipe : on le détecte et on s'abstient
    // d'émettre.
    var previousPageCount by remember { mutableStateOf(-1) }

    // Validation de page sur `settledPage`, jamais `currentPage` : ce dernier
    // bascule dès que le doigt dépasse la moitié de l'écran, ce qui
    // déclenchait vibration, remontée de position au ViewModel et
    // recomposition complète du Lecteur EN PLEINE animation de la page —
    // l'instant précis où une frame perdue se voit le plus.
    // `settledPage` lu par un composable dédié : lu ici, il recomposerait tout le contenu paginé à
    // chaque page posée. L'effet démarre toujours après la recomposition, pager à jour.
    ObservedEffect({ pagerState.settledPage }, chapter?.index, pageCount) { settled ->
        if (chapter?.index != previousChapterIndex) {
            previousChapterIndex = chapter?.index
            previousPageCount = pageCount
            programmaticTargetPage = null
            // Le pager d'un chapitre naît sur sa page d'arrivée (la dernière en revenant en
            // arrière) : aucun défilement ne la remonterait ensuite au compteur.
            onPageChanged((settled - leading).takeIf { it in 0 until pageCount } ?: 0)
            if (pendingChapterLanding?.let {
                    it.chapterIndex == chapter?.index && it.page == ChapterLandingPage.FIRST_PAGE
                } == true
            ) {
                pendingChapterLanding = null
            }
            return@ObservedEffect
        }
        if (pageCount != previousPageCount) {
            previousPageCount = pageCount
            // Le numéro de page suit quand même un déplacement arrivé en même temps (ancrage).
            (settled - leading).takeIf { it in 0 until pageCount }?.let(onPageChanged)
            return@ObservedEffect
        }
        // Remonte la page réellement affichée — swipe manuel inclus,
        // pas seulement la progression pilotée par le TTS. Bug réel
        // trouvé sur appareil (lot 3b) : le compteur de la ligne de
        // statut restait figé à 1 pendant un swipe manuel, puisque
        // rien ne faisait remonter la position du pager avant ceci.
        // Posé sur une page de seuil : le chapitre voisin prend le relais.
        if (previousIndex != null && settled == 0) {
            haptics.tick()
            // Le chapitre précédent s'ouvre sur sa fin : attendre sa mesure, sans quoi on
            // arriverait au début avant d'y sauter. Bornée, au cas où son contenu tarderait.
            withTimeoutOrNull(THRESHOLD_WAIT_MS) {
                snapshotFlow { pagination.completeMeasurement(previousIndex) != null }.first { it }
            }
            pendingChapterLanding = PendingChapterLanding(previousIndex, ChapterLandingPage.LAST_PAGE)
            latestOnPrevious.value()
            return@ObservedEffect
        }
        if (nextIndex != null && settled == leading + pageCount) {
            haptics.tick()
            pendingChapterLanding = PendingChapterLanding(nextIndex, ChapterLandingPage.FIRST_PAGE)
            latestOnNext.value()
            return@ObservedEffect
        }
        val page = settled - leading
        onPageChanged(page)

        val wasProgrammatic = programmaticTargetPage == settled
        programmaticTargetPage = null
        if (!wasProgrammatic && chapter != null) {
            // P5 — le cran haptique de la page tournée est posé ICI, dans la
            // branche du swipe MANUEL, et pas sur `onPageChanged` ci-dessus :
            // ce dernier suit aussi les changements de page pilotés par la
            // narration, qui feraient vibrer l'appareil en continu pendant
            // une écoute — précisément quand l'utilisateur ne le touche pas.
            haptics.tick()
            emitPageStart(page)
        }
    }

    // Ancrage de position (3a.1) : capturer currentSentenceIndex et
    // repositionner via pageIndexAt à chaque recalcul de pagination
    // (rotation, taille de police...) — jamais un index de page persisté.
    //
    // Ne réagit QU'à une mesure complète (isMeasurementComplete) : pendant
    // la mesure progressive (3a.3), `pageIndexAt` peut renvoyer
    // `pages.lastIndex` pour une phrase profonde non encore mesurée —
    // se recaler sur lui ferait sauter le pager vers la dernière page du
    // préfixe (page fausse, voire page vide). La remesure HUD (autrefois
    // cause de clignotement) a par ailleurs été supprimée à la racine
    // (ReaderScreen : HUD en overlay, zone de lecture à hauteur constante).
    // Indice de phrase lu par un composable dédié, pour la même raison : il change à chaque page tournée.
    val latestCurrentSentenceIndex = rememberUpdatedState(currentSentenceIndex)
    ObservedEffect({ currentSentenceIndex() }, chapter?.index, pagination.measurement) { currentSentenceIndex ->
        val landing = pendingChapterLanding
        if (chapter != null && landing?.chapterIndex == chapter.index &&
            landing.page == ChapterLandingPage.LAST_PAGE
        ) {
            // La mesure complète de CE chapitre : `isMeasurementComplete` peut encore lire celle du
            // chapitre quitté, et la dernière page d'une pagination partielle n'est pas la fin.
            if (pagination.completeMeasurement(chapter.index) == null) return@ObservedEffect
            pendingChapterLanding = null
            val lastPage = (pagination.pageCount(chapter.index) - 1).coerceAtLeast(0)
            if (pagerState.currentPage != lastPage + leading) scrollToPageProgrammatically(lastPage, animate = false)
            emitPageStart(lastPage)
            return@ObservedEffect
        }
        if (currentSentenceIndex == lastManuallyEmittedSentenceIndex) {
            // Écho de notre propre swipe (voir commentaire ci-dessus) :
            // le pager est déjà à la bonne page, ne pas le contredire.
            lastManuallyEmittedSentenceIndex = null
            return@ObservedEffect
        }
        if (chapter != null && pagination.measurement != null && pageCount > 0 &&
            pagination.isMeasurementComplete(chapter)
        ) {
            val targetPage = pagination.pageIndexAt(chapter.index, currentSentenceIndex, currentCharOffset())
            if (pagerState.currentPage != targetPage + leading) {
                scrollToPageProgrammatically(targetPage, animate = false)
            }
        }
    }

    // `pagination.measurement` (State) ne bénéficie pas du smart cast
    // Kotlin après un null-check — capturer une copie locale non
    // nullable partout où c'est nécessaire.
    // La mesure complète d'abord : à l'entrée dans un voisin, `measurement` est encore celle du
    // chapitre quitté le temps d'une image, quand la page d'arrivée est déjà dessinée.
    val currentMeasurement = chapter?.let { pagination.completeMeasurement(it.index) } ?: pagination.measurement

    // Offset absolu (chapitre) du mot prononcé, DÉRIVÉ hors composition :
    // seuls le dessin des pages et le suivi de page ci-dessous le lisent.
    val latestMeasurement = rememberUpdatedState(currentMeasurement)
    val absoluteHighlightedRange = remember(highlightedWordRange, narratedSentenceRange) {
        derivedStateOf {
            val wordRange = highlightedWordRange.value ?: return@derivedStateOf null
            val measurement = latestMeasurement.value ?: return@derivedStateOf null
            val sentenceIndex = latestCurrentSentenceIndex.value()
            if (sentenceIndex !in measurement.sentenceStartOffsets.indices) return@derivedStateOf null
            val sentenceStart = measurement.sentenceStartOffsets[sentenceIndex]
            val sentenceEnd = narratedSentenceRange.value?.last
            val absStart = sentenceStart + wordRange.first
            val absEnd = sentenceStart + wordRange.last
            if (wordRange.first < 0 || (sentenceEnd != null && absEnd > sentenceEnd)) return@derivedStateOf null
            absStart..absEnd
        }
    }

    // Design validé (revue du lot 3a) : une phrase à cheval sur deux
    // pages reste indexée sur la page où elle commence (pageIndexAt),
    // mais le mot effectivement prononcé peut être rendu sur la page
    // suivante. On bascule alors le pager sur l'offset absolu du mot,
    // pas sur l'index de phrase — sinon le surlignage deviendrait
    // invisible (rendu sur une page non affichée) sans que rien ne le
    // signale.
    // `collectLatest` : un nouveau mot annule l'animation vers la page du
    // précédent, comme le faisait la relance d'effet à chaque mot.
    LaunchedEffect(chapter?.index) {
        val chapterIndex = chapter?.index ?: return@LaunchedEffect
        snapshotFlow { absoluteHighlightedRange.value }.collectLatest { range ->
            if (range == null) return@collectLatest
            val wordPage = pagination.pageIndexAtOffset(chapterIndex, range.first)
            if (wordPage >= 0 && wordPage != pagerState.currentPage - leading) {
                scrollToPageProgrammatically(wordPage, animate = true)
            }
        }
    }

    // Lus en phase de dessin par PageBlock, jamais en paramètre de
    // composable : un mot prononcé ne doit invalider que le dessin.
    val highlightedRangeState: State<IntRange?> = absoluteHighlightedRange

    // Déjà en offsets de caractère absolus (calés sur des bornes de mot
    // par PageBlock), aucune conversion à faire ici.
    val freeSelectedRangeState = rememberUpdatedState(freeSelectedRange)

    var pagerSizePx by remember { mutableStateOf(IntSize.Zero) }

    // Position du dernier appui (x, y), lue en passe Initial sans rien consommer.
    val lastDown = remember { floatArrayOf(-1f, -1f) }
    // Tours de page (taps, touches de volume) joués par l'effet du pager affiché : un rappel
    // gardé par une page qui saute sa recomposition ne vise jamais un pager ou un scope périmés.
    val pageTurns = remember { Channel<Int>(Channel.UNLIMITED) }
    // Tour de page au tap : court et sans rebond ; un tap pendant l'animation part de la page visée.
    val pageTurnSpec = rememberUpdatedState<FiniteAnimationSpec<Float>>(
        if (reduceMotion) tween(durationMillis = 0) else Motion.tween(PAGE_TURN_MS),
    )
    LaunchedEffect(pagerState) {
        for (delta in pageTurns) {
            // Pages de seuil comprises : au bord du chapitre, la page tourne vers le voisin.
            val target = pagerState.targetPage + delta
            if (target in 0 until pagerState.pageCount) {
                launch { pagerState.animateScrollToPage(target, animationSpec = pageTurnSpec.value) }
            }
        }
    }
    LaunchedEffect(pageTurnRequests) { pageTurnRequests.collect { delta -> pageTurns.trySend(delta) } }

    val latestOnClick = rememberUpdatedState(onClick)
    val latestPagesRightToLeft = rememberUpdatedState(pagesRightToLeft)
    val latestTapZones = rememberUpdatedState(tapZones)
    fun lastDownDelta(zones: PageTapZones): Int? = pageTurnDeltaAtTap(
        lastDown[0], lastDown[1], pagerSizePx.width.toFloat(), pagerSizePx.height.toFloat(),
        zones, latestPagesRightToLeft.value,
    )
    val onPageTap: () -> Unit = remember {
        {
            val delta = lastDownDelta(latestTapZones.value)
            lastDown[0] = -1f
            if (delta == null) latestOnClick.value() else pageTurns.trySend(delta)
        }
    }
    val latestOnAnnotationTapped = rememberUpdatedState(onAnnotationTapped)
    val onPageAnnotationTap: (Annotation, Rect?) -> Unit = remember {
        { annotation, bounds ->
            if (lastDownDelta(latestTapZones.value.overAnnotation()) != null) {
                onPageTap()
            } else {
                lastDown[0] = -1f
                latestOnAnnotationTapped.value(annotation, bounds)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { pagerSizePx = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    lastDown[0] = down.position.x
                    lastDown[1] = down.position.y
                    // Tap resté libre (marges, zone vide d'une page, pages de seuil) : en passe Main,
                    // après la page et le pager, avant le `clickable` du Lecteur qui basculerait le HUD.
                    val first = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == down.id }
                    if (first == null || first.isConsumed) return@awaitEachGesture
                    first.consume()
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Main).changes
                            .firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed || change.isOutOfBounds(size, extendedTouchPadding)) break
                        if (!change.pressed) {
                            change.consume()
                            onPageTap()
                            break
                        }
                    }
                }
            },
    ) {
        HorizontalPager(
            state = pagerState,
            // Un glissement court suffit à tourner la page, jamais plus d'une à la fois, sans rebond.
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(1),
                snapAnimationSpec = if (reduceMotion) tween(durationMillis = 0) else Motion.gestureSpring(Spring.DampingRatioNoBouncy, PAGE_SNAP_STIFFNESS),
                snapPositionalThreshold = PAGE_SNAP_THRESHOLD,
            ),
            modifier = modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            reverseLayout = pagesRightToLeft,
        ) { pagerPage ->
            Box(modifier = Modifier.fillMaxSize().padding(contentPadding)) {
                val pageIndex = pagerPage - leading
                val isDisplayedPage by remember(pagerState, pagerPage) {
                    derivedStateOf { pagerPage == pagerState.settledPage }
                }
                if (pageIndex < 0 || pageIndex >= pageCount) {
                    val neighbor = if (pageIndex < 0) previousIndex else nextIndex
                    if (neighbor != null) {
                        // Première page du chapitre suivant : elle a son espace de tête, sauf en double page, où sa colonne le porte.
                        val topSpacePx = if (pageIndex < 0 || pagination.columns > 1) 0f else pagination.pageColumns(neighbor, 0).firstOrNull()?.topSpacePx ?: 0f
                        PageTopSpace(topSpacePx) {
                            ThresholdPage(
                                pagination = pagination,
                                chapterIndex = neighbor,
                                atEnd = pageIndex < 0,
                                textStyle = renderTextStyle,
                                annotations = annotations,
                                publicationId = publicationId,
                                columnGap = contentPadding * 2,
                                rightToLeft = pagesRightToLeft,
                            )
                        }
                    }
                } else if (chapter != null && currentMeasurement != null && pagination.columns > 1) {
                    val linkColor = LocalLinkColor.current
                    val bookColors = LocalBookTextColors.current
                    CompositionLocalProvider(LocalVisibleTextRegistry provides selectionRegistry.takeIf { isDisplayedPage }) {
                        SpreadColumns(
                            columns = pagination.pageColumns(chapter.index, pageIndex),
                            columnCount = pagination.columns,
                            gap = contentPadding * 2,
                            onTap = onPageTap,
                            rightToLeft = pagesRightToLeft,
                        ) { column ->
                            if (column.segments.any { it is PageContentSegment.Figure }) {
                                PagedMixedPage(
                                    segments = column.segments,
                                    measurement = currentMeasurement,
                                    chapterIndex = currentChapterIndex,
                                    annotations = annotations,
                                    publicationId = publicationId,
                                    textStyle = renderTextStyle,
                                    highlightedRange = highlightedRangeState,
                                    narratedSentenceRange = narratedSentenceRange,
                                    narrationColors = narrationColors,
                                    reduceMotion = reduceMotion,
                                    isDisplayedPage = isDisplayedPage,
                                    isReadingRulerEnabled = isReadingRulerEnabled,
                                    onCurrentLineY = onCurrentLineY,
                                    freeSelectedRange = freeSelectedRangeState,
                                    onFreeSelectionChanged = onFreeSelectionChanged,
                                    onFreeSelectionCleared = onFreeSelectionCleared,
                                    onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                    onClick = onPageTap,
                                    onAnnotationTapped = onPageAnnotationTap,
                                )
                            } else if (currentMeasurement.hasOwnLayoutIn(column.offsetRange)) {
                                PagedTextFlow(
                                    measurement = currentMeasurement,
                                    offsetRange = column.offsetRange,
                                    chapterIndex = currentChapterIndex,
                                    annotations = annotations,
                                    publicationId = publicationId,
                                    textStyle = renderTextStyle,
                                    highlightedRange = highlightedRangeState,
                                    narratedSentenceRange = narratedSentenceRange,
                                    narrationColors = narrationColors,
                                    reduceMotion = reduceMotion,
                                    isDisplayedPage = isDisplayedPage,
                                    isReadingRulerEnabled = isReadingRulerEnabled,
                                    onCurrentLineY = onCurrentLineY,
                                    freeSelectedRange = freeSelectedRangeState,
                                    onFreeSelectionChanged = onFreeSelectionChanged,
                                    onFreeSelectionCleared = onFreeSelectionCleared,
                                    onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                    onClick = onPageTap,
                                    onAnnotationTapped = onPageAnnotationTap,
                                )
                            } else if (!column.offsetRange.isEmpty()) {
                                val columnText = remember(currentMeasurement, column.offsetRange, annotations, linkColor, bookColors) {
                                    buildPageAnnotatedString(
                                        full = currentMeasurement.annotatedString,
                                        pageOffsetRange = column.offsetRange,
                                        chapterIndex = currentChapterIndex,
                                        annotations = annotations,
                                    ).withTextColors(linkColor, bookColors)
                                }
                                PageBlock(
                                    pageText = columnText,
                                    publicationId = publicationId,
                                    pageOffsetRange = column.offsetRange,
                                    textStyle = renderTextStyle,
                                    highlightedRange = highlightedRangeState,
                                    narratedSentenceRange = narratedSentenceRange,
                                    narrationColors = narrationColors,
                                    reduceMotion = reduceMotion,
                                    isDisplayedPage = isDisplayedPage,
                                    isReadingRulerEnabled = isReadingRulerEnabled,
                                    onCurrentLineY = onCurrentLineY,
                                    freeSelectedRange = freeSelectedRangeState,
                                    onFreeSelectionChanged = onFreeSelectionChanged,
                                    onFreeSelectionCleared = onFreeSelectionCleared,
                                    onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                    onClick = onPageTap,
                                    annotations = annotations,
                                    chapterIndex = currentChapterIndex,
                                    onAnnotationTapped = onPageAnnotationTap,
                                )
                            }
                        }
                    }
                } else if (chapter != null && currentMeasurement != null) {
                    PageTopSpace(pagination.pageColumns(chapter.index, pageIndex).firstOrNull()?.topSpacePx ?: 0f) {
                        val pageImage = pagination.pageImage(chapter.index, pageIndex)
                        val pageOffsetRange = pagination.pageOffsetRange(chapter.index, pageIndex)
                        val pageSegments = pagination.pageSegments(chapter.index, pageIndex)
                        if (pageSegments.any { it is PageContentSegment.Figure }) {
                            CompositionLocalProvider(LocalVisibleTextRegistry provides selectionRegistry.takeIf { isDisplayedPage }) {
                                PagedMixedPage(
                                    segments = pageSegments,
                                    measurement = currentMeasurement,
                                    chapterIndex = currentChapterIndex,
                                    annotations = annotations,
                                    publicationId = publicationId,
                                    textStyle = renderTextStyle,
                                    highlightedRange = highlightedRangeState,
                                    narratedSentenceRange = narratedSentenceRange,
                                    narrationColors = narrationColors,
                                    reduceMotion = reduceMotion,
                                    isDisplayedPage = isDisplayedPage,
                                    isReadingRulerEnabled = isReadingRulerEnabled,
                                    onCurrentLineY = onCurrentLineY,
                                    freeSelectedRange = freeSelectedRangeState,
                                    onFreeSelectionChanged = onFreeSelectionChanged,
                                    onFreeSelectionCleared = onFreeSelectionCleared,
                                    onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                    onClick = onPageTap,
                                    onAnnotationTapped = onPageAnnotationTap,
                                )
                            }
                        } else if (pageImage != null) {
                            PagedImage(image = pageImage, publicationId = publicationId, onClick = onPageTap)
                        } else if (currentMeasurement.hasOwnLayoutIn(pageOffsetRange)) {
                            CompositionLocalProvider(LocalVisibleTextRegistry provides selectionRegistry.takeIf { isDisplayedPage }) {
                                Box(modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onPageTap() } }) {
                                    PagedTextFlow(
                                        measurement = currentMeasurement,
                                        offsetRange = pageOffsetRange,
                                        chapterIndex = currentChapterIndex,
                                        annotations = annotations,
                                        publicationId = publicationId,
                                        textStyle = renderTextStyle,
                                        highlightedRange = highlightedRangeState,
                                        narratedSentenceRange = narratedSentenceRange,
                                        narrationColors = narrationColors,
                                        reduceMotion = reduceMotion,
                                        isDisplayedPage = isDisplayedPage,
                                        isReadingRulerEnabled = isReadingRulerEnabled,
                                        onCurrentLineY = onCurrentLineY,
                                        freeSelectedRange = freeSelectedRangeState,
                                        onFreeSelectionChanged = onFreeSelectionChanged,
                                        onFreeSelectionCleared = onFreeSelectionCleared,
                                        onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                        onClick = onPageTap,
                                        onAnnotationTapped = onPageAnnotationTap,
                                    )
                                }
                            }
                        } else if (!pageOffsetRange.isEmpty()) {
                            val linkColor = LocalLinkColor.current
                            val bookColors = LocalBookTextColors.current
                            val pageText = remember(currentMeasurement, pageOffsetRange, annotations, linkColor, bookColors) {
                                buildPageAnnotatedString(
                                    full = currentMeasurement.annotatedString,
                                    pageOffsetRange = pageOffsetRange,
                                    chapterIndex = currentChapterIndex,
                                    annotations = annotations,
                                ).withTextColors(linkColor, bookColors)
                            }
                            CompositionLocalProvider(LocalVisibleTextRegistry provides selectionRegistry.takeIf { isDisplayedPage }) {
                            PageBlock(
                                pageText = pageText,
                                publicationId = publicationId,
                                pageOffsetRange = pageOffsetRange,
                                textStyle = renderTextStyle,
                                highlightedRange = highlightedRangeState,
                                narratedSentenceRange = narratedSentenceRange,
                                narrationColors = narrationColors,
                                reduceMotion = reduceMotion,
                                // `settledPage` : la page affichée change une fois la
                                // page posée, pas à mi-geste (trois pages recomposées
                                // pendant l'animation sinon).
                                isDisplayedPage = isDisplayedPage,
                                isReadingRulerEnabled = isReadingRulerEnabled,
                                onCurrentLineY = onCurrentLineY,
                                freeSelectedRange = freeSelectedRangeState,
                                onFreeSelectionChanged = onFreeSelectionChanged,
                                onFreeSelectionCleared = onFreeSelectionCleared,
                                onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                onClick = onPageTap,
                                annotations = annotations,
                                chapterIndex = currentChapterIndex,
                                onAnnotationTapped = onPageAnnotationTap,
                            )
                            }
                        }
                    }
            }
        }
        }

        if (selectionRegistry != null) {
            var isDraggingHandle by remember { mutableStateOf(false) }
            val currentOnGestureChanged by rememberUpdatedState(onSelectionGestureChanged)
            LaunchedEffect(Unit) {
                snapshotFlow { isDraggingHandle || pagerState.isScrollInProgress }.collect { currentOnGestureChanged(it) }
            }
            SelectionHandlesOverlay(
                registry = selectionRegistry,
                listState = null,
                selection = freeSelectedRangeState.value,
                onSelectionChanged = onFreeSelectionChanged,
                onDraggingChanged = { isDraggingHandle = it },
            )
        }
    }
}

/** Contenu d'une page sous [topSpacePx] laissés vides : l'espace en tête du chapitre, sur sa première page. */
@Composable
private fun PageTopSpace(topSpacePx: Float, content: @Composable () -> Unit) {
    if (topSpacePx <= 0f) {
        content()
        return
    }
    Box(modifier = Modifier.fillMaxSize().padding(top = with(LocalDensity.current) { topSpacePx.toDp() })) { content() }
}

/**
 * Colonnes d'une double page côte à côte, chacune à la largeur où son texte a été mesuré
 * ([com.inktone.feature.reader.pagination.PaginationStyleKey.columnWidthPx]) : la place d'une
 * colonne manquante, en fin de chapitre, reste vide.
 */
@Composable
private fun SpreadColumns(
    columns: List<PageColumn>,
    columnCount: Int,
    gap: Dp,
    onTap: () -> Unit,
    rightToLeft: Boolean = false,
    content: @Composable (PageColumn) -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } }) {
        // De droite à gauche, la première page de la double page est celle de droite.
        val order = if (rightToLeft) (columnCount - 1 downTo 0) else (0 until columnCount)
        for ((position, index) in order.withIndex()) {
            if (position > 0) Spacer(Modifier.width(gap))
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                columns.getOrNull(index)?.let { column -> PageTopSpace(column.topSpacePx) { content(column) } }
            }
        }
    }
}

/**
 * Page de seuil : la dernière page du chapitre précédent ([atEnd]) ou la première du suivant,
 * dessinée comme elle le sera en y entrant. Vide tant que ce chapitre n'est pas mesuré.
 */
@Composable
private fun ThresholdPage(
    pagination: ChapterPaginationState,
    chapterIndex: Int,
    atEnd: Boolean,
    textStyle: TextStyle,
    annotations: List<Annotation>,
    publicationId: String?,
    /** Écart entre les colonnes d'une double page. */
    columnGap: Dp = 0.dp,
    rightToLeft: Boolean = false,
) {
    val measurement = pagination.completeMeasurement(chapterIndex)
    if (measurement == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = textStyle.color.copy(alpha = 0.5f))
        }
        return
    }
    val pageIndex = if (atEnd) (pagination.pageCount(chapterIndex) - 1).coerceAtLeast(0) else 0
    if (pagination.columns > 1) {
        val none = remember { mutableStateOf<IntRange?>(null) }
        val linkColor = LocalLinkColor.current
        SpreadColumns(
            columns = pagination.pageColumns(chapterIndex, pageIndex),
            columnCount = pagination.columns,
            gap = columnGap,
            onTap = {},
            rightToLeft = rightToLeft,
        ) { column ->
            if (column.segments.any { it is PageContentSegment.Figure }) {
                PagedMixedPage(
                    segments = column.segments, measurement = measurement, chapterIndex = chapterIndex,
                    annotations = annotations, publicationId = publicationId, textStyle = textStyle,
                    highlightedRange = none, narratedSentenceRange = none, narrationColors = NarrationColors.None,
                    reduceMotion = true, isDisplayedPage = false, isReadingRulerEnabled = false, onCurrentLineY = {},
                    freeSelectedRange = none, onFreeSelectionChanged = { _, _ -> }, onFreeSelectionCleared = {},
                    onSelectionStartedAwayFrom = {}, onClick = {},
                )
            } else if (!column.offsetRange.isEmpty()) {
                PagedTextFlow(
                    measurement = measurement, offsetRange = column.offsetRange, chapterIndex = chapterIndex,
                    annotations = annotations, publicationId = publicationId, textStyle = textStyle,
                    highlightedRange = none, narratedSentenceRange = none, narrationColors = NarrationColors.None,
                    reduceMotion = true, isDisplayedPage = false, isReadingRulerEnabled = false, onCurrentLineY = {},
                    freeSelectedRange = none, onFreeSelectionChanged = { _, _ -> }, onFreeSelectionCleared = {},
                    onSelectionStartedAwayFrom = {}, onClick = {},
                )
            }
        }
        return
    }
    val image = pagination.pageImage(chapterIndex, pageIndex)
    val segments = pagination.pageSegments(chapterIndex, pageIndex)
    if (segments.any { it is PageContentSegment.Figure }) {
        PagedMixedPage(
            segments = segments,
            measurement = measurement,
            chapterIndex = chapterIndex,
            annotations = annotations,
            publicationId = publicationId,
            textStyle = textStyle,
            highlightedRange = remember { mutableStateOf(null) },
            narratedSentenceRange = remember { mutableStateOf(null) },
            narrationColors = NarrationColors.None,
            reduceMotion = true,
            isDisplayedPage = false,
            isReadingRulerEnabled = false,
            onCurrentLineY = {},
            freeSelectedRange = remember { mutableStateOf(null) },
            onFreeSelectionChanged = { _, _ -> },
            onFreeSelectionCleared = {},
            onSelectionStartedAwayFrom = {},
            onClick = {},
        )
        return
    }
    if (image != null) {
        PagedImage(image = image, publicationId = publicationId, onClick = {})
        return
    }
    val pageOffsetRange = pagination.pageOffsetRange(chapterIndex, pageIndex)
    if (pageOffsetRange.isEmpty()) return
    if (measurement.hasOwnLayoutIn(pageOffsetRange)) {
        val none = remember { mutableStateOf<IntRange?>(null) }
        PagedTextFlow(
            measurement = measurement,
            offsetRange = pageOffsetRange,
            chapterIndex = chapterIndex,
            annotations = annotations,
            publicationId = publicationId,
            textStyle = textStyle,
            highlightedRange = none,
            narratedSentenceRange = none,
            narrationColors = NarrationColors.None,
            reduceMotion = true,
            isDisplayedPage = false,
            isReadingRulerEnabled = false,
            onCurrentLineY = {},
            freeSelectedRange = none,
            onFreeSelectionChanged = { _, _ -> },
            onFreeSelectionCleared = {},
            onSelectionStartedAwayFrom = {},
            onClick = {},
        )
        return
    }
    val linkColor = LocalLinkColor.current
    val bookColors = LocalBookTextColors.current
    val pageText = remember(measurement, pageOffsetRange, annotations, linkColor, bookColors) {
        buildPageAnnotatedString(
            full = measurement.annotatedString,
            pageOffsetRange = pageOffsetRange,
            chapterIndex = chapterIndex,
            annotations = annotations,
        ).withTextColors(linkColor, bookColors)
    }
    val none = remember { mutableStateOf<IntRange?>(null) }
    PageBlock(
        pageText = pageText,
        publicationId = publicationId,
        pageOffsetRange = pageOffsetRange,
        textStyle = textStyle,
        highlightedRange = none,
        narratedSentenceRange = none,
        narrationColors = NarrationColors.None,
        reduceMotion = true,
        isDisplayedPage = false,
        isReadingRulerEnabled = false,
        onCurrentLineY = {},
        freeSelectedRange = none,
        onFreeSelectionChanged = { _, _ -> },
        onFreeSelectionCleared = {},
        onSelectionStartedAwayFrom = {},
        onClick = {},
    )
}

/**
 * Page d'illustration du mode paginé (audit UX D48) : l'image entière, mise à
 * l'échelle de la page. Un tap bascule les commandes, comme sur une page de texte ;
 * un appui long l'ouvre dans la visionneuse.
 */
@Composable
private fun PagedImage(
    image: BookBlock.ImageBlock,
    publicationId: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    Box(
        modifier = modifier
            .bookImageGestures(image.href, image.alt, onClick)
            .semantics { image.alt?.let { contentDescription = it } },
        contentAlignment = Alignment.Center,
    ) {
        if (!publicationId.isNullOrEmpty()) {
            AsyncImage(
                model = EpubImageKey(publicationId, image.href),
                contentDescription = image.alt,
                contentScale = ContentScale.Fit,
                colorFilter = LocalReaderImageFilter.current,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun PagedMixedPage(
    segments: List<PageContentSegment>,
    measurement: ChapterMeasurement,
    chapterIndex: Int,
    annotations: List<Annotation>,
    publicationId: String?,
    textStyle: TextStyle,
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    narrationColors: NarrationColors,
    reduceMotion: Boolean,
    isDisplayedPage: Boolean,
    isReadingRulerEnabled: Boolean,
    onCurrentLineY: (Dp) -> Unit,
    freeSelectedRange: State<IntRange?>,
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit,
    onFreeSelectionCleared: () -> Unit,
    onSelectionStartedAwayFrom: (IntRange) -> Unit,
    onClick: () -> Unit,
    onAnnotationTapped: (Annotation, Rect?) -> Unit = { _, _ -> },
) {
    val density = LocalDensity.current
    Column(modifier = Modifier.fillMaxSize()) {
        segments.forEach { segment ->
            when (segment) {
                is PageContentSegment.Text -> {
                    PagedTextFlow(
                        measurement = measurement,
                        offsetRange = segment.offsetRange,
                        chapterIndex = chapterIndex,
                        annotations = annotations,
                        publicationId = publicationId,
                        textStyle = textStyle,
                        highlightedRange = highlightedRange,
                        narratedSentenceRange = narratedSentenceRange,
                        narrationColors = narrationColors,
                        reduceMotion = reduceMotion,
                        isDisplayedPage = isDisplayedPage,
                        isReadingRulerEnabled = isReadingRulerEnabled,
                        onCurrentLineY = onCurrentLineY,
                        freeSelectedRange = freeSelectedRange,
                        onFreeSelectionChanged = onFreeSelectionChanged,
                        onFreeSelectionCleared = onFreeSelectionCleared,
                        onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                        onClick = onClick,
                        onAnnotationTapped = onAnnotationTapped,
                    )
                }

                is PageContentSegment.Figure -> {
                    val image = measurement.images.getOrNull(segment.imageIndex) ?: return@forEach
                    if (segment.gapBeforePx > 0f) {
                        Spacer(Modifier.height(with(density) { segment.gapBeforePx.toDp() }))
                    }
                    if (segment.captionBeforeImage) {
                        segment.captionOffsetRange?.let { captionRange ->
                            PagedTextSegment(
                                measurement = measurement,
                                offsetRange = captionRange,
                                chapterIndex = chapterIndex,
                                annotations = annotations,
                                publicationId = publicationId,
                                textStyle = textStyle,
                                highlightedRange = highlightedRange,
                                narratedSentenceRange = narratedSentenceRange,
                                narrationColors = narrationColors,
                                reduceMotion = reduceMotion,
                                isDisplayedPage = isDisplayedPage,
                                isReadingRulerEnabled = isReadingRulerEnabled,
                                onCurrentLineY = onCurrentLineY,
                                freeSelectedRange = freeSelectedRange,
                                onFreeSelectionChanged = onFreeSelectionChanged,
                                onFreeSelectionCleared = onFreeSelectionCleared,
                                onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                onClick = onClick,
                                onAnnotationTapped = onAnnotationTapped,
                            )
                            if (segment.captionGapPx > 0f) {
                                Spacer(Modifier.height(with(density) { segment.captionGapPx.toDp() }))
                            }
                        }
                    }
                    PagedImage(
                        image = image,
                        publicationId = publicationId,
                        onClick = onClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(with(density) { segment.imageHeightPx.toDp() }),
                    )
                    if (!segment.captionBeforeImage) segment.captionOffsetRange?.let { captionRange ->
                        if (segment.captionGapPx > 0f) {
                            Spacer(Modifier.height(with(density) { segment.captionGapPx.toDp() }))
                        }
                        PagedTextSegment(
                            measurement = measurement,
                            offsetRange = captionRange,
                            chapterIndex = chapterIndex,
                            annotations = annotations,
                            publicationId = publicationId,
                            textStyle = textStyle,
                            highlightedRange = highlightedRange,
                            narratedSentenceRange = narratedSentenceRange,
                            narrationColors = narrationColors,
                            reduceMotion = reduceMotion,
                            isDisplayedPage = isDisplayedPage,
                            isReadingRulerEnabled = isReadingRulerEnabled,
                            onCurrentLineY = onCurrentLineY,
                            freeSelectedRange = freeSelectedRange,
                            onFreeSelectionChanged = onFreeSelectionChanged,
                            onFreeSelectionCleared = onFreeSelectionCleared,
                            onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                            onClick = onClick,
                            onAnnotationTapped = onAnnotationTapped,
                        )
                    }
                    if (segment.gapAfterPx > 0f) {
                        Spacer(Modifier.height(with(density) { segment.gapAfterPx.toDp() }))
                    }
                }
            }
        }
    }
}

/** Vrai si [range] touche une partie mise en page à sa propre largeur : rangée de tableau, paragraphe en retrait de fin. */
private fun ChapterMeasurement.hasOwnLayoutIn(range: IntRange): Boolean =
    !range.isEmpty() && (tableRows.map { it.offsetRange } + narrowedBlocks.map { it.offsetRange })
        .any { it.first <= range.last && it.last >= range.first }

/**
 * Texte d'une plage de page, ses rangées de tableau dessinées en grille et ses paragraphes en
 * retrait de fin à leur largeur : chaque partie garde la hauteur que la mesure lui a donnée
 * ([ChapterMeasurement.tableRows], [ChapterMeasurement.narrowedBlocks]).
 */
@Composable
private fun PagedTextFlow(
    measurement: ChapterMeasurement,
    offsetRange: IntRange,
    chapterIndex: Int,
    annotations: List<Annotation>,
    publicationId: String?,
    textStyle: TextStyle,
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    narrationColors: NarrationColors,
    reduceMotion: Boolean,
    isDisplayedPage: Boolean,
    isReadingRulerEnabled: Boolean,
    onCurrentLineY: (Dp) -> Unit,
    freeSelectedRange: State<IntRange?>,
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit,
    onFreeSelectionCleared: () -> Unit,
    onSelectionStartedAwayFrom: (IntRange) -> Unit,
    onClick: () -> Unit,
    onAnnotationTapped: (Annotation, Rect?) -> Unit = { _, _ -> },
) {
    val spaces = remember(measurement) { measurement.separatorSpaces() }
    val parts = remember(measurement, offsetRange) {
        pageParts(offsetRange, measurement.tableRows, measurement.annotatedString, measurement.narrowedBlocks, spaces)
    }
    val density = LocalDensity.current
    Column(modifier = Modifier.fillMaxWidth()) {
        parts.forEach { part ->
            when (part) {
                is PagePart.Text -> PagedTextSegment(
                    measurement = measurement,
                    offsetRange = part.range,
                    chapterIndex = chapterIndex,
                    annotations = annotations,
                    publicationId = publicationId,
                    textStyle = textStyle,
                    highlightedRange = highlightedRange,
                    narratedSentenceRange = narratedSentenceRange,
                    narrationColors = narrationColors,
                    reduceMotion = reduceMotion,
                    isDisplayedPage = isDisplayedPage,
                    isReadingRulerEnabled = isReadingRulerEnabled,
                    onCurrentLineY = onCurrentLineY,
                    freeSelectedRange = freeSelectedRange,
                    onFreeSelectionChanged = onFreeSelectionChanged,
                    onFreeSelectionCleared = onFreeSelectionCleared,
                    onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                    onClick = onClick,
                    onAnnotationTapped = onAnnotationTapped,
                    modifier = part.narrowed?.let { block ->
                        val inset = with(density) { block.endIndentPx.toDp() }
                        Modifier.fillMaxWidth().then(if (block.endOnLeft) Modifier.absolutePadding(left = inset) else Modifier.absolutePadding(right = inset))
                    } ?: Modifier.fillMaxWidth(),
                )

                is PagePart.Gap -> Spacer(Modifier.height(with(density) { part.heightPx.toDp() }))

                is PagePart.Row -> {
                    val row = part.row
                    val openTable = LocalTableViewer.current?.let { open -> row.cutTableId?.let { id -> { open(id) } } }
                    val ruleColor = textStyle.color.takeOrElse { Color.Gray }.copy(alpha = TABLE_RULE_ALPHA)
                    var rowTopPx by remember(row) { mutableStateOf(0f) }
                    Box(
                        modifier = Modifier
                            .width(with(density) { row.widthPx.toDp() })
                            .height(with(density) { row.heightPx.toDp() })
                            .onGloballyPositioned { rowTopPx = it.positionInParent().y }
                            .cutTableEdge(row.cutTableId != null, row.isRtl, emPx(textStyle, density))
                            .drawBehind { drawTableRules(ruleColor, row.isFirstRow, row.ruleGapsPx) }
                            .padding(vertical = with(density) { row.paddingPx.toDp() }),
                    ) {
                        row.cells.forEach { placed ->
                            PagedTextSegment(
                                measurement = measurement,
                                offsetRange = placed.offsetRange,
                                chapterIndex = chapterIndex,
                                annotations = annotations,
                                publicationId = publicationId,
                                textStyle = textStyle.forTableCell(placed.cell),
                                highlightedRange = highlightedRange,
                                narratedSentenceRange = narratedSentenceRange,
                                narrationColors = narrationColors,
                                reduceMotion = reduceMotion,
                                isDisplayedPage = isDisplayedPage,
                                isReadingRulerEnabled = isReadingRulerEnabled,
                                onCurrentLineY = { y -> onCurrentLineY(with(density) { rowTopPx.toDp() } + y) },
                                freeSelectedRange = freeSelectedRange,
                                onFreeSelectionChanged = onFreeSelectionChanged,
                                onFreeSelectionCleared = onFreeSelectionCleared,
                                onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
                                onClick = openTable ?: onClick,
                                clickLabel = if (openTable != null) stringResource(R.string.table_viewer_open) else null,
                                onAnnotationTapped = onAnnotationTapped,
                                modifier = Modifier
                                    .offset { IntOffset(placed.xPx.roundToInt(), 0) }
                                    .width(with(density) { placed.widthPx.toDp() }),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagedTextSegment(
    measurement: ChapterMeasurement,
    offsetRange: IntRange,
    chapterIndex: Int,
    annotations: List<Annotation>,
    publicationId: String?,
    textStyle: TextStyle,
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    narrationColors: NarrationColors,
    reduceMotion: Boolean,
    isDisplayedPage: Boolean,
    isReadingRulerEnabled: Boolean,
    onCurrentLineY: (Dp) -> Unit,
    freeSelectedRange: State<IntRange?>,
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit,
    onFreeSelectionCleared: () -> Unit,
    onSelectionStartedAwayFrom: (IntRange) -> Unit,
    onClick: () -> Unit,
    onAnnotationTapped: (Annotation, Rect?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier.fillMaxWidth(),
    clickLabel: String? = null,
) {
    val linkColor = LocalLinkColor.current
    val bookColors = LocalBookTextColors.current
    val pageText = remember(measurement, offsetRange, annotations, linkColor, bookColors) {
        buildPageAnnotatedString(
            full = measurement.annotatedString,
            pageOffsetRange = offsetRange,
            chapterIndex = chapterIndex,
            annotations = annotations,
        ).withTextColors(linkColor, bookColors)
    }
    val density = LocalDensity.current
    var segmentTopPx by remember(offsetRange) { mutableStateOf(0f) }
    Box(
        modifier = modifier
            .onGloballyPositioned { segmentTopPx = it.positionInParent().y },
    ) {
        PageBlock(
            pageText = pageText,
            publicationId = publicationId,
            pageOffsetRange = offsetRange,
            textStyle = textStyle,
            highlightedRange = highlightedRange,
            narratedSentenceRange = narratedSentenceRange,
            narrationColors = narrationColors,
            reduceMotion = reduceMotion,
            isDisplayedPage = isDisplayedPage,
            isReadingRulerEnabled = isReadingRulerEnabled,
            onCurrentLineY = { y -> onCurrentLineY(with(density) { segmentTopPx.toDp() } + y) },
            freeSelectedRange = freeSelectedRange,
            onFreeSelectionChanged = onFreeSelectionChanged,
            onFreeSelectionCleared = onFreeSelectionCleared,
            onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
            onClick = onClick,
            clickLabel = clickLabel,
            fillAvailableHeight = false,
            annotations = annotations,
            chapterIndex = chapterIndex,
            onAnnotationTapped = onAnnotationTapped,
        )
    }
}

/**
 * Un bloc de texte par page — plus un `Text` par phrase. `pageText`
 * porte déjà les couleurs d'annotation existantes (posées une fois à la
 * construction, elles ne changent pas à cadence TTS). Le surlignage
 * mot-à-mot et la sélection en cours, eux, sont lus en phase de dessin
 * (`drawWithCache`, `Path` mis en cache) pour ne jamais invalider mesure
 * ni placement.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageBlock(
    pageText: AnnotatedString,
    publicationId: String?,
    pageOffsetRange: IntRange,
    textStyle: TextStyle,
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    narrationColors: NarrationColors,
    reduceMotion: Boolean,
    isDisplayedPage: Boolean,
    isReadingRulerEnabled: Boolean,
    onCurrentLineY: (Dp) -> Unit,
    freeSelectedRange: State<IntRange?>,
    onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit,
    onFreeSelectionCleared: () -> Unit,
    onSelectionStartedAwayFrom: (IntRange) -> Unit,
    onClick: () -> Unit,
    /** Ce que fait l'appui, pour TalkBack, quand il ne bascule pas les commandes. */
    clickLabel: String? = null,
    fillAvailableHeight: Boolean = true,
    // Pages d'aperçu (seuil de chapitre) : rien à toucher, d'où les valeurs par défaut.
    annotations: List<Annotation> = emptyList(),
    chapterIndex: Int = -1,
    onAnnotationTapped: (Annotation, Rect?) -> Unit = { _, _ -> },
) {
    val onLinkTapped = LocalLinkTapHandler.current
    // Keyé sur `pageOffsetRange`, comme `selection`/`pendingShowJob`
    // ci-dessous : évite un `TextLayoutResult`/des coordonnées d'une
    // AUTRE page qui persisteraient transitoirement si Compose réutilise
    // cette instance de composable pour un `pageOffsetRange` différent.
    var textLayoutResult by remember(pageOffsetRange) { mutableStateOf<TextLayoutResult?>(null) }
    var textCoordinates by remember(pageOffsetRange) { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    val linkSlopX = with(density) { LINK_SLOP_X.toPx() }
    val linkSlopY = with(density) { LINK_SLOP_Y.toPx() }
    val inlineImagePainters = rememberInlineImagePainters(pageText, publicationId)
    val imageFilter = LocalReaderImageFilter.current
    val noteMarkPainter = rememberNoteMarkPainter()
    val noteMarkTint = LocalLinkColor.current
    val listMarkerMeasurer = rememberTextMeasurer()
    val narrationDrawState = rememberNarrationDrawState(
        highlightedRange = highlightedRange,
        narratedSentenceRange = narratedSentenceRange,
        layout = textLayoutResult,
        offsetRange = pageOffsetRange,
        reduceMotion = reduceMotion,
    )

    // §4.2 (audit réactivité) — la lecture de `highlightedRange` et l'écriture
    // de `onCurrentLineY` ne se font PLUS dans `onTextLayout` : lire un état
    // dans la phase de layout y abonne la mise en page (chaque mot prononcé
    // invalidait le layout de tous les blocs visibles), et écrire un état
    // pendant le layout déclenche une passe aval. La position de la règle de
    // lecture est donc dérivée ici, dans un effet, à partir du
    // `TextLayoutResult` déjà capturé — hors phase de mesure.
    // Le mot prononcé est COLLECTÉ (`snapshotFlow`), jamais lu en clé
    // d'effet : `highlightedRange.value` en argument de `LaunchedEffect` se
    // lit pendant la composition, ce qui recomposait ce bloc à chaque mot
    // (3 à 5 fois par seconde pendant le TTS) — précisément ce que le
    // passage par un `State` devait éviter.
    LaunchedEffect(textLayoutResult, isDisplayedPage, isReadingRulerEnabled, pageOffsetRange) {
        if (!isDisplayedPage || !isReadingRulerEnabled) return@LaunchedEffect
        val layout = textLayoutResult ?: return@LaunchedEffect
        snapshotFlow { highlightedRange.value }.collect { absRange ->
            if (absRange == null) return@collect
            val local = absRange.first - pageOffsetRange.first
            if (local in 0 until layout.layoutInput.text.length) {
                val line = layout.getLineForOffset(local)
                onCurrentLineY(with(density) { layout.getLineTop(line).toDp() })
            }
        }
    }

    // Moteur de sélection commun au défilement (ADR-029) : la sélection native d'un
    // `BasicTextField` suivait la géométrie non justifiée et visait un mot plus loin en
    // fin de ligne, poignées comprises. Seule la page affichée reçoit le registre.
    val registry = LocalVisibleTextRegistry.current
    if (registry != null) {
        DisposableEffect(registry, pageOffsetRange) {
            registry.register(pageOffsetRange)
            textLayoutResult?.let { registry.updateLayout(pageOffsetRange, it) }
            textCoordinates?.let { registry.updateCoordinates(pageOffsetRange, it) }
            onDispose { registry.unregister(pageOffsetRange) }
        }
    }
    val selectionColor = LocalTextSelectionColors.current.backgroundColor
    val toggleControlsLabel = clickLabel ?: stringResource(R.string.block_toggle_controls)
    val selectLabel = stringResource(R.string.block_select)

    /** Nouvelle sélection sur cette page ; une sélection restée sur une autre page peut y être étendue (D50). */
    fun select(first: Int, last: Int) {
        val elsewhere = freeSelectedRange.value?.takeIf { it.first < pageOffsetRange.first || it.last > pageOffsetRange.last }
        if (elsewhere != null) onSelectionStartedAwayFrom(elsewhere)
        onFreeSelectionChanged(first, last)
    }

    BasicText(
        text = pageText,
        style = textStyle,
        onTextLayout = { layout ->
            // §4.2 (audit réactivité) — capture seule : aucune lecture d'état en phase de layout.
            textLayoutResult = layout
            registry?.updateLayout(pageOffsetRange, layout)
        },
        modifier = Modifier
            .then(if (fillAvailableHeight) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
            .onGloballyPositioned {
                textCoordinates = it
                registry?.updateCoordinates(pageOffsetRange, it)
            }
            // TalkBack : le double-tap rappelle le HUD, et le texte se sélectionne sans geste.
            .semantics {
                onClick(label = toggleControlsLabel) {
                    onClick()
                    true
                }
                setSelection(label = selectLabel) { start, end, _ ->
                    if (start == end) return@setSelection false
                    select(pageOffsetRange.first + minOf(start, end), pageOffsetRange.first + maxOf(start, end) - 1)
                    true
                }
            }
            .pointerInput(pageOffsetRange) {
                detectTapGestures(
                    onTap = { position ->
                        // Un tap referme la sélection, sur cette page comme sur une autre (D50).
                        if (freeSelectedRange.value != null) {
                            onFreeSelectionCleared()
                            return@detectTapGestures
                        }
                        // Un tap sur un lien le suit, sur une annotation ouvre sa carte ; ailleurs, il
                        // tourne la page ou bascule le HUD (D15, D75).
                        val layout = textLayoutResult
                        val link = layout?.let { pageText.linkNear(it, position, linkSlopX, linkSlopY) }
                        if (link != null) {
                            onLinkTapped(link)
                            return@detectTapGestures
                        }
                        val tapped = layout?.let {
                            annotationAtOffset(annotations, chapterIndex, pageOffsetRange.first + it.justifiedCharAt(position))
                        }
                        if (tapped == null) {
                            onClick()
                            return@detectTapGestures
                        }
                        val absolute = maxOf(tapped.startLocator.charOffset, pageOffsetRange.first)..
                            (minOf(tapped.endLocator.charOffset, pageOffsetRange.last + 1) - 1)
                        onAnnotationTapped(tapped, rangeBoundsInWindow(layout, textCoordinates, pageOffsetRange, absolute))
                    },
                    onLongPress = { position ->
                        val layout = textLayoutResult ?: return@detectTapGestures
                        val boundary = layout.getWordBoundary(layout.justifiedCharAt(position))
                        if (boundary.collapsed) return@detectTapGestures
                        select(pageOffsetRange.first + boundary.start, pageOffsetRange.first + boundary.end - 1)
                    },
                )
            }
            .drawWithCache {
                // §4.2 (audit réactivité) — le `Path` de surlignage est calculé une fois par
                // changement de plage ou de layout, puis mis en cache.
                val layout = textLayoutResult
                val selectionPath = layout?.let { l ->
                    freeSelectedRange.value?.let { absoluteRangePath(l, pageOffsetRange, it) }
                }
                val imageSlots = if (inlineImagePainters.isEmpty() || layout == null) emptyList() else inlineImageSlots(pageText, layout)
                val noteMarks = noteMarkOffsets(pageText)
                val listMarkers = layout?.let { listMarkerSlots(pageText, it, listMarkerMeasurer, textStyle) }.orEmpty()
                onDrawWithContent {
                    narrationDrawState.draw(
                        scope = this,
                        colors = narrationColors,
                        selectionPath = selectionPath,
                        selectionColor = selectionColor,
                    )
                    drawListMarkers(listMarkers)
                    drawInlineImages(imageSlots, inlineImagePainters, imageFilter)
                    if (layout != null) drawNoteMarks(noteMarks, layout, noteMarkPainter, noteMarkTint, NoteMarkSize.toPx())
                }
            },
    )
}

/** Bornes fenêtre de la partie de [absolute] dessinée dans ce layout, justification comprise. */
internal fun rangeBoundsInWindow(
    layout: TextLayoutResult?,
    coords: LayoutCoordinates?,
    pageOffsetRange: IntRange,
    absolute: IntRange?,
): Rect? {
    if (layout == null || coords == null || absolute == null) return null
    val textLength = layout.layoutInput.text.length
    val localStart = (absolute.first - pageOffsetRange.first).coerceIn(0, textLength)
    val localEndExclusive = (absolute.last + 1 - pageOffsetRange.first).coerceIn(localStart, textLength)
    if (localStart >= localEndExclusive) return null
    val rects = lineRects(layout, pageOffsetRange, absolute)
    if (rects.isEmpty()) return null
    val localBounds = Rect(rects.minOf { it.left }, rects.minOf { it.top }, rects.maxOf { it.right }, rects.maxOf { it.bottom })
    val topLeft = coords.localToWindow(localBounds.topLeft)
    val bottomRight = coords.localToWindow(localBounds.bottomRight)
    return Rect(topLeft, bottomRight)
}

/**
 * `Path` du surlignage d'une plage absolue, exprimée dans l'espace local du
 * layout ([pageOffsetRange] = offset global du premier caractère). `null` si
 * la plage ne chevauche pas le layout. Séparé du dessin pour être mis en
 * cache par `drawWithCache` (une allocation seulement quand la plage ou le
 * layout changent, pas à chaque frame — §4.2 de l'audit de réactivité).
 */
internal fun absoluteRangePath(
    layout: TextLayoutResult,
    pageOffsetRange: IntRange,
    absoluteRange: IntRange,
): Path? {
    // Rectangles par ligne plutôt que `getPathForRange`, qui ignore la justification.
    val rects = lineRects(layout, pageOffsetRange, absoluteRange)
    if (rects.isEmpty()) return null
    return Path().apply { rects.forEach { addRect(it) } }
}

internal fun DrawScope.drawAbsoluteRangeHighlight(path: Path?, color: Color) {
    if (path == null) return
    drawPath(path, color = color)
}

internal fun buildPageAnnotatedString(
    full: AnnotatedString,
    pageOffsetRange: IntRange,
    chapterIndex: Int,
    annotations: List<Annotation>,
): AnnotatedString {
    // Bug réel trouvé sur appareil (crash reproductible, plusieurs
    // occurrences en logcat) : `pageOffsetRange` (versionné via
    // `VirtualPaginationEngine`) et `full` (`currentMeasurement.annotatedString`,
    // un `State` distinct sur `ChapterPaginationState`) sont écrits
    // séparément par `rememberChapterPaginationState` pendant une mesure
    // progressive (changement de chapitre, de taille de police...). Une
    // recomposition transitoire peut donc lire un `pageOffsetRange` calculé
    // pour une mesure plus longue que le `full` déjà retombé sur la mesure
    // partielle du nouveau style — `pageOffsetRange.first` dépasse alors
    // `full.length` et `subSequence(start, end)` lève
    // IllegalArgumentException (start > end). Ce décalage d'une frame entre
    // les deux `State` est accepté par la conception (mesure asynchrone) :
    // borner aussi le DÉBUT, pas seulement la fin, rend cette frame
    // transitoire silencieuse (page vide un instant) plutôt qu'un crash —
    // la frame suivante, une fois les deux `State` synchronisés, affiche
    // le contenu correct.
    val startInclusive = pageOffsetRange.first.coerceIn(0, full.length)
    val endExclusive = (pageOffsetRange.last + 1).coerceIn(startInclusive, full.length)
    if (startInclusive >= endExclusive) return AnnotatedString("")
    val base = full.subSequence(startInclusive, endExclusive).withoutContinuationIndent(full, startInclusive)

    // Correctif diagnostic 3f.2 — l'ancienne version parcourait les
    // PHRASES de la page et peignait le fond sur la phrase ENTIÈRE dès
    // qu'une annotation la touchait (test de simple chevauchement), sans
    // rapport avec les offsets réels de l'annotation. Une annotation au
    // mot (sélection libre 3f.1) se retrouvait donc affichée comme si
    // toute la phrase avait été surlignée. Ici, chaque annotation est
    // intersectée directement avec la page — aucune notion de phrase.
    val overlapping = annotations.filter { annotation ->
        annotation.startLocator.chapterIndex == chapterIndex &&
            annotation.startLocator.charOffset < endExclusive &&
            annotation.endLocator.charOffset > startInclusive
    }
    if (overlapping.isEmpty()) return base

    return buildAnnotatedString {
        append(base)
        for (annotation in overlapping) {
            val localStart = (maxOf(annotation.startLocator.charOffset, startInclusive) - startInclusive)
                .coerceIn(0, base.length)
            val localEndExclusive = (minOf(annotation.endLocator.charOffset, endExclusive) - startInclusive)
                .coerceIn(localStart, base.length)
            if (localStart < localEndExclusive) {
                addStyle(annotationSpanStyle(annotation.kind, annotation.color), localStart, localEndExclusive)
                addNoteMark(annotation, endExclusive, localEndExclusive)
            }
        }
    }
}

/**
 * Une page qui commence au milieu d'un paragraphe n'en reprend pas le retrait de première ligne :
 * tranché, le paragraphe recommençait en retrait, comme un nouveau paragraphe. La mesure, elle,
 * n'avait pas mis cette ligne en retrait. Le retrait des autres lignes (liste) s'applique à elle.
 */
private fun AnnotatedString.withoutContinuationIndent(full: AnnotatedString, startInFull: Int): AnnotatedString {
    if (startInFull == 0) return this
    val previous = full[startInFull - 1]
    if (previous == '\n' || previous == ChapterTextMeasurer.PARAGRAPH_SEPARATOR_INVISIBLE) return this
    val first = paragraphStyles.firstOrNull { it.start == 0 && it.item.textIndent != null } ?: return this
    val rest = first.item.textIndent?.restLine ?: 0.sp
    return buildAnnotatedString {
        append(this@withoutContinuationIndent)
        addStyle(ParagraphStyle(textIndent = TextIndent(firstLine = rest, restLine = rest)), first.start, first.end)
    }
}

/**
 * Lance [effect] avec la valeur que lit [read], relancé quand elle ou [keys] changent. [read] est
 * lu dans le scope de ce composable : seul lui se recompose quand la valeur change, pas l'appelant.
 */
@Composable
private fun <T> ObservedEffect(read: () -> T, vararg keys: Any?, effect: suspend CoroutineScope.(T) -> Unit) {
    val value = read()
    LaunchedEffect(*keys, value) { effect(value) }
}

internal enum class ChapterLandingPage {
    FIRST_PAGE,
    LAST_PAGE,
}

private data class PendingChapterLanding(
    val chapterIndex: Int,
    val page: ChapterLandingPage,
)

internal fun initialPageForLanding(
    landingPage: ChapterLandingPage?,
    pageCount: Int,
    hasCompleteMeasurement: Boolean,
): Int =
    if (landingPage == ChapterLandingPage.LAST_PAGE && hasCompleteMeasurement) {
        (pageCount - 1).coerceAtLeast(0)
    } else {
        0
    }

/** Attente maximale de la mesure du chapitre précédent, posé sur sa page de seuil. */
private const val THRESHOLD_WAIT_MS = 2_000L

/** Durée du tour de page au tap : au-delà de 250 ms, il paraît mou. */
private const val PAGE_TURN_MS = 200

/** Part de la largeur à glisser pour tourner la page (0,5 par défaut dans Compose). */
private const val PAGE_SNAP_THRESHOLD = 0.3f

/** Raideur du calage de page après un glissement : plus vive que le défaut (400). */
private const val PAGE_SNAP_STIFFNESS = 800f
