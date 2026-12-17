package com.inktone.feature.reader.pagination

/**
 * Implémentation du moteur de pagination virtuelle (Tâche 3a.1).
 * Ne dépend que de géométrie de ligne déjà mesurée (`LineGeometry`) et
 * des offsets de début de chaque phrase **dans ce même repère** — la
 * mesure réelle du texte (`TextMeasurer`, `AnnotatedString`) est
 * produite en amont par `ChapterTextMeasurer`, côté Compose. Cette
 * séparation est ce qui rend le calcul de pagination testable en JVM pur
 * (Tâche 3a.4), sans dépendre d'un runtime Android pour mesurer des
 * polices.
 *
 * Volontairement pas de dépendance à `domain.model.Sentence` ici : ses
 * `startOffset`/`endOffset` sont exprimés dans la ressource EPUB
 * d'origine, pas dans le texte concaténé mesuré (qui insère ses propres
 * séparateurs entre phrases/paragraphes). Réutiliser directement
 * `Sentence.startOffset` serait un bug d'espace de coordonnées — l'appelant
 * (`ChapterTextMeasurer`) doit fournir les offsets locaux au texte qu'il
 * a lui-même construit.
 *
 * Découpage : accumulation des hauteurs de ligne réelles jusqu'à
 * dépasser la hauteur utile du viewport, jamais une hauteur de ligne
 * constante (3a.1, point 3). Une fois les frontières de page obtenues en
 * offsets de caractère, les phrases sont réparties par leur offset de
 * début : une phrase appartient entièrement à la page où elle commence,
 * même si son rendu visuel déborde sur la page suivante à cause d'une
 * coupure de ligne à l'intérieur de la phrase. Cette règle d'affectation
 * garantit *par construction* qu'il n'y a jamais de recouvrement entre
 * pages au niveau des phrases — un test qui se contente de le vérifier
 * est donc tautologique, pas un garde-fou. Le vrai garde-fou est sur les
 * lignes, seul niveau où l'algorithme peut réellement se tromper : voir
 * `computePageLineRanges`.
 */
class VirtualPaginationEngine : VirtualPagination {

    private data class ChapterEntry(
        val styleKey: PaginationStyleKey,
        val pages: List<IntRange>,
        val pageOffsetRanges: List<IntRange>,
        /** Index d'image par page (voir [ImageAnchor]), `null` pour une page de texte. */
        val pageImages: List<Int?>,
        val pageSegments: List<List<PageContentSegment>>,
        val pageColumns: List<List<PageColumn>>,
    )

    private val cache = mutableMapOf<Int, ChapterEntry>()

    /**
     * Recalcule la pagination du chapitre si la clé de style a changé
     * depuis le dernier appel. Aucun effet si le cache est déjà à jour
     * pour ce chapitre — c'est l'invalidation décrite en 3a.1.
     *
     * [force] outrepasse ce court-circuit à clé de style égale — la
     * mesure en deux temps de 3a.3 appelle plusieurs fois `updateChapter`
     * pour le **même** chapitre et la **même** clé de style (page 1
     * immédiate, puis chapitre complet une fois mesuré en arrière-plan) :
     * sans `force`, le deuxième appel serait vu comme un cache hit et
     * silencieusement ignoré.
     *
     * Retourne `true` si un recalcul a effectivement eu lieu (utile pour
     * vérifier l'invalidation, Tâche 3a.4 test 7).
     */
    fun updateChapter(
        chapterIndex: Int,
        styleKey: PaginationStyleKey,
        lines: List<LineGeometry>,
        sentenceStartOffsets: List<Int>,
        force: Boolean = false,
        imageAnchors: List<ImageAnchor> = emptyList(),
        leadingSpacePx: Float = 0f,
    ): Boolean {
        val existing = cache[chapterIndex]
        if (!force && existing != null && existing.styleKey == styleKey) return false
        val columnPages = computePages(
            lines,
            sentenceStartOffsets,
            styleKey.columnWidthPx.toFloat(),
            styleKey.viewportHeightPx.toFloat(),
            styleKey.paddingPx.toFloat(),
            imageAnchors,
            leadingSpacePx,
        )
        val computed = groupIntoSpreads(columnPages, styleKey.columns)
        cache[chapterIndex] = ChapterEntry(
            styleKey,
            computed.sentenceRanges,
            computed.offsetRanges,
            computed.images,
            computed.segments,
            computed.columns,
        )
        return true
    }

