package com.inktone.feature.reader.pagination

import com.inktone.feature.reader.rendering.BookFonts
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.sp
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.BookBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.intl.LocaleList

/**
 * Porteur d'état de pagination hoisté au-dessus du choix de mode de
 * rendu (Tâche 3b.1). Avant ce lot, la mesure et le
 * `VirtualPaginationEngine` vivaient **dans** `PagedChapterContent` — en
 * mode défilement, ce composable n'était jamais monté, donc aucune
 * pagination n'existait, alors que les pages virtuelles sont désormais
 * requises dans les deux modes (décision actée du lot 3b). Un seul
 * calcul, ici, sert à la fois la ligne de statut (3b.4, tous modes) et
 * le rendu du mode pagé — `PagedChapterContent` en devient
 * **consommateur**, il ne mesure plus lui-même.
 *
 * Recréé (`remember`) par `rememberChapterPaginationState` — pas
 * transmis par `ReaderIntent`/`ReaderViewModel` : `TextMeasurer` exige
 * `Density`/`FontFamily.Resolver`/`LayoutDirection`, tous liés à la
 * composition, il ne peut pas vivre dans le ViewModel. Un aller-retour
 * par le ViewModel créerait en plus une boucle état → recomposition →
 * mesure → intent → état à chaque changement de style.
 */
@Stable
class ChapterPaginationState internal constructor(
    internal val engine: VirtualPaginationEngine,
    val baseTextStyle: TextStyle,
    /** Colonnes par page : 2 pour une double page. */
    val columns: Int = 1,
) {
    var measurement by mutableStateOf<ChapterMeasurement?>(null)
        internal set

    // Mesures complètes du chapitre affiché et de ses voisins : le mode Pages dessine les pages de
    // seuil (dernière du précédent, première du suivant) et entre dans un voisin sans le remesurer.
    internal val completeMeasurements = mutableStateMapOf<Int, ChapterMeasurement>()

    /** Mesure complète de [chapterIndex] s'il est le chapitre affiché ou un voisin déjà mesuré. */
    fun completeMeasurement(chapterIndex: Int): ChapterMeasurement? = completeMeasurements[chapterIndex]

    // Incrémenté à chaque mise à jour effective du cache du moteur : lui
    // seul rend la pagination "observable" par Compose (le cache interne
    // du moteur est une simple Map mutable, sa mutation ne déclenche pas
    // de recomposition par elle-même). Lu (jamais écrit) par chaque
    // méthode ci-dessous pour s'abonner aux mises à jour.
    internal var paginationVersion by mutableIntStateOf(0)
        private set

    internal fun bumpIfChanged(changed: Boolean) {
        if (changed) paginationVersion++
    }

    fun pageCount(chapterIndex: Int): Int {
        paginationVersion
        return engine.pageCount(chapterIndex)
    }

    fun pageIndexAt(chapterIndex: Int, sentenceIndex: Int): Int {
        paginationVersion
        return engine.pageIndexAt(chapterIndex, sentenceIndex)
    }

    fun sentenceRangeOf(chapterIndex: Int, pageIndex: Int): IntRange {
        paginationVersion
        return engine.sentenceRangeOf(chapterIndex, pageIndex)
    }

    fun pageOffsetRange(chapterIndex: Int, pageIndex: Int): IntRange {
        paginationVersion
        return engine.pageOffsetRange(chapterIndex, pageIndex)
    }

    fun pageIndexAtOffset(chapterIndex: Int, charOffset: Int): Int {
        paginationVersion
        return engine.pageIndexAtOffset(chapterIndex, charOffset)
    }

    /** Page du caractère [charOffset] s'il est mesuré, sinon celle de la phrase [sentenceIndex]. */
    fun pageIndexAt(chapterIndex: Int, sentenceIndex: Int, charOffset: Int?): Int =
        charOffset?.let { pageIndexAtOffset(chapterIndex, it) }?.takeIf { it >= 0 }
            ?: pageIndexAt(chapterIndex, sentenceIndex)

    /** Image affichée par cette page du chapitre mesuré, `null` pour une page de texte (D48). */
    fun pageImage(chapterIndex: Int, pageIndex: Int): BookBlock.ImageBlock? {
        paginationVersion
        val index = engine.pageImageIndex(chapterIndex, pageIndex) ?: return null
        return (completeMeasurements[chapterIndex] ?: measurement)?.images?.getOrNull(index)
    }

    fun pageSegments(chapterIndex: Int, pageIndex: Int): List<PageContentSegment> {
        paginationVersion
        return engine.pageSegments(chapterIndex, pageIndex)
    }

    fun pageColumns(chapterIndex: Int, pageIndex: Int): List<PageColumn> {
        paginationVersion
        return engine.pageColumns(chapterIndex, pageIndex)
    }

    /**
     * Vrai si la mesure courante couvre TOUTES les phrases du chapitre
     * (mesure complète) — c'est-à-dire qu'aucune page n'est encore en
     * attente d'une mesure partielle. Tant que c'est faux, `pageCount` et
     * `pageIndexAt` peuvent refléter un préfixe borné (3a.3) : la ligne de
     * statut ne doit pas les présenter comme un total final, et l'ancrage
     * de position du mode pagé ne doit pas se recaler sur eux (sinon saut
     * vers `pages.lastIndex` d'une mesure partielle — régression « N/N » et
     * page noire documentée).
     */
    fun isMeasurementComplete(chapter: Chapter?): Boolean =
        isMeasurementComplete(
            measuredSentences = measurement?.sentenceStartOffsets?.size ?: 0,
            totalSentences = measurableOffsetCountOf(chapter),
        )

    // Dernier chapitre compté, comparé par IDENTITÉ : son contenu est
    // immuable, un nouveau contenu arrive toujours dans une nouvelle
    // instance. `measurableOffsetCount` parcourt toutes les phrases et blocs
    // du chapitre ; appelé tel quel à chaque paragraphe franchi (ligne de
    // statut), il coûtait ~5 ms par paragraphe sur V2206 (trace Perfetto).
    // Cache simple, hors snapshot : valeur entièrement déterminée par
    // l'instance, lue et écrite sur le thread principal seulement.
    private var countedChapter: Chapter? = null
    private var countedOffsets = 0

    private fun measurableOffsetCountOf(chapter: Chapter?): Int {
        if (chapter == null) return measurableOffsetCount(null)
        if (chapter !== countedChapter) {
            countedOffsets = measurableOffsetCount(chapter)
            countedChapter = chapter
        }
        return countedOffsets
    }
}

