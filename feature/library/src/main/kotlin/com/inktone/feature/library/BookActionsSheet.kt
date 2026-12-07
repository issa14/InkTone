package com.inktone.feature.library

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.inktone.core.designsystem.formatFileSize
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.domain.model.Publication
import com.inktone.domain.model.genres
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.domain.model.PublicationFormat
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Popup d'actions par livre (UX §Bibliothèque état peuplé) — remplace
 * les points décoratifs (lot 2b.3). 4 actions : favori, épingler,
 * détails, retirer. « Télécharger la couverture » retirée de la cible
 * (décision actée, voir UX_FLOW_DESIGN.md).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookActionsSheet(
    publication: Publication,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePin: () -> Unit,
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
                label = if (publication.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                icon = AppSymbol.Favorite,
                selected = publication.isFavorite,
                onClick = { onDismiss(); onToggleFavorite() },
            )
            BookActionItem(
                label = if (publication.isPinned) "Détacher" else "Épingler",
                icon = AppSymbol.Pin,
                selected = publication.isPinned,
                onClick = { onDismiss(); onTogglePin() },
            )
            BookActionItem(
                label = "Détails du livre",
                icon = AppSymbol.Info,
                onClick = { onDismiss(); onShowDetails() },
            )
            BookActionItem(
                label = "Retirer de la bibliothèque",
                icon = AppSymbol.Delete,
                onClick = { onDismiss(); onRequestDelete() },
            )
        }
    }
}

@Composable
private fun BookActionItem(label: String, icon: AppSymbol, onClick: () -> Unit, selected: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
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
        title = { Text("Retirer « $publicationTitle » ?") },
        text = {
            Text(
                "Ses signets et ses notes seront aussi supprimés. Le fichier d'origine reste sur votre téléphone.",
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Retirer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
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
            if (publication.authors.isNotEmpty()) DetailRow("Auteurs", publication.authors.cleanedAuthorsForDisplay())
            publication.publisher?.let { DetailRow("Éditeur", it) }
            val languageValue = languageForDisplay(publication.language)
            if (onChangeLanguage != null) {
                EditableDetailRow("Langue", languageValue, onClick = { showLanguageDialog = true })
            } else {
                DetailRow("Langue", languageValue)
            }
            DetailRow("Format", publication.format.name)
            DetailRow("Taille", formatFileSize(publication.fileSize))
            // Lot 12, tâche 12.12 — libellé conditionnel selon le format :
            // « Pages » pour un PDF (pagination fixe), « Chapitres » pour
            // EPUB/TXT (structure reflowable). pageCount et chapterCount
            // coïncident numériquement pour un PDF par construction
            // (décision actée 6 du plan) mais portent des intentions
            // différentes — on affiche pageCount pour un PDF car c'est
            // l'information que l'utilisateur attend.
            if (publication.format == PublicationFormat.PDF) {
                DetailRow("Pages", (publication.pageCount ?: publication.chapterCount).toString())
            } else {
                DetailRow("Chapitres", publication.chapterCount.toString())
            }
            val genres = remember(publication.subjects) { publication.genres }
            if (genres.isNotEmpty()) DetailRow("Genres", genres.map { stringResource(it.labelRes) }.joinToString())
            DetailRow("Importé le", DateFormat.getDateInstance().format(Date(publication.importDate)))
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
            .clickable(onClickLabel = "Changer", role = Role.Button, onClick = onClick),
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Langue du livre") },
        text = {
            Column {
                Text("Sert à découper les phrases, choisir la voix et couper les mots en fin de ligne.")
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
                            Text(languageDisplayName(language.code), modifier = Modifier.padding(start = InkToneSpacing.sm))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text("Valider") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/**
 * Valeur de la ligne « Langue » : la langue dans laquelle le livre est traité, et
 * pourquoi quand ce n'est pas celle qu'il déclare ([Publication.contentLanguage]).
 */
internal fun languageForDisplay(declared: String?): String {
    val language = ContentLanguage.parse(declared)
    val french = languageDisplayName(ContentLanguage.FRENCH.code)
    return when {
        language == null -> "$french (par défaut)"
        language.isSupported -> languageDisplayName(language.code)
        else -> "${languageDisplayName(language.code)}, lu en ${french.lowercase(Locale.FRENCH)}"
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
private fun languageDisplayName(code: String): String {
    val name = Locale.forLanguageTag(code).getDisplayLanguage(Locale.FRENCH)
    return if (name.isBlank() || name.equals(code, ignoreCase = true)) code
    else name.replaceFirstChar { it.titlecase(Locale.FRENCH) }
}

