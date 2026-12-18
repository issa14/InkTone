package com.inktone.feature.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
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
    // `null` : écran sans feuille des étiquettes, l'action n'est pas proposée.
    onEditTags: (() -> Unit)? = null,
    // `null` : hors des listes de l'écran Genres, l'action n'est pas proposée.
    onEditGenres: (() -> Unit)? = null,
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
private fun BookActionItem(
    label: String,
    icon: AppSymbol,
    onClick: () -> Unit,
    selected: Boolean = false,
    supporting: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, contentDescription = null, selected = selected, modifier = Modifier.padding(end = InkToneSpacing.lg))
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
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
            // La fiche se lit ; un seul crayon mène à l'écran qui corrige tout le livre.
            Row(verticalAlignment = Alignment.Top) {
                DetailsCover(publication)
                Spacer(Modifier.width(InkToneSpacing.md))
                Text(
                    publication.title.cleanedForDisplay(),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = InkToneSpacing.sm)
                        .semantics { heading() },
                )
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
            if (!publication.subtitle.isNullOrBlank()) {
                Text(publication.subtitle!!, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(InkToneSpacing.sm))
            if (publication.authors.isNotEmpty()) DetailRow(stringResource(R.string.book_detail_authors), publication.authors.cleanedAuthorsForDisplay())
            publication.publisher?.let { DetailRow(stringResource(R.string.book_detail_publisher), it) }
            (publication.seriesDisplayName ?: publication.seriesName)?.let { series ->
                val volume = tomeLabel(publication.seriesEffectiveIndex)
                DetailRow(
                    stringResource(R.string.book_detail_series),
                    if (volume == null) series else stringResource(R.string.book_detail_series_value, series, volume),
                )
            }
            DetailRow(
                stringResource(R.string.book_detail_language),
                languageForDisplay(publication.language, LocalConfiguration.current.locales[0]).resolve(),
            )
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
            val genres = remember(publication.subjects, publication.chosenGenres) { publication.genres }
            if (genres.isNotEmpty()) DetailRow(stringResource(R.string.genres_title), genres.map { stringResource(it.labelRes) }.joinToString())
            if (publication.tags.isNotEmpty()) DetailRow(stringResource(R.string.book_detail_tags), publication.tags.joinToString())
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
            OnlineMetadataAction(publication)
        }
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
private fun DetailLabel(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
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

/**
 * Couverture de la fiche. Un appui ouvre la galerie ; sur une couverture déjà choisie, il propose
 * aussi de revenir à celle du livre. Sans [LocalCoverChoice], simple illustration.
 */
@Composable
private fun DetailsCover(publication: Publication) {
    val chooser = LocalCoverChoice.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) chooser?.choose(publication.id, uri.toString())
    }
    var showMenu by remember { mutableStateOf(false) }
    fun pick() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    val changeLabel = stringResource(R.string.cover_choice_change)
    Box(
        Modifier
            .width(DetailsCoverWidth)
            .then(if (chooser != null) Modifier.semantics { contentDescription = changeLabel } else Modifier),
    ) {
        BookCover(
            publication = publication,
            onClick = if (chooser == null) null else { { if (publication.hasChosenCover) showMenu = true else pick() } },
            onToggleFavorite = {},
            modifier = Modifier.fillMaxWidth(),
            showTitle = false,
            showOverlays = false,
            decodeWidth = DetailsCoverWidth,
            elevation = 0.dp,
        )
        if (chooser != null) {
            // Témoin que la couverture se change ; l'appui est porté par la couverture.
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(InkToneSpacing.xs)
                    .size(24.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(AppSymbol.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text(changeLabel) }, onClick = { showMenu = false; pick() })
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.cover_choice_restore)) },
                    onClick = { showMenu = false; chooser.restore(publication.id) },
                )
            }
        }
    }
}
