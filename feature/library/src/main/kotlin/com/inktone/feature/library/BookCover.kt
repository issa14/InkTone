package com.inktone.feature.library

import com.inktone.core.designsystem.InkToneShapes
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.reducedMotionDuration

import com.inktone.core.designsystem.emphasized
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ripple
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.formatPercent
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
 * - Badge de progression : cercle semi-transparent, pourcentage ≥1%
 *   (jamais 0% si progression > 0)
 * - Menu 3-points : icône `MoreVert` blanche, simple shadow (plus de
 *   fond circulaire — retour UX, trop lourd visuellement)
 * - Favori : badge cœur plein affiché UNIQUEMENT quand le livre est
 *   favori (coin supérieur droit) ; la bascule vit dans le menu
 *   3-points (« Ajouter aux favoris » / « Retirer des favoris »)
 * - Accessibilité : `contentDescription` sur le badge et le menu
 *
 * @param progressPercent  0..100, calculé par l'appelant à partir de
 *   [ReadingState]. Si 0, le badge est masqué.
 * @param showTitle  affiche le titre sous la couverture (désactivé
 *   en mode GRID_COVERS_ONLY)
 * @param showOverlays  menu 3-points superposé à la couverture —
 *   désactivé pour la miniature du mode Liste
 *   ([PublicationListRow] porte ses propres contrôles, lot 2b.4).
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
    // Largeur affichée de la couverture, connue d'avance par la grille.
    decodeWidth: Dp = CoverDecodeWidth,
) {
    var showActionsSheet by remember { mutableStateOf(false) }
    val haptics = rememberAppHaptics()
    var showDetailsSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val crossfadeMs = reducedMotionDuration(Motion.DURATION_FAST_MS)
    val density = LocalDensity.current
    val coverDecodeSize = remember(density, decodeWidth) {
        val width = with(density) { decodeWidth.roundToPx() }
        width to (width / 0.7f).toInt()
    }
    // E.3 — Support content:// URI (SAF) en plus de file://
    //
    // AUDIT_REACTIVITE_UX §4.6 — `File(...).exists()` était évalué en
    // composition, donc un `stat()` disque à CHAQUE composition de chaque
    // couverture visible. Le fichier est maintenant passé sans vérifier
    // son existence : Coil échoue silencieusement la requête si absent,
    // et le dégradé de repli ([CoverPlaceholder]) reste visible dessous
    // (voir §4.7) — même résultat visuel, sans I/O sur le thread de rendu.
    val coverModel: Any? = when {
        publication.coverUri == null -> null
        publication.coverUri!!.startsWith("content://") -> Uri.parse(publication.coverUri)
        else -> File(publication.coverUri!!)
    }

    // E.2 — contentDescription global pour TalkBack. Seule annonce du livre :
    // badge et légende de la grille détaillée n'en ajoutent pas une seconde.
    val a11yLabel = buildString {
        append(publication.title)
        if (publication.authors.isNotEmpty()) append(", ").append(publication.authors.cleanedAuthorsForDisplay())
        append(", ")
        append(
            when {
                progressPercent > 0 -> "${formatPercent(progressPercent)} lu"
                isStarted -> "Commencé"
                else -> "Non commencé"
            },
        )
        if (publication.isPinned) append(", épinglé")
    }

    // Aucune transition partagée couverture ↔ Lecteur (retirée) : la
    // couverture et l'écran de lecture ne sont pas le même contenu, le
    // morphing étirait la vignette en plein écran — le « bloc coloré » vu à
    // la fermeture d'un livre. La navigation porte une transition unique
    // (`InkToneNavHost`).
    Box(
        modifier = modifier
            .aspectRatio(CoverAspectRatio)
            // Même cadre partout : léger rayon et filet, pour qu'une couverture
            // claire ne se fonde pas dans le fond et qu'aucun écran ne la
            // traite autrement (ombre, rayon propre).
            .clip(CoverShape)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = CoverHairlineAlpha), CoverShape)
            .semantics { contentDescription = a11yLabel }
            .then(
                if (onClick != null) {
                    // Appui long : même menu d'actions que le ⋮, geste courant
                    // des bibliothèques (retour Issa, vérification P2-6).
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = if (showOverlays) {
                            { haptics.longPress(); showActionsSheet = true }
                        } else {
                            null
                        },
                        onLongClickLabel = if (showOverlays) "Actions" else null,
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
            CoverPlaceholder(title = publication.title, showTitle = !showTitle)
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
                onState = { st -> if (st is AsyncImagePainter.State.Error) coverFailed = true },
            )
        }

        // Badge de progression — coin inférieur droit
        // Sans surimpressions (couvertures de l'écran Lecture, qui affiche la
        // progression en texte), pas de badge non plus.
        if (showOverlays && progressPercent > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(OverlayInset)
                    // Pastille qui s'élargit avec son texte : un disque fixe de 32 dp
                    // laissait déborder « 100 % » à grande police (audit UI P2-6).
                    .defaultMinSize(minWidth = 32.dp, minHeight = OverlaySize)
                    .background(overlayContainer(), CircleShape)
                    .padding(horizontal = 6.dp)
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatPercent(progressPercent),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelSmall.emphasized(),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Menu 3-points — coin inférieur gauche, ouvre le popup d'actions.
        // Pastille discrète, de la même famille que les autres témoins : lisible
        // sur toute couverture sans attirer l'œil (l'appui long fait la même chose).
        if (showOverlays) {
            // Zone tactile de 48 dp (audit UX C3), mais icône calée dans le coin :
            // centrée dans la zone, le glyphe fin flottait à 24 dp du bord.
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
                        .padding(start = OverlayInset, bottom = OverlayInset)
                        .size(OverlaySize)
                        .background(overlayContainer(), CircleShape),
                ) {
                    AppIcon(
                        AppSymbol.MoreActions,
                        contentDescription = "Actions sur « ${publication.title} »",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(OverlayGlyph),
                    )
                }
            }
        }

        // Témoin d'épinglage — coin supérieur gauche. Un livre épinglé
        // remonte en tête quel que soit le tri ; sans témoin, rien
        // n'expliquait pourquoi il échappait à l'ordre choisi.
        if (showOverlays && publication.isPinned) {
            CoverStateBadge(
                symbol = AppSymbol.Pin,
                contentDescription = null, // porté par le libellé global de la couverture
                modifier = Modifier.align(Alignment.TopStart),
            )
        }

        // Badge favori — coin supérieur droit, visible UNIQUEMENT quand le
        // livre est favori. Indicateur non interactif : la bascule vit dans le
        // menu 3-points.
        if (showOverlays && publication.isFavorite) {
            CoverStateBadge(
                symbol = AppSymbol.Favorite,
                contentDescription = "Favori",
                modifier = Modifier.align(Alignment.TopEnd),
            )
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

    if (showActionsSheet) {
        BookActionsSheet(
            publication = publication,
            onDismiss = { showActionsSheet = false },
            onToggleFavorite = onToggleFavorite,
            onTogglePin = onTogglePin,
            onShowDetails = { showDetailsSheet = true },
            onRequestDelete = { showDeleteConfirm = true },
        )
    }
    if (showDetailsSheet) {
        BookDetailsSheet(publication = publication, onDismiss = { showDetailsSheet = false })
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
private fun CoverPlaceholder(title: String, showTitle: Boolean) {
    val gradient = rememberCoverGradient(title)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(brush = gradient)
            // Voile vers le bas : le titre blanc reste lisible sur les teintes claires (audit UI P2-6).
            .background(brush = PlaceholderVeil),
        contentAlignment = Alignment.Center,
    ) {
        if (showTitle) {
            Text(
                text = title,
                modifier = Modifier.padding(InkToneSpacing.sm),
                color = Color.White,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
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
private fun overlayContainer() = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)

/** Ratio de toutes les couvertures, quelle que soit l'image source (recadrée). */
internal const val CoverAspectRatio = 0.7f

private val CoverShape = InkToneShapes.extraSmall
private const val CoverHairlineAlpha = 0.08f
private val OverlaySize = 24.dp
private val OverlayGlyph = 16.dp
private val OverlayInset = 6.dp