    internal fun retainChapters(chapterIndices: Set<Int>) {
        cache.keys.retainAll(chapterIndices)
    }

    override fun pageCount(chapterIndex: Int): Int =
        cache[chapterIndex]?.pages?.size?.coerceAtLeast(1) ?: 1

    override fun pageIndexAt(chapterIndex: Int, sentenceIndex: Int): Int {
        val pages = cache[chapterIndex]?.pages ?: return 0
        if (pages.isEmpty()) return 0
        val found = pages.indexOfFirst { sentenceIndex in it }
        if (found >= 0) return found
        return if (sentenceIndex < (pages.firstOrNull { !it.isEmpty() }?.first ?: 0)) 0 else pages.lastIndex
    }

    /** Index de l'image affichée par cette page (voir [ImageAnchor]), `null` pour une page de texte. */
    fun pageImageIndex(chapterIndex: Int, pageIndex: Int): Int? =
        cache[chapterIndex]?.pageImages?.getOrNull(pageIndex)

    fun pageSegments(chapterIndex: Int, pageIndex: Int): List<PageContentSegment> =
        cache[chapterIndex]?.pageSegments?.getOrNull(pageIndex).orEmpty()

    /** Colonnes de la page, de gauche à droite ; une seule hors double page, ou en fin de chapitre. */
    fun pageColumns(chapterIndex: Int, pageIndex: Int): List<PageColumn> =
        cache[chapterIndex]?.pageColumns?.getOrNull(pageIndex).orEmpty()

    override fun sentenceRangeOf(chapterIndex: Int, pageIndex: Int): IntRange =
        cache[chapterIndex]?.pages?.getOrNull(pageIndex) ?: IntRange.EMPTY

    /**
     * Fenêtre de caractères `[start, end]`, dans le repère de
     * l'`AnnotatedString` mesuré par `ChapterTextMeasurer`, couverte par
     * cette page. Utilisée par le rendu (3a.2) pour trancher
     * l'`AnnotatedString` du chapitre et pour déterminer, pendant le TTS,
     * si le mot en cours de lecture est physiquement sur cette page —
     * y compris quand sa phrase déborde sur la page suivante (voir la
     * KDoc de classe).
     */
    fun pageOffsetRange(chapterIndex: Int, pageIndex: Int): IntRange =
        cache[chapterIndex]?.pageOffsetRanges?.getOrNull(pageIndex) ?: IntRange.EMPTY

    /**
     * Index de la page dont la fenêtre d'offsets contient [charOffset], ou -1 si aucune. Une
     * fenêtre finit sur la fin (exclusive) de sa dernière ligne, qui est aussi le début de la
     * page suivante : à cette frontière, la page qui commence l'emporte.
     */
    fun pageIndexAtOffset(chapterIndex: Int, charOffset: Int): Int {
        val ranges = cache[chapterIndex]?.pageOffsetRanges ?: return -1
        val index = ranges.indexOfLast { !it.isEmpty() && it.first <= charOffset }
        return index.takeIf { it >= 0 && charOffset <= ranges[it].last } ?: -1
    }

    private data class ComputedPages(
        val sentenceRanges: List<IntRange>,
        val offsetRanges: List<IntRange>,
        val images: List<Int?>,
        val segments: List<List<PageContentSegment>>,
        /** Espace en tête de chapitre, en haut de la première page. */
        val leadingSpacePx: Float = 0f,
        val columns: List<List<PageColumn>> = offsetRanges.indices.map {
            listOf(PageColumn(offsetRanges[it], segments[it], topSpacePx = if (it == 0) leadingSpacePx else 0f))
        },
    )

