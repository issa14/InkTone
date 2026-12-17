package com.inktone.infrastructure.storage

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.inktone.domain.model.ImportedFont
import com.inktone.domain.repository.ImportedFontRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stockage des polices TTF/OTF importées par SAF dans `filesDir/imported_fonts`.
 */
@Singleton
class ImportedFontStorageRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : ImportedFontRepository {

    private val fontsDir: File get() = File(context.filesDir, "imported_fonts")
    private val fontsFlow = MutableStateFlow(scanFonts())

    override fun observe(): Flow<List<ImportedFont>> = fontsFlow.asStateFlow()

    override suspend fun list(): List<ImportedFont> = withContext(Dispatchers.IO) {
        scanFonts().also { fontsFlow.value = it }
    }

    override suspend fun importFromUri(uri: String): Result<ImportedFont> = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = Uri.parse(uri)
            val rawName = resolveFileName(parsed) ?: "font.ttf"
            val ext = rawName.substringAfterLast('.', "").lowercase()
            require(ext == "ttf" || ext == "otf") { "Format non pris en charge (attendu TTF ou OTF)" }

            val baseStem = rawName.substringBeforeLast('.')
                .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                .trim()
                .ifBlank { "font" }

            fontsDir.mkdirs()
            val target = uniqueTargetFile(baseStem, ext)
            val temp = File(fontsDir, "${target.name}.part")
            try {
                val opened = if (parsed.scheme == "file") {
                    parsed.path?.let { File(it).inputStream() }
                } else {
                    context.contentResolver.openInputStream(parsed)
                } ?: error("Impossible d'ouvrir le fichier")

                opened.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                // Vérifie que Typeface sait lire la police avant de l'accepter dans le catalogue.
                require(Typeface.Builder(temp).build() != null) { "Fichier de police invalide" }
                check(temp.renameTo(target)) { "Échec de l'enregistrement de la police" }
            } catch (t: Throwable) {
                temp.delete()
                throw t
            }

            scanFonts().also { fontsFlow.value = it }
            toImportedFont(target)
        }
    }

    override suspend fun delete(fontId: String) {
        withContext(Dispatchers.IO) {
            val target = File(fontsDir, fontId)
            if (target.parentFile == fontsDir && target.exists()) {
                target.delete()
            }
            fontsFlow.value = scanFonts()
        }
    }

    private fun scanFonts(): List<ImportedFont> {
        val dir = fontsDir
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile && (it.extension.equals("ttf", ignoreCase = true) || it.extension.equals("otf", ignoreCase = true)) }
            ?.sortedBy { it.name.lowercase() }
            ?.map(::toImportedFont)
            .orEmpty()
    }

    private fun toImportedFont(file: File): ImportedFont = ImportedFont(
        id = file.name,
        displayName = file.nameWithoutExtension,
        filePath = file.absolutePath,
    )

    private fun uniqueTargetFile(stem: String, ext: String): File {
        var candidate = File(fontsDir, "$stem.$ext")
        var suffix = 2
        while (candidate.exists()) {
            candidate = File(fontsDir, "$stem ($suffix).$ext")
            suffix++
        }
        return candidate
    }

    private fun resolveFileName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && idx >= 0) cursor.getString(idx) else null
            }
        }.getOrNull()
    }
}
