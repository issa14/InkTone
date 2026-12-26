package com.inktone.feature.player.widget

import com.inktone.domain.model.Publication
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.progressionAt
import com.inktone.domain.service.NarrationProgress
import com.inktone.domain.service.PlaybackMetadata
import com.inktone.domain.service.PlaybackSessionState
import kotlin.math.roundToInt

/**
 * Ce que montre le widget « Reprendre » : le livre narré tant qu'une narration est engagée,
 * le livre de reprise sinon, ou rien. Progression arrondie au pour cent : le widget n'est
 * redessiné que quand ce qu'il montre change, pas à chaque phrase.
 */
data class ResumeWidgetState(
    val book: Book? = null,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
) {
    data class Book(
        val publicationId: String,
        val title: String,
        val author: String?,
        /** Chapitre en cours de narration, `null` hors narration ou sans titre connu. */
        val chapter: String?,
        val coverUri: String?,
        val progressPercent: Int?,
        /** Faux pour une BD : le widget n'offre alors que de rouvrir le livre. */
        val canBeNarrated: Boolean = true,
    )
}

/** Règle unique du contenu du widget, fonction pure. */
fun resumeWidgetState(
    sessionState: PlaybackSessionState,
    metadata: PlaybackMetadata,
    narrationProgress: NarrationProgress?,
    resumePublication: Publication?,
    resumeReadingState: ReadingState?,
): ResumeWidgetState {
    val narrating = sessionState != PlaybackSessionState.IDLE && sessionState != PlaybackSessionState.ERROR
    val narratedId = metadata.publicationId
    val book = when {
        narrating && narratedId != null && metadata.title != null -> ResumeWidgetState.Book(
            publicationId = narratedId,
            title = metadata.title!!.cleanedForDisplay(),
            author = metadata.author?.takeIf { it.isNotBlank() },
            chapter = narrationProgress?.chapterTitle?.cleanedForDisplay()?.takeIf { it.isNotBlank() },
            coverUri = metadata.coverUri,
            progressPercent = narrationProgress?.progression?.let(::percent),
        )
        resumePublication != null -> ResumeWidgetState.Book(
            publicationId = resumePublication.id,
            title = resumePublication.title.cleanedForDisplay(),
            author = resumePublication.authors.cleanedAuthorsForDisplay().ifBlank { null },
            chapter = null,
            coverUri = resumePublication.coverUri,
            progressPercent = resumeReadingState
                ?.takeIf { it.publicationId == resumePublication.id }
                ?.let { resumePublication.progressionAt(it.locator) }
                ?.let(::percent),
            canBeNarrated = resumePublication.format.canHaveText,
        )
        else -> null
    }
    return ResumeWidgetState(
        book = book,
        isPlaying = sessionState == PlaybackSessionState.PLAYING || sessionState == PlaybackSessionState.BUFFERING,
        isPaused = sessionState == PlaybackSessionState.PAUSED,
    )
}

private fun percent(progression: Float): Int = (progression.coerceIn(0f, 1f) * 100).roundToInt()