    /**
     * Pages de [columns] colonnes : les pages d'une colonne, mesurées à sa largeur, regroupées
     * dans l'ordre. Une page couvre alors le texte et les phrases de toutes ses colonnes.
     */
    private fun groupIntoSpreads(pages: ComputedPages, columns: Int): ComputedPages {
        if (columns == 1) return pages
        val groups = pages.offsetRanges.indices.chunked(columns)
        fun union(ranges: List<IntRange>): IntRange {
            val filled = ranges.filterNot { it.isEmpty() }
            return if (filled.isEmpty()) IntRange.EMPTY else filled.first().first..filled.last().last
        }
        return ComputedPages(
            sentenceRanges = groups.map { group -> union(group.map { pages.sentenceRanges[it] }) },
            offsetRanges = groups.map { group -> union(group.map { pages.offsetRanges[it] }) },
            images = groups.map { group -> group.firstNotNullOfOrNull { pages.images[it] } },
            segments = groups.map { group -> group.flatMap { pages.segments[it] } },
            columns = groups.map { group ->
                group.map { PageColumn(pages.offsetRanges[it], pages.segments[it], topSpacePx = if (it == 0) pages.leadingSpacePx else 0f) }
            },
        )
    }

    /**
     * Pages de texte coupées à chaque [ImageAnchor], une page par image
     * intercalée à sa place. Une page d'image n'a ni phrase ni plage
     * d'offsets : le texte, ses offsets et la partition des phrases restent
     * exactement ceux d'un chapitre sans image.
     */
    private fun computePages(
        lines: List<LineGeometry>,
        sentenceStartOffsets: List<Int>,
        contentWidthPx: Float,
        viewportHeightPx: Float,
        paddingPx: Float,
        imageAnchors: List<ImageAnchor>,
        leadingSpacePx: Float,
    ): ComputedPages {
        val hasText = lines.isNotEmpty() && sentenceStartOffsets.isNotEmpty()
        if (!hasText && imageAnchors.isEmpty()) {
            return ComputedPages(listOf(IntRange.EMPTY), listOf(IntRange.EMPTY), listOf(null), listOf(emptyList()))
        }
        if (imageAnchors.isEmpty()) {
            val pageLineRanges = computePageLineRanges(lines, viewportHeightPx, leadingSpacePx)
            val offsetRanges = pageLineRanges.map { range -> lines[range.first].startOffset..lines[range.last].endOffset }
            val sentenceRanges = computeSentenceRanges(sentenceStartOffsets, offsetRanges.map { it.last })
            return ComputedPages(
                sentenceRanges,
                offsetRanges,
                sentenceRanges.map { null },
                offsetRanges.map { listOf(PageContentSegment.Text(it)) },
                leadingSpacePx,
            )
        }

        return computeMixedPages(lines, sentenceStartOffsets, contentWidthPx, viewportHeightPx, paddingPx, imageAnchors, leadingSpacePx)
    }

