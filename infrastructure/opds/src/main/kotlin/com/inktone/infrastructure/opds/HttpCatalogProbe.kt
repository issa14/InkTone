package com.inktone.infrastructure.opds

import com.inktone.domain.service.CatalogDiscovery
import com.inktone.domain.service.CatalogProbe
import com.inktone.domain.service.OpdsCredentials
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.infrastructure.opds.di.OpdsClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sonde une adresse de catalogue (plan Catalogues web, tâche 1.3) : flux OPDS
 * (Atom ou JSON), page HTML annonçant un flux par `<link … opds-catalog>`, ou site
 * web. N'en lit que le début, l'adresse pouvant pointer un gros fichier.
 */
@Singleton
class HttpCatalogProbe @Inject constructor(
    @OpdsClient private val client: OkHttpClient,
) : CatalogProbe {

    override suspend fun probe(url: String, credentials: OpdsCredentials?): CatalogDiscovery = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).get()
                .header("Accept", ACCEPT)
                .apply { credentials?.let { header("Authorization", Credentials.basic(it.username, it.password)) } }
                .build()
            client.newCall(request).execute().use { response ->
                val finalUrl = response.request.url.toString()
                when {
                    response.code == 401 -> CatalogDiscovery.Failure(OpdsFailureReason.UNAUTHORIZED, "Authentification requise")
                    // Refus du client HTTP (protection anti-robot) : seule la vue web,
                    // où l'utilisateur agit lui-même, peut ouvrir ce site.
                    response.code == 403 -> CatalogDiscovery.WebSite(finalUrl)
                    response.code == 404 -> CatalogDiscovery.Failure(OpdsFailureReason.NOT_FOUND, "Adresse introuvable")
                    !response.isSuccessful -> CatalogDiscovery.Failure(OpdsFailureReason.NETWORK, "Erreur HTTP ${response.code}")
                    else -> classify(
                        contentType = response.header("Content-Type").orEmpty().lowercase(),
                        head = response.peekBody(MAX_INSPECTED_BYTES).string(),
                        finalUrl = finalUrl,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Adresse invalide (IllegalArgumentException) ou réseau : un échec typé, jamais un crash.
            CatalogDiscovery.Failure(OpdsFailureReason.NETWORK, e.message ?: "Erreur réseau")
        }
    }

    private fun classify(contentType: String, head: String, finalUrl: String): CatalogDiscovery {
        val start = head.trimStart().take(SNIFF_CHARS).lowercase()
        val isOpdsJson = "opds+json" in contentType ||
            ("json" in contentType && ("\"publications\"" in head || "\"navigation\"" in head))
        val isAtom = "atom+xml" in contentType ||
            (("xml" in contentType || start.startsWith("<?xml")) && "<feed" in start && "<html" !in start)
        if (isOpdsJson || isAtom) return CatalogDiscovery.Opds(finalUrl, foundInPage = false)

        if ("html" in contentType || "<html" in start || "<!doctype html" in start) {
            announcedFeed(head, finalUrl)?.let { return CatalogDiscovery.Opds(it, foundInPage = true) }
        }
        return CatalogDiscovery.WebSite(finalUrl)
    }

    /** Flux annoncé par la page : Atom d'abord, seul format que l'app parcourt aujourd'hui (ADR-023). */
    private fun announcedFeed(html: String, baseUrl: String): String? {
        val links = Jsoup.parse(html, baseUrl).select("link[href][type]")
        val atom = links.firstOrNull { "opds-catalog" in it.attr("type").lowercase() }
        val json = links.firstOrNull { "application/opds+json" in it.attr("type").lowercase() }
        return (atom ?: json)?.absUrl("href")?.takeIf { it.isNotBlank() }
    }

    private companion object {
        const val ACCEPT = "application/atom+xml;profile=opds-catalog, application/opds+json, " +
            "application/atom+xml;q=0.9, text/html;q=0.8, */*;q=0.5"
        const val MAX_INSPECTED_BYTES = 512L * 1024
        const val SNIFF_CHARS = 512
    }
}
