package com.inktone.infrastructure.parser

import android.graphics.Bitmap
import android.util.Log
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.CoverExtractionResult
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationMetadata
import com.inktone.domain.service.PublicationParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/** Bande dessinée en CBZ : chaque image est une page, comme celles d'un PDF, sans texte à extraire. */
@Singleton
class ComicPublicationParser @Inject constructor(
    private val fileStorageService: FileStorageService,
    private val coverStorage: CoverStorage,
) : PublicationParser {

    override val supportedFormats = listOf(PublicationFormat.CBZ)

    override suspend fun parse(fileUri: String): ParseResult = parse(fileUri, extractCover = true)

    override suspend fun openForReading(publication: Publication): ParseResult = parse(publication.fileUri, extractCover = false)

    private suspend fun parse(fileUri: String, extractCover: Boolean): ParseResult = withContext(Dispatchers.IO) {
        val archive = when (val result = fileStorageService.openComic(fileUri)) {
            is ComicOpenResult.Success -> result.archive
            ComicOpenResult.Unreadable -> return@withContext ParseResult.Corrupted("Archive introuvable ou illisible : $fileUri")
            ComicOpenResult.NotZip -> return@withContext ParseResult.UnsupportedFormat("Archive de BD qui n'est pas un ZIP")
        }
        archive.use {
            if (archive.pageNames.isEmpty()) return@withContext ParseResult.Corrupted("Archive sans image : $fileUri")
            if (archive.isEncrypted) return@withContext ParseResult.DrmProtected("Archive protégée par mot de passe : $fileUri")
            val info = runCatching { archive.comicInfoXml() }.getOrNull()?.let(::parseComicInfo) ?: ComicInfo()
            val cover = if (extractCover) saveCover(archive, fileUri) else null
            ParseResult.Success(
                documentModel = DocumentModel(
                    chapters = archive.pageNames.indices.map(::pageShell),
                    tableOfContents = comicTableOfContents(archive.pageNames, info),
                    resources = emptyList(),
                ),
                isDrmProtected = false,
                metadata = PublicationMetadata(
                    title = info.title,
                    authors = info.authors,
                    publisher = info.publisher,
                    language = info.language,
                    description = info.summary,
                    seriesName = info.series,
                    seriesIndex = info.number,
                    subjects = info.genres,
                    coverUri = cover?.path,
                    coverAspectRatio = cover?.aspectRatio,
                    readsRightToLeft = info.readsRightToLeft,
                ),
            )
        }
    }

    override suspend fun extractCover(fileUri: String): CoverExtractionResult = withContext(Dispatchers.IO) {
        val archive = (fileStorageService.openComic(fileUri) as? ComicOpenResult.Success)?.archive
            ?: return@withContext CoverExtractionResult.Failure
        archive.use {
            val saved = saveCover(archive, fileUri)
            CoverExtractionResult.Success(saved?.path, saved?.aspectRatio)
        }
    }

    /** Première page, réduite à l'enregistrement : décodée en pleine définition, elle ferait saccader la Bibliothèque. */
    private fun saveCover(archive: ComicArchive, fileUri: String): SavedCover? = try {
        archive.pageBytes(0)?.let { ComicPageImage.of(it) }?.let { image ->
            val scale = minOf(1f, MAX_STORED_COVER_HEIGHT_PX / image.size.heightPt.toFloat())
            val width = (image.size.widthPt * scale).roundToInt().coerceAtLeast(1)
            val height = (image.size.heightPt * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                if (!image.drawRegion(FixedPageRegion.wholePage(width, height), bitmap)) return@let null
                val file = coverStorage.coverFileFor(fileUri)
                FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out) }
                SavedCover(file.absolutePath, bitmap.aspectRatio())
            } finally {
                image.recycle()
                bitmap.recycle()
            }
        }
    } catch (e: Exception) {
        Log.w("ComicPublicationParser", "Echec sauvegarde couverture pour $fileUri", e)
        null
    } catch (e: OutOfMemoryError) {
        Log.w("ComicPublicationParser", "Memoire insuffisante pour la couverture de $fileUri", e)
        null
    }
}

