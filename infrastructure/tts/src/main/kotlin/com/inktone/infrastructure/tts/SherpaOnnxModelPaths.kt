package com.inktone.infrastructure.tts

import android.content.Context
import com.inktone.domain.valueobject.ContentLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Voix VITS Piper installables, une par langue (Lot 20 pour le français, ADR-030
 * pour l'anglais). Chaque archive sherpa-onnx contient `<onnx>`, `tokens.txt` et
 * `espeak-ng-data/` — pas de `lexicon.txt` : espeak-ng fait la phonétisation.
 * Empreintes : digest publié par la release GitHub `tts-models`.
 */
enum class SherpaVoice(
    val language: ContentLanguage,
    val dirName: String,
    val onnxFile: String,
    /** Locuteurs du modèle, dans l'ordre de leur sid (métadonnées ONNX, vérifiées). */
    val speakers: List<String>,
    /** Durée relative des phonèmes ; upmc jugée trop rapide (valeur du legacy). */
    val lengthScale: Float,
    val archiveSha256: String,
    val archiveSize: Long,
) {
    FRENCH_UPMC(
        language = ContentLanguage.FRENCH,
        dirName = "vits-piper-fr_FR-upmc-medium",
        onnxFile = "fr_FR-upmc-medium.onnx",
        speakers = listOf("jessica", "pierre"),
        lengthScale = 1.08f,
        archiveSha256 = "e9830a331a16f6cc5ef3116a287065e015d3495c3f56b974889a266da7f89a7f",
        archiveSize = 80_422_639L,
    ),
    ENGLISH_KRISTIN(
        language = ContentLanguage.ENGLISH,
        dirName = "vits-piper-en_US-kristin-medium",
        onnxFile = "en_US-kristin-medium.onnx",
        speakers = listOf("kristin"),
        lengthScale = 1.0f,
        archiveSha256 = "c2206f572df2956c50b1ae3367eebce3853c663e890cba8048cd62b1e4dbe6c7",
        archiveSize = 67_259_230L,
    ),
    ;

    val archiveFileName: String get() = "$dirName.tar.bz2"
    val archiveUrl: String get() = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$archiveFileName"

    /** sid de [voice] dans ce modèle ; premier locuteur si la voix lui est inconnue. */
    fun sidOf(voice: String): Int = speakers.indexOf(voice).coerceAtLeast(0)

    companion object {
        /** Modèle qui porte [voice] ; français si la voix est inconnue, comme avant le Lot Lecture anglaise. */
        fun of(voice: String): SherpaVoice = entries.firstOrNull { voice in it.speakers } ?: FRENCH_UPMC

        fun forLanguage(language: ContentLanguage): SherpaVoice? = entries.firstOrNull { it.language == language }
    }
}

/** Fichiers d'une voix [voice] installée sous [dir]. */
class SherpaVoiceFiles(val voice: SherpaVoice, val dir: File) {
    val modelFile: File get() = File(dir, voice.onnxFile)
    val tokensFile: File get() = File(dir, "tokens.txt")
    val espeakDataDir: File get() = File(dir, "espeak-ng-data")

    /** Vrai seulement si la voix est réellement exploitable : source de vérité pour l'UI et le moteur. */
    val isReady: Boolean
        get() = modelFile.exists() && tokensFile.exists() && espeakDataDir.exists() &&
            InstallMarker.matches(dir, voice.archiveSha256)
}

/**
 * Emplacement des voix Sherpa-ONNX sur le stockage privé de l'app, extraites par
 * [SherpaOnnxVoiceModelDownloadService]. Les propriétés directes désignent la voix
 * française, celle des tests et des mesures existants.
 */
@Singleton
class SherpaOnnxModelPaths @Inject constructor(@ApplicationContext private val context: Context) {

    fun filesFor(voice: SherpaVoice): SherpaVoiceFiles =
        SherpaVoiceFiles(voice, File(context.filesDir, "voices/${voice.dirName}"))

    private val french: SherpaVoiceFiles get() = filesFor(SherpaVoice.FRENCH_UPMC)

    internal val dir: File get() = french.dir
    val modelFile: File get() = french.modelFile
    val tokensFile: File get() = french.tokensFile
    val espeakDataDir: File get() = french.espeakDataDir
    val isReady: Boolean get() = french.isReady
}
