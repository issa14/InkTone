package com.inktone.infrastructure.parser

import com.inktone.domain.service.FileStorageService
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.Closeable
import java.io.FileInputStream
import java.nio.channels.SeekableByteChannel

/** Archive d'images ouverte : ses pages dans l'ordre de lecture, chacune lue à la demande. */
internal class ComicArchive private constructor(
    private val zip: ZipFile,
    private val source: Closeable?,
    private val pages: List<ZipArchiveEntry>,
) : Closeable {

    val pageNames: List<String> = pages.map { it.name }

    val isEncrypted: Boolean get() = pages.any { it.generalPurposeBit.usesEncryption() }

    /** Octets de l'image, `null` si l'entrée est illisible ou d'une taille déraisonnable. */
    fun pageBytes(pageIndex: Int): ByteArray? = pages.getOrNull(pageIndex)?.let { read(it, MAX_PAGE_BYTES) }

    /** Fiche `ComicInfo.xml` de l'archive, `null` si elle n'en a pas. */
    fun comicInfoXml(): ByteArray? = zip.entries.asSequence()
        .firstOrNull { it.name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true) }
        ?.let { read(it, MAX_INFO_BYTES) }

    // Borné à la lecture et non sur la taille annoncée, qu'une archive piégée peut minorer.
    private fun read(entry: ZipArchiveEntry, limit: Int): ByteArray? =
        zip.getInputStream(entry)?.use { it.readNBytesUpTo(limit + 1) }?.takeIf { it.size in 1..limit }

    override fun close() {
        runCatching { zip.close() }
        runCatching { source?.close() }
    }

    companion object {
        /** Ouvre [channel], fermé avec l'archive ; lève une exception si ce n'est pas un ZIP lisible. */
        fun open(channel: SeekableByteChannel, source: Closeable? = null): ComicArchive {
            val zip = ZipFile.builder().setSeekableByteChannel(channel).get()
            val entries = zip.entries.asSequence().filter { !it.isDirectory && isComicPage(it.name) }
                .sortedWith { a, b -> compareNaturally(a.name, b.name) }
                .toList()
            return ComicArchive(zip, source, entries)
        }

        private const val MAX_PAGE_BYTES = 64 * 1024 * 1024
        private const val MAX_INFO_BYTES = 1024 * 1024
    }
}

internal sealed interface ComicOpenResult {
    data class Success(val archive: ComicArchive) : ComicOpenResult
    data object Unreadable : ComicOpenResult

    /** Autre format sous l'extension `.cbz`, le plus souvent une archive RAR. */
    data object NotZip : ComicOpenResult
}

/** L'archive se lit par accès direct : son fichier vit dans le stockage de l'application (ADR-028). */
internal suspend fun FileStorageService.openComic(fileUri: String): ComicOpenResult {
    val stream = openInputStream(fileUri) ?: return ComicOpenResult.Unreadable
    val fileStream = stream as? FileInputStream
    if (fileStream == null) {
        stream.close()
        return ComicOpenResult.Unreadable
    }
    return try {
        ComicOpenResult.Success(ComicArchive.open(fileStream.channel, fileStream))
    } catch (e: Exception) {
        fileStream.close()
        ComicOpenResult.NotZip
    }
}

/** Vrai pour une image de page ; les fichiers cachés et les doublons de macOS n'en sont pas. */
internal fun isComicPage(entryName: String): Boolean {
    val segments = entryName.replace('\\', '/').split('/')
    if (segments.any { it.startsWith(".") || it == "__MACOSX" }) return false
    return segments.last().substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS
}

/** Ordre des noms où les nombres se comparent par valeur : `page2` avant `page10`. */
internal fun compareNaturally(a: String, b: String): Int {
    var i = 0
    var j = 0
    while (i < a.length && j < b.length) {
        if (a[i].isAsciiDigit() && b[j].isAsciiDigit()) {
            val endA = a.endOfDigits(i)
            val endB = b.endOfDigits(j)
            val numberA = a.substring(i, endA).trimStart('0')
            val numberB = b.substring(j, endB).trimStart('0')
            val byValue = compareValuesBy(numberA, numberB, { it.length }, { it })
            if (byValue != 0) return byValue
            i = endA
            j = endB
        } else {
            val byLetter = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
            if (byLetter != 0) return byLetter
            i++
            j++
        }
    }
    val byRest = (a.length - i).compareTo(b.length - j)
    return if (byRest != 0) byRest else a.compareTo(b)
}

private fun Char.isAsciiDigit() = this in '0'..'9'

private fun String.endOfDigits(start: Int): Int {
    var end = start
    while (end < length && this[end].isAsciiDigit()) end++
    return end
}

private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (out.size() < limit) {
        val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (read < 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** Formats que sait décoder Android ; `avif` et `heic` selon la version du système. */
private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic", "heif")
