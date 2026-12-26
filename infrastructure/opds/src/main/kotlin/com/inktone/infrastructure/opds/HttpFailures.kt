package com.inktone.infrastructure.opds

import android.util.Log
import com.inktone.domain.service.OpdsFailureReason
import okhttp3.Response
import java.net.ProtocolException

/**
 * Motif d'une réponse HTTP en erreur. Un refus du serveur n'est jamais présenté comme
 * une panne de connexion : le message inviterait à vérifier un réseau qui fonctionne.
 */
internal fun failureReasonOf(code: Int): OpdsFailureReason = when (code) {
    401 -> OpdsFailureReason.UNAUTHORIZED
    404, 410 -> OpdsFailureReason.NOT_FOUND
    403, 429 -> OpdsFailureReason.BLOCKED
    else -> OpdsFailureReason.SERVER_ERROR
}

/**
 * Motif d'une exception de requête : une adresse mal formée ou une boucle de redirections
 * (ProtocolException) ne sont pas des pannes réseau. Une réponse coupée en route, que la même
 * exception signale, en est une.
 */
internal fun failureReasonOf(error: Exception): OpdsFailureReason = when (error) {
    is IllegalArgumentException -> OpdsFailureReason.INVALID_ADDRESS
    is ProtocolException ->
        if (error.message == "unexpected end of stream") OpdsFailureReason.NETWORK else OpdsFailureReason.SERVER_ERROR
    else -> OpdsFailureReason.NETWORK
}

/**
 * Page de vérification anti-robot (Cloudflare, DDoS-Guard…) : seul un navigateur la franchit,
 * en exécutant son script. Repérée par l'en-tête dédié ou par les marqueurs de la page.
 */
internal fun isBotChallenge(response: Response): Boolean {
    if (response.code !in BotChallengeCodes) return false
    if (response.header("cf-mitigated").equals("challenge", ignoreCase = true)) return true
    val head = runCatching { response.peekBody(CHALLENGE_INSPECTED_BYTES).string() }.getOrDefault("").lowercase()
    return ChallengeMarkers.any { it in head }
}

/** Cause technique d'un échec, journalisée : le message affiché, lui, ne dit que le motif. */
internal fun logFailure(operation: String, url: String, cause: String, error: Throwable? = null) {
    Log.w(TAG, "$operation en échec ($url) : $cause", error)
}

private const val TAG = "OpdsHttp"
private const val CHALLENGE_INSPECTED_BYTES = 64L * 1024
private val BotChallengeCodes = setOf(403, 429, 503)
private val ChallengeMarkers = listOf("challenge-platform", "cf-chl", "just a moment", "ddos-guard", "captcha")
