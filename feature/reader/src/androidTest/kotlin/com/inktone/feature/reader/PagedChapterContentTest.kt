package com.inktone.feature.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.StyledText
import com.inktone.domain.model.Sentence
import com.inktone.feature.reader.pagination.rememberChapterPaginationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Tests Compose du mode pagé (Tâche 3a.4, points 8-10 de la checklist).
 * Exécutés sur appareil réel — la mesure de texte y a de vraies métriques
 * de police, à la différence du sandbox de développement où
 * `ChapterTextMeasurerTest` a un écart déclaré.
 *
 * Le surlignage mot-à-mot et la sélection sont dessinés en phase de
 * dessin (`drawWithContent`, voir `PagedChapterContent`) — invisibles à
 * l'arbre de sémantique par construction (c'est précisément ce qui
 * évite une recomposition par mot). Ces tests vérifient donc le
 * comportement observable qui en dépend (positionnement du pager,
 * `SpanStyle` réellement posés sur le texte rendu) plutôt que le pixel
 * du surlignage lui-même, qu'une capture d'écran seule pourrait
 * atteindre mais de façon plus fragile.
 *
 * Vérifié sur appareil réel (V2206, Android 14) : 3/3 tests verts. A
 * nécessité d'ajouter `packaging.jniLibs.pickFirsts` pour
 * `libonnxruntime.so` dans `feature/reader/build.gradle.kts` — la même
 * règle que `infrastructure/tts` avait déjà pour son propre packaging,
 * mais qui ne se propage pas aux modules consommateurs
 * (`androidTestImplementation(project(":infrastructure:tts"))` tire le
 * doublon dans l'APK de test de ce module) ; bloquait tout test
 * instrumenté du module, pas seulement ceux-ci (confirmé via
 * `ReadingResumeTest`, préexistant et inchangé).
 */
class PagedChapterContentTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sentence(index: Int, text: String, startOffset: Int): Sentence =
        Sentence(index = index, text = text, startOffset = startOffset, endOffset = startOffset + text.length)

    /**
     * Reproduit le hoisting de 3b.1 : mesure la zone réelle disponible
     * (comme le `Box` partagé sous `ReaderScreen`) et hisse la pagination
     * dessus, avant de rendre `PagedChapterContent` en pur consommateur —
     * sinon la pagination calculée (viewport arbitraire) et le rendu
     * effectif (taille réelle du `Box` de test) divergeraient.
     */
    @Composable
    private fun PagedChapterContentHarness(
        chapter: Chapter,
        fontSizeSp: Int,
        currentSentenceIndex: Int,
        highlightedWordRange: IntRange?,
        onClick: () -> Unit,
        onFreeSelectionChanged: (anchorOffset: Int, focusOffset: Int) -> Unit = { _, _ -> },
        freeSelectedRange: IntRange? = null,
        onFreeSelectionCleared: () -> Unit = {},
        onSelectionStartedAwayFrom: (IntRange) -> Unit = {},
    ) {
        var areaSize by remember { mutableStateOf(IntSize.Zero) }
        Box(
            modifier = Modifier.size(320.dp, 160.dp).onGloballyPositioned { coordinates -> areaSize = coordinates.size },
        ) {
            val pagination = rememberChapterPaginationState(
                chapter = chapter,
                nextChapter = null,
                currentSentenceIndex = { currentSentenceIndex },
                fontSizeSp = fontSizeSp,
                lineHeightSp = fontSizeSp,
                viewportWidthPx = areaSize.width,
                viewportHeightPx = areaSize.height,
                paddingPx = 0,
            )
            PagedChapterContent(
                chapter = chapter,
                pagination = pagination,
                currentSentenceIndex = { currentSentenceIndex },
                highlightedWordRange = rememberUpdatedState(highlightedWordRange),
                annotations = emptyList<Annotation>(),
                currentChapterIndex = 0,
                textColor = Color.Black,
                isReadingRulerEnabled = false,
                onClick = onClick,
                onNextChapter = {},
                onCurrentLineY = {},
                onFreeSelectionChanged = onFreeSelectionChanged,
                freeSelectedRange = freeSelectedRange,
                onFreeSelectionCleared = onFreeSelectionCleared,
                onSelectionStartedAwayFrom = onSelectionStartedAwayFrom,
            )
        }
    }

    /** N'importe quel nœud portant du texte : une page comme un titre exposent `SemanticsProperties.Text`. */
    private val hasAnyText = SemanticsMatcher("hasAnyText") {
        it.config.contains(SemanticsProperties.EditableText) || it.config.contains(SemanticsProperties.Text)
    }

    private fun SemanticsNode.renderedText(): String =
        config.getOrNull(SemanticsProperties.EditableText)?.text
            ?: config[SemanticsProperties.Text].joinToString(separator = "") { it.text }

    /** Nœuds portant du texte actuellement visibles à l'écran — exclut les pages voisines préchargées hors-viewport (`beyondViewportPageCount`). */
    private fun displayedTextNodes(): List<SemanticsNode> =
        composeTestRule.onAllNodes(hasAnyText).fetchSemanticsNodes().filter { node ->
            runCatching {
                composeTestRule.onNode(SemanticsMatcher("byId-${node.id}") { it.id == node.id }).isDisplayed()
            }.getOrDefault(false)
        }

    @Test
    fun titre_epub_s_affiche_avec_le_style_titre_en_mode_page() {
        val headingText = "Titre du chapitre"
        val chapter = Chapter(
            index = 0,
            href = "c.xhtml",
            title = null,
            content = ChapterContent.Rich(
                blocks = listOf(
                    BookBlock.HeadingBlock(
                        level = 1,
                        richText = StyledText.plain("$headingText."),
                        globalOffsetRange = 0..headingText.length,
                    ),
                    BookBlock.ParagraphBlock(
                        richText = StyledText.plain("Texte normal qui suit le titre."),
                        globalOffsetRange = (headingText.length + 2)..(headingText.length + 36),
                    ),
                ),
            ),
            sentences = listOf(
                sentence(0, "$headingText.", 0),
                sentence(1, "Texte normal qui suit le titre.", 40),
            ),
        )

        composeTestRule.setContent {
            PagedChapterContentHarness(
                chapter = chapter,
                fontSizeSp = 18,
                currentSentenceIndex = 0,
                highlightedWordRange = null,
                onClick = {},
            )
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithText(headingText, substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        val node = composeTestRule.onAllNodesWithText(headingText, substring = true)
            .fetchSemanticsNodes().first()

        // Page rendue par un `BasicTextField` : son texte est `EditableText`, pas `Text`.
        val texts = node.config.getOrNull(SemanticsProperties.EditableText)?.let { listOf(it) }
            ?: node.config[SemanticsProperties.Text]
        val hasBoldSpanOverHeading = texts.any { annotated: AnnotatedString ->
            annotated.spanStyles.any { range: AnnotatedString.Range<SpanStyle> ->
                range.item.fontWeight == FontWeight.Bold && range.start < headingText.length
            }
        }
        assertTrue(
            "le texte du titre EPUB doit porter un SpanStyle gras (HeadingBlock) en mode pagé",
            hasBoldSpanOverHeading,
        )
    }

    /**
     * Palier 3f.1 — l'appui long sélectionne désormais le mot (offset de
     * caractère absolu), plus la phrase entière (index) : ce test
     * remplace `appui_long_sur_une_phrase_de_la_deuxieme_page_donne_le_bon_index_global`,
     * dont le mécanisme (`onSentenceLongClick`) a été retiré en mode PAGED
     * (conflit avec `detectDragGesturesAfterLongPress`, trouvé sur
     * appareil). Même régression visée : un offset LOCAL à la page 2
     * (pas absolu au chapitre) reproduirait le bug O(n²) corrigé en 3a.2.
     */
    @Test
    fun appui_long_sur_un_mot_de_la_deuxieme_page_donne_un_offset_absolu_correct() {
        val (chapter, sentenceTexts) = manyShortSentencesChapter()
        var freeSelection by mutableStateOf<IntRange?>(null)

        composeTestRule.setContent {
            PagedChapterContentHarness(
                chapter = chapter,
                fontSizeSp = 32,
                currentSentenceIndex = 0,
                highlightedWordRange = null,
                onClick = {},
                onFreeSelectionChanged = { anchor, focus -> freeSelection = minOf(anchor, focus)..maxOf(anchor, focus) },
            )
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) { displayedTextNodes().isNotEmpty() }
        val page1Text = displayedTextNodes().first().renderedText()

        composeTestRule.onRoot().performTouchInput { swipeLeft() }
        composeTestRule.waitForIdle()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            displayedTextNodes().any { it.renderedText() != page1Text }
        }
        val page2Node = displayedTextNodes().first { it.renderedText() != page1Text }
        val page2Text = page2Node.renderedText()

        val firstSentenceIndexOnPage2 = sentenceTexts.indexOfFirst { text -> page2Text.contains(text) }
        assertTrue(
            "aucune phrase connue trouvée sur la page 2 (contenu: \"$page2Text\") — fixture ou hypothèse de pagination à revoir",
            firstSentenceIndexOnPage2 >= 0,
        )
        assertNotEquals("la page 2 ne devrait pas commencer par la phrase 0", 0, firstSentenceIndexOnPage2)

        // Borne minimale robuste : le chapitre commence à l'offset 0, donc
        // la page 2 reprend forcément au moins là où la page 1 s'arrête —
        // qu'une phrase déborde visuellement d'une page à l'autre ou non
        // (voir doc de tête de PagedChapterContent). Ne PAS utiliser le
        // startOffset de la première phrase pleinement contenue sur la
        // page 2 comme borne : si elle déborde depuis la page 1, le texte
        // RÉEL de la page 2 commence avant ce startOffset, pas après.
        val minimumAbsoluteOffset = page1Text.length

        composeTestRule.onNode(SemanticsMatcher("page2") { it.id == page2Node.id })
            .performTouchInput { longClick(topLeft + Offset(4f, 4f)) }

        composeTestRule.waitUntil(timeoutMillis = 3_000) { freeSelection != null }
        assertTrue(
            "l'appui long en haut de la page 2 doit rapporter un offset ABSOLU au chapitre " +
                "(>= $minimumAbsoluteOffset, la fin de la page 1), pas un offset local à la page 2 " +
                "recommençant près de 0 — c'est le bug O(n²) corrigé en 3a.2",
            freeSelection!!.first >= minimumAbsoluteOffset,
        )
    }

    /**
     * Audit UX D50 (partie page) : la sélection survit au changement de page, et
     * un appui long sur la page suivante signale la sélection à étendre.
     */
    @Test
    fun une_selection_survit_a_la_page_suivante_et_peut_y_etre_etendue() {
        val (chapter, _) = manyShortSentencesChapter()
        var freeSelection by mutableStateOf<IntRange?>(null)
        var cleared = false
        var extendFrom: IntRange? = null

        composeTestRule.setContent {
            PagedChapterContentHarness(
                chapter = chapter,
                fontSizeSp = 32,
                currentSentenceIndex = 0,
                highlightedWordRange = null,
                onClick = {},
                onFreeSelectionChanged = { anchor, focus -> freeSelection = minOf(anchor, focus)..maxOf(anchor, focus) },
                freeSelectedRange = freeSelection,
                onFreeSelectionCleared = {
                    cleared = true
                    freeSelection = null
                },
                onSelectionStartedAwayFrom = { extendFrom = it },
            )
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) { displayedTextNodes().isNotEmpty() }
        val page1Node = displayedTextNodes().first()
        val page1Text = page1Node.renderedText()
        composeTestRule.onNode(SemanticsMatcher("page1") { it.id == page1Node.id })
            .performTouchInput { longClick(topLeft + Offset(4f, 4f)) }
        composeTestRule.waitUntil(timeoutMillis = 3_000) { freeSelection != null }
        val firstSelection = freeSelection!!

        // Viser la racine de l'écran, la première, si d'autres racines (popups) existent.
        composeTestRule.onAllNodes(isRoot())[0].performTouchInput { swipeLeft() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) { displayedTextNodes().any { it.renderedText() != page1Text } }
        composeTestRule.waitForIdle()
        assertEquals("la sélection de la page 1 survit au changement de page", firstSelection, freeSelection)
        assertTrue("aucun effacement au changement de page", !cleared)

        val page2Node = displayedTextNodes().first { it.renderedText() != page1Text }
        composeTestRule.onNode(SemanticsMatcher("page2") { it.id == page2Node.id })
            .performTouchInput { longClick(topLeft + Offset(4f, 4f)) }
        composeTestRule.waitUntil(timeoutMillis = 3_000) { freeSelection != firstSelection }

        assertEquals("la sélection de la page 1 est proposée à l'extension", firstSelection, extendFrom)
        assertTrue("le mot choisi est sur la page 2", freeSelection!!.first > firstSelection.last)
    }

    /** Revenir en arrière depuis la première page ouvre le chapitre précédent sur sa dernière page. */
    @Test
    fun revenir_en_arriere_depuis_la_premiere_page_ouvre_le_chapitre_precedent_sur_sa_fin() {
        val (base, texts) = manyShortSentencesChapter()
        val chapters = listOf(base.copy(index = 0, href = "a.xhtml"), base.copy(index = 1, href = "b.xhtml"))
        var current by mutableStateOf(1)
        var sentence by mutableStateOf(0)

        composeTestRule.setContent {
            var areaSize by remember { mutableStateOf(IntSize.Zero) }
            Box(modifier = Modifier.size(320.dp, 160.dp).onGloballyPositioned { areaSize = it.size }) {
                val chapter = chapters[current]
                val pagination = rememberChapterPaginationState(
                    chapter = chapter,
                    nextChapter = chapters.getOrNull(current + 1),
                    previousChapter = chapters.getOrNull(current - 1),
                    currentSentenceIndex = { sentence },
                    fontSizeSp = 32,
                    lineHeightSp = 32,
                    viewportWidthPx = areaSize.width,
                    viewportHeightPx = areaSize.height,
                    paddingPx = 0,
                )
                PagedChapterContent(
                    chapter = chapter,
                    pagination = pagination,
                    currentSentenceIndex = { sentence },
                    highlightedWordRange = rememberUpdatedState(null),
                    annotations = emptyList<Annotation>(),
                    currentChapterIndex = current,
                    textColor = Color.Black,
                    isReadingRulerEnabled = false,
                    contentPadding = 0.dp,
                    onClick = {},
                    onNextChapter = {},
                    onPreviousChapter = {
                        current -= 1
                        sentence = 0
                    },
                    hasPreviousChapter = current > 0,
                    onCurrentLineY = {},
                    onManualPageChange = { index, _ -> sentence = index },
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) { displayedTextNodes().isNotEmpty() }
        composeTestRule.onRoot().performTouchInput { click(Offset(width * 0.1f, centerY)) }

        composeTestRule.waitUntil(timeoutMillis = 5_000) { current == 0 && sentence > 0 }
        composeTestRule.waitForIdle()
        assertTrue(
            "la dernière phrase du chapitre précédent est affichée",
            displayedTextNodes().any { it.renderedText().contains(texts.last()) },
        )
    }

    /** Depuis la dernière page, un glissement ordinaire entre dans le chapitre suivant, sur sa première page. */
    @Test
    fun un_glissement_depuis_la_derniere_page_entre_dans_le_chapitre_suivant() {
        val (base, texts) = manyShortSentencesChapter()
        val chapters = listOf(base.copy(index = 0, href = "a.xhtml"), base.copy(index = 1, href = "b.xhtml"))
        var current by mutableStateOf(0)
        var sentence by mutableStateOf(0)

        composeTestRule.setContent {
            var areaSize by remember { mutableStateOf(IntSize.Zero) }
            Box(modifier = Modifier.size(320.dp, 160.dp).onGloballyPositioned { areaSize = it.size }) {
                val chapter = chapters[current]
                val pagination = rememberChapterPaginationState(
                    chapter = chapter,
                    nextChapter = chapters.getOrNull(current + 1),
                    previousChapter = chapters.getOrNull(current - 1),
                    currentSentenceIndex = { sentence },
                    fontSizeSp = 32,
                    lineHeightSp = 32,
                    viewportWidthPx = areaSize.width,
                    viewportHeightPx = areaSize.height,
                    paddingPx = 0,
                )
                PagedChapterContent(
                    chapter = chapter,
                    pagination = pagination,
                    currentSentenceIndex = { sentence },
                    highlightedWordRange = rememberUpdatedState(null),
                    annotations = emptyList<Annotation>(),
                    currentChapterIndex = current,
                    textColor = Color.Black,
                    isReadingRulerEnabled = false,
                    contentPadding = 0.dp,
                    onClick = {},
                    onNextChapter = {
                        current += 1
                        sentence = 0
                    },
                    hasPreviousChapter = current > 0,
                    hasNextChapter = current < chapters.lastIndex,
                    onCurrentLineY = {},
                    onManualPageChange = { index, _ -> sentence = index },
                )
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) { displayedTextNodes().isNotEmpty() }
        repeat(12) {
            if (current == 0) {
                composeTestRule.onAllNodes(isRoot())[0].performTouchInput { swipeLeft() }
                composeTestRule.waitForIdle()
            }
        }

        assertEquals("le glissement en fin de chapitre entre dans le suivant", 1, current)
        assertEquals("le chapitre suivant s'ouvre au début", 0, sentence)
        assertTrue(
            "la première phrase du chapitre suivant est affichée",
            displayedTextNodes().any { it.renderedText().contains(texts.first()) },
        )
    }

    @Test
    fun le_pager_suit_automatiquement_le_mot_surligne_quand_il_change_de_page() {
        val (chapter, sentenceTexts) = manyShortSentencesChapter()
        var currentSentenceIndex by mutableStateOf(0)
        var highlightedWordRange by mutableStateOf<IntRange?>(0..0)

        composeTestRule.setContent {
            PagedChapterContentHarness(
                chapter = chapter,
                fontSizeSp = 32,
                currentSentenceIndex = currentSentenceIndex,
                highlightedWordRange = highlightedWordRange,
                onClick = {},
            )
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) { displayedTextNodes().isNotEmpty() }
        val page1Text = displayedTextNodes().first().renderedText()

        val offPage1SentenceIndex = sentenceTexts.indexOfFirst { text -> !page1Text.contains(text) }
        assertTrue(
            "toutes les phrases tiennent sur la page 1 — la fixture doit forcer plusieurs pages",
            offPage1SentenceIndex > 0,
        )

        // Simule la progression du TTS vers une phrase hors de la page
        // actuellement affichée : le pager doit basculer automatiquement
        // (LaunchedEffect sur l'offset absolu du mot, voir
        // PagedChapterContent) sans action de l'utilisateur.
        composeTestRule.runOnIdle {
            currentSentenceIndex = offPage1SentenceIndex
            highlightedWordRange = 0..0
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            displayedTextNodes().any { it.renderedText().contains(sentenceTexts[offPage1SentenceIndex]) }
        }
    }

    /**
     * 8 phrases courtes, distinctes et numérotées — police volontairement
     * très grande et viewport volontairement petit (voir le `Box` de
     * chaque test) pour forcer plusieurs pages de façon fiable, sans
     * dépendre d'une estimation précise du retour à la ligne.
     */
    private fun manyShortSentencesChapter(): Pair<Chapter, List<String>> {
        val texts = (0 until 8).map { i -> "Phrase numero $i." }
        var offset = 0
        val blocks = texts.mapIndexed { i, text ->
            val len = text.length
            val block = BookBlock.ParagraphBlock(
                richText = StyledText.plain(text),
                globalOffsetRange = offset until (offset + len),
            )
            offset += len
            block
        }
        val sentences = texts.mapIndexed { i, text ->
            sentence(i, text, i * (text.length + 10))
        }
        return Chapter(
            index = 0, href = "c.xhtml", title = null,
            content = ChapterContent.Rich(blocks = blocks),
            sentences = sentences,
        ) to texts
    }
}
