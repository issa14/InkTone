package com.inktone.feature.reader.pagination

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests du moteur de pagination pur (Tâche 3a.4, tests 1-9). Aucune
 * dépendance Compose UI ici — voir l'écart déclaré dans
 * `ChapterTextMeasurer` : la mesure réelle du texte (TextMeasurer) n'est
 * couverte que par les tests Compose, pas ici. Ces fixtures simulent des
 * lignes déjà mesurées (`LineGeometry`) pour tester uniquement la
 * logique de découpage en pages et de partition des phrases.
 */
class VirtualPaginationEngineTest {

    private val defaultStyleKey = PaginationStyleKey(
        fontSizeSp = 18,
        lineHeightSp = 24,
        fontFamilyKey = "default",
        viewportWidthPx = 1000,
        viewportHeightPx = 100,
        paddingPx = 16,
    )

    /** Une ligne de 20px de haut par sentence, une phrase par ligne, pour simplifier les fixtures. */
    private fun uniformLines(sentenceCount: Int, lineHeight: Float = 20f): Pair<List<LineGeometry>, List<Int>> {
        val lines = mutableListOf<LineGeometry>()
        val offsets = mutableListOf<Int>()
        var offset = 0
        for (i in 0 until sentenceCount) {
            val text = "phrase$i "
            offsets.add(offset)
            lines.add(
                LineGeometry(
                    top = i * lineHeight,
                    bottom = (i + 1) * lineHeight,
                    startOffset = offset,
                    endOffset = offset + text.length,
                ),
            )
            offset += text.length
        }
        return lines to offsets
    }

    @Test
    fun `une double page regroupe les pages de colonne deux a deux`() {
        val single = VirtualPaginationEngine()
        val spread = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(25)
        single.updateChapter(0, defaultStyleKey, lines, offsets)
        spread.updateChapter(0, defaultStyleKey.copy(columns = 2, columnGapPx = 32), lines, offsets)

        // 5 lignes par colonne : 5 pages de colonne, en 3 doubles pages.
        assertEquals(5, single.pageCount(0))
        assertEquals(3, spread.pageCount(0))
        val columns = spread.pageColumns(0, 1)
        assertEquals(listOf(single.pageOffsetRange(0, 2), single.pageOffsetRange(0, 3)), columns.map { it.offsetRange })
        assertEquals(single.pageOffsetRange(0, 2).first..single.pageOffsetRange(0, 3).last, spread.pageOffsetRange(0, 1))
        assertEquals(single.sentenceRangeOf(0, 2).first..single.sentenceRangeOf(0, 3).last, spread.sentenceRangeOf(0, 1))
        assertEquals("la dernière double page n'a qu'une colonne", 1, spread.pageColumns(0, 2).size)
        assertEquals(1, spread.pageIndexAtOffset(0, single.pageOffsetRange(0, 3).first))
    }

    @Test
    fun `une colonne de double page se mesure a la moitie de la page, ecart deduit`() {
        assertEquals(1000 - 32, defaultStyleKey.columnWidthPx)
        assertEquals((1000 - 32 - 32) / 2, defaultStyleKey.copy(columns = 2, columnGapPx = 32).columnWidthPx)
    }

    @Test
    fun `pageIndexAt croit avec l index de phrase et reste dans les bornes`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(20)
        engine.updateChapter(0, defaultStyleKey, lines, offsets)

