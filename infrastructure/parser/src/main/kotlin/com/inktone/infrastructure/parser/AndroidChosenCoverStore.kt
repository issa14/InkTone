package com.inktone.infrastructure.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.inktone.domain.service.ChosenCoverStore
import com.inktone.domain.service.StoredCover
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copie une image de la galerie parmi les couvertures ([CoverStorage]), réduite à
 * [MAX_SIDE_PX] : une photo de 12 Mpx ne sert qu'à une vignette et à la couverture en vedette.
 * Le nom porte l'instant : une nouvelle image n'est jamais servie depuis le cache de l'ancienne.
 */
class AndroidChosenCoverStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coverStorage: CoverStorage,
) : ChosenCoverStore {

    override suspend fun store(publicationId: String, imageUri: String): StoredCover? = withContext(Dispatchers.IO) {
        val bitmap = runCatching { decode(Uri.parse(imageUri)) }.getOrNull() ?: return@withContext null
        val file = File(coverStorage.directory(), "chosen-${publicationId.hashCode().toUInt()}-${System.currentTimeMillis()}.jpg")
        val written = runCatching {
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        }.getOrDefault(false)
        val ratio = bitmap.width.toFloat() / bitmap.height
        bitmap.recycle()
        if (!written || ratio <= 0f) {
            file.delete()
            return@withContext null
        }
        StoredCover(file.absolutePath, ratio)
    }

    private fun decode(uri: Uri): Bitmap? {
        // ImageDecoder suit l'orientation EXIF d'une photo ; BitmapFactory (Android 8) ne la suit pas.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                val scale = MAX_SIDE_PX.toFloat() / maxOf(info.size.width, info.size.height)
                if (scale < 1f) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private companion object {
        const val MAX_SIDE_PX = 1600
        const val JPEG_QUALITY = 90
    }
}
