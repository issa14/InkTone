package com.inktone.infrastructure.tts

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

sealed interface DownloadProgress {
    data class InProgress(val bytesDownloaded: Long, val totalBytes: Long) : DownloadProgress
    data class VerificationFailed(val expectedHash: String, val actualHash: String) : DownloadProgress
    data class Complete(val modelFile: File) : DownloadProgress
    data class Failed(val message: String) : DownloadProgress
}

/**
 * Téléchargement de modèle vocal à la demande (ADR-018) : l'APK
 * n'embarque aucun modèle, le premier lancement (ou une action explicite
 * de l'utilisateur) télécharge la voix choisie, vérifiée par empreinte
 * SHA-256 avant utilisation — jamais un modèle dont l'empreinte est
 * fausse n'est conservé sur disque.
 */
@Singleton
class VoiceModelDownloader @Inject constructor(@ApplicationContext private val context: Context) {

    /**
     * URL et hash SHA-256 attendus fournis par l'appelant — ce
     * téléchargeur ne connaît aucune URL/empreinte en dur, pour rester
     * réutilisable pour n'importe quelle voix.
     *
     * @param subDir Lot 20 — sous-répertoire cible dans `filesDir`
     *   (« voices » pour la voix, « models » pour le modèle CTC
     *   d'alignement), chaque modèle restant dans son arborescence.
     */
    fun downloadVoiceModel(
        url: String,
        expectedSha256: String,
        fileName: String,
        subDir: String = "voices",
    ): Flow<DownloadProgress> = flow {
        val targetFile = archiveFile(fileName, subDir)
        if (targetFile.exists() && verifyHash(targetFile, expectedSha256)) {
            emit(DownloadProgress.Complete(targetFile))
            return@flow
        }
        targetFile.parentFile?.mkdirs()
        val partFile = partFileOf(targetFile)

        try {
            val resumeFrom = partFile.length()
            val connection = java.net.URL(url).openConnection().apply {
                // Sans délai, un réseau qui se fige (ascenseur, Wi-Fi captif)
                // laissait la progression immobile indéfiniment, sans erreur
                // ni possibilité de relancer autrement qu'en annulant.
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                if (resumeFrom > 0) setRequestProperty("Range", "bytes=$resumeFrom-")
            }
            val responseCode = (connection as? HttpURLConnection)?.responseCode
            // Morceau déjà complet ou fichier changé côté serveur : on repart de zéro au prochain essai.
            if (responseCode == HTTP_RANGE_NOT_SATISFIABLE) partFile.delete()
            // Un serveur qui ignore Range renvoie 200 et le fichier entier : réécrit depuis le début.
            val resumed = resumeFrom > 0 && responseCode == HttpURLConnection.HTTP_PARTIAL
            val start = if (resumed) resumeFrom else 0L
            val totalBytes = connection.contentLengthLong.let { if (it < 0) it else it + start }
            var downloaded = start
            var lastReported = start
            emit(DownloadProgress.InProgress(downloaded, totalBytes))
            connection.getInputStream().use { input ->
                FileOutputStream(partFile, resumed).use { output ->
                    val buffer = ByteArray(8192)
                    var read = input.read(buffer)
                    while (read >= 0) {
                        output.write(buffer, 0, read)
                        downloaded += read
                        // Une émission tous les 8 Ko faisait plus de vingt mille
                        // mises à jour d'état (et autant de recompositions de
                        // l'écran Réglages) pour 183 Mo. Une tous les 256 Ko
                        // suffit à une progression fluide.
                        if (downloaded - lastReported >= PROGRESS_STEP_BYTES) {
                            lastReported = downloaded
                            emit(DownloadProgress.InProgress(downloaded, totalBytes))
                        }
                        read = input.read(buffer)
                    }
                }
            }
            if (downloaded != lastReported) emit(DownloadProgress.InProgress(downloaded, totalBytes))
        } catch (e: java.io.IOException) {
            // Le morceau reçu est gardé : le prochain essai, ou la reprise après une pause, repart de là.
            // Message destiné à l'écran Réglages : celui de l'exception est
            // technique et en anglais (« Read timed out », « Unable to
            // resolve host »).
            emit(DownloadProgress.Failed("Téléchargement interrompu — vérifiez la connexion et réessayez."))
            return@flow
        }
        targetFile.delete()
        if (!partFile.renameTo(targetFile)) {
            partFile.delete()
            emit(DownloadProgress.Failed("Téléchargement interrompu — vérifiez la connexion et réessayez."))
            return@flow
        }

        if (!verifyHash(targetFile, expectedSha256)) {
            val actual = computeHash(targetFile)
            targetFile.delete() // ne jamais garder un modele dont l'empreinte est fausse
            emit(DownloadProgress.VerificationFailed(expectedSha256, actual))
            return@flow
        }

        emit(DownloadProgress.Complete(targetFile))
    }.flowOn(Dispatchers.IO)

    /** Emplacement de l'archive [fileName] une fois téléchargée et vérifiée. */
    fun archiveFile(fileName: String, subDir: String = "voices"): File = File(context.filesDir, "$subDir/$fileName")

    /** Octets déjà sur le disque pour [fileName] : archive complète, ou morceau d'un téléchargement interrompu. */
    fun downloadedBytes(fileName: String, subDir: String = "voices"): Long {
        val archive = archiveFile(fileName, subDir)
        return if (archive.exists()) archive.length() else partFileOf(archive).length()
    }

    /** Efface l'archive [fileName] et son morceau partiel : un téléchargement annulé repart de zéro. */
    fun discard(fileName: String, subDir: String = "voices") {
        val archive = archiveFile(fileName, subDir)
        partFileOf(archive).delete()
        archive.delete()
    }

    private fun partFileOf(archive: File) = File(archive.parentFile, archive.name + PART_SUFFIX)

    private fun verifyHash(file: File, expectedSha256: String) = computeHash(file) == expectedSha256

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val PROGRESS_STEP_BYTES = 256L * 1024
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
        const val PART_SUFFIX = ".part"
    }

    private fun computeHash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            var read = input.read(buffer)
            while (read >= 0) { digest.update(buffer, 0, read); read = input.read(buffer) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
