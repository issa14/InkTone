package com.inktone.feature.reader

import com.inktone.feature.reader.pagination.ChapterTextMeasurer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.reducedMotionDuration
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.max
import kotlin.math.min

/** Couleurs de la narration, dérivées du thème de lecture : [ThemeColors.narration]. */
@Immutable
data class NarrationColors(
    val text: Color,
    /** Mot prononcé, lisible sur sa pastille comme sur la phrase. */
    val word: Color,
    /** Fond du mot prononcé, posé sur la phrase. */
    val wordPill: Color,
    val sentence: Color,
    /** Voile posé sur le texte déjà lu. */
    val readScrim: Color,
) {
    /** En pause : la phrase reste, à moitié de son intensité, sans voile sur le texte lu. */
    fun paused(): NarrationColors = copy(sentence = sentence.copy(alpha = sentence.alpha * PAUSED_SENTENCE_ALPHA), readScrim = Color.Transparent)

    companion object {
        private const val PAUSED_SENTENCE_ALPHA = 0.5f

        val None = NarrationColors(
            text = Color.Unspecified,
            word = Color.Unspecified,
            wordPill = Color.Transparent,
            sentence = Color.Transparent,
            readScrim = Color.Transparent,
        )
    }
}

/**
 * Rectangles d'une plage absolue, un par ligne, dans l'espace du layout ;
 * [pageOffsetRange] porte l'offset absolu du premier caractère. Justification
 * comprise : voir [justifiedHorizontal].
 */
internal fun lineRects(layout: TextLayoutResult, pageOffsetRange: IntRange, absoluteRange: IntRange): List<Rect> {
    val textLength = layout.layoutInput.text.length
    val localStart = (absoluteRange.first - pageOffsetRange.first).coerceAtLeast(0)
    val localEndExclusive = (absoluteRange.last + 1 - pageOffsetRange.first).coerceAtMost(textLength)
    if (localStart >= localEndExclusive) return emptyList()

    return buildList {
        for (line in layout.getLineForOffset(localStart)..layout.getLineForOffset(localEndExclusive - 1)) {
            val lineStart = max(localStart, layout.getLineStart(line))
            val lineEnd = min(localEndExclusive, layout.getLineEnd(line, visibleEnd = true))
            if (lineStart >= lineEnd) continue
            val x1 = layout.justifiedHorizontal(lineStart, line)
            val x2 = layout.justifiedHorizontal(lineEnd, line)
            if (x1 == x2) continue
            add(Rect(min(x1, x2), layout.getLineTop(line), max(x1, x2), layout.getLineBottom(line)))
        }
    }
}

/** Pilules arrondies, une par ligne, dans un seul [Path]. */
private fun List<Rect>.toPillPath(cornerPx: Float, horizontalPadPx: Float): Path? {
    if (isEmpty()) return null
    val corner = CornerRadius(cornerPx, cornerPx)
    return Path().also { path ->
        forEach { path.addRoundRect(RoundRect(it.left - horizontalPadPx, it.top, it.right + horizontalPadPx, it.bottom, corner)) }
    }
}

/**
 * Les [count] mots qui suivent [start], lus dans [text] sans dépasser [endExclusive].
 * La ponctuation qui les entoure est écartée.
 */
internal fun nextWordRanges(text: CharSequence, start: Int, endExclusive: Int, count: Int): List<IntRange> {
    val end = endExclusive.coerceAtMost(text.length)
    val words = mutableListOf<IntRange>()
    var index = start.coerceAtLeast(0)
    while (index < end && words.size < count) {
        while (index < end && text[index].isWhitespace()) index++
        val tokenStart = index
        while (index < end && !text[index].isWhitespace()) index++
        val first = (tokenStart until index).firstOrNull { text[it].isLetterOrDigit() } ?: continue
        val last = (tokenStart until index).last { text[it].isLetterOrDigit() }
        words += first..last
    }
    return words
}

/**
 * Narration dessinée dans un bloc ou une page. L'état n'est lu qu'au dessin : un mot
 * prononcé n'invalide ni la composition ni la mesure du texte.
 */