/**
 * Complétude d'une mesure de pagination : vraie dès que le nombre de
 * phrases mesurées couvre toutes les phrases du chapitre (ou qu'il n'y a
 * aucune phrase — chapitre vide, considéré complet). Fonction pure,
 * extraite pour être testée en JVM sans instancier [ChapterPaginationState].
 */
internal fun isMeasurementComplete(measuredSentences: Int, totalSentences: Int): Boolean =
    measuredSentences >= totalSentences

/**
 * Nombre d'offsets qu'une mesure COMPLÈTE du chapitre peut produire.
 *
 * Bug réel : la complétude se comparait au nombre total de phrases du chapitre,
 * alors que `ChapterTextMeasurer` ne mesure que les blocs de TEXTE. Une seule
 * phrase rattachée à un bloc image (légende) suffisait donc à rendre la mesure
 * éternellement « incomplète » — le compteur de pages disparaissait de la ligne
 * de statut et l'ancrage de position du mode paginé, qui n'agit que sur une
 * mesure complète, ne se recalait jamais.
 *
 * Reproduit ici EXACTEMENT la règle du mesureur (voir
 * `ChapterTextMeasurer.buildBatchAnnotatedString`) : un offset par phrase pour
 * un bloc de texte qui en possède, sinon un seul offset pour le bloc. Toute
 * divergence entre les deux ramènerait le défaut, d'où le test qui les compare
 * sur un même chapitre.
 */
internal fun measurableOffsetCount(chapter: Chapter?): Int {
    val blocks = (chapter?.content as? ChapterContent.Rich)?.blocks ?: return chapter?.sentences?.size ?: 0
    val sentencesByBlock = sentencesByBlockIndex(chapter.sentences)
    return blocks.withIndex()
        .filter { it.value is BookBlock.ParagraphBlock || it.value is BookBlock.HeadingBlock }
        .sumOf { (originalIndex, _) ->
            (sentencesByBlock[originalIndex]?.size ?: 0).coerceAtLeast(1)
        }
}

/**
 * Vrai si cette mesure couvre tout [chapter]. Se compare aux offsets mesurables, pas aux phrases :
 * un bloc sans phrase produit lui aussi un offset, et un préfixe passerait pour le chapitre entier.
 */
