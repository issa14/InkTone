package com.inktone.infrastructure.tts.edge

import android.util.Log
import com.inktone.infrastructure.tts.edge.di.EdgeTts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Frontière de mot renvoyée par Edge TTS via les trames `Path:audio.metadata`
 * (protocole vérifié sur device — spike Lot 14 Palier 1). `offsetTicks` et
 * `durationTicks` sont en **ticks 100 ns** (époque FILETIME) :
 * `ms = ticks / 10_000`.
 */
data class EdgeWordBoundary(
    val offsetTicks: Long,
    val durationTicks: Long,
    val text: String,
)

/**
 * Résultat brut d'une synthèse Edge TTS : le flux MP3 concaténé et les
 * frontières de mot éventuelles. Classe ordinaire (pas `data class`) car
 * `mp3Bytes` est un `ByteArray` — l'égalité par défaut comparerait des
 * références (même piège documenté pour `AudioSegment`).
 */
class EdgeTtsResult(
    val mp3Bytes: ByteArray,
    val wordBoundaries: List<EdgeWordBoundary>,
)

/**
 * Client WebSocket du service Microsoft Edge TTS (gratuit, cloud, API non
 * officielle — ADR-024). Protocole vérifié sur device réel (spike
 * `EdgeTtsWebSocketSpikeTest`) : connexion `speech.platform.bing.com`, trame
 * `speech.config` puis SSML, chunks binaires MP3, frontières de mot sous
 * `Path:audio.metadata` (pas `Path:wordboundary` — supposition du legacy,
 * infirmée), fin sur `Path:turn.end`.
 *
 * Retry : jusqu'à 3 tentatives de 15 s au plus, dans un budget total de 20 s,
 * sur erreurs **transitoires** uniquement (réseau + timeout). Une coupure
 * instantanée est retentée ; une requête lente garde ses 15 s (à 9 s, des
 * synthèses saines étaient coupées sur appareil). Le budget laisse au repli
 * hors ligne le temps de parler sous `EDGE_SYNTHESIS_TIMEOUT_MS` de
 * l'orchestrateur ; au-delà, la phrase serait sautée au lieu d'être repliée. Les erreurs permanentes
 * (handshake rejeté, 403) remontent immédiatement, sans retry (ADR-024,
 * décision 5), sauf un 403 dû à l'horloge du téléphone : voir [retryAfterClockCorrection].
 * Le décodage MP3 est la responsabilité de [Mp3Decoder], pas de ce client
 * (séparation testable).
 */
