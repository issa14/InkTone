package com.inktone.feature.reader

import com.inktone.domain.model.excerptForDisplay
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.widget.Toast
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneEmptyState
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.Bookmark
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import com.inktone.domain.valueobject.positionLabel

/**
 * Tâche 3c.3 — remplace `BookmarkListSheet` (liste de signets plein
 * écran, aucun onglet). Panneau latéral s'ouvrant depuis la gauche,
 * ≈85 % de la largeur (`UX_FLOW_DESIGN.md` § Marque-pages — panneau
 * latéral), reste de l'écran visible en scrim assombri — le lecteur
 * n'est jamais démonté (contrairement à l'ancien `return@Column`).
 *
 * Trois onglets : Signets / Surlignages / Notes — tous dérivés de
 * l'état déjà présent (`bookmarks`, `annotations`), aucune nouvelle
 * source de données. Le signet de la page se pose depuis la barre du haut
 * du Lecteur ; le bouton qui le doublait ici est retiré (retour Issa,
 * vérification P2-9).
 */
private enum class BookmarkPanelTab(val label: String) {
    // Dans l'ordre du bouton qui ouvre le panneau (« Signets ») ; les notes
    // sont des surlignages annotés, elles viennent après eux.
    BOOKMARKS("Signets"),
    HIGHLIGHTS("Surlignages"),
    NOTES("Notes"),
}

@Composable
fun BookmarkPanel(
    bookmarks: List<Bookmark>,
    annotations: List<Annotation>,
    onBookmarkClick: (Bookmark) -> Unit,
    onAnnotationClick: (Annotation) -> Unit,
    onClose: () -> Unit,
    // Lot 22, tâche 11 — édition de note et suppression depuis ce panneau
    // (jusqu'ici en lecture seule). `onEditAnnotationNote` ne concerne que
    // l'onglet Notes ; la suppression s'applique aux trois onglets.
    onDeleteAnnotation: (Annotation) -> Unit,
    onEditAnnotationNote: (Annotation) -> Unit,
    onDeleteBookmark: (Bookmark) -> Unit,
    onEditBookmarkNote: (Bookmark) -> Unit,
) {
    // Lot 24, tâche 7 — `pagerState.currentPage` devient la seule source de
    // vérité de l'onglet actif (remplace l'ancien `selectedTab` local) :
    // un tap sur un onglet fait défiler le pager (`animateScrollToPage`),
    // un swipe avance le pager directement — jamais deux états à
    // resynchroniser manuellement (pas de LaunchedEffect en boucle).
    val notes = remember(annotations) { annotations.filter { !it.content.isNullOrBlank() } }
    val highlights = remember(annotations) { annotations.sortedByDescending { it.createdAt } }
    // S'ouvre sur le premier onglet qui a quelque chose à montrer.
    val initialTab = when {
        bookmarks.isNotEmpty() -> BookmarkPanelTab.BOOKMARKS
        highlights.isNotEmpty() -> BookmarkPanelTab.HIGHLIGHTS
        else -> BookmarkPanelTab.BOOKMARKS
    }
    val pagerState = rememberPagerState(initialPage = initialTab.ordinal) { BookmarkPanelTab.entries.size }
    val coroutineScope = rememberCoroutineScope()

    // Suppression confirmée, comme dans la vue globale « Marque-pages et
    // notes » : la corbeille est voisine du crayon, et une note rédigée
    // partait sur un seul tap mal placé, sans retour possible.
    var pendingDeletion by remember { mutableStateOf<PendingDeletion?>(null) }
    pendingDeletion?.let { pending ->
        DeleteItemDialog(
            label = pending.label,
            onConfirm = {
                pendingDeletion = null
                when (pending) {
                    is PendingDeletion.OfAnnotation -> onDeleteAnnotation(pending.annotation)
                    is PendingDeletion.OfBookmark -> onDeleteBookmark(pending.bookmark)
                }
            },
            onDismiss = { pendingDeletion = null },
        )
    }
    val requestAnnotationDeletion: (Annotation) -> Unit = { pendingDeletion = PendingDeletion.OfAnnotation(it) }
    val requestBookmarkDeletion: (Bookmark) -> Unit = { pendingDeletion = PendingDeletion.OfBookmark(it) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Scrim : le reste de l'écran de lecture reste visible en dessous,
        // assombri — un tap dessus referme le panneau, comme un
        // ModalBottomSheet le ferait pour son propre scrim.
        AnimatedVisibility(
            visible = true,
            // P5 — durée du système de design. Ces animations étaient écrites
            // en dur (200 ms) et ne respectaient AUCUN réglage de mouvement
            // réduit ; `Motion.tween` l'applique par construction.
            enter = fadeIn(Motion.tween()),
            exit = fadeOut(Motion.tween()),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.4f))
                    .clickable(onClick = onClose),
            )
        }

        AnimatedVisibility(
            visible = true,
            enter = slideInHorizontally(Motion.tween()) { -it },
            exit = slideOutHorizontally(Motion.tween()) { -it },
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .fillMaxHeight(),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        // Dialog edge-to-edge (decorFitsSystemWindows=false) :
                        // la barre de statut et la barre de navigation
                        // mordaient sur le panneau (titre coupé en haut,
                        // bouton sous la barre de navigation en bas).
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(InkToneSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onClose) {
                            AppIcon(AppSymbol.Back,  contentDescription = "Fermer les signets")
                        }
                        Text("Signets et notes", style = MaterialTheme.typography.titleLarge)
                    }

                    TabRow(selectedTabIndex = pagerState.currentPage) {
                        BookmarkPanelTab.entries.forEach { tab ->
                            Tab(
                                selected = pagerState.currentPage == tab.ordinal,
                                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(tab.ordinal) } },
                                // Par défaut, un onglet inactif garde la couleur de l'actif.
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = {
                                    // « Surlignages »/« Signets » ne
                                    // tenaient pas sur une ligne : force une
                                    // seule ligne, police réduite d'un cran.
                                    Text(
                                        tab.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                            )
                        }
                    }

                    // Lot 24, tâche 7 — contenu swipeable, occupe tout
                    // l'espace restant. Reprend tel quel le `when` déjà
                    // existant (Tâche 3c.3), aucune reprise des composables
                    // `*Tab`.
                    HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
                        when (BookmarkPanelTab.entries[page]) {
                            BookmarkPanelTab.NOTES -> NotesTab(notes, onAnnotationClick, requestAnnotationDeletion, onEditAnnotationNote)
                            BookmarkPanelTab.HIGHLIGHTS -> HighlightsTab(highlights, onAnnotationClick, requestAnnotationDeletion, onEditAnnotationNote)
                            BookmarkPanelTab.BOOKMARKS -> BookmarksTab(bookmarks, onBookmarkClick, requestBookmarkDeletion, onEditBookmarkNote)
                        }
                    }

                }
            }
        }
    }
}

