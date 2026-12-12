package com.inktone.feature.opds

import android.content.res.Resources
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult

/**
 * Annonce d'un livre téléchargé, avec « Lire maintenant ». Durée longue explicite : avec une
 * action, Material la laissait à l'écran jusqu'à un geste. Le livre suivant remplace l'annonce
 * en cours au lieu d'attendre derrière elle.
 */
internal suspend fun SnackbarHostState.showDownloadComplete(resources: Resources, bookTitle: String): SnackbarResult {
    currentSnackbarData?.dismiss()
    return showSnackbar(
        message = resources.getString(R.string.opds_added_to_library, bookTitle),
        actionLabel = resources.getString(R.string.opds_read_now),
        withDismissAction = true,
        duration = SnackbarDuration.Long,
    )
}
