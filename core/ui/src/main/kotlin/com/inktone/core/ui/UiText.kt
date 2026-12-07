package com.inktone.core.ui

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/**
 * Texte à afficher, résolu dans la langue de l'interface au moment de l'affichage.
 *
 * Un ViewModel renvoie un [UiText], jamais une `String` déjà traduite : il survit au
 * changement de langue (changement de configuration), son texte resterait dans
 * l'ancienne langue (Lot Interface anglaise).
 */
sealed interface UiText {

    /** Chaîne de ressource ; les arguments peuvent eux-mêmes être des [UiText]. */
    data class Resource(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** Pluriel de ressource choisi par [count] ; [args] remplissent la chaîne (souvent [count]). */
    data class Plural(@PluralsRes val id: Int, val count: Int, val args: List<Any> = listOf(count)) : UiText

    /** Texte qui ne se traduit pas : titre d'un livre, saisie de l'utilisateur, nom propre. */
    data class Verbatim(val text: String) : UiText

    companion object {
        operator fun invoke(@StringRes id: Int, vararg args: Any): UiText = Resource(id, args.toList())
    }
}

/** Texte dans la langue de [resources], pour ce qui s'affiche hors de Compose (notification). */
fun UiText.resolve(resources: Resources): String = when (this) {
    is UiText.Resource -> resources.getString(id, *args.resolved(resources))
    is UiText.Plural -> resources.getQuantityString(id, count, *args.resolved(resources))
    is UiText.Verbatim -> text
}

/** Texte dans la langue de l'interface ; recomposé quand elle change. */
@Composable
@ReadOnlyComposable
fun UiText.resolve(): String {
    // Lu pour que Compose recompose au changement de langue, comme stringResource.
    LocalConfiguration.current
    return resolve(LocalContext.current.resources)
}

private fun List<Any>.resolved(resources: Resources): Array<Any> =
    map { if (it is UiText) it.resolve(resources) else it }.toTypedArray()
