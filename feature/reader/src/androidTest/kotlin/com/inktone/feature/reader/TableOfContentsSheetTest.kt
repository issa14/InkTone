package com.inktone.feature.reader

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.domain.model.TableOfContentsEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int, vararg args: Any): String =
    InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

/**
 * Tâche 3c.6, test 4 — sommaire en bottom sheet, hiérarchie sur une
 * fixture à structure imbriquée (Tome > Chapitre > titre réel), même
 * forme que celle prouvée non vide en production par
 * `TableOfContentsChildrenTest` (`infrastructure/parser`, Tâche 4.11).
 */
class TableOfContentsSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun nestedFixture() = listOf(
        TableOfContentsEntry(
            title = "Tome I",
            chapterIndex = 0,
            children = listOf(
                TableOfContentsEntry(title = "Chapitre I", chapterIndex = 0),
                TableOfContentsEntry(title = "Chapitre II", chapterIndex = 1),
            ),
        ),
        TableOfContentsEntry(title = "Tome II", chapterIndex = 2),
    )

    @Test
    fun le_titre_reprend_le_bouton_sommaire() {
        composeTestRule.setContent {
            TableOfContentsSheet(
                entries = nestedFixture(),
                currentChapterIndex = 0,
                onEntryClick = {},
                onClose = {},
            )
        }

        composeTestRule.onNodeWithText(text(R.string.reader_contents)).assertExists()
    }

    @Test
    fun hierarchie_imbriquee_affiche_parent_et_enfants() {
        composeTestRule.setContent {
            TableOfContentsSheet(
                entries = nestedFixture(),
                currentChapterIndex = 0,
                onEntryClick = {},
                onClose = {},
            )
        }

        // Les 4 entrées (1 parent + 2 enfants + 1 entrée plate) sont
        // toutes rendues — l'aplatissement (flattenWithDepth) ne perd
        // aucune entrée de la hiérarchie source.
        composeTestRule.onNodeWithText("Tome I").assertExists()
        composeTestRule.onNodeWithText("Chapitre I").assertExists()
        composeTestRule.onNodeWithText("Chapitre II").assertExists()
        composeTestRule.onNodeWithText("Tome II").assertExists()
    }

    @Test
    fun clic_sur_une_entree_remonte_son_chapterIndex() {
        var clicked: Int? = null
        composeTestRule.setContent {
            TableOfContentsSheet(
                entries = nestedFixture(),
                currentChapterIndex = 0,
                onEntryClick = { clicked = it.chapterIndex },
                onClose = {},
            )
        }

        composeTestRule.onNodeWithText("Chapitre II").performClick()

        assertEquals(1, clicked)
    }
}
