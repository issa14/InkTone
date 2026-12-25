package com.inktone.infrastructure.appupdate

import com.inktone.domain.service.AppUpdateFailure
import com.inktone.domain.service.AppUpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.TimeUnit

class GitHubAppUpdaterTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer().apply { start() }
    private val scope = CoroutineScope(Dispatchers.IO)
    private val installed = mutableListOf<String>()

    @After
    fun tearDown() {
        scope.cancel()
        server.shutdown()
    }

    private fun updater(version: String = "1.1.2", valid: Boolean = true) = GitHubAppUpdater(
        installedVersion = version,
        releasesUrl = server.url("/releases").toString(),
        client = OkHttpClient(),
        directory = folder.root,
        scope = scope,
        verifyApk = { valid },
        launchInstaller = { installed += it.name },
    )

    private fun release(
        tag: String,
        size: Int = 3,
        asset: String = "InkTone-arm64-v8a.apk",
        prerelease: Boolean = false,
        digest: String? = null,
    ) = """{"tag_name":"$tag","prerelease":$prerelease,"body":"Notes","assets":[{"name":"$asset","size":$size,
        "browser_download_url":"${server.url("/apk")}","digest":${digest?.let { "\"$it\"" }}}]}"""

    private fun enqueueReleases(vararg releases: String) =
        server.enqueue(MockResponse().setBody(releases.joinToString(",", "[", "]")))

    private suspend fun GitHubAppUpdater.settled() = withTimeout(5_000) {
        state.first { it !is AppUpdateState.Checking && it !is AppUpdateState.Downloading }
    }

    @Test
    fun `la version la plus haute portant un APK est retenue`() {
        val releases = listOf(
            release("voix-fr-siwis-1"),
            release("v1.2.0"),
            release("v1.10.0"),
            release("v2.0.0", prerelease = true),
            release("v3.0.0", asset = "sources.zip"),
        ).joinToString(",", "[", "]")

        assertEquals("1.10.0", newerRelease(releases, "1.1.2")?.versionName)
        assertNull(newerRelease(releases, "1.10.0"))
    }

    @Test
    fun `sans version plus récente l'app est à jour`() = runBlocking {
        enqueueReleases(release("v1.1.2"))
        val updater = updater()

        updater.check()

        assertEquals(AppUpdateState.UpToDate, updater.settled())
    }

    @Test
    fun `une erreur du serveur fait échouer la recherche`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))
        val updater = updater()

        updater.check()

        assertEquals(AppUpdateState.Failed(AppUpdateFailure.CHECK), updater.settled())
    }

    @Test
    fun `un APK complet et vérifié ouvre l'installateur`() = runBlocking {
        enqueueReleases(release("v1.2.0"))
        server.enqueue(MockResponse().setBody("apk"))
        val updater = updater()
        updater.check()
        updater.settled()

        updater.download()
        val state = updater.settled() as AppUpdateState.ReadyToInstall
        // L'installateur s'ouvre juste après la publication de l'état.
        withTimeout(5_000) { while (installed.isEmpty()) delay(10) }

        assertEquals("1.2.0", state.release.versionName)
        assertEquals(listOf("InkTone-1.2.0.apk"), installed)
    }

    @Test
    fun `un fichier tronqué est refusé`() = runBlocking {
        assertDownloadFails(release("v1.2.0", size = 10), AppUpdateFailure.DOWNLOAD)
    }

    @Test
    fun `une empreinte différente est refusée`() = runBlocking {
        assertDownloadFails(release("v1.2.0", digest = "sha256:00"), AppUpdateFailure.INVALID_FILE)
    }

    @Test
    fun `un paquet qui n'est pas une mise à jour est refusé`() = runBlocking {
        assertDownloadFails(release("v1.2.0"), AppUpdateFailure.INVALID_FILE, valid = false)
    }

    @Test
    fun `un téléchargement annulé ne laisse rien et peut reprendre`() = runBlocking {
        enqueueReleases(release("v1.2.0"))
        server.enqueue(MockResponse().setBody("apk").setBodyDelay(3, TimeUnit.SECONDS))
        server.enqueue(MockResponse().setBody("apk"))
        val updater = updater()
        updater.check()
        updater.settled()

        updater.download()
        server.takeRequest()
        server.takeRequest()
        updater.cancelDownload()

        assertEquals("1.2.0", (updater.state.value as AppUpdateState.Available).release.versionName)
        withTimeout(5_000) { while (folder.root.list()!!.isNotEmpty()) delay(10) }

        updater.download()
        updater.settled()
        assertEquals("InkTone-1.2.0.apk", folder.root.list()!!.single())
    }

    private suspend fun assertDownloadFails(release: String, reason: AppUpdateFailure, valid: Boolean = true) {
        enqueueReleases(release)
        server.enqueue(MockResponse().setBody("apk"))
        val updater = updater(valid = valid)
        updater.check()
        updater.settled()

        updater.download()

        assertEquals(reason, (updater.settled() as AppUpdateState.Failed).reason)
        assertEquals(emptyList<String>(), installed)
        assertEquals(emptyList<String>(), folder.root.list()!!.toList())
    }
}
