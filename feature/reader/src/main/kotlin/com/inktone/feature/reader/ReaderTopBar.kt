package com.inktone.feature.reader

import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.core.designsystem.HudTopShape

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.R as DesignR

/**
 * Barre du haut du lecteur (Tâche 3b.5) — appartient au **HUD** : soumise
 * à l'auto-masquage d'`ImmersiveReaderChrome` exactement comme
 * `UnifiedControlPanel`, jamais affichée/masquée indépendamment de lui
 * (`ReaderScreen` les gate tous les deux sur `isHudVisible`). Ne pas
 * confondre avec `StatusLineBar` (3b.4), persistante celle-là.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderTopBar(
    title: String?,
    author: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    // Contraste garanti avec la page de lecture par défaut (voir
    // ThemeColors.barSurface/barContent) — les défauts au thème chrome
    // ne servent qu'aux previews/tests qui n'ont pas de ReadingTheme.
    surfaceColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    // Lambda : l'état suit la page affichée, lu ici pour ne recomposer que la barre.
    isPageBookmarked: () -> Boolean = { false },
    onToggleBookmark: (() -> Unit)? = null,
    // Recherche dans le livre, à côté du signet plutôt que dans le panneau du bas.
    onSearch: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = surfaceColor,
        contentColor = contentColor,
        shape = HudTopShape,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // Edge-to-edge : l'inset est posé sur le CONTENU, jamais sur la
                // `Surface` ci-dessus. Sur la Surface, il aurait décalé la barre
                // entière vers le bas et laissé voir le texte de la page
                // au-dessus d'elle ; ici, le fond monte jusqu'au bord haut de
                // l'écran et seuls le titre et la flèche descendent sous la
                // découpe de caméra. Même motif que `StatusLineBar` en bas.
                //
                // `statusBarsPadding()` ne conviendrait pas : le mode immersif
                // MASQUE la barre, son inset tombe donc à zéro et le titre
                // remonterait sous la caméra, pour être recouvert par l'horloge
                // dès qu'un balayage rappelle les barres transitoires. La
                // variante `IgnoringVisibility` réserve la place que la barre
                // OCCUPERAIT, masquée ou non.
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                // Encoche de côté en paysage, comme `StatusLineBar`.
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = InkToneSpacing.xs, vertical = InkToneSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back), tint = contentColor)
            }
            Spacer(Modifier.width(InkToneSpacing.xs))
            Column(modifier = Modifier.weight(1f).padding(end = InkToneSpacing.sm)) {
                Text(
                    text = title ?: "",
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!author.isNullOrBlank()) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onSearch != null) {
                IconButton(onClick = onSearch) {
                    AppIcon(AppSymbol.Search, contentDescription = stringResource(R.string.nav_search_this_book), tint = contentColor)
                }
            }
            if (onToggleBookmark != null) {
                val bookmarked = isPageBookmarked()
                IconButton(onClick = onToggleBookmark) {
                    AppIcon(
                        AppSymbol.Bookmark,
                        contentDescription = stringResource(if (bookmarked) R.string.nav_remove_bookmark else R.string.nav_add_bookmark),
                        selected = bookmarked,
                        tint = contentColor,
                    )
                }
            }
        }
    }
}
