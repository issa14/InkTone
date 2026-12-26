package com.inktone.feature.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Montre les premiers résultats d'une recherche. Une liste à clés reste calée sur l'élément qu'elle
 * affichait : les résultats classés avant lui passeraient au-dessus de l'écran.
 *
 * [shownQuery] est la requête des éléments affichés, pas celle en cours de frappe. Retenue avec la
 * position de la liste, elle laisse le lecteur où il était au retour d'un livre.
 * [requestTop] doit appeler `requestScrollToItem`, qui agit avant la mesure et sans suivre les clés.
 */
@Composable
internal fun ScrollToTopOnNewQuery(shownQuery: String, requestTop: () -> Unit) {
    var lastQuery by rememberSaveable { mutableStateOf(shownQuery) }
    SideEffect {
        if (lastQuery != shownQuery) {
            lastQuery = shownQuery
            requestTop()
        }
    }
}
