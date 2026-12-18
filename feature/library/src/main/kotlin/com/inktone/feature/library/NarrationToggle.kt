package com.inktone.feature.library

import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.hasSessionFor

/**
 * Bouton « Écouter » d'un livre — narration seule, jamais d'ouverture du
 * Lecteur. Trois cas, et un seul écrit la session :
 * - **ce livre est déjà la session courante** (en lecture ou en pause) :
 *   simple bascule, la position et la file de synthèse sont conservées ;
 * - **une AUTRE publication est narrée** : démarrage à froid sur celle-ci,
 *   qui remplace la session (`play` appelle `stop` en interne) — sans quoi
 *   le bouton reprendrait silencieusement la lecture d'un autre livre ;
 * - **aucune session** : démarrage à froid depuis la position de reprise.
 */
internal fun PlaybackSession.toggleNarrationOf(publicationId: String) {
    if (hasSessionFor(publicationId)) togglePlayPause() else startNarration(publicationId)
}

