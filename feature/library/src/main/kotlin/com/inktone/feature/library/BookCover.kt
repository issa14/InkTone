package com.inktone.feature.library

import com.inktone.core.designsystem.InkToneShapes
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.NarrativeAccentFamily
import com.inktone.core.designsystem.reducedMotionDuration

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ripple
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.graphics.Bitmap
import com.inktone.core.designsystem.rememberAppHaptics
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.ui.percentText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.Publication
import com.inktone.domain.model.cleanedAuthorsForDisplay
import java.io.File

/**
 * Carte de couverture de bibliothèque — image réelle (Coil) ou dégradé
 * de repli par hash du titre, badge de progression, menu d'actions.
 *
 * Pattern legacy porté et amélioré :
 * - Couverture via Coil (`AsyncImage` + `crossfade`) depuis `coverUri`
 * - Repli : dégradé déterministe basé sur `title.hashCode()`
 * - Progression : sous la couverture, par [CoverProgressLine]
 * - Menu d'actions : ⋮ blanc nu sur halo fondu, ou appui long
 * - Favori : badge cœur plein affiché UNIQUEMENT quand le livre est
 *   favori (coin supérieur droit) ; la bascule vit dans le menu
 *   3-points (« Ajouter aux favoris » / « Retirer des favoris »)
 * - Accessibilité : `contentDescription` sur le badge et le menu
 *
 * @param progressPercent  0..100, calculé par l'appelant à partir de
 *   [ReadingState]. Si 0, le badge est masqué.
 * @param showTitle  affiche le titre sous la couverture (désactivé
 *   en mode GRID_COVERS_ONLY)
 * @param showOverlays  progression et témoins posés sur la couverture,
 *   appui long — désactivés pour la miniature du mode Liste
 *   ([PublicationListRow] porte ses propres contrôles, lot 2b.4).
 * @param physicalBookFinish  ajoute la lumière et le pli du dos à la couverture héro.
 */