@Singleton
class EdgeTtsClient internal constructor(
    private val httpClient: OkHttpClient,
    private val nowSeconds: () -> Long,
    private val versions: () -> EdgeProtocolVersions = { EdgeProtocolVersions() },
) {
    @Inject
    constructor(@EdgeTts httpClient: OkHttpClient, statusStore: EdgeServiceStatusStore) :
        this(httpClient, { System.currentTimeMillis() / 1000 }, { statusStore.protocolVersions })

    /** Hors injection (tests instrumentés) : versions du code, sans état distant. */
    constructor(httpClient: OkHttpClient) : this(httpClient, { System.currentTimeMillis() / 1000 })

    /**
     * Écart entre l'heure du service et celle du téléphone, appris d'un refus 403 :
     * le jeton dépend de l'heure (fenêtre de 5 min), une horloge fausse le rend invalide.
     * Gardé pour tout le processus, comme la référence `edge-tts` (`drm.py`).
     */
    @Volatile
    private var clockSkewSeconds = 0L

    companion object {
        private const val TAG = "EdgeTtsClient"

        /** Token de confiance pour l'API Edge TTS (non officielle, public
         *  dans le projet Python `edge-tts`) — constante technique, pas un
         *  secret (ADR-024, décision 4). */
        const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
        /** Valeurs par défaut ; l'état distant peut les remplacer ([EdgeServiceStatusStore]). */
        const val SEC_MS_GEC_VERSION = "2-143.0.3650.75"
        const val CHROMIUM_VERSION = "143.0.3650.75"
        const val WS_BASE =
            "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1" +
                "?TrustedClientToken=$TRUSTED_CLIENT_TOKEN"

        private const val ATTEMPT_TIMEOUT_MS = 15_000L
        private const val TOTAL_BUDGET_MS = 20_000L
        /** Sous ce reste de budget, une tentative n'aurait pas le temps d'aboutir. */
        private const val MIN_ATTEMPT_MS = 3_000L
        private const val MAX_ATTEMPTS = 3
        private const val RETRY_DELAY_MS = 500L

        /**
         * Voix acceptées (sinon repli sur [DEFAULT_VOICE]). Doit rester alignée
         * sur `availableVoicesFor(TtsEngineId.EDGE_TTS)` (domaine) : une voix
         * proposée par le sélecteur mais absente d'ici serait silencieusement
         * remplacée par la voix par défaut.
         */
        val VOICES = listOf(
            "fr-FR-DeniseNeural",
            "fr-FR-RemyMultilingualNeural",
            "fr-CH-ArianeNeural",
            "fr-BE-CharlineNeural",
            "en-US-AvaNeural",
            "en-US-AndrewNeural",
            "en-GB-SoniaNeural",
            "en-GB-RyanNeural",
            "en-US-AvaMultilingualNeural",
            "en-US-AndrewMultilingualNeural",
            "en-US-EmmaMultilingualNeural",
            "en-AU-WilliamMultilingualNeural",
        )
        const val DEFAULT_VOICE = "fr-FR-DeniseNeural"
        private const val DEFAULT_ENGLISH_VOICE = "en-US-AvaNeural"

        /**
         * Voix France que le point d'accès lit avec une autre -> celle réellement entendue.
         * Couvre un profil restauré d'une sauvegarde antérieure aux migrations 31->32 et 50->51.
         */
        private val LEGACY_VOICE_ALIASES = mapOf(
            "fr-FR-VivienneNeural" to "fr-FR-DeniseNeural",
            "fr-FR-VivienneMultilingualNeural" to "fr-FR-DeniseNeural",
            "fr-FR-EloiseNeural" to "fr-FR-DeniseNeural",
            "fr-FR-YvetteNeural" to "fr-FR-DeniseNeural",
            "fr-FR-HenriNeural" to "fr-FR-RemyMultilingualNeural",
            "fr-FR-YvesNeural" to "fr-FR-RemyMultilingualNeural",
        )

        /**
         * Voix réellement envoyée au service pour [voiceName] (jamais une voix inconnue). Une
         * voix anglaise inconnue retombe sur une voix anglaise : un livre anglais n'est jamais
         * lu par une voix française.
         */
        fun resolveVoice(voiceName: String): String {
            val canonical = LEGACY_VOICE_ALIASES[voiceName] ?: voiceName
            return when {
                canonical in VOICES -> canonical
                canonical.startsWith("en-") -> DEFAULT_ENGLISH_VOICE
                else -> DEFAULT_VOICE
            }
        }

        /** Langue de [voiceName] (« en-GB » pour « en-GB-SoniaNeural »), déclarée dans le SSML. */
        internal fun localeOf(voiceName: String): String = voiceName.split('-').take(2).joinToString("-")

        fun generateMuid(): String {
            val bytes = ByteArray(16)
            for (i in bytes.indices) {
                bytes[i] = ((System.nanoTime() shr (i * 4)) and 0xFF).toByte()
            }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.take(16).joinToString("") { "%02x".format(it) }.uppercase()
        }

        /**
         * SSML avec échappement XML ; vitesse et hauteur relatives dérivées
         * de `speed` et `pitch` (1.0 = valeur normale de la voix).
         */
        fun buildSsml(text: String, voiceName: String, speed: Float, pitch: Float = 1.0f): String {
            val escaped = text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")
            val ratePercent = ((speed - 1.0f) * 100).toInt()
            val rateStr = if (ratePercent >= 0) "+$ratePercent%" else "$ratePercent%"
            val pitchPercent = ((pitch - 1.0f) * 100).roundToInt()
            val pitchStr = if (pitchPercent >= 0) "+$pitchPercent%" else "$pitchPercent%"
            return "<speak version=\"1.0\" xmlns=\"http://www.w3.org/2001/10/synthesis\" " +
                "xmlns:mstts=\"http://www.w3.org/2001/mstts\" xml:lang=\"${localeOf(voiceName)}\">" +
                "<voice name=\"$voiceName\"><prosody rate=\"$rateStr\" pitch=\"$pitchStr\">" +
                "$escaped</prosody></voice></speak>"
        }

        /** Trame `speech.config` — `wordBoundaryEnabled: true` activé (spike prouvé). */
        fun buildConfigBody(wordBoundaryEnabled: Boolean = true): String {
            val wordBoundary = if (wordBoundaryEnabled) "true" else "false"
            return "{\"context\":{\"system\":{\"name\":\"SpeechSDK\",\"version\":\"1.19.0\"," +
                "\"build\":\"20220101\",\"lang\":\"fr-FR\"},\"os\":{\"platform\":\"Android\"," +
                "\"name\":\"Android\"},\"synthesis\":{\"audio\":{\"metadataoptions\":{" +
                "\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"$wordBoundary\"}," +
                "\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}"
        }

        /**
         * Classification par **type** d'exception, jamais par message (legacy), cause
         * comprise : l'échec WebSocket arrive enveloppé dans une `IllegalStateException`,
         * et une coupure DNS passait pour une erreur permanente (phrase sautée au lieu
         * du repli hors ligne).
         */
        fun isNetworkError(e: Throwable): Boolean =
            generateSequence(e) { it.cause }.take(MAX_CAUSE_DEPTH).any {
                it is UnknownHostException ||
                    it is SocketTimeoutException ||
                    it is ConnectException ||
                    it is SocketException
            }

        private const val MAX_CAUSE_DEPTH = 8
    }

    /**
     * Synthétise un texte via Edge TTS avec retry automatique. Renvoie le
     * flux MP3 brut et les frontières de mot (éventuellement vides).
     *
     * @param voiceName une des voix de [VOICES] ; toute autre valeur retombe
     *   sur [DEFAULT_VOICE] (jamais une voix invalide envoyée au serveur).
     */
    suspend fun synthesize(text: String, voiceName: String, speed: Float, pitch: Float = 1.0f): EdgeTtsResult =
        synthesizeAt(WS_BASE, text, voiceName, speed, pitch)

    /** Surcharge interne (base URL configurable) — utilisée par les tests MockWebServer. */
    internal suspend fun synthesizeAt(
        baseUrl: String,
        text: String,
        voiceName: String,
        speed: Float,
        pitch: Float = 1.0f,
    ): EdgeTtsResult = withContext(Dispatchers.IO) {
        val voice = resolveVoice(voiceName)
        val ssml = buildSsml(text, voice, speed.coerceIn(0.5f, 2.0f), pitch.coerceIn(0.5f, 1.5f))

        val deadlineNanos = System.nanoTime() + TOTAL_BUDGET_MS * 1_000_000L
        var lastException: Exception? = null
        var attempt = 0
        var clockRetried = false
        while (attempt < MAX_ATTEMPTS) {
            val remainingMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
            if (attempt > 0 && remainingMs < MIN_ATTEMPT_MS) break
            try {
                return@withContext withTimeout(minOf(ATTEMPT_TIMEOUT_MS, remainingMs)) {
                    synthesizeViaWebSocket(baseUrl, ssml)
                }
            } catch (e: TimeoutCancellationException) {
                // Un serveur muet est une panne réseau, pas une annulation : remontée
                // comme telle, elle déclenche le repli hors ligne au lieu d'un saut de phrase.
                lastException = SocketTimeoutException("Edge TTS : délai dépassé").apply { initCause(e) }
                Log.w(TAG, "Timeout synthèse (tentative ${attempt + 1}/$MAX_ATTEMPTS)")
            } catch (e: CancellationException) {
                throw e // annulation réelle : jamais retryée ni avalée
            } catch (e: Exception) {
                // Hors du compteur des tentatives : une horloge décalée n'est pas une panne réseau.
                if (!clockRetried && retryAfterClockCorrection(e)) {
                    clockRetried = true
                    continue
                }
                if (!isNetworkError(e)) throw e
                lastException = e
                Log.w(TAG, "Tentative ${attempt + 1}/$MAX_ATTEMPTS échouée (transitoire): ${e.message}")
            }
            attempt++
            if (attempt < MAX_ATTEMPTS) {
                delay(RETRY_DELAY_MS)
                Log.w(TAG, "Retry ${attempt + 1}/$MAX_ATTEMPTS (budget restant ${(deadlineNanos - System.nanoTime()) / 1_000_000L} ms)")
            }
        }
        throw lastException ?: IllegalStateException("Échec Edge TTS inattendu")
    }

    /** Jeton `Sec-MS-GEC` v2 (`<16 hex>-<64 hex>`) à l'heure corrigée, voir [EdgeTtsGecToken]. */
    internal fun generateSecMsGec(): String =
        EdgeTtsGecToken.generate(nowSeconds() + clockSkewSeconds, TRUSTED_CLIENT_TOKEN)

    /**
     * Sur un refus 403 portant la date du service, recale l'horloge du jeton et dit s'il
     * vaut la peine de retenter : seulement si le jeton recalé diffère de celui refusé.
     * Sinon le 403 tient à autre chose (jeton changé par Microsoft) et reste permanent.
     */
    private fun retryAfterClockCorrection(e: Exception): Boolean {
        val rejection = e as? EdgeTtsHandshakeException ?: return false
        val serverSeconds = rejection.serverDateSeconds ?: return false
        if (rejection.code != 403) return false
        val before = generateSecMsGec()
        clockSkewSeconds = serverSeconds - nowSeconds()
        val retry = generateSecMsGec() != before
        Log.w(TAG, "403 Edge : horloge décalée de ${clockSkewSeconds} s, nouvel essai : $retry")
        return retry
    }

    private suspend fun synthesizeViaWebSocket(baseUrl: String, ssml: String): EdgeTtsResult {
        val deferred = CompletableDeferred<EdgeTtsResult>()
        val connectId = UUID.randomUUID().toString().replace("-", "")
        val protocol = versions()
        val wsUrl = "$baseUrl&ConnectionId=$connectId" +
            "&Sec-MS-GEC=${generateSecMsGec()}" +
            "&Sec-MS-GEC-Version=${protocol.secMsGecVersion}"

        val request = Request.Builder()
            .url(wsUrl)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) " +
                "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${protocol.chromiumMajor}.0.0.0 " +
                "Safari/537.36 Edg/${protocol.chromiumMajor}.0.0.0")
            .header("Accept-Encoding", "gzip, deflate, br, zstd")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header("Sec-WebSocket-Version", "13")
            .header("X-Speech-API-Audio-Format", "audio-24khz-48kbitrate-mono-mp3")
            .header("Cookie", "muid=${generateMuid()}")
            .build()

        val listener = object : WebSocketListener() {
            private val audioChunks = ByteArrayOutputStream()
            private val boundaries = mutableListOf<EdgeWordBoundary>()

            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WebSocket ouvert (${response.code}) — envoi config + SSML")
                webSocket.send(
                    "X-RequestId:${UUID.randomUUID().toString().replace("-", "")}\r\n" +
                        "Content-Type:application/json; charset=utf-8\r\n" +
                        "Path:speech.config\r\n\r\n" +
                        buildConfigBody(wordBoundaryEnabled = true),
                )
                webSocket.send(
                    "X-RequestId:${UUID.randomUUID().toString().replace("-", "")}\r\n" +
                        "Content-Type:application/ssml+xml\r\n" +
                        "Path:ssml\r\n\r\n" +
                        ssml,
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when {
                    text.contains("Path:audio.metadata") || text.contains("Path:wordboundary") -> {
                        boundaries.addAll(parseWordBoundaries(text))
                    }
                    text.contains("Path:turn.end") -> {
                        Log.d(TAG, "turn.end — ${audioChunks.size()} octets, ${boundaries.size} frontières")
                        webSocket.close(1000, "OK")
                        deferred.complete(EdgeTtsResult(audioChunks.toByteArray(), boundaries.toList()))
                    }
                    text.contains("Path:audio") -> Log.d(TAG, "Path:audio (début flux MP3)")
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                audioChunks.write(bytes.toByteArray())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WebSocket failure: ${t.message} (response=$response)", t)
                deferred.completeExceptionally(
                    if (response != null) {
                        EdgeTtsHandshakeException(
                            code = response.code,
                            serverDateSeconds = response.headers.getDate("Date")?.time?.div(1000),
                            message = "Edge TTS : échec WebSocket — ${t.message}",
                            cause = t,
                        )
                    } else {
                        IllegalStateException("Edge TTS : échec WebSocket — ${t.message}", t)
                    },
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WebSocket fermé (code=$code, reason=$reason)")
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(
                        IllegalStateException("Edge TTS : WebSocket fermé inopinément (code=$code)"),
                    )
                }
            }
        }

        val webSocket = httpClient.newWebSocket(request, listener)
        return try {
            deferred.await()
        } finally {
            if (!deferred.isCompleted) {
                webSocket.close(1000, "Cancelled")
            }
        }
    }

    /** Extrait et parse le corps JSON d'une trame `Path:audio.metadata`. */
    private fun parseWordBoundaries(frame: String): List<EdgeWordBoundary> {
        return try {
            val jsonStart = frame.indexOf('{')
            if (jsonStart < 0) return emptyList()
            val root = JSONObject(frame.substring(jsonStart))
            val metadata = root.optJSONArray("Metadata") ?: return emptyList()
            (0 until metadata.length()).mapNotNull { i ->
                val item = metadata.optJSONObject(i) ?: return@mapNotNull null
                if (item.optString("Type") != "WordBoundary") return@mapNotNull null
                val data = item.optJSONObject("Data") ?: return@mapNotNull null
                val offset = data.optLong("Offset", -1L)
                val duration = data.optLong("Duration", -1L)
                val word = data.optJSONObject("text")?.optString("Text").orEmpty()
                if (offset < 0 || duration < 0 || word.isEmpty()) return@mapNotNull null
                EdgeWordBoundary(offsetTicks = offset, durationTicks = duration, text = word)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Échec parsing word boundary : ${e.message}")
            emptyList()
        }
    }
}

/**
 * Handshake refusé par le service ([code] HTTP), avec la date qu'il a annoncée
 * (secondes Unix) si l'en-tête `Date` était lisible.
 */
internal class EdgeTtsHandshakeException(
    val code: Int,
    val serverDateSeconds: Long?,
    message: String,
    cause: Throwable,
) : IllegalStateException(message, cause)
