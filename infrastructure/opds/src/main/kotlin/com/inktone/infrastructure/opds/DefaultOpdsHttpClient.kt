package com.inktone.infrastructure.opds

import com.inktone.domain.service.OpdsCredentialsStore
import com.inktone.domain.service.OpdsDownloadResult
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsFetchResult
import com.inktone.domain.service.OpdsHttpClient
import com.inktone.domain.service.WebDownloadContext
import com.inktone.infrastructure.opds.di.OpdsClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Client HTTP OPDS (Lot 13, tâche 13.2.3) — OkHttp brut, même sobriété
 * que le client sync du Lot 11 (pas de Retrofit/TikXml). L'en-tête
 * `Authorization: Basic` est posé **requête par requête**, résolu via
 * [OpdsCredentialsStore] par `catalogId` — jamais un intercepteur global
 * (écart délibéré §2 : OPDS multiplie les hôtes, un intercepteur non
 * borné par hôte risquerait de fuir des identifiants vers le mauvais
 * serveur).
 */
@Singleton
class DefaultOpdsHttpClient @Inject constructor(
    @OpdsClient private val client: OkHttpClient,
    private val credentialsStore: OpdsCredentialsStore,
    private val webCookies: WebCookieSource,
) : OpdsHttpClient {

    /**
     * Client d'un téléchargement venu d'une page web : les cookies de la vue web y
     * passent par un `CookieJar`, consulté pour chaque adresse — un en-tête `Cookie`
     * posé à la main suivrait une redirection vers un autre hôte.
     */
    private val webClient: OkHttpClient by lazy {
        client.newBuilder().cookieJar(
            object : CookieJar {
                override fun loadForRequest(url: HttpUrl): List<Cookie> =
                    webCookies.cookieHeaderFor(url.toString()).orEmpty()
                        .split(';')
                        .mapNotNull { Cookie.parse(url, it.trim()) }

                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
            },
        ).build()
    }

    override suspend fun fetch(url: String, catalogId: String?): OpdsFetchResult = withContext(Dispatchers.IO) {
        try {
            val request = buildRequest(url, catalogId)
            client.withRequestCookies().newCall(request).execute().use { response ->
                when {
                    // Page anti-robot : même motif qu'un refus, quel que soit son code.
                    isBotChallenge(response) -> {
                        logFailure("Flux", url, "vérification anti-robot (HTTP ${response.code})")
                        OpdsFetchResult.Failure(OpdsFailureReason.BLOCKED, "Vérification anti-robot")
                    }
                    !response.isSuccessful -> {
                        logFailure("Flux", url, "HTTP ${response.code}")
                        OpdsFetchResult.Failure(failureReasonOf(response.code), "Erreur HTTP ${response.code}")
                    }
                    else -> {
                        val body = response.body?.string()
                            ?: return@use OpdsFetchResult.Failure(OpdsFailureReason.NETWORK, "Réponse vide")
                        OpdsFetchResult.Success(body = body, finalUrl = response.request.url.toString())
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Une URL invalide (ex. hôte avec un espace) lève
            // IllegalArgumentException — jamais un crash, un échec typé.
            logFailure("Flux", url, e.javaClass.simpleName, e)
            OpdsFetchResult.Failure(failureReasonOf(e), e.message ?: "Erreur réseau")
        }
    }

    private fun buildRequest(url: String, catalogId: String?): Request {
        val builder = Request.Builder().url(url).get()
        if (catalogId != null) {
            val credentials = credentialsStore.getCredentials(catalogId)
            if (credentials != null) {
                // `Credentials.basic` (OkHttp, pur Java) — pas d'`android.util.Base64`
                // qui rendrait ce client intestable en JVM sans Robolectric.
                builder.header("Authorization", Credentials.basic(credentials.username, credentials.password))
            }
        }
        return builder.build()
    }

    override suspend fun download(
        url: String,
        catalogId: String?,
        webContext: WebDownloadContext?,
    ): OpdsDownloadResult = withContext(Dispatchers.IO) {
        try {
            val request = buildRequest(url, catalogId).newBuilder().apply {
                webContext?.pageUrl?.let { header("Referer", it) }
                webContext?.userAgent?.let { header("User-Agent", it) }
            }.build()
            (if (webContext != null) webClient else client.withRequestCookies()).newCall(request).execute().use { response ->
                when {
                    !response.isSuccessful -> {
                        logFailure("Téléchargement", url, "HTTP ${response.code}")
                        OpdsDownloadResult.Failure(failureReasonOf(response.code), "Erreur HTTP ${response.code}")
                    }
                    else -> {
                        val bytes = response.body?.bytes()
                            ?: return@use OpdsDownloadResult.Failure(OpdsFailureReason.NETWORK, "Réponse vide")
                        // Page de connexion ou lien expiré : sans ce refus, l'import la
                        // prendrait pour un livre au format texte.
                        if (isWebPage(response.header("Content-Type"), bytes)) {
                            return@use OpdsDownloadResult.Failure(
                                OpdsFailureReason.RECEIVED_WEB_PAGE, "Page web reçue à la place du fichier",
                            )
                        }
                        OpdsDownloadResult.Success(bytes)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFailure("Téléchargement", url, e.javaClass.simpleName, e)
            OpdsDownloadResult.Failure(failureReasonOf(e), e.message ?: "Erreur réseau")
        }
    }

    private fun isWebPage(contentType: String?, bytes: ByteArray): Boolean {
        if (contentType.orEmpty().contains("html", ignoreCase = true)) return true
        val start = String(bytes, 0, minOf(bytes.size, SNIFF_BYTES), Charsets.ISO_8859_1).trimStart().lowercase()
        return start.startsWith("<!doctype html") || start.startsWith("<html")
    }

    private companion object {
        const val SNIFF_BYTES = 256
    }
}
