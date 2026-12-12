package com.inktone.infrastructure.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.inktone.domain.service.CoverImageInspector
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Lit les dimensions d'une couverture par son en-tête seul (`inJustDecodeBounds`). */
@Singleton
class BitmapCoverImageInspector @Inject constructor(
    @ApplicationContext private val context: Context,
) : CoverImageInspector {

    override suspend fun aspectRatio(coverUri: String): Float? = withContext(Dispatchers.IO) {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            if (coverUri.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(coverUri))?.use { BitmapFactory.decodeStream(it, null, options) }
            } else {
                File(coverUri).takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path, options) }
            }
        }
        if (options.outWidth > 0 && options.outHeight > 0) options.outWidth.toFloat() / options.outHeight else null
    }
}

/** Couverture enregistrée par un parseur : son chemin et le format de l'image écrite. */
internal data class SavedCover(val path: String, val aspectRatio: Float?)

/** Largeur / hauteur, `null` pour une image vide. */
internal fun Bitmap.aspectRatio(): Float? = if (width > 0 && height > 0) width.toFloat() / height else null
