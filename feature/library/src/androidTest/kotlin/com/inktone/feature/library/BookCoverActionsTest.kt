package com.inktone.feature.library

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.core.designsystem.R as DesignR
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
/** L'en-tête de la feuille d'actions, qui ouvre la fiche : repéré par le libellé de son action. */
private fun opensDetails() = SemanticsMatcher("ouvre la fiche du livre") {
    it.config.getOrNull(SemanticsActions.OnClick)?.label == text(R.string.book_details)
}

private fun text(id: Int, vararg args: Any): String =
    InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

/**
 * Lot 2b.5 — popup d'actions par livre (UX §Bibliothèque état peuplé), ouvert par
 * appui long sur la couverture ou par son ⋮.
 * Garde-fou du critère 2 : `DecorativeDots` (lot 2b.3, retiré) aurait
 * fait échouer ces tests puisqu'il n'appelait rien.
 */
class BookCoverActionsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // La couverture ne porte plus de bouton : son menu s'ouvre par appui long.
    private fun openActionsByLongPress() {
        composeTestRule.onNodeWithContentDescription("Les Misérables, Victor Hugo", substring = true)
            .performSemanticsAction(SemanticsActions.OnLongClick)
    }

    private fun publication(isPinned: Boolean = false, isFavorite: Boolean = false) = Publication(
        id = "pub-1", title = "Les Misérables", authors = listOf("Victor Hugo"),
        format = PublicationFormat.EPUB, fileUri = "content://fake/1", fileHash = "hash-1",
        fileSize = 100L, chapterCount = 3, importDate = 0L, isPinned = isPinned, isFavorite = isFavorite,
    )

    @Test
    fun l_appui_long_ouvre_le_popup_et_chaque_action_emet_son_intent() {
        var pinned = false
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(
                    publication = publication(),
                    onClick = {},
                    onToggleFavorite = {},
                    onTogglePin = { pinned = true },
                    onDelete = {},
                )
            }
        }

        openActionsByLongPress()
        composeTestRule.onNodeWithText(text(R.string.book_pin)).assertExists()
        composeTestRule.onNode(opensDetails()).assertExists()
        composeTestRule.onNodeWithText(text(R.string.book_remove)).assertExists()

        composeTestRule.onNodeWithText(text(R.string.book_pin)).performClick()

        assertEquals(true, pinned)
    }

    @Test
    fun l_appui_long_permet_d_ajouter_aux_favoris() {
        var favorited = false
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(
                    publication = publication(),
                    onClick = {},
                    onToggleFavorite = { favorited = true },
                )
            }
        }

        openActionsByLongPress()
        composeTestRule.onNodeWithText(text(R.string.book_favorite_add)).performClick()

        assertEquals(true, favorited)
    }

    @Test
    fun le_menu_sur_la_couverture_ouvre_le_meme_popup() {
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(publication = publication(), onClick = {}, onToggleFavorite = {})
            }
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.library_book_actions_for, "Les Misérables")).performClick()

        composeTestRule.onNode(opensDetails()).assertExists()
    }

    @Test
    fun le_badge_favori_est_absent_quand_non_favori() {
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(publication = publication(), onClick = {}, onToggleFavorite = {})
            }
        }
        composeTestRule.onNodeWithContentDescription(text(R.string.library_book_favorite)).assertDoesNotExist()
    }

    @Test
    fun le_badge_favori_est_visible_quand_favori() {
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(publication = publication(isFavorite = true), onClick = {}, onToggleFavorite = {})
            }
        }
        composeTestRule.onNodeWithContentDescription(text(R.string.library_book_favorite)).assertExists()
    }

    @Test
    fun epingler_affiche_detacher_quand_deja_epingle() {
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(
                    publication = publication(isPinned = true),
                    onClick = {},
                    onToggleFavorite = {},
                )
            }
        }

        openActionsByLongPress()

        composeTestRule.onNodeWithText(text(R.string.book_unpin)).assertExists()
    }

    @Test
    fun details_du_livre_ouvre_la_fiche_avec_les_metadonnees() {
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(publication = publication(), onClick = {}, onToggleFavorite = {})
            }
        }

        openActionsByLongPress()
        composeTestRule.onNode(opensDetails()).performClick()

        // Titre et auteur sont aussi dans l'en-tête des actions : l'intertitre « Détails » n'est que dans la fiche.
        composeTestRule.onNodeWithText(text(R.string.book_detail_section_details)).assertExists()
    }

    @Test
    fun refuser_la_confirmation_de_suppression_n_appelle_pas_le_use_case() {
        var deleted = false
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(
                    publication = publication(),
                    onClick = {},
                    onToggleFavorite = {},
                    onDelete = { deleted = true },
                )
            }
        }

        openActionsByLongPress()
        composeTestRule.onNodeWithText(text(R.string.book_remove)).performClick()
        composeTestRule.onNodeWithText(text(DesignR.string.common_cancel)).performClick()

        assertEquals(false, deleted)
    }

    @Test
    fun accepter_la_confirmation_de_suppression_appelle_le_use_case_une_fois() {
        var deleteCount = 0
        composeTestRule.setContent {
            MaterialTheme {
                BookCover(
                    publication = publication(),
                    onClick = {},
                    onToggleFavorite = {},
                    onDelete = { deleteCount++ },
                )
            }
        }

        openActionsByLongPress()
        composeTestRule.onNodeWithText(text(R.string.book_remove)).performClick()
        composeTestRule.onNodeWithText(text(R.string.book_remove_confirm)).performClick()

        assertEquals(1, deleteCount)
    }

    @Test
    fun le_texte_de_confirmation_mentionne_les_marque_pages_et_notes() {
        composeTestRule.setContent {
            MaterialTheme {
                DeleteConfirmationDialog(publicationTitle = "Les Misérables", onConfirm = {}, onDismiss = {})
            }
        }

        composeTestRule.onNodeWithText(text(R.string.book_remove_message)).assertExists()
        // Texte obligatoire (UX §Bibliothèque) : dans chaque langue, il nomme signets et notes.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun message(tag: String) = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) },
        ).getString(R.string.book_remove_message)
        assertTrue(message("fr").contains("signets") && message("fr").contains("notes"))
        assertTrue(message("en").contains("bookmarks") && message("en").contains("notes"))
    }
}