@Composable
fun BookCover(
    publication: Publication,
    // `null` quand la couverture est une simple vignette d'une ligne cliquable :
    // un `clickable` vide consommait l'appui, la ligne ne le recevait jamais.
    onClick: (() -> Unit)?,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    progressPercent: Int = 0,
    // Livre entamé : sa progression peut être inconnue (longueurs de
    // chapitres pas encore calculées) sans qu'il soit « non commencé ».
    isStarted: Boolean = progressPercent > 0,
    showTitle: Boolean = true,
    showOverlays: Boolean = true,
    onTogglePin: () -> Unit = {},
    onDelete: () -> Unit = {},
    onSetReadingStatus: (Boolean) -> Unit = {},
    // Largeur affichée de la couverture, connue d'avance par la grille.
    decodeWidth: Dp = CoverDecodeWidth,
    elevation: Dp = CoverDefaultElevation,
    // Coupé dans les longues listes : pendant un défilement rapide, toute la rangée entrante
    // apparaissait délavée, en plein fondu, et le défilement paraissait en retard.
    crossfade: Boolean = true,
    // Remplace l'ouverture du menu à l'appui long (sélection multiple de Livres).
    onLongClick: (() -> Unit)? = null,
    // `null` hors sélection ; sinon la couverture porte une coche, et plus de menu ⋮.
    isSelected: Boolean? = null,
    physicalBookFinish: Boolean = false,
    onEditMetadata: (() -> Unit)? = null,
    // Format de la case ; [CoverAspectRatio] partout sauf la couverture mise en avant, à son vrai format.
    aspectRatio: Float = CoverAspectRatio,
    // Couverture entière à son format réel, posée au pied de sa case comme sur une étagère :
    // les rangées restent alignées et rien n'est recadré.
    shelf: Boolean = false,
    // Voile sombre sur la couverture seule (tomes arrière de la pile Séries).
    dimAlpha: Float = 0f,
    // Pli du dos, réduit : la couverture se lit comme un livre, pas une image.
    bookFinish: Boolean = false,
    // `null` : pas d'entrée « Étiquettes » dans le menu du livre.
    onEditTags: (() -> Unit)? = null,
) {
    var showActionsSheet by remember { mutableStateOf(false) }
    val haptics = rememberAppHaptics()
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val crossfadeMs = if (crossfade) reducedMotionDuration(Motion.DURATION_FAST_MS) else 0
    val density = LocalDensity.current
    val shelfRatio = if (shelf) publication.displayCoverAspectRatio() else null
    val imageRatio = shelfRatio ?: aspectRatio
    val coverDecodeSize = remember(density, decodeWidth, imageRatio) {
        val width = with(density) { decodeWidth.roundToPx() }
        width to (width / imageRatio).toInt()
    }
    // E.3 — Support content:// URI (SAF) en plus de file://
    //
    // AUDIT_REACTIVITE_UX §4.6 — `File(...).exists()` était évalué en
    // composition, donc un `stat()` disque à CHAQUE composition de chaque
    // couverture visible. Le fichier est maintenant passé sans vérifier
    // son existence : Coil échoue silencieusement la requête si absent,
    // et le dégradé de repli ([CoverPlaceholder]) reste visible dessous
    // (voir §4.7) — même résultat visuel, sans I/O sur le thread de rendu.
    val coverModel = publication.coverModel()
    val coverShape = if (physicalBookFinish) HeroCoverShape else CoverShape

    // E.2 — contentDescription global pour TalkBack. Seule annonce du livre :
    // badge et légende de la grille détaillée n'en ajoutent pas une seconde.
    val progressLabel = when {
        progressPercent > 0 -> stringResource(R.string.library_book_progress_read, percentText(progressPercent).resolve())
        isStarted -> stringResource(R.string.library_book_started)
        else -> stringResource(R.string.library_book_not_started)
    }
    val pinnedLabel = stringResource(R.string.library_book_pinned)
    // Énumération séparée par des virgules, comme TalkBack la lit dans les deux langues.
    val a11yLabel = buildList {
        add(publication.title)
        if (publication.authors.isNotEmpty()) add(publication.authors.cleanedAuthorsForDisplay())
        add(progressLabel)
        if (publication.isPinned) add(pinnedLabel)
    }.joinToString(", ")
    val longClickLabel = stringResource(if (onLongClick != null) R.string.library_select_book else R.string.library_book_actions)

    // Aucune transition partagée couverture ↔ Lecteur (retirée) : la
    // couverture et l'écran de lecture ne sont pas le même contenu, le
    // morphing étirait la vignette en plein écran — le « bloc coloré » vu à
    // la fermeture d'un livre. La navigation porte une transition unique
    // (`InkToneNavHost`).
    ShelfSlot(slotRatio = aspectRatio, coverRatio = shelfRatio, modifier = modifier) { coverModifier ->
        Box(
            modifier = coverModifier
                .then(if (elevation > 0.dp) Modifier.shadow(elevation, coverShape, clip = false) else Modifier)
                // Même cadre partout : léger rayon et filet, pour qu'une couverture
                // claire ne se fonde pas dans le fond et qu'aucun écran ne la
                // traite autrement (ombre, rayon propre).
                .clip(coverShape)
                .border(CoverHairlineWidth, MaterialTheme.colorScheme.onSurface.copy(alpha = CoverHairlineAlpha), coverShape)
                .semantics {
                    contentDescription = a11yLabel
                    if (isSelected != null) selected = isSelected
                }
                .then(
                    if (onClick != null) {
                        // Appui long : même menu d'actions que le ⋮, geste courant
                        // des bibliothèques (retour Issa, vérification P2-6).
                        Modifier.combinedClickable(
                            onClick = onClick,
                            onLongClick = when {
                                onLongClick != null -> { { haptics.longPress(); onLongClick() } }
                                showOverlays -> { { haptics.longPress(); showActionsSheet = true } }
                                else -> null
                            },
                            onLongClickLabel = if (showOverlays || onLongClick != null) longClickLabel else null,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            // Dégradé titré seulement pour un livre sans couverture lisible : pendant
            // un chargement il passait pour une autre couverture, qui « disparaissait »
            // au défilement. Un fond uni attend l'image, qui s'y pose en fondu.
            var coverFailed by remember(coverModel) { mutableStateOf(false) }
            if (coverModel == null || coverFailed) {
                CoverPlaceholder(
                    title = publication.title,
                    authors = publication.authors.takeIf { it.isNotEmpty() }?.cleanedAuthorsForDisplay(),
                    showTitle = !showTitle,
                )
            } else {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(coverModel)
                        // Taille connue d'avance : sans elle, Coil attend la mise en
                        // page pour consulter son cache, et une couverture déjà en
                        // mémoire laissait voir le fond une image (≈ 15 ms) à chaque
                        // retour à l'écran. Celle d'une cellule, pas plus.
                        .size(coverDecodeSize.first, coverDecodeSize.second)
                        // Une clé par taille : Coil 2 n'y met la taille qu'avec une transformation,
                        // et la petite version d'un livre (grille, teinte) remplaçait la grande en cache.
                        .memoryCacheKey(coverMemoryCacheKey(coverModel, coverDecodeSize.first, coverDecodeSize.second))
                        // Sans transparence, une couverture tient en RGB 565 : deux
                        // fois plus de couvertures dans le cache mémoire, donc moins
                        // de relectures de fichier au retour d'un défilement.
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .allowHardware(false)
                        // Fondu coupé quand les animations système sont désactivées.
                        .crossfade(crossfadeMs)
                        .build(),
                    // Le titre est déjà porté par la sémantique de la couverture.
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onState = { st ->
                        when (st) {
                            is AsyncImagePainter.State.Error -> coverFailed = true
                            else -> Unit
                        }
                    },
                )
            }

            if (physicalBookFinish) {
                BookSurfaceFinish(HeroHingeWidth, HeroSheenAlpha, Modifier.fillMaxSize())
            } else if (bookFinish) {
                BookSurfaceFinish(ThumbnailHingeWidth, ThumbnailSheenAlpha, Modifier.fillMaxSize())
            }

            if (dimAlpha > 0f) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dimAlpha)))
            }

            // Menu ⋮ — coin inférieur gauche. Glyphe blanc nu sur un halo sombre fondu, sans
            // pastille ni contour : lisible sur toute couverture sans y poser de forme.
            // La progression vit sous la couverture ([CoverProgressLine]).
            if (showOverlays && isSelected == null) {
                // Zone tactile de 48 dp (audit UX C3), glyphe calé dans le coin.
                Box(
                    contentAlignment = Alignment.BottomStart,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .size(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = false, radius = 20.dp),
                            role = Role.Button,
                            onClick = { showActionsSheet = true },
                        ),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(MenuHaloSize)
                            .background(MenuHalo),
                    ) {
                        AppIcon(
                            AppSymbol.MoreActions,
                            contentDescription = stringResource(R.string.library_book_actions_for, publication.title),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Témoin d'épinglage — coin supérieur gauche. Un livre épinglé
            // remonte en tête quel que soit le tri ; sans témoin, rien
            // n'expliquait pourquoi il échappait à l'ordre choisi.
            if (showOverlays && isSelected == null && publication.isPinned) {
                CoverStateBadge(
                    symbol = AppSymbol.Pin,
                    contentDescription = null, // porté par le libellé global de la couverture
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }

            // Badge favori — coin inférieur droit, visible UNIQUEMENT quand le
            // livre est favori. Indicateur non interactif : la bascule vit dans le
            // menu 3-points.
            if (showOverlays && publication.isFavorite) {
                CoverStateBadge(
                    symbol = AppSymbol.Favorite,
                    contentDescription = stringResource(R.string.library_book_favorite),
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }

            if (isSelected != null) {
                if (isSelected) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = SelectedScrimAlpha))
                            .border(SelectedBorderWidth, MaterialTheme.colorScheme.primary, CoverShape),
                    )
                }
                SelectionMark(isSelected, onCover = true, modifier = Modifier.align(Alignment.TopStart).padding(InkToneSpacing.xs))
            }

            // Titre (optionnel — masqué en GRID_COVERS_ONLY)
            if (showTitle) {
                Text(
                    text = publication.title,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(InkToneSpacing.sm),
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

    if (showActionsSheet) {
        BookActionsSheet(
            publication = publication,
            onDismiss = { showActionsSheet = false },
            onToggleFavorite = onToggleFavorite,
            onTogglePin = onTogglePin,
            onSetReadingStatus = onSetReadingStatus,
            onShowDetails = { showDetailsSheet = true },
            onRequestDelete = { showDeleteConfirm = true },
            onEditTags = onEditTags,
        )
    }
    if (showDetailsSheet) {
        BookDetailsSheet(
            publication = publication,
            onDismiss = { showDetailsSheet = false },
            onEditMetadata = onEditMetadata,
        )
    }
    if (showDeleteConfirm) {
        DeleteConfirmationDialog(
            publicationTitle = publication.title,
            onConfirm = { showDeleteConfirm = false; onDelete() },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

/**
 * Placeholder affiché pendant le chargement Coil ou quand aucune
 * couverture n'est disponible. Dégradé déterministe basé sur le hash
 * du titre — deux livres au même titre auront le même dégradé.
 *
 * [showTitle] contrôle le titre centré : masqué quand [BookCover] affiche
 * déjà son propre libellé en bas, pour éviter la superposition des deux
 * textes.
 */
@Composable
private fun CoverPlaceholder(title: String, authors: String?, showTitle: Boolean) {
    val gradient = rememberCoverGradient(title)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(brush = gradient)
            // Voile vers le bas : le titre blanc reste lisible sur les teintes claires (audit UI P2-6).
            .background(brush = PlaceholderVeil),
        contentAlignment = Alignment.Center,
    ) {
        // Filet de reliure discret sur la tranche gauche.
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(SpineHighlightWidth)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = SpineHighlightAlpha)),
        )
        if (showTitle) {
            Column(
                modifier = Modifier.padding(horizontal = InkToneSpacing.md, vertical = InkToneSpacing.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = title,
                    color = Color.White,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = NarrativeAccentFamily,
                    textAlign = TextAlign.Center,
                )
                if (!authors.isNullOrBlank()) {
                    Spacer(Modifier.height(InkToneSpacing.xs))
                    Text(
                        text = authors,
                        color = Color.White.copy(alpha = PlaceholderAuthorAlpha),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

// Hors composition (AUDIT_REACTIVITE_UX §4.8). Teintes de la famille de la
// marque (violet, prune, encre), toutes ≥ 6,7:1 sous le titre blanc : la
// palette arc-en-ciel précédente sortait de l'identité et tombait sous
// 4,5:1 sur l'orange, le rouge et le teal.
private val CoverGradientPalette = listOf(
    Color(0xFF2C1E67) to Color(0xFF45358F), // Violet de marque
    Color(0xFF5A2E4E) to Color(0xFF7A4D69), // Prune (tertiary)
    Color(0xFF1F2A44) to Color(0xFF34406A), // Encre
    Color(0xFF3B1F4F) to Color(0xFF5B3A73), // Aubergine
    Color(0xFF3A3550) to Color(0xFF5E5878), // Ardoise violette (secondary)
    Color(0xFF1E3A44) to Color(0xFF2F5560), // Encre bleu-vert
    Color(0xFF4A1F33) to Color(0xFF6E3450), // Lie-de-vin
    Color(0xFF1A202C) to Color(0xFF353C4A), // Nuit (fond sombre)
)

/** Largeur de décodage par défaut, hors grille de la Bibliothèque. */
private val CoverDecodeWidth = 120.dp

private val PlaceholderVeil = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)))

/**
 * Dégradé déterministe basé sur le hash du titre — 3 couleurs parmi
 * 8 prédéfinies, sélectionnées par [title.hashCode()].
 */
@Composable
private fun rememberCoverGradient(title: String): Brush = remember(title) {
    val pair = CoverGradientPalette[title.hashCode().mod(CoverGradientPalette.size)]
    Brush.verticalGradient(listOf(pair.first, pair.second))
}

/**
 * Couleur de repli d'un livre : teinte la plaque arrière de la pile d'une
 * série (l'image réelle y serait assombrie de toute façon, et trois
 * couvertures complètes par carte font perdre la fluidité sur la cible
 * Snapdragon 680 — mesuré au spike).
 */
internal fun coverPlaceholderColor(title: String): Color {
    val pair = CoverGradientPalette[title.hashCode().mod(CoverGradientPalette.size)]
    return pair.first
}

/**
 * Témoin d'état posé sur une couverture : pastille opaque de la surface du
 * thème sous un glyphe `primary`. Une couverture est une image arbitraire ;
 * sans fond, le glyphe disparaît sur une couverture de même valeur (revue
 * Bibliothèque P1-2/P1-3). `primary` sur `surface` tient le contraste dans
 * les deux thèmes.
 */
@Composable
private fun CoverStateBadge(
    symbol: AppSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .padding(OverlayInset)
            .size(OverlaySize)
            .background(overlayContainer(), CircleShape),
    ) {
        AppIcon(
            symbol = symbol,
            contentDescription = contentDescription,
            selected = true,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(OverlayGlyph),
        )
    }
}

/** Fond commun des témoins posés sur une couverture : presque opaque, du thème. */
@Composable
private fun overlayContainer() = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)

/** Source Coil de la couverture, `null` sans couverture. */
internal fun coverMemoryCacheKey(coverModel: Any, width: Int, height: Int): MemoryCache.Key =
    MemoryCache.Key(coverModel.toString(), mapOf("size" to "${width}x$height"))

internal fun Publication.coverModel(): Any? = coverUri?.let { if (it.startsWith("content://")) Uri.parse(it) else File(it) }

/** Ratio de toutes les couvertures, quelle que soit l'image source (recadrée). */
internal const val CoverAspectRatio = 0.7f

/** Bornes du format réel : une image aberrante (bandeau, carré) retombe dans un format de livre. */
private const val CoverMinAspectRatio = 0.55f
private const val CoverMaxAspectRatio = 0.8f

/** Format réel de la couverture, borné ; `null` tant qu'il n'est pas mesuré. */
internal fun Publication.displayCoverAspectRatio(): Float? =
    coverAspectRatio?.takeIf { coverModel() != null }?.coerceIn(CoverMinAspectRatio, CoverMaxAspectRatio)

/** Part de la largeur de sa case qu'occupe la couverture posée en étagère. */
internal fun Publication.shelfCoverWidthFraction(): Float =
    displayCoverAspectRatio()?.let { (it / CoverAspectRatio).coerceAtMost(1f) } ?: 1f

/**
 * Case au format commun dont la couverture occupe le pied, à son format réel ; sans format
 * connu, la couverture remplit la case. [content] reçoit le modificateur de la couverture.
 */
@Composable
private fun ShelfSlot(
    slotRatio: Float,
    coverRatio: Float?,
    modifier: Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    if (coverRatio == null) {
        content(modifier.aspectRatio(slotRatio))
    } else {
        Box(modifier.aspectRatio(slotRatio), contentAlignment = Alignment.BottomCenter) {
            content(Modifier.aspectRatio(coverRatio))
        }
    }
}

private val CoverShape = InkToneShapes.extraSmall
internal val HeroCoverShape = RoundedCornerShape(
    topStart = 2.dp,
    topEnd = 4.dp,
    bottomEnd = 4.dp,
    bottomStart = 2.dp,
)
private val CoverDefaultElevation = 2.dp
private val CoverHairlineWidth = 0.5.dp
private const val CoverHairlineAlpha = 0.08f

/**
 * Lumière en diagonale et pli du dos : la matière d'un livre relié. [hingeWidth] suit la
 * taille de la couverture ; [sheenAlpha] nul retire la lumière.
 */
@Composable
private fun BookSurfaceFinish(hingeWidth: Dp, sheenAlpha: Float, modifier: Modifier = Modifier) {
    Spacer(
        modifier.drawWithCache {
            val sheen = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = sheenAlpha),
                    Color.Transparent,
                    Color.Black.copy(alpha = sheenAlpha * SheenShadowRatio),
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
            // Pli du dos : une ombre douce au creux, un léger reflet juste après, puis plus rien,
            // sur toute la hauteur — une matière, pas un trait posé sur l'image.
            val hingePx = hingeWidth.toPx()
            val leftToRight = layoutDirection == LayoutDirection.Ltr
            val hinge = Brush.horizontalGradient(
                0f to Color.Black.copy(alpha = 0.10f),
                0.25f to Color.Black.copy(alpha = 0.03f),
                0.45f to Color.White.copy(alpha = 0.08f),
                1f to Color.Transparent,
                startX = if (leftToRight) 0f else size.width,
                endX = if (leftToRight) hingePx else size.width - hingePx,
            )
            val hingeLeft = if (leftToRight) 0f else size.width - hingePx
            onDrawBehind {
                if (sheenAlpha > 0f) drawRect(brush = sheen)
                drawRect(brush = hinge, topLeft = Offset(hingeLeft, 0f), size = Size(hingePx, size.height))
            }
        },
    )
}

private val SpineHighlightWidth = 2.dp

/**
 * Pli du dos et lumière sur la couverture mise en avant ; pli seul, plus étroit, en vignette :
 * la lumière repeint toute la couverture et coûtait 3 ms de GPU par image au défilement.
 */
private val HeroHingeWidth = 8.dp
private const val HeroSheenAlpha = 0.07f
private val ThumbnailHingeWidth = 4.dp
private const val ThumbnailSheenAlpha = 0f
private const val SheenShadowRatio = 0.36f
private const val SpineHighlightAlpha = 0.14f
private const val PlaceholderAuthorAlpha = 0.80f
private val OverlaySize = 20.dp
private val MenuHaloSize = 36.dp
// Ombre douce plutôt que pastille : fondue jusqu'au transparent, elle n'a pas de bord.
private val MenuHalo = Brush.radialGradient(
    0f to Color.Black.copy(alpha = 0.45f),
    0.55f to Color.Black.copy(alpha = 0.2f),
    1f to Color.Transparent,
)

/**
 * Progression d'un livre sous sa couverture : trait aux couleurs du thème, posé sur le
 * fond de l'écran plutôt que sur l'image, où aucune teinte n'est lisible partout.
 * Hauteur réservée même à 0 %, pour garder les titres alignés d'une cellule à l'autre.
 */
@Composable
internal fun CoverProgressLine(
    progressPercent: Int,
    modifier: Modifier = Modifier,
    thickness: Dp = ProgressLineHeight,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val animatedFraction by animateFloatAsState(
        targetValue = progressPercent.coerceIn(0, 100) / 100f,
        animationSpec = Motion.tween(),
        label = "coverProgress",
    )
    Box(
        modifier
            .fillMaxWidth()
            .height(thickness)
            .clip(CircleShape)
            .background(
                if (progressPercent > 0) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
            ),
    ) {
        if (progressPercent > 0) {
            Box(
                Modifier
                    .fillMaxWidth(animatedFraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

private val ProgressLineHeight = 4.dp
private val OverlayGlyph = 14.dp
private val OverlayInset = 6.dp

/**
 * Coche de sélection : anneau vide, ou disque plein coché. Sur une couverture, l'anneau est
 * blanc sur un halo sombre pour rester lisible sur toute image.
 */
@Composable
internal fun SelectionMark(isSelected: Boolean, onCover: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(SelectionMarkSize)
            .then(
                if (isSelected) {
                    Modifier.background(scheme.primary, CircleShape)
                } else {
                    Modifier
                        .background(if (onCover) Color.Black.copy(alpha = 0.3f) else Color.Transparent, CircleShape)
                        .border(2.dp, if (onCover) Color.White else scheme.onSurfaceVariant, CircleShape)
                },
            ),
    ) {
        if (isSelected) {
            AppIcon(AppSymbol.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
        }
    }
}

private val SelectionMarkSize = 24.dp
private val SelectedBorderWidth = 3.dp
private const val SelectedScrimAlpha = 0.2f
