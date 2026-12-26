package com.inktone.feature.player.system

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.PlaybackSessionState
import com.inktone.domain.usecase.ObserveResumePublicationUseCase
import com.inktone.feature.player.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Tuile des réglages rapides « Narration » : active pendant la lecture, lecture/pause d'un
 * appui sans ouvrir l'app ; sans narration, l'appui reprend le livre de reprise. Indisponible
 * quand il n'y a rien à écouter. L'appui long ouvre l'app (`QS_TILE_PREFERENCES`).
 */
@AndroidEntryPoint
class NarrationTileService : TileService() {

    @Inject lateinit var playbackSession: PlaybackSession

    @Inject lateinit var observeResumePublication: ObserveResumePublicationUseCase

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listening: Job? = null
    private var resumePublicationId: String? = null

    override fun onStartListening() {
        super.onStartListening()
        listening?.cancel()
        listening = scope.launch {
            combine(
                playbackSession.sessionState,
                playbackSession.metadata,
                observeResumePublication.toListen(),
            ) { state, metadata, resume ->
                resumePublicationId = resume?.id
                val narrating = state != PlaybackSessionState.IDLE && state != PlaybackSessionState.ERROR
                TileContent(
                    state = when {
                        state == PlaybackSessionState.PLAYING || state == PlaybackSessionState.BUFFERING -> Tile.STATE_ACTIVE
                        narrating || resume != null -> Tile.STATE_INACTIVE
                        else -> Tile.STATE_UNAVAILABLE
                    },
                    title = (if (narrating) metadata.title else resume?.title)?.cleanedForDisplay(),
                    paused = state == PlaybackSessionState.PAUSED,
                )
            }.collect(::render)
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        playbackSession.toggleFromOutside(resumePublicationId)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun render(content: TileContent) {
        val tile = qsTile ?: return
        tile.state = content.state
        tile.label = getString(R.string.tile_narration)
        val subtitle = if (content.paused) getString(R.string.player_paused) else content.title
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.contentDescription = listOfNotNull(getString(R.string.tile_narration), content.title, subtitle.takeIf { content.paused })
            .joinToString(", ")
        tile.updateTile()
    }

    private data class TileContent(val state: Int, val title: String?, val paused: Boolean)
}