internal fun ChapterMeasurement.covers(chapter: Chapter): Boolean =
    isMeasurementComplete(sentenceStartOffsets.size, measurableOffsetCount(chapter))

/**
 * Construit la clé d'invalidation à partir des valeurs **réellement
 * appliquées au rendu** (Tâche 3b.2) — jamais de constante déconnectée
 * du style effectif. Avant ce lot, `lineHeightSp`/`fontFamilyKey`
 * étaient alimentés en dur (`lineHeightSp = fontSizeSp`,
 * `fontFamilyKey = "default"`) : sans conséquence tant qu'aucun réglage
 * d'interligne/police n'existe, mais silencieusement périmé dès que le
 * panneau TT (lot 3c) les exposera — la pagination resterait basée sur
 * l'ancien style sans aucun signal. Lire ces deux valeurs depuis
 * `baseTextStyle` (au lieu de les fabriquer) rend ce défaut impossible
 * par construction : quand 3c fera varier `TextStyle.lineHeight`/
 * `fontFamily`, la clé variera automatiquement avec.
 */
fun paginationStyleKeyFrom(
    baseTextStyle: TextStyle,
    fontSizeSp: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    paddingPx: Int,
    justified: Boolean = false,
    hyphenationLanguage: String = "fr",
    columns: Int = 1,
    columnGapPx: Int = 0,
    bookFonts: BookFonts = BookFonts.NONE,
    paragraphSpacingEm: Float = 0f,
): PaginationStyleKey {
    val lineHeightSp = if (baseTextStyle.lineHeight.isSp) baseTextStyle.lineHeight.value.toInt() else fontSizeSp
    // Les polices du livre changent la largeur de ses passages, donc la pagination.
    val fontFamilyKey = (baseTextStyle.fontFamily?.toString() ?: "default") + bookFonts.key.takeIf { it.isNotEmpty() }?.let { "|$it" }.orEmpty()
    val letterSpacingEm = if (baseTextStyle.letterSpacing.isEm) baseTextStyle.letterSpacing.value else 0f
    val fontWeight = baseTextStyle.fontWeight?.weight
    return PaginationStyleKey(
        fontSizeSp = fontSizeSp,
        lineHeightSp = lineHeightSp,
        fontFamilyKey = fontFamilyKey,
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        paddingPx = paddingPx,
        justified = justified,
        hyphenationLanguage = hyphenationLanguage,
        columns = columns,
        columnGapPx = columnGapPx,
        paragraphSpacingEm = paragraphSpacingEm,
        letterSpacingEm = letterSpacingEm,
        fontWeight = fontWeight,
    )
}

/**
 * Formule unique de hauteur utile pour les deux modes (Tâche 3b.1) :
 * `hauteurViewport − paddingHaut − paddingBas`, appliquée à la **même**
 * mesure (le `Box` partagé sous `ReaderScreen`, capturé une seule fois
 * au même endroit de l'arborescence pour scroll et pagé). La ligne de
 * statut superposée et l'encoche sont retirées de ce `Box` par padding
 * avant sa mesure : pas de soustraction supplémentaire à faire ici.
 */
