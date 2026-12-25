package com.inktone.core.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.IOException

/**
 * Ajoute les cartes à la galerie, dans `Pictures/InkTone`. Par MediaStore : une image que
 * l'app crée s'y écrit sans permission. Tout ou rien.
 *
 * @return les images ajoutées, ou `null` si l'enregistrement a échoué.
 */
@RequiresApi(Build.VERSION_CODES.Q)
internal fun saveToGallery(context: Context, images: List<Bitmap>): List<Uri>? {
    val resolver = context.contentResolver
    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val stamp = System.currentTimeMillis()
    val added = mutableListOf<Uri>()
    return try {
        images.forEachIndexed { index, image ->
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "InkTone-$stamp-${index + 1}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/InkTone")
                // Invisible des autres apps tant que le fichier n'est pas complet.
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: throw IOException("Insertion refusée")
            added += uri
            val written = resolver.openOutputStream(uri)?.use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (written != true) throw IOException("Écriture impossible")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }
        added
    } catch (e: Exception) {
        // Stockage plein ou fournisseur en panne : ne pas laisser une série incomplète.
        added.forEach { runCatching { resolver.delete(it, null, null) } }
        null
    }
}
