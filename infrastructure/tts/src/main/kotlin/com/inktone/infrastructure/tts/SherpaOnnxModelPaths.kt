package com.inktone.infrastructure.tts

import android.content.Context
import com.inktone.domain.valueobject.ContentLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Voix VITS Piper installables, une par langue (ADR-031 pour le français, ADR-030
 * pour l'anglais). Chaque archive sherpa-onnx contient `<onnx>`, `tokens.txt` et
 * `espeak-ng-data/` — pas de `lexicon.txt` : espeak-ng fait la phonétisation.
 * Empreintes : digest publié par la release GitHub qui héberge l'archive.
 */
enum class SherpaVoice(
    val language: ContentLanguage,
    val dirName: String,
    val onnxFile: String,
    /** Locuteurs du modèle, dans l'ordre de leur sid (métadonnées ONNX, vérifiées). */
    val speakers: List<String>,
    /** Durée relative des phonèmes (1 = rythme d'entraînement de la voix). */
    val lengthScale: Float,
    val archiveUrl: String,
    val archiveSha256: String,
    val archiveSize: Long,
    /** Dossiers des voix que celle-ci remplace : supprimés une fois elle installée. */
    val replacedDirNames: List<String> = emptyList(),
) {
    // Conversion reproductible : scripts/build-siwis-voice.sh (ADR-031).
    FRENCH_SIWIS(
        language = ContentLanguage.FRENCH,
        dirName = "vits-piper-fr_FR-siwis-medium",
        onnxFile = "fr_FR-siwis-medium.onnx",
        speakers = listOf("siwis"),
        lengthScale = 1.0f,
        archiveUrl = "https://github.com/issa14/InkTone/releases/download/voix-fr-siwis-1/vits-piper-fr_FR-siwis-medium.tar.bz2",
        archiveSha256 = "72f5b5973186a152416d6d6b64245ffb4b6d520e7593dc2384b9dca873f080b5",
        archiveSize = 67_100_054L,
        replacedDirNames = listOf("vits-piper-fr_FR-upmc-medium"),
    ),
    ENGLISH_KRISTIN(
        language = ContentLanguage.ENGLISH,
        dirName = "vits-piper-en_US-kristin-medium",
        onnxFile = "en_US-kristin-medium.onnx",
        speakers = listOf("kristin"),
        lengthScale = 1.0f,
        archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-kristin-medium.tar.bz2",
        archiveSha256 = "c2206f572df2956c50b1ae3367eebce3853c663e890cba8048cd62b1e4dbe6c7",
        archiveSize = 67_259_230L,
    ),
    ;

    val archiveFileName: String get() = "$dirName.tar.bz2"

    /** sid de [voice] dans ce modèle ; premier locuteur si la voix lui est inconnue. */
    fun sidOf(voice: String): Int = speakers.indexOf(voice).coerceAtLeast(0)

    companion object {
        /** Modèle qui porte [voice] ; français si la voix est inconnue, comme avant le Lot Lecture anglaise. */
        fun of(voice: String): SherpaVoice = entries.firstOrNull { voice in it.speakers } ?: FRENCH_SIWIS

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

    /** Dossiers, présents ou non, des voix que [voice] remplace. */
    fun replacedDirsOf(voice: SherpaVoice): List<File> =
        voice.replacedDirNames.map { File(context.filesDir, "voices/$it") }

    private val french: SherpaVoiceFiles get() = filesFor(SherpaVoice.FRENCH_SIWIS)

    internal val dir: File get() = french.dir
    val modelFile: File get() = french.modelFile
    val tokensFile: File get() = french.tokensFile
    val espeakDataDir: File get() = french.espeakDataDir
    val isReady: Boolean get() = french.isReady
}
