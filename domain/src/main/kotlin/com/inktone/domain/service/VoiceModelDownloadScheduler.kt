package com.inktone.domain.service

import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.flow.Flow

/**
 * Téléchargement de la voix neuronale en tâche de fond, indépendant de tout
 * écran (audit UX A7) : lancé depuis les Réglages, il continue quand on les
 * quitte, et sa progression se suit depuis n'importe quel écran.
 */
interface VoiceModelDownloadScheduler {

    /**
     * Lance le téléchargement de la voix de [language] ; sans effet s'il est déjà en cours.
     * Il attend un réseau non facturé, sauf [allowMetered], accord explicite qui remplace
     * un téléchargement encore en attente.
     */
    fun start(language: ContentLanguage = ContentLanguage.FRENCH, allowMetered: Boolean = false)

    /** Annule le téléchargement de la voix de [language] et efface ce qui en était reçu. */
    fun cancel(language: ContentLanguage = ContentLanguage.FRENCH)

    /** Arrête le téléchargement de la voix de [language] en gardant ce qui est reçu ; [start] le reprend. */
    fun pause(language: ContentLanguage = ContentLanguage.FRENCH)

    /** Progression du dernier téléchargement de la voix de [language], `null` si aucun n'est en cours ni n'a abouti. */
    fun progress(language: ContentLanguage = ContentLanguage.FRENCH): Flow<VoiceDownloadProgress?>
}
