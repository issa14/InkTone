package com.inktone.infrastructure.media

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.SettableFuture
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.usecase.ObserveResumePublicationUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import coil.imageLoader
import coil.request.ImageRequest
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.inktone.domain.service.NarrationProgress
import com.inktone.domain.service.PlaybackSession
import dagger.hilt.android.AndroidEntryPoint
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Service de la session média de la narration (ADR-034) : une `MediaLibrarySession` Media3
 * sur [NarrationPlayer], qui traduit le contrat domaine [PlaybackSession]. Media3 en tire la
 * notification, l'écran verrouillé et les boutons du casque ; l'écran Lecteur reste maître de
 * la lecture (K3).
 *
 * Démarré par `PlaybackServiceLauncher` quand la narration commence, arrêté quand elle
 * s'arrête ; la notification reste pendant une pause.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class AudioPlaybackService : MediaLibraryService() {

    @Inject
    lateinit var playbackSession: PlaybackSession

    @Inject
    lateinit var audioFocusController: AudioFocusController

    @Inject
    lateinit var observeResumePublication: ObserveResumePublicationUseCase

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var librarySession: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        // Un processus tué (fermeture depuis les apps récentes sur certains constructeurs) laisse sa
        // notification sans session : ses boutons ne font plus rien. Un service neuf n'en possède
        // aucune, la reprise passe par la carte média du système ou le casque (ADR-034).
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        val player = NarrationPlayer(
            session = playbackSession,
            scope = scope,
            subtitle = ::subtitle,
            // Toute commande explicite désarme la reprise automatique du focus
            // (voir [AudioInterruptionPolicy]).
            onExternalCommand = audioFocusController::onUserCommand,
        )
        setMediaNotificationProvider(NarrationNotificationProvider())
        librarySession = MediaLibrarySession.Builder(this, player, LibraryCallback(player))
            .setSessionActivity(launchAppIntent())
            .build()
            // Démarré par `PlaybackServiceLauncher`, sans contrôleur qui s'y lie : sans cet ajout,
            // Media3 ne rattache pas la session au service et n'affiche aucune notification.
            .also(::addSession)
        // Le focus audio suit la vie du service : demandé quand la narration
        // commence, relâché quand elle s'arrête (P1-c).
        audioFocusController.acquire(scope)
        observeSession(player)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = librarySession

    override fun onDestroy() {
        audioFocusController.release()
        scope.cancel()
        librarySession?.run {
            player.release()
            release()
        }
        librarySession = null
        super.onDestroy()
    }

    private fun observeSession(player: NarrationPlayer) {
        scope.launch {
            playbackSession.metadata.map { it.coverUri }.distinctUntilChanged().collect { coverUri ->
                player.artwork = loadCover(coverUri)
            }
        }
        // P2-b — le minuteur s'affiche dans la notification, rafraîchie à la minute et non à
        // la seconde : une notification réécrite chaque seconde réveille le process pour rien.
        scope.launch {
            playbackSession.sleepTimer
                .map { it?.let { timer -> Triple(timer.endOfChapter, timer.isFading, timer.remainingMs / 60_000L) } }
                .distinctUntilChanged()
                .collect { timer ->
                    val session = librarySession ?: return@collect
                    session.setCustomLayout(customLayout(timerArmed = timer != null))
                    onUpdateNotification(session)
                }
        }
    }

    /**
     * Arrêter, toujours ; annuler le minuteur, seulement quand il est armé : en armer un
     * demanderait de choisir une durée, ce qui appartient au panneau du Lecteur.
     */
    private fun customLayout(timerArmed: Boolean): List<CommandButton> = buildList {
        if (timerArmed) {
            add(
                CommandButton.Builder()
                    .setSessionCommand(CANCEL_SLEEP_TIMER)
                    .setIconResId(android.R.drawable.ic_lock_idle_alarm)
                    .setDisplayName(getString(R.string.playback_cancel_sleep_timer))
                    .build(),
            )
        }
        add(
            CommandButton.Builder()
                .setSessionCommand(STOP)
                .setIconResId(android.R.drawable.ic_menu_close_clear_cancel)
                .setDisplayName(getString(R.string.playback_stop))
                .build(),
        )
    }

    /** « Auteur · Chapitre », ou l'un des deux s'il manque l'autre. */
    private fun subtitle(): String? {
        val chapter = playbackSession.narrationProgress.value?.let(::positionLabel)
        return listOfNotNull(playbackSession.metadata.value.author?.takeIf { it.isNotBlank() }, chapter)
            .joinToString(" · ")
            .ifEmpty { null }
    }

    private fun positionLabel(progress: NarrationProgress): String =
        progress.chapterTitle ?: getString(
            if (progress.isFixedPage) R.string.playback_position_page else R.string.playback_position_chapter,
            progress.chapterIndex + 1,
        )

    /**
     * Temps restant du minuteur de sommeil, ou `null` si aucun n'est armé.
     * Arrondi à la minute SUPÉRIEURE : afficher « 0 min » pendant les
     * dernières secondes laisserait croire que le minuteur est déjà passé.
     */
    private fun sleepTimerLabel(): String? {
        val timer = playbackSession.sleepTimer.value ?: return null
        if (timer.endOfChapter) return getString(R.string.playback_sleep_timer_chapter_end)
        if (timer.isFading) return getString(R.string.playback_sleep_timer_shake)
        val minutes = ((timer.remainingMs + 59_999L) / 60_000L).toInt()
        return getString(R.string.playback_sleep_timer_remaining, minutes)
    }

    /**
     * Couverture via Coil, le chargeur d'images de l'app (son cache évite de la décompresser une
     * seconde fois), réduite puis encodée pour la session. Un échec rend `null` : la narration
     * s'affiche sans image, une couverture n'est jamais une condition pour écouter.
     */
    private suspend fun loadCover(coverUri: String?): ByteArray? {
        if (coverUri.isNullOrBlank()) return null
        return runCatching {
            val request = ImageRequest.Builder(this)
                .data(coverUri)
                .allowHardware(false) // un bitmap matériel ne se compresse pas
                .size(COVER_SIZE_PX)
                .build()
            val bitmap = (imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap ?: return null
            withContext(Dispatchers.Default) {
                ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, COVER_QUALITY, it) }.toByteArray()
            }
        }.getOrNull()
    }

    /** Le livre de reprise, tel que le système le montre et le relance (ADR-034). */
    private suspend fun resumeItem(): MediaItem? {
        val publication = observeResumePublication.toListen().first() ?: return null
        val metadata = MediaMetadata.Builder()
            .setTitle(publication.title.cleanedForDisplay())
            .setArtist(publication.authors.cleanedAuthorsForDisplay().ifBlank { null })
            .setArtworkData(loadCover(publication.coverUri), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .build()
        return MediaItem.Builder().setMediaId(publication.id).setMediaMetadata(metadata).build()
    }

    /** Pont entre une suspension et l'API à futures de Media3. */
    private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val future = SettableFuture.create<T>()
        scope.launch {
            try {
                future.set(block())
            } catch (e: CancellationException) {
                future.cancel(false)
                throw e
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }

    private fun launchAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        packageManager.getLaunchIntentForPackage(packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.playback_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.playback_channel_description)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Notification Media3, dont le texte porte le minuteur quand il est armé, l'auteur sinon. */
    private inner class NarrationNotificationProvider : DefaultMediaNotificationProvider(
        this@AudioPlaybackService,
        { NOTIFICATION_ID },
        CHANNEL_ID,
        R.string.playback_channel_name,
    ) {
        init {
            setSmallIcon(android.R.drawable.ic_media_play)
        }

        override fun getNotificationContentText(metadata: MediaMetadata): CharSequence? =
            sleepTimerLabel() ?: playbackSession.metadata.value.author
    }

    private inner class LibraryCallback(private val player: NarrationPlayer) : MediaLibrarySession.Callback {

        // Service exporté pour la reprise : seuls l'app, l'interface système et les contrôleurs
        // de confiance (permission de contrôle média) le commandent.
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            if (!controller.isTrusted && controller.packageName != packageName) return MediaSession.ConnectionResult.reject()
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(STOP)
                .add(CANCEL_SLEEP_TIMER)
                .build()
            return MediaSession.ConnectionResult.accept(sessionCommands, MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
        }

        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            session.setCustomLayout(controller, customLayout(timerArmed = playbackSession.sleepTimer.value != null))
        }

        // Racine du navigateur de médias, interrogée par le système pour la carte de reprise :
        // un seul enfant, le livre de reprise.
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build())
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
            val children = if (parentId == ROOT_ID) listOfNotNull(resumeItem()) else emptyList()
            LibraryResult.ofItemList(children, params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = future {
            resumeItem()?.takeIf { it.mediaId == mediaId }?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        // Un contrôleur n'envoie souvent que l'identifiant : le livre de reprise reprend ses métadonnées.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = future {
            val resume = resumeItem()
            mediaItems.map { item -> if (resume != null && item.mediaId == resume.mediaId) resume else item }.toMutableList()
        }

        // « Lecture » sans narration en cours (carte de reprise, casque, app fermée).
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
            val item = resumeItem() ?: throw IllegalStateException("aucun livre à reprendre")
            MediaSession.MediaItemsWithStartPosition(listOf(item), 0, C.TIME_UNSET)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            audioFocusController.onUserCommand()
            when (customCommand.customAction) {
                STOP.customAction -> player.stop()
                CANCEL_SLEEP_TIMER.customAction -> playbackSession.setSleepTimer(null)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    private companion object {
        const val CHANNEL_ID = "inktone.tts.playback"
        const val NOTIFICATION_ID = 1001
        const val ROOT_ID = "inktone.root"
        val STOP = SessionCommand("com.inktone.media.action.STOP", Bundle.EMPTY)
        val CANCEL_SLEEP_TIMER = SessionCommand("com.inktone.media.action.CANCEL_SLEEP_TIMER", Bundle.EMPTY)

        /**
         * Côté de la couverture décodée. Volontairement modeste : la vignette
         * d'une notification ne dépasse pas quelques centaines de pixels, et
         * décoder une couverture pleine résolution pour l'y afficher gaspille
         * de la mémoire sur la cible matérielle du projet (Snapdragon 680).
         */
        const val COVER_SIZE_PX = 512
        const val COVER_QUALITY = 90
    }
}