        var previous = -1
        for (i in offsets.indices) {
            val pageIndex = engine.pageIndexAt(0, i)
            assertTrue(pageIndex >= previous)
            assertTrue(pageIndex in 0 until engine.pageCount(0))
            previous = pageIndex
        }
    }

    @Test
    fun `pageCount au moins 1 sur chapitre vide et sentenceRangeOf jamais vide sur page rendue`() {
        val engine = VirtualPaginationEngine()
        engine.updateChapter(0, defaultStyleKey, emptyList(), emptyList())

        assertTrue(engine.pageCount(0) >= 1)

        val (lines, offsets) = uniformLines(5)
        engine.updateChapter(1, defaultStyleKey, lines, offsets)
        for (page in 0 until engine.pageCount(1)) {
            assertFalse(engine.sentenceRangeOf(1, page).isEmpty())
        }
    }

    @Test
    fun `retainChapters libere les paginations hors de la fenetre active`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(20)
        engine.updateChapter(0, defaultStyleKey, lines, offsets)
        engine.updateChapter(1, defaultStyleKey, lines, offsets)
        val retainedPageCount = engine.pageCount(1)

        assertTrue(engine.pageCount(0) > 1)
        engine.retainChapters(setOf(1))

        assertEquals(1, engine.pageCount(0))
        assertEquals(retainedPageCount, engine.pageCount(1))
        assertEquals(-1, engine.pageIndexAtOffset(0, 0))
    }

    @Test
    fun `le premier caractere d une page appartient a cette page, pas a la precedente`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(20)
        engine.updateChapter(0, defaultStyleKey, lines, offsets)
        assertTrue(engine.pageCount(0) > 2)

        for (page in 0 until engine.pageCount(0)) {
            val range = engine.pageOffsetRange(0, page)
            assertEquals(page, engine.pageIndexAtOffset(0, range.first))
            assertEquals(page, engine.pageIndexAtOffset(0, range.last - 1))
        }
        assertEquals(-1, engine.pageIndexAtOffset(0, lines.last().endOffset + 1))
    }

    @Test
    fun `aller-retour sentenceRangeOf de pageIndexAt contient toujours l index d origine`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(37)
        engine.updateChapter(0, defaultStyleKey, lines, offsets)

        for (i in offsets.indices) {
            val page = engine.pageIndexAt(0, i)
            val range = engine.sentenceRangeOf(0, page)
            assertTrue("phrase $i devrait être dans $range (page $page)", i in range)
        }
    }

    @Test
    fun `reduire la police reduit la hauteur de ligne et augmente le nombre de pages`() {
        val engine = VirtualPaginationEngine()
        val (linesSmallFont, offsetsSmallFont) = uniformLines(40, lineHeight = 15f)
        val (linesBigFont, offsetsBigFont) = uniformLines(40, lineHeight = 30f)

        val smallFontKey = defaultStyleKey.copy(fontSizeSp = 14)
        val bigFontKey = defaultStyleKey.copy(fontSizeSp = 24)

        engine.updateChapter(0, smallFontKey, linesSmallFont, offsetsSmallFont)
        engine.updateChapter(1, bigFontKey, linesBigFont, offsetsBigFont)

        assertTrue(
            "une police plus grande (lignes plus hautes) doit produire plus de pages à viewport égal",
            engine.pageCount(1) > engine.pageCount(0),
        )
    }

    @Test
    fun `elargir le viewport reduit le nombre de pages`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(40)

        val narrowKey = defaultStyleKey.copy(viewportHeightPx = 100)
        val wideKey = defaultStyleKey.copy(viewportHeightPx = 400)

        engine.updateChapter(0, narrowKey, lines, offsets)
        engine.updateChapter(1, wideKey, lines, offsets)

        assertTrue(engine.pageCount(1) < engine.pageCount(0))
    }

    /**
     * Vrai par construction de `computeSentenceRanges` (chaque phrase est
     * affectée à la page où elle commence, sans recouvrement possible) —
     * ce test ne peut plus échouer, ce n'est donc plus le garde-fou
     * principal. Conservé car il ne coûte rien et documente le
     * comportement observable ; le garde-fou réel est sur les lignes
     * ci-dessous (`computePageLineRanges couvre exactement toutes les lignes`).
     */
    @Test
    fun `aucune phrase perdue - union des pages couvre exactement toutes les phrases`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(53)
        engine.updateChapter(0, defaultStyleKey, lines, offsets)

        val covered = mutableSetOf<Int>()
        for (page in 0 until engine.pageCount(0)) {
            val range = engine.sentenceRangeOf(0, page)
            for (i in range) {
                assertFalse("phrase $i couverte par plus d'une page", i in covered)
                covered.add(i)
            }
        }
        assertEquals(offsets.indices.toSet(), covered)
    }

    // --- Garde-fou principal : le découpage en LIGNES, seul niveau où
    // l'algorithme peut réellement produire une coupure ratée, une page
    // trop pleine ou une page à moitié vide (voir computePageLineRanges).

    @Test
    fun `computePageLineRanges couvre exactement toutes les lignes, sans trou ni recouvrement`() {
        val (lines, _) = uniformLines(53, lineHeight = 17f)
        val ranges = computePageLineRanges(lines, viewportHeightPx = 100f)

        val covered = mutableSetOf<Int>()
        for (range in ranges) {
            for (i in range) {
                assertFalse("ligne $i couverte par plus d'une page", i in covered)
                covered.add(i)
            }
        }
        assertEquals(lines.indices.toSet(), covered)
    }

    @Test
    fun `computePageLineRanges - chaque page tient dans la hauteur du viewport`() {
        val (lines, _) = uniformLines(53, lineHeight = 17f)
        val viewportHeightPx = 100f
        val ranges = computePageLineRanges(lines, viewportHeightPx)

        for (range in ranges) {
            val pageHeight = range.sumOf { (lines[it].bottom - lines[it].top).toDouble() }
            assertTrue(
                "la page $range dépasse la hauteur du viewport ($pageHeight > $viewportHeightPx)",
                pageHeight <= viewportHeightPx,
            )
        }
    }

    @Test
    fun `computePageLineRanges - aucune page n est evitablement a moitie vide`() {
        val (lines, _) = uniformLines(53, lineHeight = 17f)
        val viewportHeightPx = 100f
        val ranges = computePageLineRanges(lines, viewportHeightPx)

        for (pageIndex in 0 until ranges.lastIndex) {
            val range = ranges[pageIndex]
            val nextLineIndex = range.last + 1
            val pageTop = lines[range.first].top
            val heightWithNextLine = lines[nextLineIndex].bottom - pageTop
            assertTrue(
                "la page $range aurait pu accueillir la ligne $nextLineIndex sans dépasser $viewportHeightPx",
                heightWithNextLine > viewportHeightPx,
            )
        }
    }

    @Test
    fun `invalidation du cache - meme cle ne recalcule pas, cle differente recalcule`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(10)

        assertTrue(engine.updateChapter(0, defaultStyleKey, lines, offsets))
        // Même clé : pas de recalcul (simule un changement de thème, qui ne
        // fait pas partie de PaginationStyleKey).
        assertFalse(engine.updateChapter(0, defaultStyleKey, lines, offsets))

        // Interligne différent : recalcul.
        val differentLineHeightKey = defaultStyleKey.copy(lineHeightSp = 30)
        assertTrue(engine.updateChapter(0, differentLineHeightKey, lines, offsets))
    }

    @Test
    fun `force outrepasse le court-circuit a cle de style egale`() {
        val engine = VirtualPaginationEngine()
        val (partialLines, partialOffsets) = uniformLines(3)
        val (fullLines, fullOffsets) = uniformLines(10)

        assertTrue(engine.updateChapter(0, defaultStyleKey, partialLines, partialOffsets))
        assertEquals(2, engine.sentenceRangeOf(0, engine.pageCount(0) - 1).last)

        // Même clé, force=false : ignoré, la pagination reste celle des 3 phrases.
        assertFalse(engine.updateChapter(0, defaultStyleKey, fullLines, fullOffsets))

        // Même clé, force=true : recalcule bel et bien avec les nouvelles données.
        assertTrue(engine.updateChapter(0, defaultStyleKey, fullLines, fullOffsets, force = true))
        val covered = (0 until engine.pageCount(0)).flatMap { engine.sentenceRangeOf(0, it).toList() }.toSet()
        assertEquals(fullOffsets.indices.toSet(), covered)
    }

    @Test
    fun `hauteurs mixtes - un titre plus haut change le nombre de pages a texte egal`() {
        val engine = VirtualPaginationEngine()

        // Chapitre "plat" : 30 lignes de 20px.
        val (flatLines, flatOffsets) = uniformLines(30, lineHeight = 20f)

        // Même nombre de phrases, mais la première ligne (le titre) est
        // deux fois plus haute — simule un ParagraphStyle.HEADING mesuré
        // avec sa vraie géométrie plutôt qu'une hauteur de ligne constante.
        val mixedLines = flatLines.mapIndexed { index, line ->
            if (index == 0) {
                line.copy(bottom = line.top + 40f)
            } else {
                val shift = 20f // décalage dû à la première ligne plus haute
                line.copy(top = line.top + shift, bottom = line.bottom + shift)
            }
        }

        val viewportKey = defaultStyleKey.copy(viewportHeightPx = 100)
        engine.updateChapter(0, viewportKey, flatLines, flatOffsets)
        engine.updateChapter(1, viewportKey, mixedLines, flatOffsets)

        assertFalse(
            "une hauteur de ligne constante ne distinguerait pas un titre plus haut",
            engine.pageCount(0) == engine.pageCount(1),
        )
    }

    @Test
    fun `re-indexation - pageIndexAt retrouve la bonne page apres changement de viewport`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(60)

        val portraitKey = defaultStyleKey.copy(viewportHeightPx = 150, viewportWidthPx = 400)
        val landscapeKey = defaultStyleKey.copy(viewportHeightPx = 250, viewportWidthPx = 800)

        engine.updateChapter(0, portraitKey, lines, offsets)
        val currentSentenceIndex = 27
        val portraitPage = engine.pageIndexAt(0, currentSentenceIndex)
        assertTrue(currentSentenceIndex in engine.sentenceRangeOf(0, portraitPage))

        engine.updateChapter(0, landscapeKey, lines, offsets)
        val landscapePage = engine.pageIndexAt(0, currentSentenceIndex)
        assertTrue(currentSentenceIndex in engine.sentenceRangeOf(0, landscapePage))
    }

    // ---- Pages d'image (audit UX D48) ----

    @Test
    fun `un chapitre fait d'une seule image a une page, celle de l'image`() {
        val engine = VirtualPaginationEngine()
        engine.updateChapter(0, defaultStyleKey, emptyList(), emptyList(), imageAnchors = listOf(ImageAnchor(0, 0)))

        assertEquals(1, engine.pageCount(0))
        assertEquals(0, engine.pageImageIndex(0, 0))
        assertTrue(engine.sentenceRangeOf(0, 0).isEmpty())
    }

    @Test
    fun `l'espace en tete de chapitre prend sa place sur la premiere page seulement`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(10) // 5 lignes de 20 px par page de 100 px
        engine.updateChapter(0, defaultStyleKey, lines, offsets, leadingSpacePx = 40f)

        assertEquals("3 lignes sous les 40 px, puis 5 et 2", 3, engine.pageCount(0))
        assertEquals(0..2, engine.sentenceRangeOf(0, 0))
        assertEquals(40f, engine.pageColumns(0, 0).single().topSpacePx)
        assertEquals(0f, engine.pageColumns(0, 1).single().topSpacePx)

        val spread = VirtualPaginationEngine()
        spread.updateChapter(0, defaultStyleKey.copy(columns = 2, columnGapPx = 32), lines, offsets, leadingSpacePx = 40f)
        assertEquals("seule la premiere colonne le porte", listOf(40f, 0f), spread.pageColumns(0, 0).map { it.topSpacePx })
    }

    @Test
    fun `un espace qui tombe a la coupure reste au bas de sa page`() {
        // 4 lignes de 20 px, un espace de 40 px, puis 3 lignes : sur 100 px, l'espace ne tient plus.
        val lines = (0 until 4).map { LineGeometry(it * 20f, it * 20f + 20f, it * 10, it * 10 + 9) } +
            LineGeometry(80f, 120f, 40, 40) +
            (0 until 3).map { LineGeometry(120f + it * 20f, 140f + it * 20f, 41 + it * 10, 50 + it * 10) }
        val ranges = computePageLineRanges(lines, viewportHeightPx = 100f)
        assertEquals(listOf(0..4, 5..7), ranges)
    }

    @Test
    fun `une figure ajoute a ses ecarts les espaces propres du livre`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(4)
        val anchor = ImageAnchor(textOffset = offsets[2], imageIndex = 0, spaceBeforePx = 30f, spaceAfterPx = 50f)
        engine.updateChapter(0, defaultStyleKey.copy(viewportHeightPx = 1000), lines, offsets, imageAnchors = listOf(anchor))

        val figure = engine.pageSegments(0, 0).filterIsInstance<PageContentSegment.Figure>().single()
        // Écart propre à la page : la moitié de sa marge, 8 px.
        assertEquals(38f, figure.gapBeforePx)
        assertEquals(58f, figure.gapAfterPx)
    }

    @Test
    fun `une image au milieu partage la page avec le texte quand le seuil le permet`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(4) // 4 lignes de 20 px : tiennent sur une page de 100 px
        val anchor = ImageAnchor(textOffset = offsets[2], imageIndex = 0)
        engine.updateChapter(0, defaultStyleKey, lines, offsets, imageAnchors = listOf(anchor))

        assertEquals(3, engine.pageCount(0))
        assertEquals(listOf(null, 0, null), (0 until 3).map { engine.pageImageIndex(0, it) })
        assertEquals(0..1, engine.sentenceRangeOf(0, 0))
        assertEquals(2..2, engine.sentenceRangeOf(0, 1))
        assertEquals(3..3, engine.sentenceRangeOf(0, 2))
        assertTrue(engine.pageSegments(0, 1).first() is PageContentSegment.Figure)
        assertTrue(engine.pageSegments(0, 1).last() is PageContentSegment.Text)
        assertEquals(offsets[3], engine.pageOffsetRange(0, 2).first)
        assertEquals(1, engine.pageIndexAt(0, 2))
        assertEquals(2, engine.pageIndexAtOffset(0, offsets[3]))
    }

    @Test
    fun `lignes apres une image continuent sur la meme page`() {
        val engine = VirtualPaginationEngine()
        val style = defaultStyleKey.copy(viewportWidthPx = 120, viewportHeightPx = 100, paddingPx = 0)
        val (lines, offsets) = uniformLines(2, lineHeight = 20f)
        engine.updateChapter(
            0,
            style,
            lines,
            offsets,
            imageAnchors = listOf(ImageAnchor(textOffset = offsets[1], imageIndex = 0)),
        )

        assertEquals(1, engine.pageCount(0))
        val segments = engine.pageSegments(0, 0)
        assertTrue(segments[0] is PageContentSegment.Text)
        assertTrue(segments[1] is PageContentSegment.Figure)
        assertTrue(segments[2] is PageContentSegment.Text)
        assertEquals(0..1, engine.sentenceRangeOf(0, 0))
    }

    @Test
    fun `legende reste dans le groupe image et est comptee dans la hauteur`() {
        val engine = VirtualPaginationEngine()
        val style = defaultStyleKey.copy(viewportWidthPx = 120, viewportHeightPx = 100, paddingPx = 0)
        val (lines, offsets) = uniformLines(3, lineHeight = 20f)
        val captionRange = lines[1].startOffset..lines[1].endOffset
        engine.updateChapter(
            0,
            style,
            lines,
            offsets,
            imageAnchors = listOf(
                ImageAnchor(
                    textOffset = captionRange.first,
                    imageIndex = 0,
                    aspectRatio = 1f,
                    captionOffsetRange = captionRange,
                ),
            ),
        )

        val figure = engine.pageSegments(0, 0).filterIsInstance<PageContentSegment.Figure>().single()
        assertEquals(captionRange, figure.captionOffsetRange)
        assertTrue(engine.pageOffsetRange(0, 0).contains(captionRange.first))
        assertEquals(0, engine.pageIndexAtOffset(0, captionRange.first))
    }

    @Test
    fun `une legende trop haute reprend comme texte sans reduire l image sous le seuil`() {
        val engine = VirtualPaginationEngine()
        val style = defaultStyleKey.copy(viewportWidthPx = 120, viewportHeightPx = 100, paddingPx = 0)
        val (lines, offsets) = uniformLines(4, lineHeight = 30f)
        val captionRange = lines[0].startOffset..(lines[2].endOffset - 1)
        engine.updateChapter(
            0,
            style,
            lines,
            offsets,
            imageAnchors = listOf(
                ImageAnchor(
                    textOffset = captionRange.first,
                    imageIndex = 0,
                    aspectRatio = 1f,
                    captionOffsetRange = captionRange,
                ),
            ),
        )

        val figure = engine.pageSegments(0, 0).filterIsInstance<PageContentSegment.Figure>().single()
        assertTrue(figure.imageHeightPx >= 28f)
        assertEquals(null, figure.captionOffsetRange)
        assertTrue(engine.pageSegments(0, 0).any { it is PageContentSegment.Text })
        assertTrue(engine.pageCount(0) > 1)

        engine.updateChapter(
            1,
            style,
            lines,
            offsets,
            imageAnchors = listOf(
                ImageAnchor(
                    textOffset = captionRange.first,
                    imageIndex = 0,
                    aspectRatio = 1f,
                    captionOffsetRange = captionRange,
                    captionBeforeImage = true,
                ),
            ),
        )
        assertTrue(engine.pageSegments(1, 0).all { it is PageContentSegment.Text })
        val followingFigure = engine.pageSegments(1, 1).filterIsInstance<PageContentSegment.Figure>().single()
        assertEquals(null, followingFigure.captionOffsetRange)
    }

    @Test
    fun `une image trop petite dans l'espace restant est repoussee avec une ligne suivante`() {
        val engine = VirtualPaginationEngine()
        val style = defaultStyleKey.copy(viewportWidthPx = 120, viewportHeightPx = 100, paddingPx = 0)
        val (lines, offsets) = uniformLines(5, lineHeight = 20f)
        engine.updateChapter(
            0,
            style,
            lines,
            offsets,
            imageAnchors = listOf(ImageAnchor(textOffset = offsets[3], imageIndex = 0)),
        )

        assertEquals(3, engine.pageCount(0))
        val figurePage = engine.pageSegments(0, 1)
        assertTrue(figurePage.first() is PageContentSegment.Figure)
        assertTrue(figurePage.last() is PageContentSegment.Text)
    }

    @Test
    fun `l'illustration d'ouverture est la page de la premiere phrase`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(3)
        engine.updateChapter(0, defaultStyleKey, lines, offsets, imageAnchors = listOf(ImageAnchor(0, 0)))

        assertEquals(0, engine.pageImageIndex(0, 0))
        assertEquals(0, engine.pageIndexAt(0, 0))
        assertEquals(1, engine.pageIndexAt(0, 1))
    }

    @Test
    fun `une image de fin de chapitre suit la derniere page de texte`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(3)
        val end = lines.last().endOffset
        engine.updateChapter(0, defaultStyleKey, lines, offsets, imageAnchors = listOf(ImageAnchor(end, 0), ImageAnchor(end, 1)))

        assertEquals(3, engine.pageCount(0))
        assertEquals(listOf(null, 0, 1), (0 until 3).map { engine.pageImageIndex(0, it) })
        assertEquals(0..2, engine.sentenceRangeOf(0, 0))
    }

    @Test
    fun `avec des images, aucune phrase n'est perdue ni dupliquee`() {
        val engine = VirtualPaginationEngine()
        val (lines, offsets) = uniformLines(23)
        val anchors = listOf(ImageAnchor(0, 0), ImageAnchor(offsets[7], 1), ImageAnchor(offsets[15], 2))
        engine.updateChapter(0, defaultStyleKey, lines, offsets, imageAnchors = anchors)

        val covered = (0 until engine.pageCount(0)).flatMap { engine.sentenceRangeOf(0, it).toList() }
        assertEquals((0 until 23).toList(), covered)
        assertEquals(3, (0 until engine.pageCount(0)).count { engine.pageImageIndex(0, it) != null })
    }
}