@Composable
fun rememberChapterPaginationState(
    chapter: Chapter?,
    nextChapter: Chapter?,
    // Mesuré d'avance comme le suivant : revenir en arrière ouvre ce chapitre sur sa dernière page.
    previousChapter: Chapter? = null,
    // Lecture différée : la phrase courante change à chaque paragraphe
    // franchi ; n'est lue qu'au lancement d'une mesure (ancrage du préfixe
    // à mesurer en priorité), jamais pendant la composition de l'appelant.
    currentSentenceIndex: () -> Int,
    fontSizeSp: Int,
    lineHeightSp: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    paddingPx: Int,
    // Lot 9 — police effective (thème actif ou préférence explicite, voir
    // ThemeColors.effectiveFontFamily côté ReaderScreen). Fait
    // délibérément partie du style de MESURE : contrairement à la couleur
    // (3a.1, jamais ici), une police change la largeur du texte et donc
    // la pagination. `null` = police système par défaut.
    fontFamily: FontFamily? = null,
    // P4 — justification + césure. Fait partie du style de MESURE pour la même
    // raison que fontFamily : la césure déplace les points de coupure de ligne,
    // donc change la pagination. La justification seule ne la changerait pas
    // (elle ne fait qu'étirer les blancs), mais les deux vont ensemble par
    // construction (voir UserPreferences.textJustified) et le même TextStyle
    // sert au rendu — les séparer ferait diverger mesure et affichage.
    justified: Boolean = false,
    // Lot Lecture anglaise — code de la langue du livre, pour la césure du texte justifié.
    hyphenationLanguage: String = "fr",
    // Double page : chaque page est faite de [columns] colonnes, séparées de [columnGapPx].
    columns: Int = 1,
    columnGapPx: Int = 0,
    // Polices du livre (réglage « Police du livre ») : elles font partie de la mesure, comme fontFamily.
    bookFonts: BookFonts = BookFonts.NONE,
    paragraphSpacingEm: Float = 0f,
    letterSpacingEm: Float = 0f,
    fontWeight: FontWeight? = null,
): ChapterPaginationState {
    // Chaque mesure — y compris la première page depuis l'audit §4.3 —
    // s'exécute sur `Dispatchers.Default` avec un `TextMeasurer` dédié.
    // Le `TextMeasurer` de composition n'est PAS thread-safe : un mesureur
    // par mesure d'arrière-plan, à partir des mêmes paramètres de
    // résolution, garantit que deux effets qui se chevauchent (changement
    // de chapitre pendant qu'une mesure tourne encore) ne touchent jamais
    // le même cache depuis deux threads.
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val newBackgroundMeasurer = {
        ChapterTextMeasurer(TextMeasurer(fontFamilyResolver, density, layoutDirection), density, bookFonts, paragraphSpacingEm)
    }
    val engine = remember { VirtualPaginationEngine() }
    // Aucune couleur ici : elle ne déplace jamais le texte (3a.1), donc
    // n'a pas sa place dans le style de MESURE. Chaque consommateur
    // (PagedChapterContent) applique sa propre couleur au rendu.
    // 3d.2 — lineHeight fait maintenant partie du style de MESURE réel
    // (au lieu d'être absent) : paginationStyleKeyFrom le lit directement
    // sur ce TextStyle, garde-fou posé en 3b.2 pour que changer
    // l'interligne redéclenche automatiquement la pagination. Lot 9 :
    // fontFamily rejoint ce même style pour la même raison — changer
    // d'ambiance dont la police diffère doit recalculer la pagination.
    val baseTextStyle = remember(fontSizeSp, lineHeightSp, fontFamily, justified, hyphenationLanguage, letterSpacingEm, fontWeight) {
        TextStyle(
            fontSize = fontSizeSp.sp,
            lineHeight = lineHeightSp.sp,
            fontFamily = fontFamily,
            fontWeight = fontWeight,
            letterSpacing = if (letterSpacingEm > 0f) letterSpacingEm.em else TextUnit.Unspecified,
            textAlign = if (justified) TextAlign.Justify else TextAlign.Unspecified,
            hyphens = if (justified) Hyphens.Auto else Hyphens.None,
            lineBreak = if (justified) LineBreak.Paragraph else LineBreak.Unspecified,
            // Locale de césure posée seulement quand le texte est justifié : hors justification,
            // elle n'a rien à corriger mais influencerait la coupure de ligne. Sans elle,
            // `Hyphens.Auto` suivrait la langue du système, pas celle du livre (Lot 21,
            // Lot Lecture anglaise). Elle déplace les coupures : elle est donc aussi dans la clé.
            localeList = if (justified) LocaleList(hyphenationLanguage) else null,
        )
    }
    val state = remember(engine, baseTextStyle, columns) { ChapterPaginationState(engine, baseTextStyle, columns) }

    val contentHeightPx = (viewportHeightPx - paddingPx * 2).coerceAtLeast(0)

    val styleKey = remember(baseTextStyle, fontSizeSp, viewportWidthPx, contentHeightPx, paddingPx, justified, hyphenationLanguage, columns, columnGapPx, bookFonts, paragraphSpacingEm) {
        paginationStyleKeyFrom(
            baseTextStyle = baseTextStyle,
            fontSizeSp = fontSizeSp,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = contentHeightPx,
            paddingPx = paddingPx,
            justified = justified,
            hyphenationLanguage = hyphenationLanguage,
            columns = columns,
            columnGapPx = columnGapPx,
            bookFonts = bookFonts,
            paragraphSpacingEm = paragraphSpacingEm,
        )
    }
    // Le texte se mesure à la largeur d'une colonne : celle de la page entière hors double page.
    val contentWidthPx = styleKey.columnWidthPx

    val currentSentenceIndexAtOpen = rememberUpdatedState(currentSentenceIndex)

    // Mesures complètes du chapitre courant et de ses voisins, pour ce style : entrer dans un
    // chapitre voisin reprend sa mesure au lieu de la refaire. Le contenu se compare par
    // identité, comme dans la clé de l'effet ci-dessous.
    val measured = remember(styleKey) { HashMap<Int, Pair<Any?, ChapterMeasurement>>() }
    fun cachedMeasurement(target: Chapter): ChapterMeasurement? =
        measured[target.index]?.takeIf { it.first === target.content }?.second
    fun keepMeasurement(target: Chapter, measurement: ChapterMeasurement) {
        measured[target.index] = target.content to measurement
        publishMeasurements(state, measured, listOfNotNull(chapter, nextChapter, previousChapter))
    }

    /** Mesure le chapitre affiché : la première page d'abord, puis tout le chapitre (3a.3). */
    suspend fun measureCurrent(chapter: Chapter) {
        val targetSentenceIndex = currentSentenceIndexAtOpen.value()

        // Première page : préfixe borné, coût indépendant de la longueur
        // du chapitre. Mesurée en arrière-plan comme le reste : la KDoc
        // historique (« assez rapide pour rester sur le thread de
        // composition ») n'est pas vérifiée par une mesure et devient
        // fausse dès que la justification + césure sont actives (audit
        // §4.3). Rejouée à chaque cran du curseur de police / rotation,
        // elle doit sortir du thread principal.
        var partial = withContext(Dispatchers.Default) {
            newBackgroundMeasurer().measureFirstPage(chapter, baseTextStyle, contentWidthPx)
        }
        state.measurement = partial
        state.bumpIfChanged(
            engine.updateChapter(chapter.index, styleKey, partial.lines, partial.sentenceStartOffsets, force = true, imageAnchors = partial.imageAnchors, leadingSpacePx = partial.leadingSpacePx),
        )

        // Reprise en milieu de chapitre : élargit le préfixe jusqu'à couvrir
        // la phrase visée, mais borne le nombre de doublements. Mesurer
        // 6k→12k→24k→48k→96k en repartant de zéro à chaque tour mesurait le
        // même texte jusqu'à ~3 fois (~186k chars pour couvrir 96k) avant la
        // mesure complète (audit §4.4) — et retardait l'ancrage final. Un
        // seul doublement suffit : la mesure complète (déjà par lots) devient
        // ensuite le chemin le plus court et atteint l'ancrage plus vite.
        var nextBudget = FIRST_PAGE_CHAR_BUDGET
        var widenings = 0
        while (
            targetSentenceIndex >= partial.sentenceStartOffsets.size &&
            !partial.covers(chapter) &&
            widenings < MAX_PROGRESSIVE_WIDENINGS
        ) {
            nextBudget *= 2
            widenings++
            partial = withContext(Dispatchers.Default) {
                newBackgroundMeasurer().measureFirstPage(chapter, baseTextStyle, contentWidthPx, nextBudget)
            }
            state.measurement = partial
            state.bumpIfChanged(
                engine.updateChapter(chapter.index, styleKey, partial.lines, partial.sentenceStartOffsets, force = true, imageAnchors = partial.imageAnchors, leadingSpacePx = partial.leadingSpacePx),
            )
        }

        // Complète la pagination du reste du chapitre en arrière-plan —
        // sauf si l'élargissement ci-dessus a déjà tout couvert.
        val full = if (partial.covers(chapter)) {
            partial
        } else {
            withContext(Dispatchers.Default) { newBackgroundMeasurer().measure(chapter, baseTextStyle, contentWidthPx) }
        }
        keepMeasurement(chapter, full)
        state.measurement = full
        state.bumpIfChanged(
            engine.updateChapter(chapter.index, styleKey, full.lines, full.sentenceStartOffsets, force = true, imageAnchors = full.imageAnchors, leadingSpacePx = full.leadingSpacePx),
        )
    }

    // Le CONTENU fait partie de la clé, pas seulement le numéro : à
    // l'ouverture, le chapitre courant arrive d'abord comme coquille vide
    // (contenu chargé ensuite, en parallèle). Clé sur le seul numéro, la
    // mesure tournait une fois sur cette coquille — 0 phrase, mesure
    // « complète » d'un chapitre vide — et n'était jamais relancée à
    // l'arrivée du texte : pas de compteur de pages, et en mode paginé un
    // pager réduit à cette mesure vide, dont les pages ne tournaient pas.
    // Une même instance de contenu se compare par identité : aucun coût
    // tant que le contenu ne change pas réellement.
    LaunchedEffect(chapter?.index, chapter?.content, styleKey) {
        if (chapter == null || contentWidthPx <= 0) return@LaunchedEffect
        publishMeasurements(state, measured, listOfNotNull(chapter, nextChapter, previousChapter))
        val known = cachedMeasurement(chapter)
        if (known != null) {
            state.measurement = known
            state.bumpIfChanged(
                engine.updateChapter(chapter.index, styleKey, known.lines, known.sentenceStartOffsets, force = true, imageAnchors = known.imageAnchors, leadingSpacePx = known.leadingSpacePx),
            )
        } else {
            measureCurrent(chapter)
        }
    }

    // Préchargement des voisins (3a.3), une fois le chapitre affiché mesuré en entier : il a priorité.
    LaunchedEffect(chapter?.index, chapter?.content, styleKey, nextChapter?.content, previousChapter?.content) {
        if (chapter == null || contentWidthPx <= 0) return@LaunchedEffect
        snapshotFlow { state.measurement }.first { it != null && it === cachedMeasurement(chapter) }
        measured.keys.retainAll(setOfNotNull(chapter.index, nextChapter?.index, previousChapter?.index))
        publishMeasurements(state, measured, listOfNotNull(chapter, nextChapter, previousChapter))
        // Coquille vide (contenu pas encore chargé) : sa mesure d'une page passerait pour complète.
        val toMeasure = listOfNotNull(nextChapter, previousChapter).filter { neighbor ->
            (neighbor.content as? ChapterContent.Rich)?.blocks?.isEmpty() != true && cachedMeasurement(neighbor) == null
        }
        // Les deux voisins en parallèle : revenir en arrière n'attend pas la mesure du suivant.
        val results = coroutineScope {
            toMeasure.map { neighbor ->
                async(Dispatchers.Default) { neighbor to newBackgroundMeasurer().measure(neighbor, baseTextStyle, contentWidthPx) }
            }.awaitAll()
        }
        for ((neighbor, neighborMeasurement) in results) {
            keepMeasurement(neighbor, neighborMeasurement)
            // Forcé : une pagination du même style, faite sur un autre contenu, ne doit pas rester.
            state.bumpIfChanged(
                engine.updateChapter(
                    neighbor.index, styleKey, neighborMeasurement.lines, neighborMeasurement.sentenceStartOffsets,
                    force = true, imageAnchors = neighborMeasurement.imageAnchors, leadingSpacePx = neighborMeasurement.leadingSpacePx,
                ),
            )
        }
    }

    return state
}

