package com.inktone.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.ui.fileSizeText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.OnlineDictionary
import java.net.URLDecoder
import java.util.Locale

/**
 * Définition d'un mot par les dictionnaires hors ligne, sans quitter la page. Un renvoi de l'article
 * ouvre l'autre mot dans la même feuille ; la flèche ramène au précédent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DictionarySheet(
    lookup: DictionaryLookup,
    onLookUp: (String) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
    /** Nom de l'application de dictionnaire déjà choisie ; `null` : aucune. */
    externalName: String?,
    onOpenExternal: () -> Unit,
    install: DictionaryInstall,
    onInstall: (OnlineDictionary) -> Unit,
    /** Ouvre le catalogue, proposé quand aucun dictionnaire ne connaît le mot. */
    onDownload: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        DictionaryContent(lookup, onLookUp, onBack, externalName, onOpenExternal, install, onInstall, onDownload)
    }
}

@Composable
internal fun DictionaryContent(
    lookup: DictionaryLookup,
    onLookUp: (String) -> Unit,
    onBack: () -> Unit,
    externalName: String? = null,
    onOpenExternal: () -> Unit = {},
    install: DictionaryInstall = DictionaryInstall(),
    onInstall: (OnlineDictionary) -> Unit = {},
    onDownload: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = InkToneSpacing.xl)
            .padding(bottom = InkToneSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        if (lookup.previousTerms.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    AppIcon(AppSymbol.Back, contentDescription = stringResource(R.string.dictionary_previous_word))
                }
                Text(lookup.previousTerms.last(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val entries = lookup.entries
        val (translations, definitions) = entries.orEmpty().partition { it.isTranslation }
        if (definitions.isEmpty()) {
            Text(lookup.term, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            when {
                entries == null -> Unit
                lookup.offer != null -> DictionaryOffer(lookup.offer, install, onInstall)
                translations.isEmpty() -> {
                    Notice(stringResource(R.string.dictionary_not_found))
                    TextButton(onClick = onDownload) { Text(stringResource(R.string.dictionary_download)) }
                }
            }
        }
        definitions.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider()
            DictionaryArticle(entry, onLookUp)
        }
        if (translations.isNotEmpty()) {
            HorizontalDivider()
            Text(
                stringResource(R.string.dictionary_translation),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() },
            )
            translations.forEach { DictionaryArticle(it, onLookUp) }
        }
        if (externalName != null && entries != null) {
            TextButton(onClick = onOpenExternal) { Text(stringResource(R.string.dictionary_open_in, externalName)) }
        }
    }
}

