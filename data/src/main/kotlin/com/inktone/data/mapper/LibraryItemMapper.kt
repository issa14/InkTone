package com.inktone.data.mapper

import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.LibraryItem
import com.inktone.domain.model.LibraryItemFilter
import com.inktone.domain.model.LibraryItemType
import com.inktone.infrastructure.database.entity.LibraryItemView

fun LibraryItemView.toDomain(): LibraryItem {
    val type = when {
        this.type == "bookmark" -> LibraryItemType.BOOKMARK
        this.type == "free_note" -> LibraryItemType.FREE_NOTE
        note == null -> LibraryItemType.HIGHLIGHT
        else -> LibraryItemType.NOTE
    }
    val startLocator = if (this.type == "free_note") {
        null
    } else {
        LocatorColumns(resourceHref!!, chapterIndex!!, paragraphIndex, charOffset!!).toLocator()
    }
    val endLocator = if (this.type == "annotation") {
        LocatorColumns(endResourceHref!!, endChapterIndex!!, endParagraphIndex, endCharOffset!!).toLocator()
    } else {
        null
    }
    return LibraryItem(
        id = id, type = type, publicationId = publicationId, publicationTitle = publicationTitle,
        startLocator = startLocator, endLocator = endLocator,
        color = color?.let { AnnotationColor.parse(it) },
        excerpt = excerpt, note = note, isPinned = isPinned, createdAt = createdAt,
        activityAt = activityAt,
    )
}

/** Traduit le filtre domaine en argument SQL de [com.inktone.infrastructure.database.dao.LibraryItemDao]. */
fun LibraryItemFilter.toSqlTypeFilter(): String? = when (this) {
    LibraryItemFilter.ALL -> null
    LibraryItemFilter.BOOKMARK -> "BOOKMARK"
    LibraryItemFilter.HIGHLIGHT -> "HIGHLIGHT"
    LibraryItemFilter.NOTE -> "NOTE"
    LibraryItemFilter.FREE_NOTE -> "FREE_NOTE"
}
