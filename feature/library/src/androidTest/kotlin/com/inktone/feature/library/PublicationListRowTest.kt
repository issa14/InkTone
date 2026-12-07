package com.inktone.feature.library

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.ui.percentText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int, vararg args: Any): String =
    InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

/**
 * Lot 2b.5 — mode liste (UX §Bibliothèque état peuplé, disposition
 * liste) : favori en témoin seul, bascule dans le menu, barre de
 * progression pleine largeur reflétant `progressMap`.
 */
class PublicationListRowTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun publication() = Publication(
        id = "pub-1", title = "Germinal", authors = listOf("Émile Zola"),
        format = PublicationFormat.EPUB, fileUri = "content://fake/1", fileHash = "hash-1",
        fileSize = 100L, chapterCount = 3, importDate = 0L,
    )

    @Test
    fun aucun_coeur_si_le_livre_n_est_pas_favori() {
        composeTestRule.setContent {
            MaterialTheme {
                PublicationListRow(publication = publication(), onClick = {}, onToggleFavorite = {})
            }
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.library_book_favorite), useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription(text(R.string.book_favorite_add)).assertDoesNotExist()
    }

    @Test
    fun un_favori_porte_un_temoin_non_cliquable() {
        composeTestRule.setContent {
            MaterialTheme {
                PublicationListRow(publication = publication().copy(isFavorite = true), onClick = {}, onToggleFavorite = {})
            }
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.library_book_favorite), useUnmergedTree = true)
            .assertExists()
            .assertHasNoClickAction()
    }

    @Test
    fun le_favori_se_bascule_depuis_le_menu() {
        var favToggled = false
        composeTestRule.setContent {
            MaterialTheme {
                PublicationListRow(publication = publication(), onClick = {}, onToggleFavorite = { favToggled = true })
            }
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.library_book_actions_for, "Germinal")).performClick()
        composeTestRule.onNodeWithText(text(R.string.book_pin)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.book_favorite_add)).performClick()
        composeTestRule.waitForIdle()
        assertEquals(true, favToggled)
    }

    @Test
    fun l_appui_long_ouvre_le_menu_sans_ouvrir_le_livre() {
        var opened = false
        composeTestRule.setContent {
            MaterialTheme {
                PublicationListRow(publication = publication(), onClick = { opened = true }, onToggleFavorite = {})
            }
        }

        composeTestRule.onNodeWithText("Germinal").performTouchInput { longClick() }
        composeTestRule.onNodeWithText(text(R.string.book_pin)).assertExists()
        assertEquals(false, opened)
    }

    @Test
    fun la_barre_de_progression_reflete_le_pourcentage_fourni() {
        composeTestRule.setContent {
            MaterialTheme {
                PublicationListRow(
                    publication = publication(),
                    onClick = {},
                    onToggleFavorite = {},
                    progressPercent = 42,
                )
            }
        }

        composeTestRule.onNodeWithText(percentText(42).resolve(InstrumentationRegistry.getInstrumentation().targetContext.resources)).assertExists()
    }

    @Test
    fun aucune_barre_de_progression_si_non_commence() {
        composeTestRule.setContent {
            MaterialTheme {
                PublicationListRow(
                    publication = publication(),
                    onClick = {},
                    onToggleFavorite = {},
                    progressPercent = 0,
                )
            }
        }

        composeTestRule.onNodeWithText(percentText(0).resolve(InstrumentationRegistry.getInstrumentation().targetContext.resources)).assertDoesNotExist()
    }

    /** Audit UI P0-3 : la miniature ne doit pas consommer l'appui destiné à la ligne. */
    @Test
    fun toucher_la_miniature_ouvre_le_livre() {
        var opened = false
        composeTestRule.setContent {
            MaterialTheme {
                PublicationListRow(
                    publication = publication(),
                    onClick = { opened = true },
                    onToggleFavorite = {},
                )
            }
        }

        composeTestRule
            .onNodeWithContentDescription("Germinal, Émile Zola, ${text(R.string.library_book_not_started)}", useUnmergedTree = true)
            .performClick()
        assertEquals(true, opened)
    }
}
