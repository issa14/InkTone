package com.inktone.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Glyphe dans une pastille teintée : décor, toujours accompagné d'un libellé. */
@Composable
fun InkToneIconBadge(symbol: AppSymbol, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(BadgeSize)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.secondaryContainer),
    ) {
        AppIcon(symbol, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
    }
}

/**
 * Rangée d'entrée d'une [InkToneCard] : pastille, titre, état, et [trailing] (chevron vers
 * un écran par défaut). Séparer deux rangées par [InkToneEntryDivider].
 */
@Composable
fun InkToneEntryRow(
    symbol: AppSymbol,
    title: String,
    status: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = { EntryRowGlyph(AppSymbol.ChevronRight) },
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        InkToneIconBadge(symbol)
        Column(Modifier.weight(1f).padding(horizontal = InkToneSpacing.lg)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

/** Glyphe discret en fin de rangée. */
@Composable
fun EntryRowGlyph(symbol: AppSymbol, contentDescription: String? = null) {
    AppIcon(
        symbol,
        contentDescription = contentDescription,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = GlyphAlpha),
        modifier = Modifier.size(20.dp),
    )
}

/** Filet aligné sur le texte des rangées, pas sur leur pastille. */
@Composable
fun InkToneEntryDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = BadgeSize + InkToneSpacing.lg * 2, end = InkToneSpacing.lg),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DividerAlpha),
    )
}

private val BadgeSize = 36.dp
private const val GlyphAlpha = 0.65f
private const val DividerAlpha = 0.6f