@Composable
private fun Notice(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = color,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** Le dictionnaire qui manque pour répondre s'installe ici : le mot est cherché de nouveau dès qu'il est prêt. */
@Composable
private fun DictionaryOffer(dictionary: OnlineDictionary, install: DictionaryInstall, onInstall: (OnlineDictionary) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    Notice(
        stringResource(
            R.string.dictionary_offer,
            Locale.forLanguageTag(dictionary.sourceLanguage).getDisplayLanguage(locale),
            fileSizeText(dictionary.sizeBytes).resolve(),
        ),
    )
    install.failure?.let { Notice(it.resolve(), color = MaterialTheme.colorScheme.error) }
    val progress = install.progress
    when {
        progress == null -> Button(onClick = { onInstall(dictionary) }) { Text(stringResource(R.string.dictionary_offer_download)) }
        // Tout est reçu : reste l'installation, sans durée connue.
        progress >= 1f -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        else -> LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun DictionaryArticle(entry: DictionaryEntry, onLookUp: (String) -> Unit) {
    val uriHandler = LocalUriHandler.current
    val linkColor = MaterialTheme.colorScheme.primary
    val definition = remember(entry, linkColor) {
        if (!entry.isHtml) {
            AnnotatedString(entry.definition)
        } else {
            AnnotatedString.fromHtml(
                withListMarkers(withInlineWordLists(entry.definition)),
                linkStyles = TextLinkStyles(SpanStyle(color = linkColor)),
                linkInteractionListener = LinkInteractionListener { link ->
                    val url = (link as? LinkAnnotation.Url)?.url.orEmpty()
                    val word = dictionaryLinkTarget(url)
                    if (word != null) onLookUp(word) else if (url.startsWith("http")) runCatching { uriHandler.openUri(url) }
                },
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xs)) {
        Text(entry.headword, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        Text(entry.dictionaryName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(definition, style = MaterialTheme.typography.bodyLarge) }
    }
}

/** Mot visé par un renvoi interne d'un article (`bword://mot`), ou `null` pour une autre adresse. */
internal fun dictionaryLinkTarget(url: String): String? {
    if (!url.startsWith("bword://", ignoreCase = true)) return null
    val raw = url.substring("bword://".length).trimEnd('/')
    // « + » est un caractère du mot, pas une espace : seul le codage en pourcentage est défait.
    return runCatching { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") }.getOrDefault(raw).takeIf { it.isNotBlank() }
}

private val WORD_LISTS = Regex("<p><b>((?:Synonym|Antonym|Derived Term)[^<]*)</b></p>\\s*<ol>((?:(?!<ol|</ol>).)*)</ol>", RegexOption.DOT_MATCHES_ALL)
private val LIST_ITEM = Regex("<li>(.*?)</li>", RegexOption.DOT_MATCHES_ALL)

/** Synonymes et dérivés tiennent sur une ligne : une liste numérotée, comme celle des sens, les ferait prendre pour des sens. */
internal fun withInlineWordLists(html: String): String = WORD_LISTS.replace(html) { match ->
    val words = LIST_ITEM.findAll(match.groupValues[2]).joinToString(", ") { it.groupValues[1].trim() }
    "<p><b>${match.groupValues[1]}</b><br>$words</p>"
}

private val HTML_TAG = Regex("<(/?)([a-zA-Z][a-zA-Z0-9]*)[^>]*>")

/**
 * Article dont les listes portent leurs repères et leurs retours à la ligne dans le texte :
 * `AnnotatedString.fromHtml` les ignore. Un numéro par sens, une puce ailleurs, un tiret dans une liste imbriquée.
 */
internal fun withListMarkers(html: String): String {
    /** Rang du dernier élément de chaque liste ouverte ; `null` pour une liste à puces. */
    val lists = ArrayDeque<Int?>()
    var pending: String? = null
    var isLineStarted = false
    val out = StringBuilder(html.length + 64)
    var cursor = 0

    // Le repère attend le premier texte : posé avant un <div>, il resterait seul sur sa ligne.
    fun appendText(text: String) {
        if (text.isNotBlank()) {
            pending?.let(out::append)
            pending = null
            isLineStarted = true
        }
        out.append(text)
    }
    fun breakLine() {
        if (isLineStarted) out.append("<br>")
        isLineStarted = false
    }
    for (tag in HTML_TAG.findAll(html)) {
        appendText(html.substring(cursor, tag.range.first))
        cursor = tag.range.last + 1
        val isClosing = tag.groupValues[1].isNotEmpty()
        val name = tag.groupValues[2].lowercase()
        if (name == "li" && !isClosing || name == "ol" || name == "ul") breakLine()
        when (name) {
            "br", "div", "p" -> isLineStarted = false
            "ol" -> if (isClosing) lists.removeLastOrNull() else lists.addLast(0)
            "ul" -> if (isClosing) lists.removeLastOrNull() else lists.addLast(null)
            "li" -> if (isClosing) {
                pending = null
            } else if (lists.isNotEmpty()) {
                val rank = lists.removeLast()?.plus(1)
                lists.addLast(rank)
                // Premier élément d'une liste imbriquée : il porte le numéro du sens qui la contient.
                if (pending == null) pending = if (lists.size > 1) "– " else if (rank != null) "$rank. " else "• "
            }
        }
        out.append(tag.value)
    }
    appendText(html.substring(cursor))
    return out.toString()
}
