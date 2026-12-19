package com.inktone.infrastructure.tts.edge

import android.content.Context
import android.util.Log
import com.inktone.domain.service.EdgeServiceStatus
import com.inktone.domain.service.EdgeServiceStatusSource
import com.inktone.infrastructure.tts.edge.di.EdgeTts
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Versions du protocole Edge envoyées au service ; surchargeables à distance. */
data class EdgeProtocolVersions(
    val secMsGecVersion: String = EdgeTtsClient.SEC_MS_GEC_VERSION,
    val chromiumVersion: String = EdgeTtsClient.CHROMIUM_VERSION,
) {
    val chromiumMajor: String get() = chromiumVersion.substringBefore('.')
}

/** Contenu du fichier d'état publié (gist public, ADR-024). */
@Serializable
internal data class EdgeRemoteDocument(val schema: Int = 1, val edge: EdgeRemoteSection = EdgeRemoteSection())

@Serializable
internal data class EdgeRemoteSection(
    val enabled: Boolean = true,
    val message: String? = null,
    val secMsGecVersion: String? = null,
    val chromiumVersion: String? = null,
)

/** État distant validé : ce que l'app accepte d'appliquer. */
internal data class EdgeRemoteState(
    val status: EdgeServiceStatus = EdgeServiceStatus.AVAILABLE,
    val versions: EdgeProtocolVersions = EdgeProtocolVersions(),
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private val SEC_MS_GEC_VERSION = Regex("""^2-\d+(\.\d+){3}$""")
        private val CHROMIUM_VERSION = Regex("""^\d+(\.\d+){3}$""")
        private const val MAX_MESSAGE_LENGTH = 200

        /**
         * `null` si le document est illisible ou d'un schéma inconnu. Une version qui ne
         * respecte pas son motif est ignorée (valeur du code), jamais transmise.
         */
        fun parse(text: String): EdgeRemoteState? {
            val document = runCatching { json.decodeFromString<EdgeRemoteDocument>(text) }.getOrNull()
                ?: return null
            if (document.schema != 1) return null
            val edge = document.edge
            val defaults = EdgeProtocolVersions()
            return EdgeRemoteState(
                status = EdgeServiceStatus(
                    enabled = edge.enabled,
                    message = edge.message?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_MESSAGE_LENGTH),
                ),
                versions = EdgeProtocolVersions(
                    secMsGecVersion = edge.secMsGecVersion?.takeIf { SEC_MS_GEC_VERSION.matches(it) }
                        ?: defaults.secMsGecVersion,
                    chromiumVersion = edge.chromiumVersion?.takeIf { CHROMIUM_VERSION.matches(it) }
                        ?: defaults.chromiumVersion,
                ),
            )
        }
    }
}

/**
 * Lit l'état du service Edge publié à distance, le garde en cache disque, et ne le
 * relit qu'au plus une fois par jour (ADR-024). N'est sollicité que lorsque la voix
 * choisie est Edge : aucun accès réseau pour un lecteur qui reste hors ligne.
 * Tout échec (réseau, 404, document illisible) garde l'état précédent, ou à défaut
 * les valeurs du code : l'état distant ne peut jamais empêcher Edge par accident.
 */
@Singleton
class EdgeServiceStatusStore internal constructor(
    private val httpClient: OkHttpClient,
    private val url: String,
    private val cacheFile: File,
    private val nowMillis: () -> Long,
) : EdgeServiceStatusSource {

    @Inject
    constructor(
        @EdgeTts httpClient: OkHttpClient,
        @ApplicationContext context: Context,
    ) : this(
        httpClient.newBuilder().callTimeout(FETCH_TIMEOUT_SECONDS, TimeUnit.SECONDS).build(),
        STATUS_URL,
        File(context.filesDir, CACHE_FILE_NAME),
        System::currentTimeMillis,
    )

    private val mutex = Mutex()

    @Volatile
    private var state: EdgeRemoteState? = null

    /** Instant du dernier essai de lecture distante, réussi ou non (0 = jamais). */
    private var lastAttemptMillis = 0L

    /** Versions à envoyer au service : dernier état connu, sans accès disque ni réseau. */
    val protocolVersions: EdgeProtocolVersions
        get() = state?.versions ?: EdgeProtocolVersions()

    override suspend fun current(): EdgeServiceStatus = mutex.withLock {
        withContext(Dispatchers.IO) {
            val known = state ?: loadCache()
            state = known
            if (isStale()) {
                lastAttemptMillis = nowMillis()
                fetch()?.let { (text, fetched) ->
                    state = fetched
                    runCatching {
                        cacheFile.writeText(text)
                        cacheFile.setLastModified(lastAttemptMillis)
                    }
                }
            }
            (state ?: known).status
        }
    }

    private fun isStale(): Boolean {
        val lastSuccess = if (cacheFile.exists()) cacheFile.lastModified() else 0L
        val last = maxOf(lastSuccess, lastAttemptMillis)
        return nowMillis() - last >= REFRESH_INTERVAL_MILLIS
    }

    private fun loadCache(): EdgeRemoteState =
        runCatching { cacheFile.takeIf { it.exists() }?.readText() }.getOrNull()
            ?.let { EdgeRemoteState.parse(it) }
            ?: EdgeRemoteState()

    private fun fetch(): Pair<String, EdgeRemoteState>? = try {
        httpClient.newCall(Request.Builder().url(url).build()).execute().use { response ->
            val text = response.body?.string()
            val parsed = text?.takeIf { response.isSuccessful }?.let { EdgeRemoteState.parse(it) }
            if (parsed == null) Log.w(TAG, "État Edge distant ignoré (HTTP ${response.code})")
            parsed?.let { text to it }
        }
    } catch (e: Exception) {
        Log.w(TAG, "État Edge distant injoignable : ${e.message}")
        null
    }

    companion object {
        private const val TAG = "EdgeServiceStatus"
        const val STATUS_URL =
            "https://gist.githubusercontent.com/issa14/2e3115db1f05b83d0e38a0bff081983f/raw/edge-status.json"
        private const val CACHE_FILE_NAME = "edge-status.json"
        private const val FETCH_TIMEOUT_SECONDS = 3L
        internal const val REFRESH_INTERVAL_MILLIS = 24L * 60 * 60 * 1000
    }
}
