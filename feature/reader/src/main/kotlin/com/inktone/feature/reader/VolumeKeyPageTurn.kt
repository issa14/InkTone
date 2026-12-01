package com.inktone.feature.reader

import android.view.KeyEvent

/**
 * Les touches de volume tournent la page, ou font défiler le texte, quand le réglage est
 * actif (audit UX D75). L'activité leur transmet les événements avant le système ; le
 * Lecteur y inscrit un gestionnaire tant qu'elles sont utiles. Passer par
 * l'activité évite de dépendre du focus de Compose, perdu à la fermeture d'un
 * panneau.
 */
object VolumeKeyPageTurn {

    /** Reçoit +1 (page suivante) ou -1 (précédente) ; `null` hors du Lecteur ou réglage inactif. */
    @Volatile
    var handler: ((Int) -> Unit)? = null

    /** Vrai si [event] est une touche de volume prise en charge : le système ne la voit alors pas. */
    fun consume(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN) return false
        val current = handler ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            current(if (code == KeyEvent.KEYCODE_VOLUME_DOWN) 1 else -1)
        }
        return true
    }
}

/**
 * Les touches servent-elles à la lecture ? En défilement, pas pendant la narration : la liste suit
 * la phrase lue et annulerait l'appui, les touches règlent alors le volume de la voix. Un PDF est
 * toujours paginé, quel que soit le mode choisi pour les autres livres.
 */
internal fun volumeKeysDriveReading(
    enabled: Boolean,
    readingMode: ReadingMode,
    isPdf: Boolean,
    isPlaying: Boolean,
): Boolean = enabled && (isPdf || readingMode == ReadingMode.PAGED || !isPlaying)

/** Un écran moins deux lignes, gardées comme repère ; jamais moins d'un demi-écran. */
internal fun volumeKeyScrollDistance(viewportPx: Int, lineHeightPx: Float): Float =
    (viewportPx - KEPT_LINES * lineHeightPx).coerceAtLeast(viewportPx / 2f)

private const val KEPT_LINES = 2