@Stable
internal class NarrationDrawState(
    private val layout: TextLayoutResult?,
    private val offsetRange: IntRange,
    private val cornerPx: Float,
    private val horizontalPadPx: Float,
) {
    private val words = FadeTimeline()
    private val sentences = FadeTimeline()
    private val blocks = FadeTimeline()
    private val readZones = FadeTimeline()
    private val timelines = listOf(words, sentences, blocks, readZones)

    private val rectCache = HashMap<IntRange, List<Rect>>()
    private val pillCache = HashMap<IntRange, Path?>()
    private val zoneCache = HashMap<IntRange, Path?>()

    private var narratedStart: Int? = null

    var frameNanos by mutableLongStateOf(0L)
        private set

    /** Rien à éteindre et rien à allumer ici : le bloc n'a pas à se redessiner. */
    fun ignores(word: IntRange?, sentence: IntRange?): Boolean =
        timelines.all { it.isEmpty } &&
            (word == null || !word.overlaps(offsetRange)) &&
            (sentence == null || (!sentence.overlaps(offsetRange) && sentence.first <= offsetRange.first))

    fun retarget(word: IntRange?, sentence: IntRange?, reduced: Boolean, nanos: Long) {
        val text = layout?.layoutInput?.text ?: return
        fun duration(ms: Int) = if (reduced) 0 else ms
        pruneCaches()

        // Plage de plusieurs mots : flash d'arrivée, ou phrase d'un moteur sans repères par
        // mot. Elle est surlignée d'un bloc, aucun mot n'est deviné (ADR-021).
        val isBlock = word != null && (sentence == null || word == sentence) && text.hasSpaceIn(word)
        blocks.retarget(
            targets = word.takeIf { isBlock }.toTarget(FadeTarget(1f, duration(SENTENCE_IN_MS))),
            fadeOutMs = duration(SENTENCE_OUT_MS),
            nanos = nanos,
        )

        val wordTargets = LinkedHashMap<IntRange, FadeTarget>()
        if (word != null && !isBlock) {
            wordTargets += word.toTarget(FadeTarget(1f, duration(WORD_IN_MS)))
            if (sentence != null && !reduced) {
                nextWordRanges(
                    text = text,
                    start = word.last + 1 - offsetRange.first,
                    endExclusive = sentence.last + 1 - offsetRange.first,
                    count = ANNOUNCED_WORDS,
                ).forEach { local ->
                    val absolute = (local.first + offsetRange.first)..(local.last + offsetRange.first)
                    if (!absolute.overlaps(word)) wordTargets[absolute] = FadeTarget(ANNOUNCED_LEVEL, ANNOUNCE_IN_MS)
                }
            }
        }
        words.retarget(wordTargets, duration(WORD_TRAIL_MS), nanos)

        sentences.retarget(
            sentence.toTarget(FadeTarget(1f, duration(SENTENCE_IN_MS))),
            duration(SENTENCE_OUT_MS),
            nanos,
        )

        val zoneTargets = LinkedHashMap<IntRange, FadeTarget>()
        if (sentence != null) {
            val end = sentence.first.coerceAtMost(offsetRange.last + 1)
            // Le texte déjà voilé reste une zone ; la phrase qui vient de finir en est une
            // seconde, seule à fondre.
            val settled = (narratedStart ?: end).coerceAtMost(end)
            val target = FadeTarget(1f, duration(SENTENCE_OUT_MS))
            if (settled > offsetRange.first) zoneTargets[offsetRange.first until settled] = target
            if (end > max(settled, offsetRange.first)) zoneTargets[max(settled, offsetRange.first) until end] = target
        }
        readZones.retarget(zoneTargets, duration(SENTENCE_OUT_MS), nanos)
        narratedStart = sentence?.first
    }

    fun advanceTo(nanos: Long) {
        frameNanos = nanos
    }

    fun isRunningAt(nanos: Long): Boolean = timelines.any { it.isRunningAt(nanos) }

    fun draw(
        scope: ContentDrawScope,
        colors: NarrationColors,
        selectionPath: Path?,
        selectionColor: Color,
    ) = with(scope) {
        val now = frameNanos
        sentences.forEach(now) { range, value ->
            pill(range)?.let { drawPath(it, colors.sentence, alpha = value) }
        }
        selectionPath?.let { drawPath(it, selectionColor) }
        // Sans repères par mot, la phrase entière porte la couleur de phrase du thème : jamais
        // le jaune des surlignages, avec lequel elle se confondait (audit UX 6).
        blocks.forEach(now) { range, value ->
            pill(range)?.let { drawPath(it, colors.sentence, alpha = value) }
        }
        // La pastille ne porte que le mot prononcé et le début de sa traîne : un mot
        // seulement annoncé n'en a pas.
        words.forEach(now) { range, value ->
            val pillAlpha = (value - ANNOUNCED_LEVEL) / (1f - ANNOUNCED_LEVEL)
            if (pillAlpha > 0f) pill(range)?.let { drawPath(it, colors.wordPill, alpha = pillAlpha) }
        }

        val currentLayout = layout
        if (currentLayout == null || words.isEmpty) {
            drawContent()
        } else {
            drawContentWithTintedWords(currentLayout, colors, now)
        }

        readZones.forEach(now) { range, value ->
            zone(range)?.let { drawPath(it, colors.readScrim, alpha = value) }
        }
    }

    // Le mot est découpé du texte puis repeint, plutôt que peint par-dessus : deux couches
    // superposées laisseraient un liseré de la couleur d'origine autour des lettres.
    private fun ContentDrawScope.drawContentWithTintedWords(layout: TextLayoutResult, colors: NarrationColors, now: Long) {
        val tinted = ArrayList<Pair<Rect, Float>>()
        words.forEach(now) { range, value -> rects(range).forEach { tinted += it to value } }
        withTransform({
            tinted.forEach { (rect, _) -> clipRect(rect.left, rect.top, rect.right, rect.bottom, ClipOp.Difference) }
        }) {
            this@drawContentWithTintedWords.drawContent()
        }
        val styleColor = layout.layoutInput.style.color
        val base = if (styleColor.isSpecified) styleColor else colors.text
        tinted.forEach { (rect, value) ->
            clipRect(rect.left, rect.top, rect.right, rect.bottom) {
                drawText(layout, color = lerp(base, colors.word, value))
            }
        }
    }

    private fun rects(range: IntRange): List<Rect> =
        rectCache.getOrPut(range) { layout?.let { lineRects(it, offsetRange, range) }.orEmpty() }

    private fun pill(range: IntRange): Path? =
        pillCache.getOrPut(range) { rects(range).toPillPath(cornerPx, horizontalPadPx) }

    private fun zone(range: IntRange): Path? =
        zoneCache.getOrPut(range) { layout?.let { absoluteRangePath(it, offsetRange, range) } }

    /** Une page longue ne garde pas la géométrie de tous ses mots déjà prononcés. */
    private fun pruneCaches() {
        if (rectCache.size <= MAX_CACHED_RANGES) return
        rectCache.clear()
        pillCache.clear()
        zoneCache.clear()
    }

    private fun IntRange?.toTarget(target: FadeTarget): Map<IntRange, FadeTarget> =
        if (this != null && !isEmpty() && overlaps(offsetRange)) mapOf(this to target) else emptyMap()

    private fun CharSequence.hasSpaceIn(absolute: IntRange): Boolean {
        val start = (absolute.first - offsetRange.first).coerceIn(0, length)
        val end = (absolute.last + 1 - offsetRange.first).coerceIn(start, length)
        return (start until end).any { this[it] == ' ' || this[it] == '\n' || this[it] == ChapterTextMeasurer.PARAGRAPH_SEPARATOR_INVISIBLE }
    }
}

