package com.inktone.domain.service

import com.inktone.domain.model.MetadataQuery
import com.inktone.domain.model.OnlineMetadataLookup

/** Service de fiches de livres en ligne. Ne rend jamais [OnlineMetadataLookup.Disabled]. */
fun interface OnlineMetadataSource {
    suspend fun find(query: MetadataQuery): OnlineMetadataLookup
}

/** Télécharge une image distante dans un fichier temporaire de l'app, le temps d'en faire une couverture. */
interface RemoteImageDownloader {
    /** URI locale de l'image ; `null` si le téléchargement échoue. */
    suspend fun download(url: String): String?
    suspend fun discard(localUri: String)
}