    private fun computeMixedPages(
        lines: List<LineGeometry>,
        sentenceStartOffsets: List<Int>,
        columnWidthPx: Float,
        viewportHeightPx: Float,
        paddingPx: Float,
        imageAnchors: List<ImageAnchor>,
        leadingSpacePx: Float,
    ): ComputedPages {
        data class MutablePage(
            val segments: MutableList<PageContentSegment> = mutableListOf(),
            var usedHeightPx: Float = 0f,
        )

        val contentWidthPx = columnWidthPx.coerceAtLeast(1f)
        val figureGapPx = (paddingPx * 0.5f).coerceAtLeast(4f)
        val pages = mutableListOf<MutablePage>()
        var current = MutablePage(usedHeightPx = leadingSpacePx)
        var previousLineBottom: Float? = null

        fun closePage() {
            if (current.segments.isNotEmpty()) pages.add(current)
            current = MutablePage()
        }

        fun addTextLine(lineIndex: Int) {
            val line = lines[lineIndex]
            val lineHeight = (line.bottom - line.top).coerceAtLeast(0f)
            val gap = if (current.segments.isEmpty()) {
                0f
            } else {
                (line.top - (previousLineBottom ?: line.top)).coerceAtLeast(0f)
            }
            val overflows = current.segments.isNotEmpty() && current.usedHeightPx + gap + lineHeight > viewportHeightPx
            // Un espace qui ne tient plus reste au bas de sa page, comme dans [computePageLineRanges].
            val spaceAtBreak = overflows && line.isSpace()
            if (overflows && !spaceAtBreak) {
                closePage()
            }

            val wasEmpty = current.segments.isEmpty()
            val range = line.startOffset..(line.endOffset - 1).coerceAtLeast(line.startOffset)
            val last = current.segments.lastOrNull() as? PageContentSegment.Text
            if (last != null) {
                current.segments[current.segments.lastIndex] =
                    PageContentSegment.Text(last.offsetRange.first..range.last)
            } else {
                current.segments.add(PageContentSegment.Text(range))
            }
            current.usedHeightPx += if (wasEmpty) lineHeight else gap + lineHeight
            previousLineBottom = line.bottom
            if (spaceAtBreak) closePage()
        }

        var lineCursor = 0
        var anchorCursor = 0
        val anchors = imageAnchors.sortedBy { it.textOffset }
        while (lineCursor < lines.size || anchorCursor < anchors.size) {
            val anchor = anchors.getOrNull(anchorCursor)
            val nextLineOffset = lines.getOrNull(lineCursor)?.startOffset ?: Int.MAX_VALUE
            if (anchor == null || nextLineOffset < anchor.textOffset) {
                if (lineCursor < lines.size) {
                    addTextLine(lineCursor++)
                } else {
                    break
                }
                continue
            }

            val measuredCaptionLines = anchor.captionOffsetRange?.let { caption ->
                lines.indices.filter { index ->
                    lines[index].startOffset <= caption.last && lines[index].endOffset > caption.first
                }
            }.orEmpty()
            val measuredCaptionHeight = if (measuredCaptionLines.isEmpty()) {
                0f
            } else {
                lines[measuredCaptionLines.last()].bottom - lines[measuredCaptionLines.first()].top
            }
            val ratio = anchor.aspectRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
            val preferredImageHeight = minOf(contentWidthPx / ratio, viewportHeightPx * MAX_FIGURE_HEIGHT_FRACTION)
            val minimumReadableHeight = minOf(preferredImageHeight, viewportHeightPx * MIN_FIGURE_HEIGHT_FRACTION)
            val measuredCaptionGap = if (measuredCaptionLines.isEmpty()) 0f else figureGapPx
            val captionCanStayWithFigure = measuredCaptionLines.isEmpty() ||
                measuredCaptionHeight + measuredCaptionGap + figureGapPx + minimumReadableHeight <= viewportHeightPx
            if (
                !captionCanStayWithFigure &&
                anchor.captionBeforeImage &&
                measuredCaptionLines.isNotEmpty() &&
                lineCursor <= measuredCaptionLines.last()
            ) {
                addTextLine(lineCursor++)
                continue
            }
            val captionWasLaidOutBeforeImage = !captionCanStayWithFigure &&
                anchor.captionBeforeImage &&
                measuredCaptionLines.isNotEmpty() &&
                lineCursor > measuredCaptionLines.last()
            val captionLines =
                if (captionCanStayWithFigure && !captionWasLaidOutBeforeImage) measuredCaptionLines else emptyList()
            val captionRange = anchor.captionOffsetRange.takeIf { captionLines.isNotEmpty() }
            val captionHeight = if (captionLines.isEmpty()) 0f else measuredCaptionHeight
            val captionGap = if (captionLines.isEmpty()) 0f else measuredCaptionGap
            val followingLineIndex = if (captionLines.isNotEmpty()) captionLines.last() + 1 else lineCursor
            val followingLine = lines.getOrNull(followingLineIndex)
            val precedingSourceBottom = captionLines.lastOrNull()?.let { lines[it].bottom } ?: previousLineBottom
            val followingLineGap = if (followingLine != null && precedingSourceBottom != null) {
                (followingLine.top - precedingSourceBottom).coerceAtLeast(0f)
            } else {
                0f
            }
            val followingTextHeight = followingLine?.let {
                followingLineGap + (it.bottom - it.top).coerceAtLeast(0f)
            } ?: 0f
            // L'espace propre du livre au-dessus de l'image tombe en haut d'une page, comme entre deux paragraphes.
            var gapBefore = if (current.segments.isEmpty()) 0f else figureGapPx + anchor.spaceBeforePx
            val gapAfter = figureGapPx + anchor.spaceAfterPx
            fun availableImageHeight(reserveFollowingText: Boolean): Float =
                (
                    viewportHeightPx - current.usedHeightPx - gapBefore - captionHeight - captionGap - gapAfter -
                        (if (reserveFollowingText) followingTextHeight else 0f)
                    )
                    .coerceAtLeast(0f)

            var reserveFollowingText = true
            var imageHeight = minOf(preferredImageHeight, availableImageHeight(reserveFollowingText))
            if (imageHeight < minimumReadableHeight && current.segments.isNotEmpty()) {
                closePage()
                gapBefore = 0f
                imageHeight = minOf(preferredImageHeight, availableImageHeight(reserveFollowingText))
            }
            if (imageHeight < minimumReadableHeight && followingTextHeight > 0f) {
                reserveFollowingText = false
                imageHeight = minOf(preferredImageHeight, availableImageHeight(reserveFollowingText))
            }

            current.segments.add(
                PageContentSegment.Figure(
                    imageIndex = anchor.imageIndex,
                    imageHeightPx = imageHeight,
                    captionOffsetRange = captionRange,
                    captionBeforeImage = anchor.captionBeforeImage,
                    gapBeforePx = gapBefore,
                    captionGapPx = captionGap,
                    gapAfterPx = gapAfter,
                ),
            )
            current.usedHeightPx += gapBefore + imageHeight + captionGap + captionHeight + gapAfter
            if (captionLines.isNotEmpty()) {
                previousLineBottom = lines[captionLines.last()].bottom
                while (lineCursor < lines.size && lineCursor <= captionLines.last()) lineCursor++
            }
            anchorCursor++
        }
        if (current.segments.isNotEmpty()) pages.add(current)
        if (pages.isEmpty()) pages.add(MutablePage())

        val segments = pages.map { it.segments.toList() }
        val offsetRanges = segments.map { pageSegments ->
            val ranges = pageSegments.mapNotNull { segment ->
                when (segment) {
                    is PageContentSegment.Text -> segment.offsetRange
                    is PageContentSegment.Figure -> segment.captionOffsetRange
                }
            }.filterNot { it.isEmpty() }
            if (ranges.isEmpty()) IntRange.EMPTY else ranges.minOf { it.first }..ranges.maxOf { it.last }
        }
        val sentenceIndicesByPage = Array(pages.size) { mutableListOf<Int>() }
        sentenceStartOffsets.forEachIndexed { sentenceIndex, offset ->
            val pageIndex = segments.indexOfFirst { pageSegments ->
                pageSegments.any { segment ->
                    val range = when (segment) {
                        is PageContentSegment.Text -> segment.offsetRange
                        is PageContentSegment.Figure -> segment.captionOffsetRange
                    }
                    range?.let { offset in it } == true
                }
            }
            if (pageIndex >= 0) sentenceIndicesByPage[pageIndex].add(sentenceIndex)
        }
        val sentenceRanges = sentenceIndicesByPage.map { indices ->
            if (indices.isEmpty()) IntRange.EMPTY else indices.first()..indices.last()
        }
        val images = segments.map { pageSegments ->
            pageSegments.filterIsInstance<PageContentSegment.Figure>().firstOrNull()?.imageIndex
        }
        return ComputedPages(sentenceRanges, offsetRanges, images, segments, leadingSpacePx)
    }

