package com.inktone.feature.library

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.ui.R as UiR
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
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
    // `null` : écran sans feuille des étiquettes, l'action n'est pas proposée.
    onEditTags: (() -> Unit)? = null,
    // `null` : hors des listes de l'écran Genres, l'action n'est pas proposée.
    onEditGenres: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.padding(bottom = InkToneSpacing.xxl)) {
            // L'en-tête est l'entrée vers la fiche : pas de ligne « Détails » de plus dans la liste.
            ActionsHeader(publication, onShowDetails = { onDismiss(); onShowDetails() })
            HorizontalDivider(Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm))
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
            if (onEditTags != null) {
                BookActionItem(
                    label = stringResource(R.string.book_tags),
                    icon = AppSymbol.Label,
                    selected = publication.tags.isNotEmpty(),
                    // Les étiquettes déjà posées se lisent sans ouvrir la feuille.
                    supporting = publication.tags.joinToString().takeIf { it.isNotEmpty() },
                    onClick = { onDismiss(); onEditTags() },
                )
            }
            if (onEditGenres != null) {
                val genres = remember(publication.subjects, publication.chosenGenres) { publication.genres }
                BookActionItem(
                    label = stringResource(R.string.genres_title),
                    icon = AppSymbol.Category,
                    supporting = genres.map { stringResource(it.labelRes) }.joinToString().takeIf { it.isNotEmpty() },
                    onClick = { onDismiss(); onEditGenres() },
                )
            }
            val exportLauncher = LocalAnnotationsExport.current
            if (exportLauncher != null) {
                val hasAnnotations by remember(exportLauncher, publication.id) { exportLauncher.hasAnnotations(publication.id) }
                    .collectAsStateWithLifecycle(initialValue = false)
                if (hasAnnotations) {
                    BookActionItem(
                        label = stringResource(UiR.string.annotations_export),
                        icon = AppSymbol.Download,
                        onClick = { onDismiss(); exportLauncher.open(publication.id) },
                    )
                }
            }
            // Irréversible : à l'écart et en rouge, pour qu'un appui distrait n'y mène pas.
            HorizontalDivider(Modifier.padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.sm))
            BookActionItem(
                label = stringResource(R.string.book_remove),
                icon = AppSymbol.Delete,
                color = MaterialTheme.colorScheme.error,
                onClick = { onDismiss(); onRequestDelete() },
            )
        }
    }
}

