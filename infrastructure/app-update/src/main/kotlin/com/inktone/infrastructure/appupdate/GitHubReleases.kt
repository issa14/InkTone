package com.inktone.infrastructure.appupdate

import com.inktone.domain.service.AppRelease
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
    val name: String,
    val size: Long,
    @SerialName("browser_download_url") val url: String,
    val digest: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }
private val VERSION_TAG = Regex("""v(\d+)\.(\d+)\.(\d+)""")
private const val APK_SUFFIX = "-arm64-v8a.apk"

/**
 * La version la plus haute publiée au-delà de [installedVersion], ou `null`. Le dépôt
 * publie aussi des voix (`voix-fr-siwis-1`) : seules les étiquettes `vX.Y.Z` qui
 * portent un APK comptent, d'où la liste entière plutôt que `releases/latest`.
 */
internal fun newerRelease(releasesJson: String, installedVersion: String): AppRelease? {
    val installed = versionParts("v$installedVersion") ?: return null
    return json.decodeFromString<List<GitHubRelease>>(releasesJson)
        .filterNot { it.draft || it.prerelease }
        .mapNotNull { release ->
            val version = versionParts(release.tag) ?: return@mapNotNull null
            val apk = release.assets.firstOrNull { it.name.endsWith(APK_SUFFIX) && it.size > 0 }
                ?: return@mapNotNull null
            version to AppRelease(
                versionName = release.tag.removePrefix("v"),
                notes = release.body.orEmpty(),
                apkUrl = apk.url,
                sizeBytes = apk.size,
                sha256 = apk.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:"),
            )
        }
        .filter { (version, _) -> compareVersions(version, installed) > 0 }
        .maxWithOrNull { a, b -> compareVersions(a.first, b.first) }
        ?.second
}

/** Le suffixe d'une variante (`1.1.2-debug`) ne change pas la version. */
private fun versionParts(tag: String): List<Int>? =
    VERSION_TAG.matchEntire(tag.substringBefore('-'))?.groupValues?.drop(1)?.map { it.toInt() }

private fun compareVersions(a: List<Int>, b: List<Int>): Int =
    a.zip(b).map { (x, y) -> x.compareTo(y) }.firstOrNull { it != 0 } ?: 0
