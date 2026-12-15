package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.TagCoverage
import com.inktone.domain.model.Tags
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.tagCoverage
import com.inktone.domain.model.tagSummaries
import com.inktone.domain.usecase.TagPublicationsUseCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Une étiquette de la bibliothèque dans la feuille, et la part des livres visés qui la portent. */
data class TagOption(val name: String, val coverage: TagCoverage)

/** Feuille des étiquettes ouverte sur un livre ou sur une sélection. */
data class TagEditorState(
    val publicationIds: Set<String>,
    /** Titre du livre visé quand il est seul ; sinon la feuille annonce le nombre de livres. */
    val singleTitle: String?,
    /** Toutes les étiquettes de la bibliothèque : on choisit parmi elles, pas seulement celles du livre. */
    val options: List<TagOption>,
)

/** `null` si aucun des livres visés n'est plus dans [library] (supprimés pendant que la feuille était ouverte). */
internal fun tagEditorState(ids: Set<String>, library: List<Publication>): TagEditorState? {
    val targets = library.filter { it.id in ids }
    if (targets.isEmpty()) return null
    return TagEditorState(
        publicationIds = targets.mapTo(LinkedHashSet()) { it.id },
        singleTitle = targets.singleOrNull()?.title?.cleanedForDisplay(),
        options = tagSummaries(library).map { TagOption(it.name, tagCoverage(it.name, targets)) },
    )
}

/**
 * Feuille des étiquettes, partagée par la bibliothèque et l'écran de détail. Chaque coche
 * s'applique tout de suite : la grille derrière la feuille se met à jour sous les yeux.
 *
 * [library] n'est observé que feuille ouverte : l'écran de détail n'a pas à suivre toute la
 * bibliothèque pour rien.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TagEditorController(
    private val scope: CoroutineScope,
    library: Flow<List<Publication>>,
    private val tagPublications: TagPublicationsUseCase,
    dispatcher: CoroutineDispatcher,
) {
    private val target = MutableStateFlow<Set<String>?>(null)

    // Une écriture à la fois, dans l'ordre des coches : chacune relit les étiquettes des livres,
    // deux en parallèle perdraient l'une des deux.
    private val edits = Channel<TagEdit>(Channel.UNLIMITED)

    init {
        scope.launch { for (edit in edits) tagPublications(edit.publicationIds, edit.name, edit.tagged) }
    }

    /** Vrai dès qu'une étiquette a été posée ou retirée depuis l'ouverture. */
    var hasChanged: Boolean = false
        private set

    val state: Flow<TagEditorState?> = target
        .flatMapLatest { ids -> if (ids == null) flowOf(null) else library.map { tagEditorState(ids, it) } }
        .flowOn(dispatcher)

    fun open(publicationIds: Set<String>) {
        if (publicationIds.isEmpty()) return
        hasChanged = false
        target.value = publicationIds
    }

    fun close() {
        target.value = null
    }

    fun setTag(name: String, tagged: Boolean) {
        val ids = target.value ?: return
        if (Tags.clean(name) == null) return
        hasChanged = true
        edits.trySend(TagEdit(ids, name, tagged))
    }

    private class TagEdit(val publicationIds: Set<String>, val name: String, val tagged: Boolean)
}
