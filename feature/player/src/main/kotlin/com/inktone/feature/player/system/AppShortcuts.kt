package com.inktone.feature.player.system

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.usecase.ObserveResumePublicationUseCase
import com.inktone.feature.player.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** Actions des raccourcis de l'icône, traitées par l'activité principale. */
object AppShortcutActions {
    const val RESUME_READING = "com.inktone.action.RESUME_READING"
    const val LISTEN = "com.inktone.action.LISTEN"
}

/**
 * Raccourcis de l'icône (appui long) : « Reprendre » et « Écouter », tenus à jour sur le livre
 * de reprise, retirés quand il n'y en a pas. Ils ne portent pas l'identifiant du livre : celui
 * de reprise est relu au lancement, un raccourci n'ouvre jamais un livre supprimé depuis.
 */
@Singleton
class AppShortcuts @Inject constructor(
    @ApplicationContext private val context: Context,
    private val observeResumePublication: ObserveResumePublicationUseCase,
) {

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(observeResumePublication(), observeResumePublication.toListen()) { toRead, toListen ->
                toRead?.title?.cleanedForDisplay() to toListen?.title?.cleanedForDisplay()
            }
                .distinctUntilChanged()
                .collect { (toRead, toListen) -> publish(toRead, toListen) }
        }
    }

    /** Un livre à écouter est aussi un livre à lire : sans [toRead], il n'y a aucun raccourci. */
    private fun publish(toRead: String?, toListen: String?) {
        if (toRead == null) {
            ShortcutManagerCompat.removeAllDynamicShortcuts(context)
            return
        }
        ShortcutManagerCompat.setDynamicShortcuts(
            context,
            listOfNotNull(
                shortcut(
                    id = "resume",
                    action = AppShortcutActions.RESUME_READING,
                    shortLabel = context.getString(R.string.shortcut_resume_short),
                    longLabel = context.getString(R.string.shortcut_resume_long, toRead),
                    icon = R.drawable.ic_shortcut_resume,
                    rank = 0,
                ),
                toListen?.let { title ->
                    shortcut(
                        id = "listen",
                        action = AppShortcutActions.LISTEN,
                        shortLabel = context.getString(R.string.shortcut_listen_short),
                        longLabel = context.getString(R.string.shortcut_listen_long, title),
                        icon = R.drawable.ic_shortcut_listen,
                        rank = 1,
                    )
                },
            ),
        )
    }

    private fun shortcut(
        id: String,
        action: String,
        shortLabel: String,
        longLabel: String,
        icon: Int,
        rank: Int,
    ): ShortcutInfoCompat {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
            .setAction(action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(intent)
            .setRank(rank)
            .build()
    }
}
