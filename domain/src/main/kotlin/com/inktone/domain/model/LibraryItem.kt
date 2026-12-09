package com.inktone.domain.model

import com.inktone.domain.valueobject.Locator

/**
 * Ligne unifiée de la vue globale « Marque-pages et notes » (Lot 4).
 *
 * Fusionne [Bookmark] et [Annotation] pour permettre un tri et une
 * recherche uniques au niveau de la requête (Blueprint — voir tâche
 * 4.4). [HIGHLIGHT] et [NOTE] désignent la même entité [Annotation],
 * distinguées par la présence de [note] (le `content` de l'annotation) —
 * jamais un second type d'entité.
 */
enum class LibraryItemType { BOOKMARK, HIGHLIGHT, NOTE, FREE_NOTE }

data class LibraryItem(
    val id: String,
    val type: LibraryItemType,
    /** Null uniquement pour une [LibraryItemType.FREE_NOTE] non rattachée à un ouvrage. */
    val publicationId: String?,
    val publicationTitle: String?,
    /** Null uniquement pour une [LibraryItemType.FREE_NOTE] (sans ancrage de passage). */
    val startLocator: Locator?,
    /** Non nul uniquement pour [LibraryItemType.HIGHLIGHT] et [LibraryItemType.NOTE]. */
    val endLocator: Locator?,
    val color: AnnotationColor?,
    val excerpt: String?,
    val note: String?,
    val isPinned: Boolean,
    val createdAt: Long,
    /** Date de tri et d'affichage : la création, sauf pour une note libre, datée de sa dernière modification. */
    val activityAt: Long,
    /** Titre du chapitre du passage, d'après le sommaire du livre ; `null` s'il est inconnu. */
    val chapterTitle: String? = null,
)

enum class LibraryItemSortOrder { CHRONOLOGICAL, ALPHABETICAL }

enum class LibraryItemFilter { ALL, BOOKMARK, HIGHLIGHT, NOTE, FREE_NOTE }
