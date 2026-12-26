package com.inktone.infrastructure.parser.convert

import android.content.Context
import android.util.Log
import com.inktone.domain.service.ConvertibleDocument
import com.inktone.domain.service.DocumentConversion
import com.inktone.domain.service.DocumentConverter
import com.inktone.domain.service.FileStorageService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EpubDocumentConverter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileStorageService: FileStorageService,
) : DocumentConverter {

    override suspend fun toEpub(fileUri: String, kind: ConvertibleDocument, fallbackTitle: String): DocumentConversion = withContext(Dispatchers.IO) {
        val target = File(context.cacheDir, "conversion-${UUID.randomUUID()}.epub")
        val written = try {
            fileStorageService.openInputStream(fileUri)?.use { readDraft(it, kind) }
                ?.let { draft -> target.outputStream().use { writeEpub(draft, fallbackTitle, it) } } ?: false
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (e: ProtectedDocumentException) {
            target.delete()
            return@withContext DocumentConversion.DrmProtected
        } catch (e: Exception) {
            Log.w("EpubDocumentConverter", "Conversion impossible ($kind)", e)
            false
        } catch (e: VirtualMachineError) {
            // Mémoire épuisée par un document trop volumineux, ou pile par des balises imbriquées sans fin.
            Log.w("EpubDocumentConverter", "Document démesuré ($kind)", e)
            false
        }
        if (written) DocumentConversion.Success(target) else DocumentConversion.Unreadable.also { target.delete() }
    }
}

internal fun readDraft(input: InputStream, kind: ConvertibleDocument): DocumentDraft? = when (kind) {
    ConvertibleDocument.HTML -> htmlDraft(input.readLimited())
    ConvertibleDocument.MARKDOWN -> markdownDraft(input.readLimited())
    ConvertibleDocument.KINDLE -> kindleDraft(input.readLimited())
    ConvertibleDocument.DOCX -> readDocx(input)
    ConvertibleDocument.DOC -> readDoc(input.readLimited())
    ConvertibleDocument.ODT -> odtDraft(unzip(input) { it.endsWith(".xml") || it.startsWith("Pictures/") || it.startsWith("media/") })
    ConvertibleDocument.RTF -> rtfDraft(input.readLimited())
    ConvertibleDocument.FB2 -> {
        val bytes = input.readLimited()
        // Un FB2 circule le plus souvent compressé, seul dans son archive.
        val isZip = bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        val xml = if (isZip) unzip(bytes.inputStream()) { it.endsWith(".fb2", ignoreCase = true) }.values.firstOrNull() else bytes
        xml?.let(::fb2Draft)
    }
}

private fun readDocx(input: InputStream): DocumentDraft? =
    docxDraft(unzip(input) { it.endsWith(".xml") || it.endsWith(".rels") || it.startsWith("word/media/") })

/** Word ouvre sous `.doc` bien d'autres formats que le sien : le contenu tranche. */
private fun readDoc(bytes: ByteArray): DocumentDraft? {
    val start = String(bytes, 0, minOf(bytes.size, 64), Charsets.ISO_8859_1).trimStart()
    return when {
        start.startsWith("{\\rtf") -> rtfDraft(bytes)
        start.startsWith("PK") -> readDocx(bytes.inputStream())
        start.contains('<') && !OleFile.isOle(bytes) -> htmlDraft(bytes)
        else -> wordBinaryDraft(bytes)
    }
}

/** Le total décompressé est borné : une archive piégée épuiserait la mémoire. */
private fun unzip(input: InputStream, keeps: (String) -> Boolean): Map<String, ByteArray> {
    val files = linkedMapOf<String, ByteArray>()
    var remaining = MAX_DOCUMENT_BYTES
    ZipInputStream(input).use { zip ->
        generateSequence { zip.nextEntry }.filter { !it.isDirectory && keeps(it.name) }.forEach { entry ->
            val bytes = zip.readLimited(remaining)
            remaining -= bytes.size
            files[entry.name] = bytes
        }
    }
    return files
}

private fun InputStream.readLimited(limit: Int = MAX_DOCUMENT_BYTES): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val read = read(buffer)
        if (read < 0) return out.toByteArray()
        if (out.size() + read > limit) throw IOException("Document de plus de $limit octets")
        out.write(buffer, 0, read)
    }
}

private const val MAX_DOCUMENT_BYTES = 100 * 1024 * 1024
