package com.inktone.data.dictionary

import android.content.Context
import com.inktone.data.metadata.MetadataClient
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.service.DictionaryDownload
import com.inktone.domain.service.OnlineDictionaryCatalog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.MissingResourceException
import javax.inject.Inject

/**
 * Dictionnaires libres au format StarDict : définitions de reader.dict, tirées du Wiktionnaire et
 * recopiées dans les publications d'InkTone, et traductions du projet FreeDict.
 */
class FreeDictionaryCatalog internal constructor(
    private val client: OkHttpClient,
    private val cacheDir: File,
    private val catalogUrl: String,
) : OnlineDictionaryCatalog {

    @Inject
    constructor(@MetadataClient client: OkHttpClient, @ApplicationContext context: Context) : this(client, context.cacheDir, CATALOG_URL)

    override fun definitions(): List<OnlineDictionary> = DEFINITIONS

    override suspend fun list(): List<OnlineDictionary>? = withContext(Dispatchers.IO) {
        try {
            // Un portail Wi-Fi répond une page web à la place du catalogue : illisible, ou vide une fois lue.
            client.newCall(Request.Builder().url(catalogUrl).build()).execute().use { response ->
                if (response.isSuccessful) response.body?.string()?.let(::parseFreeDictCatalog)?.takeIf { it.isNotEmpty() } else null
            }
        } catch (e: IOException) {
            null
        } catch (e: SerializationException) {
            null
        }
    }

    override suspend fun download(dictionary: OnlineDictionary, onProgress: (Float) -> Unit): DictionaryDownload =
        withContext(Dispatchers.IO) {
            val file = File(cacheDir, "$FILE_PREFIX${System.nanoTime()}")
            // Restes d'un téléchargement interrompu par la mort du processus.
            cacheDir.listFiles { other -> other.name.startsWith(FILE_PREFIX) }?.forEach { it.delete() }
            var isReady = false
            try {
                val digest = MessageDigest.getInstance("SHA-512")
                client.newCall(Request.Builder().url(dictionary.url).build()).execute().use { response ->
                    val body = response.body
                    if (!response.isSuccessful || body == null) return@withContext DictionaryDownload.Unreachable
                    val input = body.byteStream()
                    file.outputStream().use { output ->
                        val buffer = ByteArray(1 shl 16)
                        var received = 0L
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            received += count
                            if (received > dictionary.sizeBytes) return@withContext DictionaryDownload.Corrupt
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            onProgress(received.toFloat() / dictionary.sizeBytes)
                        }
                    }
                }
                val checksum = digest.digest().joinToString("") { "%02x".format(it) }
                if (!checksum.equals(dictionary.checksum, ignoreCase = true)) return@withContext DictionaryDownload.Corrupt
                isReady = true
                DictionaryDownload.Ready(file.toURI().toString())
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                DictionaryDownload.Unreachable
            } finally {
                if (!isReady) file.delete()
            }
        }

    override suspend fun discard(localUri: String) = withContext(Dispatchers.IO) {
        File(java.net.URI(localUri)).delete()
        Unit
    }

    private companion object {
        const val CATALOG_URL = "https://freedict.org/freedict-database.json"
        const val FILE_PREFIX = "dictionary-"

        // La copie ne change pas : l'édition d'origine est remplacée plusieurs fois par mois, sans empreinte.
        val DEFINITIONS = listOf(
            OnlineDictionary(
                id = "reader.dict-fr",
                sourceLanguage = "fr",
                targetLanguage = "fr",
                wordCount = 521_025,
                sizeBytes = 32_974_157,
                url = "https://github.com/issa14/InkTone/releases/download/dico-fr-1/reader.dict-fr-fr.zip",
                checksum = "ab549bd5aa827aa00ce4941a4ba07a90f75257b9072da9175ead98d2a47605d373b51015506f39b77d927f51de172bf24dcec87156c3c1db6d2b4090de1c836f",
            ),
            OnlineDictionary(
                id = "reader.dict-en",
                sourceLanguage = "en",
                targetLanguage = "en",
                wordCount = 855_075,
                sizeBytes = 52_575_043,
                url = "https://github.com/issa14/InkTone/releases/download/dico-en-1/reader.dict-en-en.zip",
                checksum = "a6ec8b88744aa35882929f9facaf76ba8806e29d80470216e919a7970af97488b273774974e5ff12fbd48b63b2e271905db2e3cd0f4da31dda938406fbbab164",
            ),
        )
    }
}

/** En dessous, un dictionnaire laisse presque chaque mot sans réponse. */
private const val MIN_WORDS = 1_000

private val twoLetterCodes: Map<String, String> by lazy {
    Locale.getISOLanguages().mapNotNull { code ->
        try {
            Locale(code).isO3Language to code
        } catch (e: MissingResourceException) {
            null
        }
    }.toMap()
}

/** Une entrée illisible est passée ; une réponse qui n'est pas du JSON lève [SerializationException]. */
internal fun parseFreeDictCatalog(json: String): List<OnlineDictionary> {
    val entries = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
    return entries.mapNotNull { entry ->
        val fields = entry as? JsonObject ?: return@mapNotNull null
        val id = fields.text("name") ?: return@mapNotNull null
        val languages = id.split('-').takeIf { it.size == 2 } ?: return@mapNotNull null
        val release = (fields["releases"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.text("platform") == "stardict" }
            ?: return@mapNotNull null
        val wordCount = fields.text("headwords")?.toIntOrNull()?.takeIf { it >= MIN_WORDS } ?: return@mapNotNull null
        runCatching {
            OnlineDictionary(
                id = id,
                sourceLanguage = twoLetterCodes[languages[0]] ?: languages[0],
                targetLanguage = twoLetterCodes[languages[1]] ?: languages[1],
                wordCount = wordCount,
                sizeBytes = release.text("size")!!.toLong(),
                url = release.text("URL")!!,
                checksum = release.text("checksum")!!,
            )
        }.getOrNull()
    }
}

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.content
