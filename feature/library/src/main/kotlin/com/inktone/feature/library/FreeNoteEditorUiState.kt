package com.inktone.feature.library

import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.model.Publication
import com.inktone.domain.valueobject.Locator
import java.text.Normalizer
import java.util.Locale

data class FreeNoteEditorUiState(
    val noteId: String = "",
    val isNewNote: Boolean = true,
    val title: String = "",
    val content: String = "",
    val publicationId: String? = null,
    val publicationTitle: String? = null,
    val citations: List<FreeNoteCitation> = emptyList(),
    val color: AnnotationColor? = null,
    val isPinned: Boolean = false,
    val createdAt: Long = 0L,
    /** Dernier enregistrement, 0 tant que la note n'en a eu aucun. */
    val updatedAt: Long = 0L,
    val isLoading: Boolean = true,
    val isReadingAloud: Boolean = false,
    val isBookPickerOpen: Boolean = false,
    val isQuotePickerOpen: Boolean = false,
    val isColorPickerOpen: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val availableBooks: List<Publication> = emptyList(),
    val availableQuotes: List<QuoteCandidate> = emptyList(),
    val quoteQuery: String = "",
    val bookQuery: String = "",
) {
    val hasContent: Boolean get() = title.isNotBlank() || content.isNotBlank()

    /** Livres proposés au rattachement, filtrés par titre ou auteur (casse et accents ignorés). */
    val visibleBooks: List<Publication>
        get() {
            val needle = bookQuery.foldedForSearch()
            if (needle.isEmpty()) return availableBooks
            return availableBooks.filter { book ->
                book.title.foldedForSearch().contains(needle) ||
                    book.authors.any { it.foldedForSearch().contains(needle) }
            }
        }

    /** Passages proposés à la citation, filtrés par la recherche (casse et accents ignorés). */
    val visibleQuotes: List<QuoteCandidate>
        get() {
            val needle = quoteQuery.foldedForSearch()
            if (needle.isEmpty()) return availableQuotes
            return availableQuotes.filter { quote ->
                quote.excerpt.foldedForSearch().contains(needle) ||
                    quote.publicationTitle?.foldedForSearch()?.contains(needle) == true
            }
        }
}

/** Passage surligné ou annoté qu'on peut citer dans une note libre. */
data class QuoteCandidate(
    val id: String,
    val excerpt: String,
    val publicationId: String,
    val publicationTitle: String?,
    val locator: Locator,
)

/** Cible de navigation sans type du domaine exposé au module `app`. */
data class FreeNoteCitationTarget(
    val publicationId: String,
    val resourceHref: String,
    val chapterIndex: Int,
    val paragraphIndex: Int?,
    val charOffset: Int,
    val pageOffsetY: Float?,
    val textBefore: String?,
    val textAfter: String?,
)

private val CombiningMarks = Regex("\\p{Mn}+")

private fun String.foldedForSearch(): String =
    CombiningMarks.replace(Normalizer.normalize(trim(), Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

sealed interface FreeNoteEditorIntent {
    data class SetTitle(val title: String) : FreeNoteEditorIntent
    data class SetContent(val content: String) : FreeNoteEditorIntent
    data class SelectBook(val publication: Publication?) : FreeNoteEditorIntent
    data class SelectColor(val color: AnnotationColor?) : FreeNoteEditorIntent
    data object TogglePin : FreeNoteEditorIntent
    data object OpenBookPicker : FreeNoteEditorIntent
    data object CloseBookPicker : FreeNoteEditorIntent
    data object OpenQuotePicker : FreeNoteEditorIntent
    data object CloseQuotePicker : FreeNoteEditorIntent
    data object ToggleColorPicker : FreeNoteEditorIntent
    /** Citation déjà insérée dans le texte par l'écran, qui tient le curseur : ferme le choix et rattache le livre. */
    data class HighlightInserted(val quote: QuoteCandidate) : FreeNoteEditorIntent
    /** Remet en place les citations d'une suppression annulée ; le texte est restauré par l'écran. */
    data class RestoreCitations(val citations: List<FreeNoteCitation>) : FreeNoteEditorIntent
    data class SetQuoteQuery(val query: String) : FreeNoteEditorIntent
    data class SetBookQuery(val query: String) : FreeNoteEditorIntent
    data object RequestDelete : FreeNoteEditorIntent
    data object CancelDelete : FreeNoteEditorIntent
    data object ConfirmDelete : FreeNoteEditorIntent
    data object SaveNowAndExit : FreeNoteEditorIntent

    /** @param fallbackLanguageTag langue de l'interface, pour une note sans livre. */
    data class ToggleReadAloud(val fallbackLanguageTag: String) : FreeNoteEditorIntent
}

sealed interface FreeNoteEditorEffect {
    data object NavigateBack : FreeNoteEditorEffect
    data object ReadAloudFailed : FreeNoteEditorEffect

    /** Citations détachées parce que leur texte a été effacé : de quoi proposer de les remettre. */
    data class CitationsRemoved(val removals: List<CitationRemoval>) : FreeNoteEditorEffect
}
