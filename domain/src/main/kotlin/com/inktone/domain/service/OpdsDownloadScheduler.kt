package com.inktone.domain.service

/**
 * Déclenche le téléchargement d'un livre OPDS en tâche de fond (Lot 13,
 * tâche 13.3.2) — abstraction du domaine sur WorkManager
 * (`infrastructure:worker`), même discipline que [ImportScheduler] :
 * `feature:opds` ne dépend jamais de WorkManager directement
 * (Blueprint §12.4). Retourne l'identifiant de travail, utilisable pour
 * annuler via `WorkManager.cancelWorkById`.
 */
interface OpdsDownloadScheduler {
    fun enqueue(
        acquisitionHref: String,
        catalogId: String?,
        bookTitle: String,
        webContext: WebDownloadContext? = null,
    ): String
}

/**
 * Contexte d'un téléchargement demandé par une page de site web (ADR-033) : certains
 * sites ne servent le fichier qu'avec le `Referer` de la page, le User-Agent de la vue
 * web et sa session. Le client HTTP reprend ces deux valeurs et lit lui-même les
 * cookies de la vue web au moment de la requête : ils ne transitent jamais par la file
 * de travaux, où ils seraient stockés en clair.
 */
data class WebDownloadContext(
    val pageUrl: String?,
    val userAgent: String?,
)