    private fun computeSentenceRanges(sentenceStartOffsets: List<Int>, pageEndOffsets: List<Int>): List<IntRange> {
        val lastSentenceIndex = sentenceStartOffsets.lastIndex
        if (pageEndOffsets.isEmpty()) return listOf(0..lastSentenceIndex)

        val ranges = mutableListOf<IntRange>()
        var cursor = 0
        for (pageIndex in pageEndOffsets.indices) {
            if (cursor > lastSentenceIndex) continue
            val isLastPage = pageIndex == pageEndOffsets.lastIndex
            val boundary = pageEndOffsets[pageIndex]
            val pageStart = cursor
            while (cursor <= lastSentenceIndex && (isLastPage || sentenceStartOffsets[cursor] < boundary)) {
                cursor++
            }
            if (cursor == pageStart) {
                // Garantit la progression : au moins une phrase par page tant
                // qu'il en reste, même si la frontière de ligne tombe avant le
                // début de la phrase suivante (page très courte).
                cursor++
            }
            ranges.add(pageStart..(cursor - 1))
        }
        if (cursor <= lastSentenceIndex) {
            val last = ranges.removeAt(ranges.lastIndex)
            ranges.add(last.first..lastSentenceIndex)
        }
        return ranges
    }

    private companion object {
        const val MAX_FIGURE_HEIGHT_FRACTION = 0.68f
        const val MIN_FIGURE_HEIGHT_FRACTION = 0.28f
    }
}

