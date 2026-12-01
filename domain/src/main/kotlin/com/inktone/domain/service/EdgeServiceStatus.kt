package com.inktone.domain.service

/**
 * État du service Edge publié à distance par le développeur (ADR-024) : permet de
 * couper Edge et de prévenir le lecteur quand Microsoft casse le service, sans
 * attendre une mise à jour de l'app.
 *
 * @property message texte à afficher quand Edge est coupée ; `null` = message par défaut.
 */
data class EdgeServiceStatus(
    val enabled: Boolean = true,
    val message: String? = null,
) {
    companion object {
        val AVAILABLE = EdgeServiceStatus()
    }
}

/**
 * Source de [EdgeServiceStatus]. N'interroge le réseau qu'à la demande, au plus une
 * fois par jour, et n'est appelée que lorsque la voix choisie est Edge (ADR-003) ;
 * sans réseau ni cache, Edge reste disponible.
 */
fun interface EdgeServiceStatusSource {
    suspend fun current(): EdgeServiceStatus
}
