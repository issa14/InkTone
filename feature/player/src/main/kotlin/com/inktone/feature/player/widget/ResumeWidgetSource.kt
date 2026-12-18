package com.inktone.feature.player.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.glance.appwidget.updateAll
import coil.imageLoader
import coil.request.ImageRequest
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.usecase.ObserveResumePublicationUseCase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Source du widget « Reprendre » : son état, dérivé de la session et du livre de reprise
 * (K3, aucune copie tenue à la main), et sa couverture. [start] redessine les widgets posés
 * à chaque changement visible, app à l'écran ou non.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ResumeWidgetSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playbackSession: PlaybackSession,
    private val observeResumePublication: ObserveResumePublicationUseCase,
    private val readingStateRepository: ReadingStateRepository,
) {

    val state: Flow<ResumeWidgetState> = observeResumePublication()
        .flatMapLatest { publication ->
            combine(
                playbackSession.sessionState,
                playbackSession.metadata,
                playbackSession.narrationProgress,
                publication?.let { readingStateRepository.observe(it.id) } ?: flowOf(null),
            ) { sessionState, metadata, progress, readingState ->
                resumeWidgetState(sessionState, metadata, progress, publication, readingState)
            }
        }
        .distinctUntilChanged()

    fun start(scope: CoroutineScope) {
        scope.launch {
            state.collect { ResumeWidget().updateAll(context) }
        }
    }

    private val coverLock = Mutex()
    private var cachedCover: Pair<String, Bitmap?>? = null

    /**
     * Couverture réduite, la dernière gardée en mémoire : le widget est redessiné à chaque
     * changement de progression, pas question de redécoder l'image à chaque fois. Un échec
     * rend `null`, le widget s'affiche alors sans image.
     */
    suspend fun cover(coverUri: String?): Bitmap? {
        if (coverUri.isNullOrBlank()) return null
        return coverLock.withLock {
            cachedCover?.takeIf { it.first == coverUri }?.second ?: loadCover(coverUri).also { cachedCover = coverUri to it }
        }
    }

    private suspend fun loadCover(coverUri: String): Bitmap? = runCatching {
        val request = ImageRequest.Builder(context)
            .data(coverUri)
            // Le bitmap traverse vers le lanceur : logiciel, et petit pour la transaction.
            .allowHardware(false)
            .size(COVER_WIDTH_PX, COVER_HEIGHT_PX)
            .build()
        (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()

    private companion object {
        const val COVER_WIDTH_PX = 160
        const val COVER_HEIGHT_PX = 240
    }
}
