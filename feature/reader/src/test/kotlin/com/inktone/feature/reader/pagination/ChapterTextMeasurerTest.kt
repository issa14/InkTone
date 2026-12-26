package com.inktone.feature.reader.pagination

import android.content.Context
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.test.core.app.ApplicationProvider
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.BookLength
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.SpaceBefore
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.TableCell
import com.inktone.domain.model.TableRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Couvre `ChapterTextMeasurer` directement (Tâche 3a, révision post-3a.1) —
 * migré vers le modèle Rich (Plan v3, Palier 5). Les `ParagraphStyle`/`Paragraph`
 * ont été remplacés par `BookBlock.ParagraphBlock`/`BookBlock.HeadingBlock`.
 *
 * Nécessite Robolectric : `TextMeasurer` mesure avec de vraies métriques
 * de police Android, indisponibles en JVM pur.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChapterTextMeasurerTest {

    private lateinit var measurer: ChapterTextMeasurer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val textMeasurer = TextMeasurer(
            defaultFontFamilyResolver = createFontFamilyResolver(context),
            defaultDensity = Density(density = 1f),
            defaultLayoutDirection = LayoutDirection.Ltr,
        )
        measurer = ChapterTextMeasurer(textMeasurer, Density(density = 1f))
    }

    private fun sentence(index: Int, text: String, startOffset: Int, blockIndex: Int = 0): Sentence =
        Sentence(
            index = index,
            text = text,
            startOffset = startOffset,
            endOffset = startOffset + text.length,
            blockIndex = blockIndex,
        )

    @Test
    fun `l annotatedString concatene les blocs dans l ordre avec un separateur`() {
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = "Chapitre 1",
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.HeadingBlock(
                        level = 1,
                        richText = StyledText.plain("Titre."),
                        globalOffsetRange = 0..5,
                    ),
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Première phrase. Deuxième phrase."),
                        globalOffsetRange = 7..40,
                    ),
                ),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        // Un séparateur d'un caractère suit chaque bloc qui en précède un autre : le texte de
        // deux paragraphes ne fusionne jamais. Après un titre (style de paragraphe propre), il
        // est sans chasse.
        assertEquals("Titre.\u200BPremière phrase. Deuxième phrase.", result.annotatedString.text)
    }

    @Test
    fun `des paragraphes en retrait ne laissent aucune ligne vide entre eux`() {
        val texts = listOf("Premier paragraphe.", "Deuxième paragraphe.", "Troisième paragraphe.")
        var offset = 0
        val blocks = texts.map { text ->
            BookBlock.ParagraphBlock(
                richText = StyledText.plain(text),
                globalOffsetRange = offset until offset + text.length,
                firstLineIndentEm = 1.5f,
            ).also { offset += text.length + 1 }
        }
        val chapter = Chapter(index = 0, href = "c.xhtml", title = null, content = ChapterContent.Rich(blocks))

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        assertEquals("Premier paragraphe.\nDeuxième paragraphe.\nTroisième paragraphe.".length, result.annotatedString.length)
        assertEquals("une ligne par paragraphe", 3, result.lines.size)
        // Chaque ligne s'arrête sur son séparateur, comme sur un « \n » : une page bornée par
        // cette fin ne déborde pas sur le paragraphe suivant.
        assertEquals(listOf('\u200B', '\u200B'), result.lines.dropLast(1).map { result.annotatedString[it.endOffset] })
    }

    @Test
    fun `l'espace au-dessus d'un paragraphe est une ligne vide de sa hauteur, texte inchange`() {
        fun measure(space: Float): ChapterMeasurement {
            val first = "Avant la scene."
            val second = "Apres la scene."
            val blocks = listOf(
                BookBlock.ParagraphBlock(StyledText.plain(first), 0 until first.length),
                BookBlock.ParagraphBlock(StyledText.plain(second), (first.length + 1) until (first.length + 1 + second.length), spaceBefore = SpaceBefore(listOf(BookLength(space)))),
            )
            val chapter = Chapter(index = 0, href = "s.xhtml", title = null, content = ChapterContent.Rich(blocks))
            return measurer.measure(chapter, TextStyle(fontSize = 20.sp, lineHeight = 30.sp), maxWidthPx = 2000)
        }
        val plain = measure(0f)
        val spaced = measure(2f)
        assertEquals(plain.annotatedString.length, spaced.annotatedString.length)
        assertEquals(spaced.annotatedString.text.substringAfter('\u200B'), plain.annotatedString.text.substringAfter('\n'))
        assertEquals(plain.lines.size + 1, spaced.lines.size)
        // La hauteur de cette ligne n'est pas vérifiable ici : le bac à sable ignore `lineHeight`.
        assertEquals("l'espace est une ligne à lui", spaced.lines[1].startOffset, spaced.lines[1].endOffset)
    }

    @Test
    fun `l'espace de tete et celui qui suit une image ne sont pas des lignes du texte`() {
        val title = "Titre"
        val first = "Avant l'image."
        val second = "Apres l'image."
        fun measure(withSpaces: Boolean): ChapterMeasurement {
            fun space(em: Float, start: Boolean = false) = SpaceBefore(listOf(BookLength(em)), atChapterStart = start).takeIf { withSpaces }
            val firstStart = title.length + 1
            val secondStart = firstStart + first.length + 1
            val blocks = listOf(
                BookBlock.HeadingBlock(1, StyledText.plain(title), 0 until title.length, spaceBefore = space(3f, start = true)),
                BookBlock.ParagraphBlock(StyledText.plain(first), firstStart until firstStart + first.length),
                BookBlock.ImageBlock("i.png", intrinsicWidth = 100, intrinsicHeight = 50),
                BookBlock.ParagraphBlock(StyledText.plain(second), secondStart until secondStart + second.length, spaceBefore = space(2f)),
            )
            val chapter = Chapter(index = 0, href = "e.xhtml", title = null, content = ChapterContent.Rich(blocks))
            return measurer.measure(chapter, TextStyle(fontSize = 20.sp), maxWidthPx = 2000)
        }
        val plain = measure(withSpaces = false)
        val spaced = measure(withSpaces = true)

        assertEquals(plain.annotatedString.text, spaced.annotatedString.text)
        assertEquals("aucune ligne d'espace avant l'image", plain.lines.size, spaced.lines.size)
        assertEquals("3 em de 20 px", 60f, spaced.leadingSpacePx, 0.01f)
        assertEquals("l'espace du paragraphe passe sous l'image", 40f, spaced.imageAnchors.single().spaceAfterPx, 0.01f)
        assertEquals(0f, spaced.imageAnchors.single().spaceBeforePx, 0f)
    }

    @Test
    fun `un paragraphe en retrait de fin se mesure a sa largeur, et decale la suite`() {
        val text = "Un paragraphe assez long pour passer sur plusieurs lignes, plus encore une fois resserre."
        val after = "Apres."
        fun measure(endIndentEm: Float): ChapterMeasurement {
            val afterStart = text.length + 1
            val blocks = listOf(
                BookBlock.ParagraphBlock(StyledText.plain(text), 0 until text.length, endIndentEm = endIndentEm),
                BookBlock.ParagraphBlock(StyledText.plain(after), afterStart until afterStart + after.length),
            )
            val chapter = Chapter(index = 0, href = "r.xhtml", title = null, content = ChapterContent.Rich(blocks))
            return measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 400)
        }
        val plain = measure(0f)
        val narrow = measure(10f)

        val block = narrow.narrowedBlocks.single()
        assertEquals(0 until text.length, block.offsetRange)
        assertTrue(block.endIndentPx > 0)
        assertFalse(block.endOnLeft)
        assertTrue("plus étroit, il prend plus de lignes", narrow.lines.size > plain.lines.size)
        val lastOfBlock = narrow.lines.last { it.startOffset <= block.offsetRange.last }
        val afterLine = narrow.lines.single { it.startOffset == text.length + 1 }
        assertEquals("la suite part sous le paragraphe", lastOfBlock.bottom, afterLine.top, 0.01f)
        assertTrue(plain.narrowedBlocks.isEmpty())
    }

    @Test
    fun `une rangee de tableau est une seule ligne, haute de sa cellule la plus haute`() {
        val before = "Avant le tableau."
        val rowText = "Court\u2003Une cellule bien plus longue qui passe sur plusieurs lignes dans sa colonne."
        val after = "Après."
        val cells = listOf(TableCell(0, 5, 0), TableCell(6, rowText.length, 1))
        val row = BookBlock.ParagraphBlock(
            richText = StyledText.plain(rowText),
            globalOffsetRange = (before.length + 1) until (before.length + 1 + rowText.length),
            tableRow = TableRow(tableId = 1, columnCount = 2, cells = cells),
        )
        val afterStart = row.globalOffsetRange.last + 2
        val chapter = Chapter(
            index = 0, href = "t.xhtml", title = null,
            content = ChapterContent.Rich(
                listOf(
                    BookBlock.ParagraphBlock(StyledText.plain(before), 0 until before.length),
                    row,
                    BookBlock.ParagraphBlock(StyledText.plain(after), afterStart until afterStart + after.length),
                ),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 400)

        assertEquals("le texte reste celui du parseur", "$before\n$rowText\n$after", result.annotatedString.text.replace(ChapterTextMeasurer.PARAGRAPH_SEPARATOR_INVISIBLE, '\n'))
        val measured = result.tableRows.single()
        assertEquals(row.globalOffsetRange, measured.offsetRange)
        val rowLine = result.lines.single { it.startOffset == measured.offsetRange.first }
        assertEquals(measured.heightPx, rowLine.bottom - rowLine.top, 0.01f)
        assertTrue("la longue cellule passe sur plusieurs lignes", measured.heightPx > 2 * (result.lines.first().bottom - result.lines.first().top))
        assertEquals("trois lignes et les deux écarts autour du tableau", 5, result.lines.size)
        assertEquals("les lignes qui suivent se décalent", rowLine.bottom, result.lines[3].top, 0.01f)
        assertEquals("chaque écart sera dessiné à sa hauteur", setOf(before.length, afterStart - 1), result.separatorSpaces().filterValues { it > 0f }.keys)
        val (short, long) = measured.cells
        assertEquals(0f, short.xPx)
        assertTrue("les colonnes ne se chevauchent pas", long.xPx >= short.xPx + short.widthPx)
        assertTrue("le tableau tient dans la largeur", long.xPx + long.widthPx <= 400.5f)
    }

    /**
     * Audit UX D48 : chaque image est ancrée au début du texte qui la suit,
     * sans changer le texte mesuré (ses offsets sont ceux du parseur).
     */
    @Test
    fun `les images sont ancrees au debut du texte qui les suit, sans changer le texte`() {
        val ouverture = BookBlock.ImageBlock(href = "ouverture.jpg")
        val milieu = BookBlock.ImageBlock(href = "milieu.jpg")
        val fin = BookBlock.ImageBlock(href = "fin.jpg")
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = "Chapitre 1",
            content = ChapterContent.Rich(
                blocks = listOf(
                    ouverture,
                    BookBlock.ParagraphBlock(richText = StyledText.plain("Avant."), globalOffsetRange = 0..5),
                    milieu,
                    BookBlock.ParagraphBlock(richText = StyledText.plain("Après."), globalOffsetRange = 7..12),
                    fin,
                ),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        assertEquals("Avant.\nAprès.", result.annotatedString.text)
        assertEquals(listOf(ouverture, milieu, fin), result.images)
        assertEquals(listOf(0, 7, 13), result.imageAnchors.map { it.textOffset })
    }

    @Test
    fun `une legende figure est liee a son image avec le ratio mesure`() {
        val image = BookBlock.ImageBlock(href = "carte.jpg", intrinsicWidth = 1200, intrinsicHeight = 800)
        val caption = BookBlock.ParagraphBlock(
            richText = StyledText.plain("Carte."),
            globalOffsetRange = 0..5,
            isFigureCaption = true,
        )
        val body = BookBlock.ParagraphBlock(
            richText = StyledText.plain("Suite."),
            globalOffsetRange = 7..12,
        )
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = null,
            content = ChapterContent.Rich(listOf(image, caption, body)),
        )

        val anchor = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000).imageAnchors.single()

        assertEquals(0, anchor.textOffset)
        assertEquals(0..5, anchor.captionOffsetRange)
        assertEquals(1.5f, anchor.aspectRatio, 0.001f)
        assertFalse(anchor.captionBeforeImage)
    }

    /** Audit UX D48 : en mode paginé, un titre était rendu comme du texte courant. */
    @Test
    fun `un titre est mis en forme sans changer le texte mesure`() {
        val chapter = Chapter(
            index = 0, href = "chap1.xhtml", title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.HeadingBlock(level = 1, richText = StyledText.plain("Titre"), globalOffsetRange = 0..4),
                    BookBlock.ParagraphBlock(richText = StyledText.plain("Corps."), globalOffsetRange = 6..11),
                ),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp, lineHeight = 24.sp), maxWidthPx = 2000)

        assertEquals("Titre\u200BCorps.", result.annotatedString.text)
        val heading = result.annotatedString.paragraphStyles.single()
        // Le séparateur sans chasse reste dans le paragraphe du titre : seul, il formait une ligne vide.
        assertEquals(0 until 6, heading.start until heading.end)
        assertEquals(36f, heading.item.lineHeight.value, 0.01f)
        assertTrue(result.annotatedString.spanStyles.any { it.start == 0 && it.end == 5 && it.item.fontSize == 1.5.em })
    }

    @Test
    fun `un retrait en pourcentage se rapporte a la largeur de la page`() {
        val chapter = Chapter(
            index = 0,
            href = "c.xhtml",
            title = null,
            content = ChapterContent.Rich(
                listOf(
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Texte courant."),
                        globalOffsetRange = 0 until 14,
                        startIndentEm = 1f,
                        startIndentFraction = 0.1f,
                        firstLineIndentFraction = 0.05f,
                    ),
                ),
            ),
        )

        // 1800 px à 18 px l'em : une page de 100 em.
        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 1800)

        val indent = result.annotatedString.paragraphStyles.single().item.textIndent!!
        assertEquals(11f, indent.restLine.value, 0.01f)
        assertEquals(16f, indent.firstLine.value, 0.01f)
        assertTrue(indent.firstLine.isEm)
    }

    @Test
    fun `un chapitre sans texte garde ses images`() {
        val couverture = BookBlock.ImageBlock(href = "cover.jpg")
        val chapter = Chapter(
            index = 0, href = "cover.xhtml", title = null,
            content = ChapterContent.Rich(blocks = listOf(couverture)),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        assertEquals(listOf(couverture), result.images)
        assertEquals(listOf(ImageAnchor(0, 0)), result.imageAnchors)
    }

    /**
     * Garde-fou de la page blanche en mode paginé après ~3 swipes.
     *
     * `measureRich` mesure par lots de MAX_BATCH_CHARS (10 000) caractères
     * pour éviter les crashs de texture GPU, mais le rendu paginé tranche
     * le texte de CHAQUE page depuis `ChapterMeasurement.annotatedString`
     * (`buildPageAnnotatedString`). Stocker seulement le premier lot
     * (l'ancien code) rendait donc toute page au-delà des 10 000 premiers
     * caractères vide — la « page blanche après 3 swipes » signalée sur
     * appareil. Ce test force 2 lots et vérifie que le texte INTÉGRAL est
     * stocké, fin comprise.
     */
    @Test
    fun `un chapitre de plusieurs lots stocke le texte integral et pas seulement le premier lot`() {
        val partA = "a".repeat(4500)
        val partB = "b".repeat(4500)
        val partC = "c".repeat(2000)
        val chapter = Chapter(
            index = 0,
            href = "long.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(richText = StyledText.plain(partA), globalOffsetRange = 0 until partA.length),
                    BookBlock.ParagraphBlock(richText = StyledText.plain(partB), globalOffsetRange = (partA.length + 1) until (partA.length + 1 + partB.length)),
                    BookBlock.ParagraphBlock(richText = StyledText.plain(partC), globalOffsetRange = (partA.length + partB.length + 2) until (partA.length + partB.length + 2 + partC.length)),
                ),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        val expected = "$partA\n$partB\n$partC"
        assertEquals(
            "le texte intégral doit être stocké (sinon pages vides au-delà du premier lot)",
            expected,
            result.annotatedString.text,
        )
        assertTrue(
            "la fin du chapitre doit être présente dans le texte stocké",
            result.annotatedString.text.endsWith(partC),
        )
    }

    /**
     * Reproduit à l'échelle du moteur la « page blanche » : une fois les
     * pages découpées par `VirtualPaginationEngine`, chaque page doit
     * trancher un texte NON VIDE depuis `annotatedString`. Si les offsets
     * de lignes (`allLines`, accumulés par lot) divergeaient de l'espace
     * d'offsets du texte concaténé, une tranche tomberait hors du texte et
     * la page serait vide — exactement le symptôme signalé sur appareil.
     */
    @Test
    fun `chaque page d un chapitre multi-lots tranche un texte non vide`() {
        val partA = "a".repeat(4500)
        val partB = "b".repeat(4500)
        val partC = "c".repeat(2000)
        val chapter = Chapter(
            index = 0,
            href = "long.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(richText = StyledText.plain(partA), globalOffsetRange = 0 until partA.length),
                    BookBlock.ParagraphBlock(richText = StyledText.plain(partB), globalOffsetRange = (partA.length + 1) until (partA.length + 1 + partB.length)),
                    BookBlock.ParagraphBlock(richText = StyledText.plain(partC), globalOffsetRange = (partA.length + partB.length + 2) until (partA.length + partB.length + 2 + partC.length)),
                ),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 400)
        val engine = VirtualPaginationEngine()
        val styleKey = PaginationStyleKey(
            fontSizeSp = 18,
            lineHeightSp = 18,
            fontFamilyKey = "default",
            viewportWidthPx = 400,
            viewportHeightPx = 600,
            paddingPx = 0,
        )
        engine.updateChapter(chapter.index, styleKey, result.lines, result.sentenceStartOffsets, force = true)

        val pageCount = engine.pageCount(chapter.index)
        assertTrue("un chapitre multi-lots doit produire plusieurs pages", pageCount > 1)

        // Cause racine de la page blanche : les offsets de lignes des lots
        // suivants n'étaient PAS transposés dans l'espace global (reset à 0
        // par lot). Le contrôle de monotonie ci-dessous attrape ce reset.
        for (i in 1 until result.lines.size) {
            assertTrue(
                "offsets de lignes non monotones à l'index $i : ${result.lines[i - 1].startOffset} -> ${result.lines[i].startOffset}",
                result.lines[i].startOffset >= result.lines[i - 1].startOffset,
            )
        }

        for (page in 0 until pageCount) {
            val range = engine.pageOffsetRange(chapter.index, page)
            val startInclusive = range.first.coerceIn(0, result.annotatedString.length)
            val endExclusive = (range.last + 1).coerceIn(startInclusive, result.annotatedString.length)
            assertTrue(
                "la page $page doit trancher un texte non vide (range=$range, length=${result.annotatedString.length})",
                startInclusive < endExclusive,
            )
        }

        // Les lignes doivent couvrir l'intégralité du texte : la fin de la
        // dernière ligne doit atteindre la fin du chapitre (à un caractère
        // près pour la sémantique inclusive/exclusive de getLineEnd).
        val fullLength = result.annotatedString.length
        val lastLineEnd = result.lines.lastOrNull()?.endOffset ?: 0
        assertTrue(
            "la dernière ligne doit atteindre la fin du chapitre (end=$lastLineEnd, length=$fullLength)",
            lastLineEnd >= fullLength - 1,
        )
    }

    /**
     * Diagnostic d'une page blanche observée en mode paginé (§6.13 du plan) :
     * le compteur de pages disparaissait, signe d'une mesure qui ne produit
     * AUCUNE ligne.
     *
     * Suspect n°1 : le `TextStyle` de mesure, enrichi par le palier P4
     * (justification/césure). Même hors justification il porte désormais
     * `Hyphens.None`, `LineBreak.Unspecified` et `TextAlign.Unspecified` là où
     * il ne portait rien — si l'une de ces valeurs faisait échouer la mesure,
     * tout le mode paginé tomberait.
     */
    @Test
    fun `le style de mesure du palier P4 produit bien des lignes hors justification`() {
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain(
                            "Un paragraphe assez long pour occuper plusieurs lignes une fois mesuré " +
                                "dans une largeur volontairement etroite, afin que la mesure ait " +
                                "reellement du travail a faire.",
                        ),
                        globalOffsetRange = 0..160,
                    ),
                ),
            ),
            sentences = listOf(sentence(0, "Un paragraphe.", 0, blockIndex = 0)),
        )

        val styleP4NonJustifie = TextStyle(
            fontSize = 18.sp,
            lineHeight = 25.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Unspecified,
            hyphens = androidx.compose.ui.text.style.Hyphens.None,
            lineBreak = androidx.compose.ui.text.style.LineBreak.Unspecified,
        )
        val styleP4Justifie = TextStyle(
            fontSize = 18.sp,
            lineHeight = 25.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Justify,
            hyphens = androidx.compose.ui.text.style.Hyphens.Auto,
            lineBreak = androidx.compose.ui.text.style.LineBreak.Paragraph,
        )

        val nonJustifie = measurer.measure(chapter, styleP4NonJustifie, maxWidthPx = 400)
        val justifie = measurer.measure(chapter, styleP4Justifie, maxWidthPx = 400)

        assertTrue("le style non justifié doit produire des lignes", nonJustifie.lines.isNotEmpty())
        assertTrue("le style justifié doit produire des lignes", justifie.lines.isNotEmpty())
    }

    /**
     * Diagnostic de la page blanche en mode paginé (§6.13 du plan).
     *
     * Le compteur de pages disparaît quand `isMeasurementComplete` est faux —
     * autrement dit quand la mesure produit MOINS d'offsets de phrase que le
     * chapitre n'a de phrases. Or `measureRich` ne mesure que les blocs de
     * TEXTE (paragraphes et titres) : toute phrase rattachée à un autre type de
     * bloc n'obtient jamais son offset.
     *
     * Un chapitre mêlant texte et image suffit donc à rendre la mesure
     * éternellement « incomplète », quelle que soit la durée d'attente. Ce test
     * établit le mécanisme ; il ne préjuge pas du correctif (compter les
     * phrases mesurables plutôt que toutes, ou rattacher les phrases aux seuls
     * blocs de texte à l'analyse).
     */
    @Test
    fun `une phrase rattachee a un bloc non textuel laisse la mesure incomplete`() {
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Un paragraphe."),
                        globalOffsetRange = 0..13,
                    ),
                    BookBlock.ImageBlock(href = "img/photo.jpg"),
                ),
            ),
            sentences = listOf(
                sentence(0, "Un paragraphe.", 0, blockIndex = 0),
                // Phrase rattachée au bloc image : jamais mesurée.
                sentence(1, "Légende.", 15, blockIndex = 1),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        assertEquals(
            "seules les phrases des blocs de texte obtiennent un offset",
            1,
            result.sentenceStartOffsets.size,
        )
        // Avant correctif, la complétude se comparait à `chapter.sentences.size`
        // (2) : elle ne pouvait JAMAIS être atteinte, le compteur de pages
        // restait masqué et l'ancrage du mode paginé ne se recalait jamais.
        assertFalse(
            "l'ancien calcul, comparé au total des phrases, restait éternellement incomplet",
            isMeasurementComplete(result.sentenceStartOffsets.size, chapter.sentences.size),
        )
        // Après correctif : la complétude se compare au nombre d'offsets qu'une
        // mesure complète PEUT produire.
        assertTrue(
            "la mesure couvre tout ce qu'elle peut couvrir : elle est complète",
            isMeasurementComplete(result.sentenceStartOffsets.size, measurableOffsetCount(chapter)),
        )
    }

    /**
     * Garde-fou du correctif : `measurableOffsetCount` doit reproduire
     * EXACTEMENT la règle de `ChapterTextMeasurer`. Toute divergence entre les
     * deux ramènerait la mesure éternellement incomplète — ce test les compare
     * donc sur un même chapitre, plutôt que d'affirmer un nombre en dur.
     */
    @Test
    fun `le compte d offsets attendus correspond a ce que la mesure produit`() {
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.HeadingBlock(level = 1, richText = StyledText.plain("Titre."), globalOffsetRange = 0..5),
                    BookBlock.ImageBlock(href = "img/a.jpg"),
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Phrase une. Phrase deux."),
                        globalOffsetRange = 7..30,
                    ),
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Bloc sans phrase déclarée."),
                        globalOffsetRange = 32..57,
                    ),
                ),
            ),
            sentences = listOf(
                sentence(0, "Titre.", 0, blockIndex = 0),
                sentence(1, "Légende.", 6, blockIndex = 1),
                sentence(2, "Phrase une.", 7, blockIndex = 2),
                sentence(3, "Phrase deux.", 19, blockIndex = 2),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        assertEquals(
            "le compte attendu doit coller à la mesure réelle",
            result.sentenceStartOffsets.size,
            measurableOffsetCount(chapter),
        )
    }

    /** Un bloc sans phrase compte pour un offset : le préfixe peut en avoir plus que le chapitre n'a de phrases. */
    @Test
    fun `un prefixe riche en blocs sans phrase ne passe pas pour le chapitre entier`() {
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = List(6) { i ->
                    BookBlock.ParagraphBlock(richText = StyledText.plain("• • •"), globalOffsetRange = i * 6..i * 6 + 4)
                } + BookBlock.ParagraphBlock(richText = StyledText.plain("La fin."), globalOffsetRange = 36..42),
            ),
            sentences = listOf(sentence(0, "La fin.", 36, blockIndex = 6)),
        )

        val prefix = measurer.measureFirstPage(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000, prefixCharBudget = 10)

        assertTrue("le préfixe a au moins autant d'offsets que de phrases", prefix.sentenceStartOffsets.size >= chapter.sentences.size)
        assertFalse("il ne couvre pourtant pas le chapitre", prefix.covers(chapter))
        assertTrue(measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000).covers(chapter))
    }

    @Test
    fun `les offsets locaux de phrase correspondent au texte mesure`() {
        val chapter = Chapter(
            index = 0,
            href = "chap1.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Alpha."),
                        globalOffsetRange = 0..5,
                    ),
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Beta."),
                        globalOffsetRange = 7..11,
                    ),
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Gamma."),
                        globalOffsetRange = 13..18,
                    ),
                ),
            ),
            // sentenceStartOffsets est dérivé de Chapter.sentences (filtrées
            // par blockIndex), pas d'un offset par bloc — une seule
            // sentence par bloc ici, blockIndex = index du bloc dans
            // `blocks` (même référentiel que JsoupChapterParser).
            sentences = listOf(
                sentence(index = 0, text = "Alpha.", startOffset = 0, blockIndex = 0),
                sentence(index = 1, text = "Beta.", startOffset = 7, blockIndex = 1),
                sentence(index = 2, text = "Gamma.", startOffset = 13, blockIndex = 2),
            ),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)
        val text = result.annotatedString.text

        // Les sentenceStartOffsets marquent le début de chaque phrase dans
        // le texte concaténé (avec séparateurs) — vérification que les
        // offsets pointent bien sur le début du texte attendu.
        assertTrue(text.substring(result.sentenceStartOffsets[0]).startsWith("Alpha."))
        assertTrue(text.substring(result.sentenceStartOffsets[1]).startsWith("Beta."))
        assertTrue(text.substring(result.sentenceStartOffsets[2]).startsWith("Gamma."))
    }

    // Pré-existant (échoue aussi sur le code non modifié par le Plan v3,
    // vérifié en session) — l'écart d'environnement documenté dans le
    // KDoc de tête de cette classe (métriques de police dégénérées dans
    // le sandbox Robolectric de ce poste) empêche fiablement de comparer
    // deux hauteurs de ligne ici. Hors périmètre de ce lot.
    @org.junit.Ignore("Pré-existant : métriques de police dégénérées dans ce sandbox (voir KDoc de tête)")
    @Test
    fun `un titre HEADING produit une ligne plus haute qu un paragraphe normal`() {
        val text = "Un texte assez long pour occuper une ligne entiere."
        val headingChapter = Chapter(
            index = 0,
            href = "h.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.HeadingBlock(
                        level = 1,
                        richText = StyledText.plain(text),
                        globalOffsetRange = 0 until text.length,
                    ),
                ),
            ),
        )
        val normalChapter = Chapter(
            index = 0,
            href = "n.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain(text),
                        globalOffsetRange = 0 until text.length,
                    ),
                ),
            ),
        )

        val style = TextStyle(fontSize = 18.sp)
        val headingResult = measurer.measure(headingChapter, style, maxWidthPx = 2000)
        val normalResult = measurer.measure(normalChapter, style, maxWidthPx = 2000)

        val headingLineHeight = headingResult.lines[0].bottom - headingResult.lines[0].top
        val normalLineHeight = normalResult.lines[0].bottom - normalResult.lines[0].top
        assertTrue(
            "un HEADING doit mesurer plus haut qu'un paragraphe normal",
            headingLineHeight > normalLineHeight,
        )
    }

    @Test
    fun `chapitre vide produit un AnnotatedString vide et aucune ligne`() {
        val chapter = Chapter(
            index = 0,
            href = "e.xhtml",
            title = null,
            content = ChapterContent.Rich(blocks = emptyList()),
        )

        val result = measurer.measure(chapter, TextStyle(fontSize = 18.sp), maxWidthPx = 2000)

        assertEquals("", result.annotatedString.text)
        assertTrue(result.lines.isEmpty())
        assertTrue(result.sentenceStartOffsets.isEmpty())
    }
}