/**
 * Recopie dans l'état observable les mesures du style courant qui valent pour le contenu actuel
 * de [chapters] : une mesure d'un autre style ou d'un autre contenu n'y reste pas.
 */
private fun publishMeasurements(
    state: ChapterPaginationState,
    measured: Map<Int, Pair<Any?, ChapterMeasurement>>,
    chapters: List<Chapter>,
) {
    val valid = chapters.mapNotNull { chapter ->
        measured[chapter.index]?.takeIf { it.first === chapter.content }?.let { chapter.index to it.second }
    }.toMap()
    state.engine.retainChapters(chapters.mapTo(mutableSetOf()) { it.index })
    state.completeMeasurements.keys.retainAll(valid.keys)
    valid.forEach { (index, measurement) ->
        if (state.completeMeasurements[index] !== measurement) state.completeMeasurements[index] = measurement
    }
}

/** Doit correspondre à la valeur par défaut de `ChapterTextMeasurer.measureFirstPage` — premier palier de la mesure en deux temps (3a.3). */
private const val FIRST_PAGE_CHAR_BUDGET = 6000

/** Nombre maximal de doublements du préfixe pour couvrir une reprise en milieu de chapitre — borné à 1 (audit §4.4) : au-delà, la mesure complète par lots devient le chemin le plus court sans re-mesurer le même texte. */
private const val MAX_PROGRESSIVE_WIDENINGS = 1
