package com.inktone.feature.player.system

import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.PlaybackSessionState
import com.inktone.domain.service.hasSessionFor

/**
 * « Écouter » venu de hors de l'app (raccourci de l'icône) : la narration de [publicationId]
 * joue ensuite, jamais mise en pause par erreur. En pause, elle reprend où elle était ; sans
 * session pour ce livre, elle démarre de sa position de reprise (K3).
 */
fun PlaybackSession.listenTo(publicationId: String) {
    if (!hasSessionFor(publicationId)) {
        startNarration(publicationId)
        return
    }
    if (sessionState.value == PlaybackSessionState.PAUSED) resume()
}

/**
 * Lecture/pause du livre de reprise (widget, tuile) : bascule la narration en cours, quel
 * qu'en soit le livre ; sans narration, démarre [resumePublicationId] s'il y en a un.
 */
fun PlaybackSession.toggleFromOutside(resumePublicationId: String?) {
    when (sessionState.value) {
        PlaybackSessionState.PLAYING, PlaybackSessionState.BUFFERING -> pause()
        PlaybackSessionState.PAUSED -> resume()
        PlaybackSessionState.IDLE, PlaybackSessionState.ERROR -> resumePublicationId?.let(::startNarration)
    }
}

