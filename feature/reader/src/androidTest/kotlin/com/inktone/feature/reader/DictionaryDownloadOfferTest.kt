package com.inktone.feature.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.domain.model.DictionaryEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** « Définir » sans réponse possible mène au catalogue de dictionnaires. */
class DictionaryDownloadOfferTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val download = context.getString(R.string.dictionary_download)
    private var opened = 0

    @Test
    fun sans_dictionnaire_installe_definir_propose_d_en_telecharger_un() {
        composeRule.setContent {
            MaterialTheme {
                SelectionActionPopup(
                    selectionBoundsInWindow = Rect(0f, 400f, 200f, 450f),
                    selectedText = "maison",
                    onHighlight = { _, _ -> },
                    onAddNote = {},
                    onDismiss = {},
                    onDownloadDictionary = { opened++ },
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.selection_define)).performClick()
        composeRule.onNodeWithText(download).assertIsDisplayed().performClick()

        assertEquals(1, opened)
    }

    @Test
    fun un_mot_introuvable_propose_un_autre_dictionnaire_un_mot_trouve_non() {
        val lookup = mutableStateOf(DictionaryLookup("zzz", entries = emptyList()))
        composeRule.setContent {
            MaterialTheme { DictionaryContent(lookup.value, onLookUp = {}, onBack = {}, onOpenExternal = null, onDownload = { opened++ }) }
        }

        composeRule.onNodeWithText(download).assertIsDisplayed().performClick()
        assertEquals(1, opened)

        val house = DictionaryEntry("maison", "Dico", "<ol><li>house</li><li>home</li></ol>", isHtml = true)
        lookup.value = DictionaryLookup("maison", entries = listOf(house))
        composeRule.onNodeWithText(download).assertDoesNotExist()
        composeRule.onNodeWithText("1. house\n2. home", substring = true).assertIsDisplayed()
    }
}
