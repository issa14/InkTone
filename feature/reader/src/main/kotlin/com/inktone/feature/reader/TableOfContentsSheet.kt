package com.inktone.feature.reader

import androidx.compose.foundation.layout.heightIn
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.model.cleanedForDisplay

import com.inktone.core.designsystem.emphasized
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.res.stringResource
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.TableOfContentsEntry

/**
 * Tache 9bis.3.2 — TOC hierarchique : `TableOfContentsEntry.children`
 * (domaine) est aplati par [flattenWithDepth] pour l'indentation.
 *
 * Verifie contre un vrai EPUB a hierarchie NCX imbriquee sur 2 niveaux
 * (Tache 4.11, `TableOfContentsChildrenTest`, Gutenberg #17489 — Les
 * Miserables Tome I) : `children` EST peuple par le parseur reel
 * (`DocumentModelExtractor.toTocEntry`, recursif). L'ancien TODO
 * signalant ce point comme jamais verifie est donc perime — l'aplatissement
 * ci-dessous s'exerce sur de vraies donnees hierarchiques, pas seulement
 * sur la forme du modele.
 */
/** Entrées laissées visibles au-dessus de l'entrée en cours à l'ouverture. */
private const val CONTEXT_ENTRIES_ABOVE = 2

/**
 * Retient, en haut de liste, le reste d'un glissé vers le bas : sans cela, Material3 le transmet à la
 * feuille, qui se ferme dès 56 dp. La feuille se ferme par sa poignée, son titre, Retour ou hors d'elle.
 */
private val KeepSheetOpenAtListTop = object : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (available.y > 0f) Offset(0f, available.y) else Offset.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
        if (available.y > 0f) Velocity(0f, available.y) else Velocity.Zero
}

private data class FlatTocEntry(val entry: TableOfContentsEntry, val depth: Int)

private fun flattenWithDepth(entries: List<TableOfContentsEntry>, depth: Int = 0): List<FlatTocEntry> =
    entries.flatMap { entry -> listOf(FlatTocEntry(entry, depth)) + flattenWithDepth(entry.children, depth + 1) }

