package com.inktone.infrastructure.media

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.PlaybackSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * La narration vue comme un `Player` Media3 (ADR-034) : traduit [PlaybackSession] pour la
 * session média, sans jouer aucun son. Les commandes reçues (notification, écran verrouillé,
 * casque) repartent vers la session ; [onExternalCommand] est prévenu de chacune.
 */
@OptIn(UnstableApi::class)
internal class NarrationPlayer(
    private val session: PlaybackSession,
    private val scope: CoroutineScope,
    private val subtitle: () -> String?,
    private val onExternalCommand: () -> Unit,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    /** Couverture encodée, posée par le service une fois chargée. */
    var artwork: ByteArray? = null
        set(value) {
            field = value
            invalidateState()
        }

    /**
     * Livre posé par le système pour une reprise (`setMediaItems`), joué au premier
     * « lecture » ; la session le remplace dès que la narration a commencé.
     */
    private var pendingItem: MediaItem? = null

    /**
     * Reprise lancée, narration pas encore partie (ouverture du livre, voix) : annoncée « en
     * chargement », sans quoi Media3 retire la notification et arrête le service entre-temps.
     */
    private var starting: Job? = null

    init {
        scope.launch {
            combine(session.sessionState, session.metadata, session.narrationProgress) { state, _, _ -> state }
                .collect { state ->
                    if (state != PlaybackSessionState.IDLE) {
                        starting?.cancel()
                        starting = null
                    }
                    invalidateState()
                }
        }
    }

    override fun getState(): State {
        val builder = State.Builder().setAvailableCommands(AVAILABLE_COMMANDS)
        val metadata = session.metadata.value
        val pending = pendingItem
        val publicationId = metadata.publicationId ?: pending?.mediaId
            ?: return builder.setPlaybackState(STATE_IDLE).build()
        val (playbackState, playWhenReady) = if (starting != null) {
            STATE_BUFFERING to true
        } else {
            media3PlaybackOf(session.sessionState.value)
        }
        val mediaMetadata = if (metadata.publicationId == null && pending != null) {
            pending.mediaMetadata
        } else {
            MediaMetadata.Builder()
                .setTitle(metadata.title)
                .setArtist(subtitle())
                .setArtworkData(artwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .build()
        }
        val item = MediaItemData.Builder(publicationId)
            .setMediaItem(MediaItem.Builder().setMediaId(publicationId).setMediaMetadata(mediaMetadata).build())
            .setMediaMetadata(mediaMetadata)
            .setDurationUs(C.TIME_UNSET)
            // « En direct » et dynamique : sans élément voisin, c'est ainsi que Media3 transmet
            // « suivant » et « précédent » à handleSeek, ici la phrase voisine.
            .setLiveConfiguration(MediaItem.LiveConfiguration.UNSET)
            .setIsDynamic(true)
            .setIsSeekable(true)
            .build()
        return builder
            .setPlaylist(listOf(item))
            .setCurrentMediaItemIndex(0)
            .setPlaybackState(playbackState)
            .setPlayWhenReady(playWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        onExternalCommand()
        val state = session.sessionState.value
        val pending = pendingItem
        when {
            !playWhenReady -> session.pause()
            state == PlaybackSessionState.PAUSED -> session.resume()
            // Reprise demandée par le système, app fermée : la narration part de la position enregistrée.
            pending != null && (state == PlaybackSessionState.IDLE || state == PlaybackSessionState.ERROR) -> {
                // Livre illisible : la narration ne part jamais, le délai rend la session inactive.
                starting = scope.launch {
                    delay(START_TIMEOUT_MS)
                    starting = null
                    invalidateState()
                }
                session.startNarration(pending.mediaId)
            }
            else -> session.togglePlayPause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        sentenceStepOf(seekCommand)?.let { step ->
            onExternalCommand()
            session.skip(step)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        pendingItem = mediaItems.getOrNull(startIndex.coerceAtLeast(0))
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        pendingItem = null
        starting?.cancel()
        starting = null
        onExternalCommand()
        session.stop()
        return Futures.immediateVoidFuture()
    }

    // L'élément est déjà prêt : il n'y a rien à préparer ni à libérer côté lecteur.
    override fun handlePrepare(): ListenableFuture<*> = Futures.immediateVoidFuture()

    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

    private companion object {
        const val START_TIMEOUT_MS = 20_000L

        val AVAILABLE_COMMANDS: Player.Commands = Player.Commands.Builder()
            .addAll(
                COMMAND_PLAY_PAUSE,
                COMMAND_STOP,
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_GET_CURRENT_MEDIA_ITEM,
                COMMAND_GET_METADATA,
                COMMAND_GET_TIMELINE,
                COMMAND_SET_MEDIA_ITEM,
                COMMAND_CHANGE_MEDIA_ITEMS,
                COMMAND_PREPARE,
                COMMAND_RELEASE,
            )
            .build()
    }
}

/**
 * État Media3 d'une narration : (état de lecture, lecture voulue). Une pause reste `READY`, pour
 * que la notification demeure ; un arrêt ou une erreur rendent la session inactive.
 */
internal fun media3PlaybackOf(state: PlaybackSessionState): Pair<Int, Boolean> = when (state) {
    PlaybackSessionState.PLAYING -> Player.STATE_READY to true
    PlaybackSessionState.BUFFERING -> Player.STATE_BUFFERING to true
    PlaybackSessionState.PAUSED -> Player.STATE_READY to false
    PlaybackSessionState.IDLE, PlaybackSessionState.ERROR -> Player.STATE_IDLE to false
}

/** Phrase visée par une commande de déplacement : +1, -1, ou `null` pour toute autre. */
internal fun sentenceStepOf(seekCommand: Int): Int? = when (seekCommand) {
    Player.COMMAND_SEEK_TO_NEXT -> 1
    Player.COMMAND_SEEK_TO_PREVIOUS -> -1
    else -> null
}
