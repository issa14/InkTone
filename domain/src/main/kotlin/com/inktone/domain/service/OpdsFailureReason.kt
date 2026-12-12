package com.inktone.domain.service

/**
 * Causes d'échec OPDS distinguées explicitement (Lot 13, tâche 13.2.3) —
 * même discipline que [SyncFailureReason] (Lot 11) : pas de `else`
 * fourre-tout, chaque implémentation réseau/parseur mappe ses erreurs
 * concrètes (HTTP 401, 404, XML malformé, format non supporté, lien
 * d'acquisition non téléchargeable) vers l'une de ces causes.
 */
enum class OpdsFailureReason {
    UNAUTHORIZED,
    NOT_FOUND,
    MALFORMED_FEED,
    UNSUPPORTED_FORMAT,
    NON_DOWNLOADABLE_ACQUISITION,

    /** Une page web est arrivée à la place du fichier (connexion requise, lien expiré). */
    RECEIVED_WEB_PAGE,

    /** Le serveur refuse cette application (403, 429, protection anti-robot) : le réseau marche. */
    BLOCKED,

    /** Le serveur a répondu par une erreur (5xx, autre code) : le réseau marche. */
    SERVER_ERROR,

    /** L'adresse saisie n'est pas une URL valide. */
    INVALID_ADDRESS,

    /** Serveur injoignable : nom introuvable, connexion refusée ou sécurisée impossible, délai dépassé. */
    NETWORK,
    UNKNOWN,
}
