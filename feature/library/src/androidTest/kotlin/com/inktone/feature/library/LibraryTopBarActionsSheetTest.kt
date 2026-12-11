package com.inktone.feature.library

import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.domain.model.PublicationFormat
import org.junit.Rule
import org.junit.Test

// Textes lus dans les ressources : le test suit la langue du téléphone.
private fun text(id: Int, vararg args: Any): String =
    InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

/**
 * Non-régression du menu 3-points : les actions de la cible UX y sont, et la
 * maintenance des couvertures n'y revient pas — elle vit dans Réglages ›
 * Données depuis l'audit UI P1-17.
 */
@OptIn(ExperimentalMaterial3Api::class)
class LibraryTopBarActionsSheetTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun le_menu_3_points_expose_les_actions_de_la_cible() {
        composeTestRule.setContent {
            MaterialTheme {
                LibraryTopBar(
                    searchQuery = "",
                    onSearchQueryChange = {},
                    isSearchActive = false,
                    onSearchActiveChange = {},
                    sortOrder = LibrarySortOrder.RECENTLY_ADDED,
                    onSortOrderChange = {},
                    layoutMode = LibraryLayoutMode.GRID_COVERS,
                    onLayoutModeChange = {},
                    selectedFormats = emptySet<PublicationFormat>(),
                    onToggleFormat = {},
                    onClearFormats = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(text(R.string.library_book_actions)).performClick()

        // Import en tête du menu, plus en bouton flottant (finition navigation basse).
        composeTestRule.onNodeWithText(text(R.string.library_import_books)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.library_search_books)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.library_random_book)).assertExists()
        composeTestRule.onNodeWithText(text(R.string.library_sync_now)).assertExists()

        // Maintenance des couvertures : dans les Réglages, plus ici.
        composeTestRule.onNodeWithText("Couverture par défaut").assertDoesNotExist()
        composeTestRule.onNodeWithText("Reconstruire les couvertures").assertDoesNotExist()
        composeTestRule.onNodeWithText("Réextraire les couvertures").assertDoesNotExist()
        // « Actualiser » n'est pas dans les actions de la cible.
        composeTestRule.onNodeWithText("Actualiser").assertDoesNotExist()
        // Réglages : seulement dans l'onglet Plus (Lot Navigation basse, C.4).
        composeTestRule.onNodeWithText("Réglages").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Réglages").assertDoesNotExist()
    }

    @Test
    fun le_tri_personnalise_est_annonce_dans_la_description_du_bouton() {
        composeTestRule.setContent {
            MaterialTheme {
                LibraryTopBar(
                    searchQuery = "",
                    onSearchQueryChange = {},
                    isSearchActive = false,
                    onSearchActiveChange = {},
                    sortOrder = LibrarySortOrder.TITLE,
                    onSortOrderChange = {},
                    layoutMode = LibraryLayoutMode.GRID_COVERS,
                    onLayoutModeChange = {},
                    selectedFormats = emptySet<PublicationFormat>(),
                    onToggleFormat = {},
                    onClearFormats = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription(
            text(R.string.library_display_and_sort_active, text(R.string.library_sort_title)),
        ).assertExists()
    }

}
