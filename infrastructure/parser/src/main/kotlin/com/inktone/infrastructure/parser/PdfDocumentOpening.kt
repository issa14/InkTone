package com.inktone.infrastructure.parser

import android.os.ParcelFileDescriptor
import android.system.Os
import com.inktone.domain.service.FileStorageService
import io.legere.pdfiumandroid.PdfDocument
import io.legere.pdfiumandroid.PdfPasswordException
import io.legere.pdfiumandroid.PdfiumCore
import java.io.Closeable
import java.io.FileInputStream
import java.io.InputStream

/**
 * Document PDFium ouvert. [sourceBytes] n'est jamais lu : `newDocument(ByteArray)`
 * laisse au natif un pointeur vers le tableau, qui doit donc vivre autant que lui.
 * `null` quand le document lit son fichier par descripteur.
 */
internal class OpenPdf(
    val document: PdfDocument,
    @Suppress("unused") private val sourceBytes: ByteArray?,
) : Closeable {
    override fun close() = document.close()
}

internal sealed interface PdfOpenResult {
    data class Success(val pdf: OpenPdf) : PdfOpenResult
    data object Unreadable : PdfOpenResult
    data object TooLarge : PdfOpenResult
    data object NotPdf : PdfOpenResult
    data object PasswordProtected : PdfOpenResult
    data class Corrupted(val message: String?) : PdfOpenResult
}

/**
 * Seul point d'ouverture d'un PDF. Le document lit son fichier par descripteur,
 * à la demande ; le fichier n'est chargé en mémoire que si son fournisseur ne
 * donne pas de fichier positionnable (flux distant). À appeler depuis le
 * dispatcher PDFium de l'appelant.
 */
internal suspend fun PdfiumCore.openPdf(storage: FileStorageService, fileUri: String): PdfOpenResult {
    val stream = storage.openInputStream(fileUri) ?: return PdfOpenResult.Unreadable
    return stream.use { input ->
        val descriptor = seekableDescriptor(input)
        if (descriptor != null) openFromDescriptor(descriptor) else openFromMemory(input)
    }
}

private fun PdfiumCore.openFromDescriptor(descriptor: ParcelFileDescriptor): PdfOpenResult {
    val result = guarded { OpenPdf(newDocument(descriptor), sourceBytes = null) }
    // En cas de succès, le document ferme lui-même le descripteur.
    if (result !is PdfOpenResult.Success) descriptor.close()
    return result
}

private fun PdfiumCore.openFromMemory(input: InputStream): PdfOpenResult {
    val bytes = try {
        input.readBytes()
    } catch (e: OutOfMemoryError) {
        return PdfOpenResult.TooLarge
    } catch (e: Exception) {
        return PdfOpenResult.Unreadable
    }
    if (!bytes.startsWithPdfSignature()) return PdfOpenResult.NotPdf
    return guarded { OpenPdf(newDocument(bytes), bytes) }
}

/** Une erreur native devient un résultat typé, jamais une exception (Blueprint §7.11). */
private inline fun guarded(open: () -> OpenPdf): PdfOpenResult = try {
    PdfOpenResult.Success(open())
} catch (e: PdfPasswordException) {
    PdfOpenResult.PasswordProtected
} catch (e: Exception) {
    PdfOpenResult.Corrupted(e.message)
}

/**
 * Descripteur dupliqué de [input], ou `null` s'il ne permet pas les accès directs
 * que fait PDFium : tube, ou document logé à l'intérieur d'un autre fichier, que
 * trahit l'absence de signature au début du descripteur.
 */
private fun seekableDescriptor(input: InputStream): ParcelFileDescriptor? {
    val fileInput = input as? FileInputStream ?: return null
    return runCatching {
        val head = ByteArray(PDF_SIGNATURE.size)
        val read = Os.pread(fileInput.fd, head, 0, head.size, 0L)
        if (read == head.size && head.startsWithPdfSignature()) ParcelFileDescriptor.dup(fileInput.fd) else null
    }.getOrNull()
}

private val PDF_SIGNATURE = "%PDF-".toByteArray(Charsets.US_ASCII)

private fun ByteArray.startsWithPdfSignature(): Boolean =
    size >= PDF_SIGNATURE.size && PDF_SIGNATURE.indices.all { this[it] == PDF_SIGNATURE[it] }
