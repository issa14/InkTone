package com.inktone.infrastructure.opds

import com.inktone.domain.service.OpdsCredentialsStore
import com.inktone.domain.service.OpdsDownloadResult
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsFetchResult
import com.inktone.domain.service.OpdsFileResult
import com.inktone.domain.service.OpdsHttpClient
import com.inktone.domain.service.WebDownloadContext
import com.inktone.infrastructure.opds.di.OpdsClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import okio.BufferedSource
import okio.sink
import java.io.File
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

    override suspend fun download(url: String, catalogId: String?): OpdsDownloadResult =
        receive(url, catalogId, webContext = null, OpdsDownloadResult::Failure) { _, source ->
            OpdsDownloadResult.Success(source.readByteArray())
        }

    override suspend fun downloadToFile(
        url: String,
        catalogId: String?,
        target: File,
        webContext: WebDownloadContext?,
    ): OpdsFileResult {
        var complete = false
        try {
            val result = receive(url, catalogId, webContext, OpdsFileResult::Failure) { response, source ->
                target.sink().use { sink ->
                    val chunk = Buffer()
                    while (source.read(chunk, CHUNK_BYTES) != -1L) {
                        currentCoroutineContext().ensureActive()
                        sink.write(chunk, chunk.size)
                    }
                }
                OpdsFileResult.Success(fileNameOf(response), response.header("Content-Type"))
            }
            complete = result is OpdsFileResult.Success
            return result
        } finally {
            if (!complete) target.delete()
        }
    }

    private suspend fun <T> receive(
        url: String,
        catalogId: String?,
        webContext: WebDownloadContext?,
        failure: (OpdsFailureReason, String) -> T,
        onBody: suspend (Response, BufferedSource) -> T,
    ): T = withContext(Dispatchers.IO) {
        try {
            val request = buildRequest(url, catalogId).newBuilder().apply {
                webContext?.pageUrl?.let { header("Referer", it) }
                webContext?.userAgent?.let { header("User-Agent", it) }
            }.build()
            (if (webContext != null) webClient else client.withRequestCookies()).newCall(request).execute().use { response ->
                val source = response.body?.source()
                when {
                    !response.isSuccessful -> {
                        logFailure("Téléchargement", url, "HTTP ${response.code}")
                        failure(failureReasonOf(response.code), "Erreur HTTP ${response.code}")
                    }
                    source == null -> failure(OpdsFailureReason.NETWORK, "Réponse vide")
                    // Page de connexion ou lien expiré : sans ce refus, l'import la
                    // prendrait pour un livre au format texte.
                    isWebPage(response.header("Content-Type"), source) ->
                        failure(OpdsFailureReason.RECEIVED_WEB_PAGE, "Page web reçue à la place du fichier")
                    else -> onBody(response, source)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFailure("Téléchargement", url, e.javaClass.simpleName, e)
            failure(failureReasonOf(e), e.message ?: "Erreur réseau")
        }
    }

    /** Nom donné par le serveur, sinon la fin de l'adresse atteinte après redirections. */
    private fun fileNameOf(response: Response): String? =
        response.header("Content-Disposition")?.let { CONTENT_DISPOSITION_NAME.find(it)?.groupValues?.get(1)?.trim() }
            ?: response.request.url.pathSegments.lastOrNull { it.isNotEmpty() }

    private fun isWebPage(contentType: String?, source: BufferedSource): Boolean {
        if (contentType.orEmpty().contains("html", ignoreCase = true)) return true
        val head = source.peek()
        head.request(SNIFF_BYTES)
        val start = head.buffer.readString(minOf(head.buffer.size, SNIFF_BYTES), Charsets.ISO_8859_1).trimStart().lowercase()
        return start.startsWith("<!doctype html") || start.startsWith("<html")
    }

    private companion object {
        const val SNIFF_BYTES = 256L
        const val CHUNK_BYTES = 64 * 1024L
        val CONTENT_DISPOSITION_NAME = Regex("filename\\*?\\s*=\\s*(?:[\\w-]+'[^']*')?\"?([^\";]+)", RegexOption.IGNORE_CASE)
    }
}
