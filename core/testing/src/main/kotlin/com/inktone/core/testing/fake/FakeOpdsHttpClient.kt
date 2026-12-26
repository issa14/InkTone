package com.inktone.core.testing.fake

import com.inktone.domain.service.OpdsDownloadResult
import com.inktone.domain.service.OpdsFetchResult
import com.inktone.domain.service.OpdsFileResult
import com.inktone.domain.service.OpdsHttpClient
import com.inktone.domain.service.WebDownloadContext
import java.io.File

/** Fake du client HTTP OPDS — réponse configurable, jamais de vrai réseau. */
class FakeOpdsHttpClient(
    var onFetch: (url: String, catalogId: String?) -> OpdsFetchResult = { url, _ ->
        OpdsFetchResult.Success("<feed/>", url)
    },
    var onDownload: (url: String, catalogId: String?) -> OpdsDownloadResult = { _, _ ->
        OpdsDownloadResult.Success(ByteArray(0))
    },
) : OpdsHttpClient {
    override suspend fun fetch(url: String, catalogId: String?): OpdsFetchResult = onFetch(url, catalogId)

    /** Contexte web reçu par le dernier téléchargement. */
    var lastWebContext: WebDownloadContext? = null

    /** Nom annoncé par le serveur avec le fichier. */
    var announcedFileName: String? = null

    override suspend fun download(url: String, catalogId: String?): OpdsDownloadResult = onDownload(url, catalogId)

    override suspend fun downloadToFile(url: String, catalogId: String?, target: File, webContext: WebDownloadContext?): OpdsFileResult {
        lastWebContext = webContext
        return when (val result = onDownload(url, catalogId)) {
            is OpdsDownloadResult.Success -> {
                target.writeBytes(result.bytes)
                OpdsFileResult.Success(announcedFileName, mimeType = null)
            }
            is OpdsDownloadResult.Failure -> OpdsFileResult.Failure(result.reason, result.message)
        }
    }
}