/**
 * Tâche 3c.2 — bottom sheet (`skipPartiallyExpanded = true`, sans quoi la
 * feuille s'ouvre à mi-écran et un sommaire hiérarchique long y est
 * tronqué à l'ouverture) : ne démonte plus le lecteur (avant ce lot,
 * `ReaderScreen` faisait `return@Column`, HUD compris, avant même
 * d'atteindre ce composable). Titre « Sommaire », comme le bouton qui
 * l'ouvre, y compris pour un livre à hiérarchie (Tome/Livre/Chapitre).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableOfContentsSheet(
    entries: List<TableOfContentsEntry>,
    currentChapterIndex: Int,
    onEntryClick: (TableOfContentsEntry) -> Unit,
    onClose: () -> Unit,
    currentOffset: Int = 0,
    anchors: Map<String, Int> = emptyMap(),
    // PDF : une entrée vise une page, dont le numéro s'affiche ; le panneau des vignettes reste à portée.
    isFixedPage: Boolean = false,
    onGoToPage: (() -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheetState) {
        TableOfContentsSheetContent(
            entries = entries,
            currentChapterIndex = currentChapterIndex,
            currentOffset = currentOffset,
            anchors = anchors,
            onEntryClick = onEntryClick,
            isFixedPage = isFixedPage,
            onGoToPage = onGoToPage,
        )
    }
}

@Composable
private fun TableOfContentsSheetContent(
    entries: List<TableOfContentsEntry>,
    currentChapterIndex: Int,
    currentOffset: Int,
    anchors: Map<String, Int>,
    onEntryClick: (TableOfContentsEntry) -> Unit,
    isFixedPage: Boolean,
    onGoToPage: (() -> Unit)?,
) {
    val listState = rememberLazyListState()
    val flatEntries = remember(entries) { flattenWithDepth(entries) }
    val currentFlatIndex = remember(flatEntries, currentChapterIndex, currentOffset, anchors) {
        val flat = flatEntries.map { it.entry }
        if (isFixedPage) currentPageTocEntryIndex(flat, currentChapterIndex)
        else currentTocEntryIndex(flat, currentChapterIndex, currentOffset, anchors)
    }

    // Ouvre sur le chapitre courant, précédé de deux
    // entrées : on voit d'où l'on vient, pas seulement où l'on est.
    LaunchedEffect(currentFlatIndex, flatEntries) {
        currentFlatIndex?.let { listState.scrollToItem((it - CONTEXT_ENTRIES_ABOVE).coerceAtLeast(0)) }
    }

    // Pas de flèche de retour : la feuille se ferme par sa poignée ou hors d'elle, comme les autres panneaux.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = InkToneSpacing.xl, end = InkToneSpacing.md),
    ) {
        Text(
            stringResource(R.string.reader_contents),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f).padding(vertical = InkToneSpacing.lg),
        )
        onGoToPage?.let { TextButton(onClick = it) { Text(stringResource(R.string.nav_go_to_page)) } }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxWidth()
            .nestedScroll(KeepSheetOpenAtListTop),
    ) {
        // Bug reel trouve en Tache 4.11 (crash IllegalArgumentException
        // "Key already used") : chapterIndex n'est PAS unique par entree
        // de TOC des qu'un livre reel a plusieurs ancres #fragment dans
        // la meme ressource de spine (Les Miserables Tome I : 153
        // entrees de TOC pour 6 chapitres). La position dans la liste
        // aplatie, elle, est toujours unique - c'est la seule cle valide
        // ici, meme si plusieurs entrees ciblent le meme chapitre.
        itemsIndexed(flatEntries, key = { index, _ -> index }) { position, flat ->
            val isCurrent = position == currentFlatIndex
            val currentChapterLabel = stringResource(R.string.nav_current_chapter)
            // Chapitres déjà lus en retrait, l'actuel en accent : la liste se lit comme une progression.
            val isRead = currentFlatIndex != null && position < currentFlatIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .height(IntrinsicSize.Min)
                    .clickable(onClickLabel = stringResource(R.string.nav_go_to_chapter)) { onEntryClick(flat.entry) },
            ) {
                // Repère de l'entrée en cours, dans la marge : même forme que la barre des surlignages.
                Box(
                    Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(if (isCurrent) MaterialTheme.colorScheme.primary else Color.Transparent),
                )
                Text(
                    text = flat.entry.title,
                    style = if (isCurrent) MaterialTheme.typography.bodyLarge.emphasized() else MaterialTheme.typography.bodyLarge,
                    color = when {
                        isCurrent -> MaterialTheme.colorScheme.primary
                        isRead -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { if (isCurrent) stateDescription = currentChapterLabel }
                        .padding(
                            start = InkToneSpacing.xl - 3.dp + (flat.depth * 16).dp,
                            top = InkToneSpacing.md + 2.dp,
                            bottom = InkToneSpacing.md + 2.dp,
                            end = if (isFixedPage) InkToneSpacing.md else InkToneSpacing.xl,
                        ),
                )
                if (isFixedPage) {
                    Text(
                        text = "${flat.entry.chapterIndex + 1}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .padding(end = InkToneSpacing.xl),
                    )
                }
            }
        }
    }
}

/**
 * Sommaire affiché : celui du livre, ou à défaut un par fichier, libellé comme la ligne de statut
 * (« Chapitre N ») ; sans lui, un EPUB sans sommaire exploitable ouvrait un panneau vide. Un PDF
 * garde son plan, même vide : « Aller à une page » y supplée.
 */
internal fun displayedTableOfContents(
    tableOfContents: List<TableOfContentsEntry>,
    chapters: List<Chapter>,
    isFixedPage: Boolean,
    bookTitle: String? = null,
    chapterFallbackTitle: (index: Int) -> String,
): List<TableOfContentsEntry> =
    if (tableOfContents.isNotEmpty() || isFixedPage) {
        tableOfContents
    } else {
        chapters.map { chapter ->
            // Le titre d'un fichier n'est souvent que celui du livre : il ne distingue rien.
            val title = chapter.title?.trim()?.takeIf { it.isNotEmpty() && !it.equals(bookTitle?.trim(), ignoreCase = true) }
            TableOfContentsEntry(title ?: chapterFallbackTitle(chapter.index), chapter.index)
        }
    }

