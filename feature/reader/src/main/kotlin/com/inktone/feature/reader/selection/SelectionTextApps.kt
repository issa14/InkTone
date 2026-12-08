package com.inktone.feature.reader.selection

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

/** Application externe qui peut recevoir le texte sélectionné, désignée par son composant aplati. */
internal class TextApp(val component: String, val label: String, val icon: ImageBitmap?)

/**
 * Assistants d'IA connus. Ils acceptent le partage de texte (`ACTION_SEND`) comme des dizaines
 * d'autres applications : seule cette liste les distingue d'une messagerie.
 */
private val ASSISTANT_PACKAGES = setOf(
    "com.anthropic.claude",
    "com.openai.chatgpt",
    "com.google.android.apps.bard",
    "com.deepseek.chat",
    "com.microsoft.copilot",
    "ai.perplexity.app.android",
)

/** Mots au-delà desquels une sélection n'est plus un terme à chercher dans un dictionnaire. */
private const val DEFINABLE_MAX_WORDS = 3
private const val DEFINABLE_MAX_CHARS = 48

/** « Définir » n'a de sens que pour un mot ou une courte locution (« pomme de terre »). */
internal fun isDefinable(selectedText: String): Boolean {
    val trimmed = selectedText.trim()
    if (trimmed.isEmpty() || trimmed.length > DEFINABLE_MAX_CHARS) return false
    return trimmed.split(Regex("\\s+")).size <= DEFINABLE_MAX_WORDS
}

/**
 * Applications qui traitent un texte sélectionné (`ACTION_PROCESS_TEXT`), comme dans le menu de
 * sélection natif d'Android, hors assistants d'IA : ceux-là ont leur propre action.
 */
internal fun queryDictionaryApps(context: Context): List<TextApp> =
    resolveApps(context, processTextIntent()) { it !in ASSISTANT_PACKAGES && it != context.packageName }

internal fun queryAssistantApps(context: Context): List<TextApp> =
    resolveApps(context, sendTextIntent()) { it in ASSISTANT_PACKAGES }

/** Ouvre [component] sur [word] ; faux si l'application a disparu depuis qu'elle a été choisie. */
internal fun launchDictionary(context: Context, component: String, word: String): Boolean =
    start(context, processTextIntent(component).apply {
        putExtra(Intent.EXTRA_PROCESS_TEXT, word)
        putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    })

internal fun launchAssistant(context: Context, component: String, prompt: String): Boolean =
    start(context, sendTextIntent(component).apply { putExtra(Intent.EXTRA_TEXT, prompt) })

private fun processTextIntent(component: String? = null) =
    Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").withComponent(component)

private fun sendTextIntent(component: String? = null) =
    Intent(Intent.ACTION_SEND).setType("text/plain").withComponent(component)

private fun Intent.withComponent(component: String?): Intent = apply {
    component?.let(ComponentName::unflattenFromString)?.let(::setComponent)
}

private fun start(context: Context, intent: Intent): Boolean {
    if (intent.component == null) return false
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

private fun resolveApps(context: Context, intent: Intent, keepPackage: (String) -> Boolean): List<TextApp> {
    val packageManager = context.packageManager
    val iconSizePx = (32 * context.resources.displayMetrics.density).toInt()
    return packageManager.queryIntentActivitiesCompat(intent)
        .filter { keepPackage(it.activityInfo.packageName) }
        // Une entrée par application : certaines déclarent plusieurs activités pour la même action.
        .distinctBy { it.activityInfo.packageName }
        .map { info ->
            TextApp(
                component = ComponentName(info.activityInfo.packageName, info.activityInfo.name).flattenToShortString(),
                label = info.loadLabel(packageManager).toString(),
                icon = runCatching { info.loadIcon(packageManager).toBitmap(iconSizePx, iconSizePx).asImageBitmap() }.getOrNull(),
            )
        }
        .sortedBy { it.label.lowercase() }
}

@Suppress("DEPRECATION")
private fun PackageManager.queryIntentActivitiesCompat(intent: Intent): List<ResolveInfo> =
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
    } else {
        queryIntentActivities(intent, 0)
    }