@Composable
private fun NotesTab(
    notes: List<Annotation>,
    onClick: (Annotation) -> Unit,
    onDelete: (Annotation) -> Unit,
    onEdit: (Annotation) -> Unit,
) {
    if (notes.isEmpty()) {
        EmptyTabMessage(AppSymbol.Note, "Aucune note pour ce livre", "Sélectionnez un passage, puis touchez « Note ».")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(notes, key = { it.id }) { annotation ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClick(annotation) }
                    .padding(start = InkToneSpacing.lg, top = InkToneSpacing.md, bottom = InkToneSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        annotation.content.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    annotation.excerpt?.takeIf { it.isNotBlank() }?.let { excerpt ->
                        Spacer(Modifier.height(InkToneSpacing.xs))
                        Text(
                            excerpt.excerptForDisplay(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(InkToneSpacing.xs))
                    Text(
                        "${annotation.startLocator.positionLabel()} · ${formatAnnotationDate(annotation.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RowActionsMenu(
                    contentDescription = "Actions sur la note",
                    editLabel = "Modifier la note",
                    onEdit = { onEdit(annotation) },
                    copyText = annotation.excerpt,
                    onDelete = { onDelete(annotation) },
                )
            }
        }
    }
}

@Composable
private fun HighlightsTab(
    highlights: List<Annotation>,
    onClick: (Annotation) -> Unit,
    onDelete: (Annotation) -> Unit,
    onEdit: (Annotation) -> Unit,
) {
    if (highlights.isEmpty()) {
        EmptyTabMessage(AppSymbol.Highlight, "Aucun surlignage pour ce livre", "Sélectionnez un passage, puis touchez « Surligner ».")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(highlights, key = { it.id }) { annotation ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // Sans hauteur intrinsèque, la barre de couleur (fillMaxHeight) mesurait 0.
                    .height(IntrinsicSize.Min)
                    .clickable { onClick(annotation) }
                    .padding(start = InkToneSpacing.lg, top = InkToneSpacing.md, bottom = InkToneSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Barre de couleur verticale (cible confirmée) — hauteur
                // étirée sur tout le bloc extrait+métadonnées, pas de fond
                // coloré derrière le texte (contrairement au surlignage
                // rendu dans le texte du chapitre lui-même).
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(annotation.color.toComposeColor()),
                )
                Spacer(Modifier.width(InkToneSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        annotation.excerpt?.takeIf { it.isNotBlank() }?.excerptForDisplay()
                            ?: annotation.startLocator.positionLabel(),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(InkToneSpacing.xs))
                    Text(
                        "${annotation.startLocator.positionLabel()} · ${formatAnnotationDate(annotation.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RowActionsMenu(
                    contentDescription = "Actions sur le surlignage",
                    // Un surlignage sans note en reçoit une : il rejoint alors l'onglet Notes.
                    editLabel = if (annotation.content.isNullOrBlank()) "Ajouter une note" else "Modifier la note",
                    onEdit = { onEdit(annotation) },
                    copyText = annotation.excerpt,
                    onDelete = { onDelete(annotation) },
                )
            }
        }
    }
}

@Composable
private fun BookmarksTab(
    bookmarks: List<Bookmark>,
    onClick: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onEdit: (Bookmark) -> Unit,
) {
    if (bookmarks.isEmpty()) {
        EmptyTabMessage(AppSymbol.Bookmark, "Aucun signet pour ce livre", "Touchez l'icône signet en haut de la page.")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(bookmarks, key = { it.id }) { bookmark ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClick(bookmark) }
                    .padding(start = InkToneSpacing.lg, top = InkToneSpacing.md, bottom = InkToneSpacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIcon(AppSymbol.Bookmark,  contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(InkToneSpacing.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        bookmark.title?.takeIf { it.isNotBlank() }?.excerptForDisplay() ?: bookmark.locator.positionLabel(),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Position toujours affichée : le titre est un extrait, pas un repère.
                    Text(
                        "${bookmark.locator.positionLabel()} · ${formatAnnotationDate(bookmark.createdAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Lot 21, tâche 5 — la note du signet est visible dans
                    // le panneau (saisie optionnelle à la création).
                    bookmark.note?.takeIf { it.isNotBlank() }?.let { note ->
                        Spacer(Modifier.height(InkToneSpacing.xs))
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                RowActionsMenu(
                    contentDescription = "Actions sur le signet",
                    editLabel = if (bookmark.note.isNullOrBlank()) "Ajouter une note" else "Modifier la note",
                    onEdit = { onEdit(bookmark) },
                    copyText = bookmark.title,
                    onDelete = { onDelete(bookmark) },
                )
            }
        }
    }
}

private sealed interface PendingDeletion {
    val label: String

    data class OfAnnotation(val annotation: Annotation) : PendingDeletion {
        override val label: String
            get() = if (annotation.content.isNullOrBlank()) "ce surlignage" else "cette note"
    }

    data class OfBookmark(val bookmark: Bookmark) : PendingDeletion {
        override val label: String get() = "ce signet"
    }
}

/** Même texte que la vue globale (`LibraryItemsScreen.DeleteLibraryItemDialog`). */
@Composable
internal fun DeleteItemDialog(label: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Supprimer $label ?") },
        text = { Text("Cette action est irréversible.") },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Supprimer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

@Composable
private fun EmptyTabMessage(icon: AppSymbol, title: String, hint: String) {
    InkToneEmptyState(icon = icon, title = title, message = hint)
}

/**
 * Actions d'une ligne derrière un seul bouton : un crayon et une corbeille
 * permanents sur chaque ligne chargeaient la liste. « Copier le passage »
 * n'apparaît que si la ligne porte un extrait.
 */
@Composable
private fun RowActionsMenu(
    contentDescription: String,
    editLabel: String,
    onEdit: () -> Unit,
    copyText: String?,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    Box {
        IconButton(onClick = { expanded = true }) {
            AppIcon(AppSymbol.MoreActions, contentDescription = contentDescription, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(editLabel) },
                leadingIcon = { AppIcon(AppSymbol.Edit, contentDescription = null) },
                onClick = { expanded = false; onEdit() },
            )
            val passage = copyText?.takeIf { it.isNotBlank() }?.excerptForDisplay()
            if (passage != null) {
                DropdownMenuItem(
                    text = { Text("Copier le passage") },
                    leadingIcon = { AppIcon(AppSymbol.Copy, contentDescription = null) },
                    onClick = {
                        expanded = false
                        clipboardManager.setText(AnnotatedString(passage))
                        // Même retour que « Copier » dans la sélection du texte.
                        Toast.makeText(context, "Passage copié", Toast.LENGTH_SHORT).show()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Supprimer") },
                leadingIcon = { AppIcon(AppSymbol.Delete, contentDescription = null) },
                onClick = { expanded = false; onDelete() },
            )
        }
    }
}

/** Format cible confirmé (`UX_FLOW_DESIGN.md` § Surlignages) : `25 déc. 2025`. */
private val annotationDateFormatter = SimpleDateFormat("d MMM yyyy", Locale.FRANCE)

private fun formatAnnotationDate(epochMillis: Long): String = annotationDateFormatter.format(epochMillis)
