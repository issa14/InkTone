package com.inktone.infrastructure.appupdate

import com.inktone.domain.service.AppRelease
import com.inktone.domain.service.AppUpdateFailure
import com.inktone.domain.service.AppUpdateState
import com.inktone.domain.service.AppUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * [AppUpdater] sur les releases GitHub du projet.
 *
 * @param verifyApk le fichier est bien une version plus récente de cette app.
 * La signature, elle, est contrôlée par Android à l'installation.
 */
class GitHubAppUpdater(
    override val installedVersion: String,
    private val releasesUrl: String,
    private val client: OkHttpClient,
    private val directory: File,
    private val scope: CoroutineScope,
    private val verifyApk: (File) -> Boolean,
    private val launchInstaller: (File) -> Unit,
) : AppUpdater {

    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    override val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    private var job: Job? = null

    override fun check() {
        // Garde sur l'état : la tâche précédente vit encore un instant après son résultat.
        if (_state.value.let { it is AppUpdateState.Checking || it is AppUpdateState.Downloading }) return
        _state.value = AppUpdateState.Checking
        job = scope.launch {
            val result = try {
                val release = execute(releasesUrl) { newerRelease(it.body!!.string(), installedVersion) }
                // Ce qui reste d'une mise à jour passée ou abandonnée ne sert plus.
                directory.listFiles()?.filter { it.name != release?.let(::apkName) }?.forEach { it.delete() }
                when {
                    release == null -> AppUpdateState.UpToDate
                    apkFile(release).isFile -> AppUpdateState.ReadyToInstall(release)
                    else -> AppUpdateState.Available(release)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Réseau, réponse illisible ou quota GitHub : même issue pour le lecteur.
                AppUpdateState.Failed(AppUpdateFailure.CHECK)
            }
            _state.value = result
        }
    }

    override fun download() {
        val release = when (val current = _state.value) {
            is AppUpdateState.Available -> current.release
            is AppUpdateState.Failed -> current.release
            else -> null
        } ?: return
        _state.value = AppUpdateState.Downloading(release, 0)
        job = scope.launch {
            // Unique : un essai annulé peut encore écrire quand le suivant commence.
            var part: File? = null
            try {
                val failure = try {
                    directory.mkdirs()
                    fetch(release, File.createTempFile("InkTone", ".part", directory).also { part = it })
                } catch (e: IOException) {
                    currentCoroutineContext().ensureActive()
                    AppUpdateFailure.DOWNLOAD
                }
                currentCoroutineContext().ensureActive()
                if (failure == null && part?.renameTo(apkFile(release)) == true) {
                    _state.value = AppUpdateState.ReadyToInstall(release)
                    launchInstaller(apkFile(release))
                } else {
                    _state.value = AppUpdateState.Failed(failure ?: AppUpdateFailure.DOWNLOAD, release)
                }
            } finally {
                // Échec ou annulation ; sans effet une fois le fichier renommé.
                part?.delete()
            }
        }
    }

    override fun cancelDownload() {
        val current = _state.value as? AppUpdateState.Downloading ?: return
        job?.cancel()
        job = null
        _state.value = AppUpdateState.Available(current.release)
    }

    override fun install() {
        val release = (_state.value as? AppUpdateState.ReadyToInstall)?.release ?: return
        val apk = apkFile(release)
        // « Vider le cache » a pu l'effacer entre-temps.
        if (apk.isFile) launchInstaller(apk) else _state.value = AppUpdateState.Available(release)
    }

    /** `null` si [part] contient la mise à jour attendue. */
    private suspend fun fetch(release: AppRelease, part: File): AppUpdateFailure? {
        val digest = MessageDigest.getInstance("SHA-256")
        var downloaded = 0L
        val context = currentCoroutineContext()
        execute(release.apkUrl) { response ->
            response.body!!.byteStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var published = 0L
                    while (true) {
                        context.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        // Une émission par pour cent suffit à la barre de progression.
                        if (downloaded - published >= release.sizeBytes / 100) {
                            published = downloaded
                            context.ensureActive()
                            // Une annulation a déjà changé l'état : ne pas le reprendre.
                            _state.update {
                                if (it is AppUpdateState.Downloading) AppUpdateState.Downloading(release, downloaded) else it
                            }
                        }
                    }
                }
            }
        }
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        return when {
            downloaded != release.sizeBytes -> AppUpdateFailure.DOWNLOAD
            release.sha256 != null && !release.sha256.equals(sha256, ignoreCase = true) -> AppUpdateFailure.INVALID_FILE
            !verifyApk(part) -> AppUpdateFailure.INVALID_FILE
            else -> null
        }
    }

    private suspend fun <T> execute(url: String, read: (Response) -> T): T = coroutineScope {
        val call = client.newCall(Request.Builder().url(url).build())
        // L'annulation interrompt une lecture bloquée sur le réseau.
        val canceller = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                call.cancel()
            }
        }
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                read(response)
            }
        } finally {
            canceller.cancel()
        }
    }

    private fun apkName(release: AppRelease) = "InkTone-${release.versionName}.apk"

    private fun apkFile(release: AppRelease) = File(directory, apkName(release))
}
