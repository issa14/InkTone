package com.inktone.domain.service

import java.io.File

/**
 * Résultat d'une requête HTTP OPDS (Lot 13, tâche 13.2.3). [Success]
 * porte le corps brut et l'URL finale (après d'éventuelles redirections),
 * utile à la résolution des hrefs relatifs.
 */
sealed interface OpdsFetchResult {
    data class Success(val body: String, val finalUrl: String) : OpdsFetchResult
    data class Failure(val reason: OpdsFailureReason, val message: String) : OpdsFetchResult
}

/** Résultat d'un téléchargement gardé en mémoire (couverture). */
sealed interface OpdsDownloadResult {
    data class Success(val bytes: ByteArray) : OpdsDownloadResult
    data class Failure(val reason: OpdsFailureReason, val message: String) : OpdsDownloadResult
}

/** Résultat d'un téléchargement écrit dans un fichier, avec le nom et le type annoncés par le serveur. */
sealed interface OpdsFileResult {
    data class Success(val fileName: String?, val mimeType: String?) : OpdsFileResult
    data class Failure(val reason: OpdsFailureReason, val message: String) : OpdsFileResult
}

/**
 * Client HTTP OPDS (Lot 13, ADR-023) — abstraction du domaine sur
 * OkHttp, pour que `feature:opds` ne dépende jamais du réseau
 * (Blueprint §12.4). L'implémentation (`infrastructure:opds`) résout les
 * identifiants Basic Auth par `catalogId` et pose l'en-tête
 * `Authorization` requête par requête — jamais un intercepteur global
 * (écart délibéré §2 du plan).
 */
interface OpdsHttpClient {
    suspend fun fetch(url: String, catalogId: String?): OpdsFetchResult

    /** Télécharge une couverture — même résolution d'auth par `catalogId`. */
    suspend fun download(url: String, catalogId: String?): OpdsDownloadResult

    /**
     * Télécharge un livre dans [target], sans le tenir en mémoire : une BD ou un PDF pèse des
     * centaines de mégaoctets. En cas d'échec ou d'annulation, [target] est supprimé.
     * [webContext] : téléchargement venu d'une page de site web, fait avec le contexte
     * de cette page. Une page HTML reçue à la place d'un fichier est un échec
     * [OpdsFailureReason.RECEIVED_WEB_PAGE], jamais un livre à importer.
     */
    suspend fun downloadToFile(url: String, catalogId: String?, target: File, webContext: WebDownloadContext? = null): OpdsFileResult
}
