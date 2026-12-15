package com.inktone.feature.library

import androidx.annotation.StringRes
import com.inktone.domain.model.FilterMode

@StringRes
internal fun FilterMode.labelRes(): Int = when (this) {
    FilterMode.ALL -> R.string.library_filter_all
    FilterMode.IN_PROGRESS -> R.string.library_filter_in_progress
    FilterMode.FAVORITES -> R.string.library_filter_favorites
    FilterMode.UNREAD -> R.string.library_filter_unread
    FilterMode.READ -> R.string.library_filter_finished
    // Ouvrent une liste, sans libellé de filtre propre (voir LibraryFilterChips).
    FilterMode.SERIES -> R.string.library_series
    FilterMode.GENRE -> R.string.genres_title
    FilterMode.TAG -> R.string.tags_title
    FilterMode.BY_AUTHOR -> R.string.library_sort_author
}

@StringRes
internal fun LibrarySortOrder.labelRes(): Int = when (this) {
    LibrarySortOrder.RECENTLY_ADDED -> R.string.library_sort_recently_added
    LibrarySortOrder.TITLE -> R.string.library_sort_title
    LibrarySortOrder.AUTHOR -> R.string.library_sort_author
    LibrarySortOrder.RECENTLY_OPENED -> R.string.library_sort_recently_opened
    LibrarySortOrder.VOLUME -> R.string.library_sort_volume
}

@StringRes
internal fun LibraryLayoutMode.labelRes(): Int = when (this) {
    LibraryLayoutMode.GRID_COVERS -> R.string.library_layout_covers
    LibraryLayoutMode.GRID_DETAILED -> R.string.library_layout_detailed
    LibraryLayoutMode.LIST -> R.string.library_layout_list
}
