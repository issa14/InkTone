package com.inktone.feature.library

import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.LibraryItem
import com.inktone.domain.model.Publication

data class FreeNoteEditorUiState(
    val noteId: String = "",
    val isNewNote: Boolean = true,
    val title: String = "",
    val content: String = "",
    val publicationId: String? = null,
    val publicationTitle: String? = null,
    val color: AnnotationColor? = null,
    val isPinned: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isBookPickerOpen: Boolean = false,
    val isQuotePickerOpen: Boolean = false,
    val isColorPickerOpen: Boolean = false,
    val showDeleteDialog: Boolean = false,
    val availableBooks: List<Publication> = emptyList(),
    val availableHighlights: List<LibraryItem> = emptyList(),
) {
    val hasContent: Boolean get() = title.isNotBlank() || content.isNotBlank()
    val wordCount: Int
        get() = content.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
}

sealed interface FreeNoteEditorIntent {
    data class SetTitle(val title: String) : FreeNoteEditorIntent
    data class SetContent(val content: String) : FreeNoteEditorIntent
    data class AppendText(val snippet: String) : FreeNoteEditorIntent
    data class SelectBook(val publication: Publication?) : FreeNoteEditorIntent
    data class SelectColor(val color: AnnotationColor?) : FreeNoteEditorIntent
    data object TogglePin : FreeNoteEditorIntent
    data object OpenBookPicker : FreeNoteEditorIntent
    data object CloseBookPicker : FreeNoteEditorIntent
    data object OpenQuotePicker : FreeNoteEditorIntent
    data object CloseQuotePicker : FreeNoteEditorIntent
    data object ToggleColorPicker : FreeNoteEditorIntent
    data class InsertHighlight(val item: LibraryItem) : FreeNoteEditorIntent
    data object RequestDelete : FreeNoteEditorIntent
    data object CancelDelete : FreeNoteEditorIntent
    data object ConfirmDelete : FreeNoteEditorIntent
    data object SaveNowAndExit : FreeNoteEditorIntent
}

sealed interface FreeNoteEditorEffect {
    data object NavigateBack : FreeNoteEditorEffect
}
