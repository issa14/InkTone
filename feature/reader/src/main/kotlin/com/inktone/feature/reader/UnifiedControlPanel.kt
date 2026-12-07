package com.inktone.feature.reader

import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.core.designsystem.HudBottomShape

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.NarrationPlayButton
import com.inktone.core.designsystem.AppSymbol

/**
 * Panneau de contrôle du Lecteur, une rangée de cinq icônes sans libellé (lot HUD), la
 * lecture au centre : Sommaire · Signets · Lecture · Apparence · Plus. Les réglages plus
 * rares (minuteur, voix, mode d'affichage) passent dans le menu « Plus » ; la recherche
 * est dans la barre du haut, le choix du thème dans le panneau Apparence.
 * La barre de progression du livre n'y figure pas : la ligne de statut, juste en
 * dessous, donne déjà le pourcentage (audit UI P2-8).
 */
@Composable
fun UnifiedControlPanel(
    isPlaying: Boolean,
    sleepTimerActive: Boolean,
    onPlayPause: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onTocClick: () -> Unit,
    onAaClick: () -> Unit = {},
    onTtsClick: () -> Unit = {},
    onReadingModeClick: () -> Unit = {},
    // Le menu Plus dit ce que fait l'entrée du mode d'après le mode ACTIF (lot HUD).
    readingMode: ReadingMode = ReadingMode.SCROLL,
    // ADR-017 volet 2 : seul un PDF entièrement scanné (aucune page ne porte de texte)
    // masque encore la lecture et la voix - voir ReaderUiState.supportsTts.
    showTtsControls: Boolean = true,
    // La bascule pages/défilement reste sans objet pour un PDF, nativement paginé
    // (décision actée 16 du plan, Lot 12 tâche 12.10).
    showReadingModeToggle: Boolean = true,
    // PDF et TXT n'ont aucune table des matières (audit v1.0.0, M6).
    showToc: Boolean = true,
    // PDF : le même bouton ouvre « Aller à la page », il n'y a pas de sommaire (audit UX B4).
    tocContentDescription: String = stringResource(R.string.reader_contents),
    // Contraste garanti avec la page de lecture par défaut (voir
    // ThemeColors.barSurface/barContent) — les défauts au thème chrome ne
    // servent qu'aux previews/tests qui n'ont pas de ReadingTheme.
    surfaceColor: Color = MaterialTheme.colorScheme.surface,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onAccentColor: Color = MaterialTheme.colorScheme.onPrimary,
    // Le HUD ne doit pas s'effacer sous un menu ouvert.
    onMoreMenuOpenChange: (Boolean) -> Unit = {},
) {
    // Couleur du texte du thème (lisible par construction) : l'accent atténué
    // tombait sous 3:1 dans les thèmes clairs. L'accent reste aux états actifs.
    val iconTint = contentColor.copy(alpha = 0.87f)
    var isMoreMenuOpen by remember { mutableStateOf(false) }
    val setMoreMenuOpen: (Boolean) -> Unit = { open ->
        if (open != isMoreMenuOpen) {
            isMoreMenuOpen = open
            onMoreMenuOpenChange(open)
        }
    }
    // HUD retiré menu ouvert : l'écran ne doit pas rester bloqué en « menu ouvert ».
    DisposableEffect(Unit) {
        onDispose { if (isMoreMenuOpen) onMoreMenuOpenChange(false) }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = surfaceColor,
        shape = HudBottomShape,
        shadowElevation = 4.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(contentColor.copy(alpha = 0.08f)),
            )
            // Modifier.weight(1f) sur chaque emplacement : des largeurs égales gardent la
            // lecture au centre réel de la rangée (bug du lot 3b avec SpaceEvenly), et un
            // emplacement masqué reste vide plutôt que de décaler les autres.
            Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = InkToneSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (showToc) {
                    SecondaryAction(symbol = AppSymbol.Toc, contentDescription = tocContentDescription, tint = iconTint, onClick = onTocClick)
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SecondaryAction(symbol = AppSymbol.Bookmarks, contentDescription = stringResource(R.string.reader_bookmarks), tint = iconTint, onClick = onBookmarksClick)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (showTtsControls) {
                    NarrationPlayButton(
                        isPlaying = isPlaying,
                        onClick = onPlayPause,
                        containerColor = accentColor,
                        contentColor = onAccentColor,
                    )
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SecondaryAction(symbol = AppSymbol.FormatSize, contentDescription = stringResource(R.string.reader_appearance), tint = iconTint, onClick = onAaClick)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box {
                    SecondaryAction(
                        symbol = AppSymbol.MoreActions,
                        contentDescription = stringResource(if (sleepTimerActive) R.string.reader_more_options_timer_on else R.string.reader_more_options),
                        // Le minuteur armé ne doit pas disparaître dans le menu : le bouton en garde la teinte.
                        tint = if (sleepTimerActive) accentColor else iconTint,
                        onClick = { setMoreMenuOpen(true) },
                    )
                    DropdownMenu(
                        expanded = isMoreMenuOpen,
                        onDismissRequest = { setMoreMenuOpen(false) },
                        containerColor = surfaceColor,
                    ) {
                        // Toujours présent, même pour un PDF (décision actée 16) : ce menu
                        // ouvre aussi le repos oculaire, indépendant du TTS.
                        MoreMenuItem(
                            symbol = AppSymbol.Timer,
                            label = stringResource(if (sleepTimerActive) R.string.reader_sleep_timer_on else R.string.reader_sleep_timer),
                            tint = if (sleepTimerActive) accentColor else iconTint,
                            textColor = contentColor,
                        ) { setMoreMenuOpen(false); onSleepTimerClick() }
                        if (showTtsControls) {
                            MoreMenuItem(AppSymbol.Speaking, stringResource(R.string.reader_voice_and_speed), iconTint, contentColor) {
                                setMoreMenuOpen(false)
                                onTtsClick()
                            }
                        }
                        if (showReadingModeToggle) {
                            // Le glyphe montre le mode actif ; le libellé dit ce que fait l'appui.
                            MoreMenuItem(
                                symbol = if (readingMode == ReadingMode.PAGED) AppSymbol.ReadingModePaged else AppSymbol.ReadingModeScroll,
                                label = stringResource(if (readingMode == ReadingMode.PAGED) R.string.reader_switch_to_scroll else R.string.reader_switch_to_pages),
                                tint = iconTint,
                                textColor = contentColor,
                            ) { setMoreMenuOpen(false); onReadingModeClick() }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun MoreMenuItem(symbol: AppSymbol, label: String, tint: Color, textColor: Color, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = textColor) },
        leadingIcon = { AppIcon(symbol, contentDescription = null, tint = tint) },
        onClick = onClick,
    )
}

@Composable
private fun SecondaryAction(
    symbol: AppSymbol,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    // Sans libellé (lot HUD) : l'icône seule porte l'action, le `contentDescription`
    // reste complet pour TalkBack. Cible tactile de 48 dp (audit UX C3).
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            // Sans rôle, TalkBack lisait le libellé sans dire « bouton ».
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        AppIcon(
            symbol = symbol,
            contentDescription = contentDescription,
            selected = selected,
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}
