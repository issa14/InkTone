package com.inktone.data.metadata

import android.content.Context
import android.net.Uri
import com.inktone.domain.service.RemoteImageDownloader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Image distante copiée dans le cache de l'app, le temps qu'elle devienne une couverture. */
class HttpRemoteImageDownloader @Inject constructor(
    @MetadataClient private val client: OkHttpClient,
    @ApplicationContext private val context: Context,
) : RemoteImageDownloader {

    override suspend fun download(url: String): String? = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "online-cover-${System.nanoTime()}.img")
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) return@withContext null
                // Open Library rend un pixel transparent quand la couverture n'existe pas.
                if (body.contentLength() in 0 until MIN_IMAGE_BYTES) return@withContext null
                file.outputStream().use { body.byteStream().copyTo(it) }
            }
            Uri.fromFile(file).toString()
        } catch (e: CancellationException) {
            file.delete()
            throw e
        } catch (e: IOException) {
            file.delete()
            null
        }
    }

    override suspend fun discard(localUri: String) = withContext(Dispatchers.IO) {
        Uri.parse(localUri).path?.let { File(it).delete() }
        Unit
    }

    private companion object {
        const val MIN_IMAGE_BYTES = 1_024L
    }
}
