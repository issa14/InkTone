package com.inktone.feature.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.inktone.domain.model.DictionaryChoice
import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.OnlineDictionary
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Ce que « Définir » ouvre, et ce que la fenêtre propose quand la définition manque. */
class DictionaryDownloadOfferTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val download = context.getString(R.string.dictionary_download)
    private var opened = 0

    private fun showPopup(choice: DictionaryChoice?, hasDefinitions: Boolean, onDefineInBook: (String) -> Unit, onChosen: (DictionaryChoice) -> Unit = {}) =
        composeRule.setContent {
            MaterialTheme {
                SelectionActionPopup(
                    selectionBoundsInWindow = Rect(0f, 400f, 200f, 450f),
                    selectedText = "maison",
                    onHighlight = { _, _ -> },
                    onAddNote = {},
                    onDismiss = {},
                    dictionaryChoice = choice,
                    hasDefinitions = hasDefinitions,
                    onDefineInBook = onDefineInBook,
                    onDictionaryChosen = onChosen,
                )
            }
        }

    private val define = context.getString(R.string.selection_define)
    private val inBook = context.getString(R.string.dictionary_in_book)

    @Test
    fun sans_choix_ni_definitions_definir_demande_avec_quoi() {
        val asked = mutableListOf<String>()
        val chosen = mutableListOf<DictionaryChoice>()
        showPopup(choice = null, hasDefinitions = false, onDefineInBook = asked::add, onChosen = chosen::add)

        composeRule.onNodeWithText(define).performClick()
        composeRule.onNodeWithText(inBook).assertIsDisplayed().performClick()

        assertEquals(listOf("maison"), asked)
        assertEquals(listOf(DictionaryChoice(null, inBook = true)), chosen)
    }

    @Test
    fun l_application_choisie_passe_avant_le_dictionnaire_installe() {
        val asked = mutableListOf<String>()
        // Désinstallée depuis : le choix est redemandé, InkTone ne répond pas à sa place.
        showPopup(DictionaryChoice("absent.app/.Mot", inBook = false), hasDefinitions = true, onDefineInBook = asked::add)

        composeRule.onNodeWithText(define).performClick()

        composeRule.onNodeWithText(inBook).assertIsDisplayed()
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun une_traduction_seule_s_annonce_et_propose_le_dictionnaire_de_definitions() {
        val french = OnlineDictionary("fr", "fr", "fr", 1, 33_000_000, "https://a", "0")
        val installs = mutableListOf<OnlineDictionary>()
        val house = DictionaryEntry("maison", "FreeDict (fr-en)", "house", isTranslation = true)
        composeRule.setContent {
            MaterialTheme { DictionaryContent(DictionaryLookup("maison", listOf(house), offer = french), onLookUp = {}, onBack = {}, onInstall = installs::add) }
        }

        composeRule.onNodeWithText(context.getString(R.string.dictionary_translation)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.dictionary_offer_download)).performClick()
        assertEquals(listOf(french), installs)
    }

    @Test
    fun un_mot_introuvable_propose_un_autre_dictionnaire_un_mot_trouve_non() {
        val lookup = mutableStateOf(DictionaryLookup("zzz", entries = emptyList()))
        composeRule.setContent {
            MaterialTheme { DictionaryContent(lookup.value, onLookUp = {}, onBack = {}, onDownload = { opened++ }) }
        }

        composeRule.onNodeWithText(download).assertIsDisplayed().performClick()
        assertEquals(1, opened)

        val house = DictionaryEntry("maison", "Dico", "<ol><li>house</li><li>home</li></ol>", isHtml = true)
        lookup.value = DictionaryLookup("maison", entries = listOf(house))
        composeRule.onNodeWithText(download).assertDoesNotExist()
        composeRule.onNodeWithText("1. house\n2. home", substring = true).assertIsDisplayed()
    }
}