/**
 * [reduceMotion] est la préférence d'InkTone ; le réglage d'animation d'Android est pris
 * en compte ici.
 */
@Composable
internal fun rememberNarrationDrawState(
    highlightedRange: State<IntRange?>,
    narratedSentenceRange: State<IntRange?>,
    layout: TextLayoutResult?,
    offsetRange: IntRange,
    reduceMotion: Boolean,
): NarrationDrawState {
    val density = LocalDensity.current
    val reduced = reduceMotion || reducedMotionDuration(1) == 0
    val drawState = remember(layout, offsetRange, density) {
        with(density) { NarrationDrawState(layout, offsetRange, SENTENCE_CORNER_RADIUS.toPx(), SENTENCE_PAD_H.toPx()) }
    }
    LaunchedEffect(drawState, highlightedRange, narratedSentenceRange, reduced) {
        if (layout == null) return@LaunchedEffect
        snapshotFlow { highlightedRange.value to narratedSentenceRange.value }.collectLatest { (word, sentence) ->
            if (drawState.ignores(word, sentence)) return@collectLatest
            withFrameNanos { nanos ->
                drawState.retarget(word, sentence, reduced, nanos)
                drawState.advanceTo(nanos)
            }
            while (drawState.isRunningAt(drawState.frameNanos)) {
                withFrameNanos(drawState::advanceTo)
            }
        }
    }
    return drawState
}

private val SENTENCE_CORNER_RADIUS = 4.dp
private val SENTENCE_PAD_H = 2.dp
private const val WORD_IN_MS = 90
private const val WORD_TRAIL_MS = 650
private const val ANNOUNCE_IN_MS = 140
private const val ANNOUNCED_LEVEL = 0.45f
private const val ANNOUNCED_WORDS = 2
private const val SENTENCE_IN_MS = 180
private const val SENTENCE_OUT_MS = 350
private const val MAX_CACHED_RANGES = 64
