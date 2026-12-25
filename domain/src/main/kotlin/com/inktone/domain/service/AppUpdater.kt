package com.inktone.domain.service

import kotlinx.coroutines.flow.StateFlow

/** Version publiée hors du Play Store, plus récente que celle installée. */
data class AppRelease(
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    /** Empreinte annoncée par l'hébergeur ; absente des publications anciennes. */
    val sha256: String? = null,
) {
    init {
        require(versionName.isNotBlank()) { "Version vide" }
        require(sizeBytes > 0) { "Taille d'APK invalide : $sizeBytes" }
    }
}

enum class AppUpdateFailure {
    /** La liste des versions n'a pas pu être lue. */
    CHECK,
    /** Le fichier n'a pas pu être téléchargé en entier. */
    DOWNLOAD,
    /** Le fichier reçu n'est pas la mise à jour annoncée. */
    INVALID_FILE,
}

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data object UpToDate : AppUpdateState
    data class Available(val release: AppRelease) : AppUpdateState
    data class Downloading(val release: AppRelease, val downloadedBytes: Long) : AppUpdateState
    data class ReadyToInstall(val release: AppRelease) : AppUpdateState
    /** [release] est connue quand l'échec suit la recherche : réessayer reprend au téléchargement. */
    data class Failed(val reason: AppUpdateFailure, val release: AppRelease? = null) : AppUpdateState
}

/**
 * Mise à jour de l'app depuis ses réglages (ADR-037). Fournie par un module facultatif :
 * la variante `play` n'en a aucune. Aucun appel réseau sans une action explicite ; le
 * téléchargement survit à la fermeture de l'écran.
 */
interface AppUpdater {
    val installedVersion: String
    val state: StateFlow<AppUpdateState>

    fun check()
    fun download()
    fun cancelDownload()

    /** Ouvre l'installateur du système ; Android demande la confirmation. */
    fun install()
}