/**
 * Rang, dans la liste aplatie, de l'entrée « en cours » (audit UX B5) : parmi les entrées du chapitre
 * courant, la dernière dont l'ancre précède ou égale [currentOffset]. Une entrée sans fragment, ou dont
 * l'ancre est inconnue, vaut le début du chapitre. Sans aucune ancre atteinte, la première entrée du
 * chapitre. Null si le sommaire n'a aucune entrée pour ce chapitre.
 */
internal fun currentTocEntryIndex(
    entries: List<TableOfContentsEntry>,
    currentChapterIndex: Int,
    currentOffset: Int,
    anchors: Map<String, Int>,
): Int? {
    var first: Int? = null
    var best: Int? = null
    entries.forEachIndexed { position, entry ->
        if (entry.chapterIndex != currentChapterIndex) return@forEachIndexed
        if (first == null) first = position
        val offset = entry.fragment?.let { anchors[it] } ?: 0
        if (offset <= currentOffset) best = position
    }
    return best ?: first
}

/**
 * Entrée « en cours » d'un sommaire de PDF : la dernière, dans l'ordre du sommaire,
 * qui commence au plus tard à la page lue. Une section couvre les pages jusqu'à la
 * suivante. Null avant la première entrée.
 */
internal fun currentPageTocEntryIndex(entries: List<TableOfContentsEntry>, currentPage: Int): Int? {
    var best: Int? = null
    var bestPage = -1
    entries.forEachIndexed { position, entry ->
        if (entry.chapterIndex in bestPage..currentPage) {
            best = position
            bestPage = entry.chapterIndex
        }
    }
    return best
}

/**
 * Titres du sommaire, de la racine à l'entrée la plus profonde atteinte à [offset] du chapitre
 * [chapterIndex] : « Tome 1 › Livre 2 › Chapitre 3 » situe un passage d'une intégrale, là où
 * « Chapitre 3 » revient dans chaque tome. L'entrée retenue est la dernière qui commence au plus
 * tard à cette position, même dans un chapitre précédent ; à position égale, la plus profonde.
 * Une racine qui ne fait que redire le titre du livre est omise. Vide avant la première entrée.
 */
internal fun tableOfContentsPath(
    entries: List<TableOfContentsEntry>,
    chapterIndex: Int,
    offset: Int,
    anchorsOf: (chapterIndex: Int) -> Map<String, Int>,
    bookTitle: String? = null,
): List<String> {
    val target = position(chapterIndex, offset)
    var best: List<TableOfContentsEntry> = emptyList()
    var bestPosition = Long.MIN_VALUE
    fun visit(entry: TableOfContentsEntry, ancestors: List<TableOfContentsEntry>) {
        val path = ancestors + entry
        if (entry.chapterIndex >= 0) {
            val entryPosition = position(entry.chapterIndex, entry.fragment?.let { anchorsOf(entry.chapterIndex)[it] } ?: 0)
            // Parcours en profondeur : à position égale, l'enfant, visité après son parent, l'emporte.
            if (entryPosition in bestPosition..target) {
                best = path
                bestPosition = entryPosition
            }
        }
        entry.children.forEach { visit(it, path) }
    }
    entries.forEach { visit(it, emptyList()) }
    val titles = best.map { it.title.cleanedForDisplay() }.filter { it.isNotEmpty() }
    val book = bookTitle?.cleanedForDisplay()?.lowercase().orEmpty()
    val root = titles.firstOrNull()?.lowercase()
    val rootRepeatsBook = titles.size > 1 && root != null && book.isNotEmpty() && (book.contains(root) || root.contains(book))
    return if (rootRepeatsBook) titles.drop(1) else titles
}

private fun position(chapterIndex: Int, offset: Int): Long = chapterIndex.toLong() shl 32 or offset.toLong()
