package com.inktone.feature.library

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.inktone.domain.model.Genre

/**
 * Nom d'un genre dans la langue de l'interface. La recherche de la bibliothèque le lit à chaque
 * calcul, dans le ViewModel : un nom déjà traduit y resterait dans l'ancienne langue.
 */
fun interface GenreNames {
    fun nameOf(genre: Genre): String
}

@get:StringRes
internal val Genre.labelRes: Int
    get() = when (this) {
        Genre.FANTASY -> R.string.genre_fantasy
        Genre.SCIENCE_FICTION -> R.string.genre_science_fiction
        Genre.FANTASTIQUE -> R.string.genre_fantastique
        Genre.HORREUR -> R.string.genre_horreur
        Genre.POLICIER -> R.string.genre_policier
        Genre.THRILLER -> R.string.genre_thriller
        Genre.AVENTURES -> R.string.genre_aventures
        Genre.HISTORIQUE -> R.string.genre_historique
        Genre.ROMANCE -> R.string.genre_romance
        Genre.JEUNESSE -> R.string.genre_jeunesse
        Genre.NOUVELLES -> R.string.genre_nouvelles
        Genre.THEATRE -> R.string.genre_theatre
        Genre.POESIE -> R.string.genre_poesie
        Genre.CLASSIQUES -> R.string.genre_classiques
        Genre.ESSAIS -> R.string.genre_essais
        Genre.PRATIQUE -> R.string.genre_pratique
        Genre.ROMANS -> R.string.genre_romans
    }

/** Noms des genres pour l'écran courant, renouvelés au changement de langue. */
@Composable
internal fun rememberGenreNames(): GenreNames {
    val resources = LocalContext.current.resources
    val configuration = LocalConfiguration.current
    return remember(resources, configuration) { GenreNames { resources.getString(it.labelRes) } }
}