/** Couverture, titre et auteur ; un appui ouvre la fiche du livre, que l'icône « i » annonce. */
@Composable
private fun ActionsHeader(publication: Publication, onShowDetails: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.book_details), onClick = onShowDetails)
            .padding(start = InkToneSpacing.xl, end = InkToneSpacing.lg, top = InkToneSpacing.xs, bottom = InkToneSpacing.md)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookCover(
            publication = publication,
            onClick = null,
            onToggleFavorite = {},
            modifier = Modifier.width(ActionsCoverWidth),
            showTitle = false,
            showOverlays = false,
            decodeWidth = ActionsCoverWidth,
            elevation = 0.dp,
        )
        Spacer(Modifier.width(InkToneSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(
                publication.title.cleanedForDisplay(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (publication.authors.isNotEmpty()) {
                Text(
                    publication.authors.cleanedAuthorsForDisplay(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(InkToneSpacing.md))
        AppIcon(AppSymbol.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val ActionsCoverWidth = 44.dp

@Composable
private fun BookActionItem(
    label: String,
    icon: AppSymbol,
    onClick: () -> Unit,
    selected: Boolean = false,
    supporting: String? = null,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, contentDescription = null, selected = selected, tint = color, modifier = Modifier.padding(end = InkToneSpacing.lg))
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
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
    // `null` : pas d'édition des métadonnées (écran qui n'y mène pas), donc pas de crayon.
    onEditMetadata: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .padding(horizontal = InkToneSpacing.xl)
                .padding(bottom = InkToneSpacing.xxl)
                .verticalScroll(rememberScrollState()),
        ) {
            // La fiche se lit ; un seul crayon mène à l'écran qui corrige tout le livre, couverture comprise.
            DetailsHeader(publication, onEditMetadata)
            if (!publication.description.isNullOrBlank()) {
                val description = publication.description!!
                DetailsSectionTitle(stringResource(R.string.book_detail_summary))
                Text(
                    remember(description) { descriptionForDisplay(description) },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            DetailsSectionTitle(stringResource(R.string.book_detail_section_details))
            publication.publisher?.let { DetailRow(stringResource(R.string.book_detail_publisher), it) }
            DetailRow(
                stringResource(R.string.book_detail_language),
                languageForDisplay(publication.language, LocalConfiguration.current.locales[0]).resolve(),
            )
            val genres = remember(publication.subjects, publication.chosenGenres) { publication.genres }
            if (genres.isNotEmpty()) DetailRow(stringResource(R.string.genres_title), genres.map { stringResource(it.labelRes) }.joinToString())
            if (publication.tags.isNotEmpty()) DetailRow(stringResource(R.string.book_detail_tags), publication.tags.joinToString())
            DetailRow(stringResource(R.string.book_detail_format), formatSummary(publication))
            DetailRow(stringResource(R.string.book_detail_imported), UiText.Date(publication.importDate, "yMMMd").resolve())
        }
    }
}

/** Identité du livre : couverture, titre, auteur et série ; le crayon de correction à droite. */
@Composable
private fun DetailsHeader(publication: Publication, onEditMetadata: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.Top) {
        BookCover(
            publication = publication,
            onClick = null,
            onToggleFavorite = {},
            modifier = Modifier.width(DetailsCoverWidth),
            showTitle = false,
            showOverlays = false,
            decodeWidth = DetailsCoverWidth,
            elevation = 0.dp,
        )
        Spacer(Modifier.width(InkToneSpacing.md))
        Column(
            Modifier
                .weight(1f)
                .padding(top = InkToneSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xs),
        ) {
            Text(
                publication.title.cleanedForDisplay(),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (!publication.subtitle.isNullOrBlank()) {
                Text(publication.subtitle!!, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (publication.authors.isNotEmpty()) {
                Text(publication.authors.cleanedAuthorsForDisplay(), style = MaterialTheme.typography.titleMedium)
            }
            (publication.seriesDisplayName ?: publication.seriesName)?.let { series ->
                val volume = tomeLabel(publication.seriesEffectiveIndex)
                Text(
                    if (volume == null) series else stringResource(R.string.book_detail_series_value, series, volume),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (onEditMetadata != null) {
            IconButton(onClick = onEditMetadata) {
                AppIcon(
                    AppSymbol.Edit,
                    contentDescription = stringResource(R.string.book_detail_edit),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DetailsSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier
            .padding(top = InkToneSpacing.xl, bottom = InkToneSpacing.sm)
            .semantics { heading() },
    )
}

/** « EPUB · 1,7 Mo · 18 chapitres » ; pages pour un PDF, dont la pagination est fixe (Lot 12, 12.12). */
@Composable
private fun formatSummary(publication: Publication): String {
    val count = if (publication.format == PublicationFormat.PDF) {
        val pages = publication.pageCount ?: publication.chapterCount
        pluralStringResource(R.plurals.book_detail_page_count, pages, pages)
    } else {
        pluralStringResource(R.plurals.book_detail_chapter_count, publication.chapterCount, publication.chapterCount)
    }
    return listOf(publication.format.name, fileSizeText(publication.fileSize).resolve(), count).joinToString(" · ")
}

/** Ligne de consultation : discrète, serrée, le libellé en retrait de la valeur. */
@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = InkToneSpacing.xs)) {
        DetailLabel(label)
        Text(value, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Start)
    }
}

@Composable
private fun DetailLabel(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.width(96.dp),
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
internal fun languageDisplayName(code: String, locale: Locale): String {
    val name = Locale.forLanguageTag(code).getDisplayLanguage(locale)
    return if (name.isBlank() || name.equals(code, ignoreCase = true)) code
    else name.replaceFirstChar { it.titlecase(locale) }
}

private val DetailsCoverWidth = 72.dp