/**
 * Découpe les lignes mesurées en pages par accumulation de hauteur
 * réelle (3a.1, point 3) — le cœur du moteur, isolé en fonction pure
 * top-level pour être testé directement sur la géométrie de ligne, sans
 * passer par la partition des phrases qui en découle. C'est le garde-fou
 * principal du lot (Tâche 3a.4, test 6 révisé) : la partition des
 * phrases par offset de début est correcte *par construction* de
 * l'algorithme d'affectation, donc ne peut plus jamais échouer une fois
 * qu'on lui fait confiance — un test qui ne porte que sur elle ne garde
 * plus rien. Le découpage en lignes, lui, peut réellement se tromper
 * (page trop pleine, page à moitié vide, ligne perdue) : c'est lui qu'il
 * faut vérifier.
 */
internal fun computePageLineRanges(lines: List<LineGeometry>, viewportHeightPx: Float, leadingSpacePx: Float = 0f): List<IntRange> {
    if (lines.isEmpty()) return emptyList()
    val ranges = mutableListOf<IntRange>()
    var pageStart = 0
    // La première page commence par l'espace en tête du chapitre.
    var pageTop = lines[0].top - leadingSpacePx
    for (i in lines.indices) {
        if (i < pageStart) continue
        val heightIfAdded = lines[i].bottom - pageTop
        if (heightIfAdded > viewportHeightPx && i > pageStart) {
            if (lines[i].isSpace()) {
                // Un espace qui ne tient plus reste au bas de sa page : en haut de la suivante, il la
                // décalerait, comme une marge qu'un navigateur abandonne à la coupure.
                ranges.add(pageStart..i)
                pageStart = i + 1
                pageTop = lines.getOrNull(i + 1)?.top ?: 0f
            } else {
                ranges.add(pageStart until i)
                pageStart = i
                pageTop = lines[i].top
            }
        }
    }
    if (pageStart <= lines.lastIndex) ranges.add(pageStart..lines.lastIndex)
    return ranges
}

/** Ligne sans texte : l'espace propre qu'un livre pose au-dessus d'un bloc. */
private fun LineGeometry.isSpace(): Boolean = startOffset == endOffset
