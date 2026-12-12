package com.inktone.feature.library

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.inktone.domain.valueobject.ContentLanguage
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.fileSizeText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.Publication
import com.inktone.domain.model.genres
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.PublicationFormat
import java.util.Locale

/**
 * Popup d'actions par livre (UX §Bibliothèque état peuplé) — remplace
 * les points décoratifs (lot 2b.3). 4 actions : favori, épingler,
 * statut, détails, retirer. « Télécharger la couverture » retirée de la cible
 * (décision actée, voir UX_FLOW_DESIGN.md).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookActionsSheet(
    publication: Publication,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
    onSetReadingStatus: (Boolean) -> Unit,
    onShowDetails: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(bottom = InkToneSpacing.xxl)) {
            Text(
                publication.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm).semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Retour UX : le favori (cœur) a été retiré de la couverture et
            // déplacé ici — une action de plus dans le menu, jamais un
            // contrôle superposé encombrant.
            BookActionItem(
                label = stringResource(if (publication.isFavorite) R.string.book_favorite_remove else R.string.book_favorite_add),
                icon = AppSymbol.Favorite,
                selected = publication.isFavorite,
                onClick = { onDismiss(); onToggleFavorite() },
            )
            BookActionItem(
                label = stringResource(if (publication.isPinned) R.string.book_unpin else R.string.book_pin),
                icon = AppSymbol.Pin,
                selected = publication.isPinned,
                onClick = { onDismiss(); onTogglePin() },
            )
            val isRead = publication.finishedAt != null
            BookActionItem(
                label = stringResource(if (isRead) R.string.book_mark_unread else R.string.book_mark_read),
                icon = if (isRead) AppSymbol.VisibilityOff else AppSymbol.DoneAll,
                selected = isRead,
                onClick = { onDismiss(); onSetReadingStatus(!isRead) },
            )
            BookActionItem(
                label = stringResource(R.string.book_details),
                icon = AppSymbol.Info,
                onClick = { onDismiss(); onShowDetails() },
            )
            BookActionItem(
                label = stringResource(R.string.book_remove),
                icon = AppSymbol.Delete,
                onClick = { onDismiss(); onRequestDelete() },
            )
        }
    }
}

@Composable
private fun BookActionItem(label: String, icon: AppSymbol, onClick: () -> Unit, selected: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, contentDescription = null, selected = selected, modifier = Modifier.padding(end = InkToneSpacing.lg))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Confirmation de suppression — texte obligatoire (UX §Bibliothèque état
 * peuplé et §Marque-pages vue globale, cité deux fois dans la cible) :
 * action irréversible, précise explicitement que les marque-pages et
 * notes associés au livre seront également supprimés. Ne pas abréger.
 */
@Composable
fun DeleteConfirmationDialog(
    publicationTitle: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.book_remove_title, publicationTitle)) },
        text = {
            Text(stringResource(R.string.book_remove_message))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.book_remove_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
        },
    )
}

/**
 * Détails du livre — bottom sheet alimenté par les champs déjà présents
 * dans [Publication], aucune donnée à créer (UX §Bibliothèque état
 * peuplé).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailsSheet(
    publication: Publication,
    onDismiss: () -> Unit,
    // `null` : langue affichée sans pouvoir la changer (écran qui ne la gère pas).
    onChangeLanguage: ((ContentLanguage) -> Unit)? = null,
    // `null` : pas d'édition des métadonnées (écran qui n'y mène pas).
    onEditMetadata: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState()
    var showLanguageDialog by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .padding(horizontal = InkToneSpacing.xl)
                .padding(bottom = InkToneSpacing.xxl)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                publication.title.cleanedForDisplay(),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (!publication.subtitle.isNullOrBlank()) {
                Text(publication.subtitle!!, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(InkToneSpacing.sm))
            if (publication.authors.isNotEmpty()) DetailRow(stringResource(R.string.book_detail_authors), publication.authors.cleanedAuthorsForDisplay())
            publication.publisher?.let { DetailRow(stringResource(R.string.book_detail_publisher), it) }
            if (onEditMetadata != null) {
                EditableDetailRow(
                    stringResource(R.string.publication_info_field_title),
                    publication.title.cleanedForDisplay(),
                    onClick = onEditMetadata,
                )
            }
            val languageValue = languageForDisplay(publication.language, LocalConfiguration.current.locales[0]).resolve()
            if (onChangeLanguage != null) {
                EditableDetailRow(stringResource(R.string.book_detail_language), languageValue, onClick = { showLanguageDialog = true })
            } else {
                DetailRow(stringResource(R.string.book_detail_language), languageValue)
            }
            DetailRow(stringResource(R.string.book_detail_format), publication.format.name)
            DetailRow(stringResource(R.string.book_detail_size), fileSizeText(publication.fileSize).resolve())
            // Lot 12, tâche 12.12 — libellé conditionnel selon le format :
            // « Pages » pour un PDF (pagination fixe), « Chapitres » pour
            // EPUB/TXT (structure reflowable). pageCount et chapterCount
            // coïncident numériquement pour un PDF par construction
            // (décision actée 6 du plan) mais portent des intentions
            // différentes — on affiche pageCount pour un PDF car c'est
            // l'information que l'utilisateur attend.
            if (publication.format == PublicationFormat.PDF) {
                DetailRow(stringResource(R.string.book_detail_pages), (publication.pageCount ?: publication.chapterCount).toString())
            } else {
                DetailRow(stringResource(R.string.book_detail_chapters), publication.chapterCount.toString())
            }
            val genres = remember(publication.subjects) { publication.genres }
            if (genres.isNotEmpty()) DetailRow(stringResource(R.string.genres_title), genres.map { stringResource(it.labelRes) }.joinToString())
            DetailRow(stringResource(R.string.book_detail_imported), UiText.Date(publication.importDate, "yMMMd").resolve())
            if (!publication.description.isNullOrBlank()) {
                Spacer(Modifier.height(InkToneSpacing.sm))
                val description = publication.description!!
                Text(
                    remember(description) { descriptionForDisplay(description) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (showLanguageDialog && onChangeLanguage != null) {
        BookLanguageDialog(
            current = publication.contentLanguage,
            onConfirm = { language ->
                showLanguageDialog = false
                // Une langue déclarée « en-US » vaut déjà l'anglais : rien à réécrire.
                if (ContentLanguage.parse(publication.language) != language) onChangeLanguage(language)
            },
            onDismiss = { showLanguageDialog = false },
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = InkToneSpacing.sm)) {
        DetailLabel(label)
        Text(value, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Start)
    }
}

@Composable
private fun EditableDetailRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = stringResource(R.string.book_detail_change), role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DetailLabel(label)
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        AppIcon(AppSymbol.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DetailLabel(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.width(96.dp),
    )
}

/** Choix de la langue du livre parmi celles que l'app sait découper, lire et césurer. */
@Composable
internal fun BookLanguageDialog(
    current: ContentLanguage,
    onConfirm: (ContentLanguage) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(current) { mutableStateOf(current) }
    val locale = LocalConfiguration.current.locales[0]
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.book_language_title)) },
        text = {
            Column {
                Text(stringResource(R.string.book_language_explanation))
                Spacer(Modifier.height(InkToneSpacing.md))
                // Groupe à choix unique : TalkBack annonce « sélectionné » et « 1 sur 2 ».
                Column(Modifier.selectableGroup()) {
                    ContentLanguage.SUPPORTED.forEach { language ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = language == selected, role = Role.RadioButton, onClick = { selected = language }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = language == selected, onClick = null)
                            Text(languageDisplayName(language.code, locale), modifier = Modifier.padding(start = InkToneSpacing.sm))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text(stringResource(R.string.book_language_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) } },
    )
}

/**
 * Valeur de la ligne « Langue » : la langue dans laquelle le livre est traité, et
 * pourquoi quand ce n'est pas celle qu'il déclare ([Publication.contentLanguage]).
 */
internal fun languageForDisplay(declared: String?, locale: Locale): UiText {
    val language = ContentLanguage.parse(declared)
    val french = ContentLanguage.FRENCH.code
    return when {
        language == null -> UiText(R.string.book_language_default, languageDisplayName(french, locale))
        language.isSupported -> UiText.Verbatim(languageDisplayName(language.code, locale))
        // En cours de phrase : le nom tel que la langue l'écrit (« français », “French”).
        else -> UiText(
            R.string.book_language_read_in,
            languageDisplayName(language.code, locale),
            Locale.forLanguageTag(french).getDisplayLanguage(locale),
        )
    }
}

private val HTML_TAG = Regex("""<\s*/?\s*[A-Za-z][^>]*>""")

/**
 * Description des métadonnées (`dc:description`) prête à l'affichage.
 *
 * Beaucoup d'éditeurs y placent du XHTML (`<div>`, `<p>`, `<br/>`,
 * entités), que la fiche affichait tel quel. Le HTML est interprété ici, à
 * l'affichage, comme les autres nettoyages de métadonnées
 * (`MetadataDisplay.kt`) : la valeur d'origine reste intacte en base, et la
 * règle s'applique aux livres déjà importés. Un texte sans balise n'est pas
 * converti : l'interprétation HTML fusionnerait ses retours à la ligne.
 */
internal fun descriptionForDisplay(raw: String): AnnotatedString {
    if (!HTML_TAG.containsMatchIn(raw)) return AnnotatedString(raw.trim())
    val parsed = AnnotatedString.fromHtml(raw)
    val start = parsed.indexOfFirst { !it.isWhitespace() }
    if (start < 0) return AnnotatedString("")
    val end = parsed.indexOfLast { !it.isWhitespace() } + 1
    return parsed.subSequence(start, end)
}

/**
 * Code de langue des métadonnées (« fr », « en-GB ») en nom lisible
 * (« Français », « Anglais »). Un code que la plateforme ne connaît pas
 * est affiché tel quel plutôt que perdu.
 */
private fun languageDisplayName(code: String, locale: Locale): String {
    val name = Locale.forLanguageTag(code).getDisplayLanguage(locale)
    return if (name.isBlank() || name.equals(code, ignoreCase = true)) code
    else name.replaceFirstChar { it.titlecase(locale) }
}

