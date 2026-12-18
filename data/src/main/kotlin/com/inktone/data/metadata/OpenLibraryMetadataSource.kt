package com.inktone.data.metadata

import com.inktone.domain.model.MetadataQuery
import com.inktone.domain.model.OnlineMetadata
import com.inktone.domain.model.OnlineMetadataLookup
import com.inktone.domain.service.OnlineMetadataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.text.Normalizer
import javax.inject.Inject

/**
 * Fiches d'Open Library : recherche par titre et auteur, puis l'œuvre retenue pour son résumé
 * et ses sujets. L'éditeur n'est pas repris : Open Library mêle ceux de toutes les éditions.
 */
class OpenLibraryMetadataSource @Inject constructor(
    @MetadataClient private val client: OkHttpClient,
) : OnlineMetadataSource {

    private var baseUrl: HttpUrl = BASE_URL.toHttpUrl()

    internal constructor(client: OkHttpClient, baseUrl: HttpUrl) : this(client) {
        this.baseUrl = baseUrl
    }

    override suspend fun find(query: MetadataQuery): OnlineMetadataLookup = withContext(Dispatchers.IO) {
        try {
            val searchUrl = baseUrl.newBuilder()
                .addPathSegment("search.json")
                .addQueryParameter("title", query.title)
                .apply { query.author?.let { addQueryParameter("author", it) } }
                .addQueryParameter("limit", "10")
                .addQueryParameter("fields", "key,title,author_name,cover_i")
                .build()
            val match = bestMatch(get(searchUrl) ?: return@withContext OnlineMetadataLookup.Unreachable, query)
                ?: return@withContext OnlineMetadataLookup.NotFound
            val workUrl = baseUrl.newBuilder().addPathSegments("${match.workKey.trimStart('/')}.json").build()
            val work = get(workUrl)?.let(::parseWork)
            OnlineMetadataLookup.Found(
                OnlineMetadata(
                    title = match.title,
                    authors = match.authors,
                    description = work?.description,
                    subjects = work?.subjects.orEmpty(),
                    coverUrl = (work?.coverId ?: match.coverId)?.let { "$COVERS_URL$it-L.jpg" },
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            OnlineMetadataLookup.Unreachable
        }
    }

    /** Corps de la réponse ; `null` si le service répond en erreur. */
    private fun get(url: HttpUrl): String? =
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }

    private companion object {
        const val BASE_URL = "https://openlibrary.org/"
        const val COVERS_URL = "https://covers.openlibrary.org/b/id/"
    }
}

internal data class SearchMatch(val workKey: String, val title: String, val authors: List<String>, val coverId: Int?)

internal data class WorkDetails(val description: String?, val subjects: List<String>, val coverId: Int?)

private val json = Json { ignoreUnknownKeys = true }

/**
 * Première œuvre dont le titre est celui du livre (au sous-titre près) et dont un auteur porte
 * son nom de famille ; une œuvre illustrée passe devant. Rien plutôt qu'un autre livre.
 */
internal fun bestMatch(searchJson: String, query: MetadataQuery): SearchMatch? {
    val docs = json.parseToJsonElement(searchJson).jsonObject["docs"]?.jsonArray ?: return null
    val title = query.title.normalizedForMatch()
    val surname = query.author?.normalizedForMatch()?.split(' ')?.lastOrNull()
    val matches = docs.mapNotNull { doc ->
        val obj = doc as? JsonObject ?: return@mapNotNull null
        val key = obj.string("key") ?: return@mapNotNull null
        val docTitle = obj.string("title") ?: return@mapNotNull null
        val authors = obj.strings("author_name")
        val normalized = docTitle.normalizedForMatch()
        val sameTitle = normalized == title || normalized.startsWith("$title ") || title.startsWith("$normalized ")
        val sameAuthor = surname == null || authors.any { surname in it.normalizedForMatch().split(' ') }
        if (sameTitle && sameAuthor) SearchMatch(key, docTitle, authors, obj.coverId("cover_i")) else null
    }
    return matches.firstOrNull { it.coverId != null } ?: matches.firstOrNull()
}

internal fun parseWork(workJson: String): WorkDetails {
    val obj = json.parseToJsonElement(workJson).jsonObject
    val description = when (val raw = obj["description"]) {
        is JsonPrimitive -> raw.content
        is JsonObject -> raw.string("value")
        else -> null
    }?.let(::cleanDescription)?.takeIf { it.isNotBlank() }
    val subjects = obj.strings("subjects")
        .filter { ':' !in it }
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(MAX_SUBJECTS)
    val coverId = (obj["covers"] as? JsonArray)?.firstNotNullOfOrNull { (it as? JsonPrimitive)?.intOrNull?.takeIf { id -> id > 0 } }
    return WorkDetails(description, subjects, coverId)
}

private const val MAX_SUBJECTS = 20

private val SOURCE_LINK = Regex("""\(\[[^\]]*]\[\d+]\)""")
private val LINK_REFERENCE = Regex("""^\s*\[\d+]:\s*\S+.*$""", RegexOption.MULTILINE)
private val EMPHASIS = Regex("""\*{1,2}([^*\n]+)\*{1,2}""")

/** Résumé sans le balisage Markdown d'Open Library ni ses renvois de fin (« Also contained in », liens sources). */
internal fun cleanDescription(raw: String): String = raw
    .substringBefore("----------")
    .replace(SOURCE_LINK, "")
    .replace(LINK_REFERENCE, "")
    .replace(EMPHASIS, "$1")
    .replace("\r\n", "\n")
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()

private fun String.normalizedForMatch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.strings(name: String): List<String> =
    (this[name] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }.orEmpty()

private fun JsonObject.coverId(name: String): Int? = (this[name] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }

