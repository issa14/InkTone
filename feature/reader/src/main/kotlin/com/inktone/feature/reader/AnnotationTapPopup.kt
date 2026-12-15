package com.inktone.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.annotationMarkerColor
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AnnotationKind

/**
 * Carte d'une annotation déjà posée, ouverte par un toucher dans le texte : sa note lisible
 * sur place, sa couleur et son type modifiables d'un appui, puis les actions sur le passage.
 * La suppression ne confirme pas : le message qui suit propose de la rétablir.
 *
 * [onReadAloud] `null` : le livre n'a rien de narrable, l'action n'est pas proposée.
 */
@Composable
fun AnnotationTapPopup(
    annotation: Annotation,
    boundsInWindow: Rect,
    onEditNote: () -> Unit,
    onSelectStyle: (AnnotationColor, AnnotationKind) -> Unit,
    onReadAloud: (() -> Unit)?,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    val positionProvider = remember(boundsInWindow, density) {
        NearBoundsPositionProvider(
            boundsInWindow,
            verticalGapPx = with(density) { 16.dp.roundToPx() },
            edgeMarginPx = with(density) { InkToneSpacing.screenHorizontal.roundToPx() },
        )
    }
    val cardWidth = (LocalConfiguration.current.screenWidthDp.dp - InkToneSpacing.screenHorizontal * 2).coerceAtMost(400.dp)

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false, dismissOnClickOutside = true),
    ) {
        Surface(
            modifier = Modifier.width(cardWidth),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
        ) {
            Column {
                NoteSection(annotation, onEditNote)
                CardDivider()
                StyleRow(annotation, onSelectStyle)
                CardDivider()
                Row(modifier = Modifier.fillMaxWidth().padding(InkToneSpacing.xs)) {
                    val primary = MaterialTheme.colorScheme.primary
                    if (onReadAloud != null) {
                        CardAction(AppSymbol.Speaking, stringResource(R.string.annotation_read_aloud_from), primary, onReadAloud)
                    }
                    CardAction(AppSymbol.Copy, stringResource(R.string.selection_copy), primary, onCopy)
                    CardAction(AppSymbol.Share, stringResource(R.string.selection_share), primary, onShare)
                    CardAction(AppSymbol.Delete, stringResource(R.string.notes_delete), MaterialTheme.colorScheme.error, onDelete)
                }
            }
        }
    }
}

/** La note se lit sans ouvrir l'édition ; un appui l'ouvre. Sans note, l'invitation à en ajouter une. */
@Composable
private fun NoteSection(annotation: Annotation, onEditNote: () -> Unit) {
    val note = annotation.content?.takeIf { it.isNotBlank() }
    if (note == null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .clickable(role = Role.Button, onClick = onEditNote)
                .padding(horizontal = InkToneSpacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
        ) {
            AppIcon(AppSymbol.Note, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                stringResource(R.string.notes_add_note),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        return
    }
    val editLabel = stringResource(R.string.notes_edit_note)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(role = Role.Button, onClickLabel = editLabel, onClick = onEditNote)
            .padding(start = InkToneSpacing.lg, end = InkToneSpacing.md, top = InkToneSpacing.md, bottom = InkToneSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        Box(
            Modifier
                .width(4.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(annotationMarkerColor(annotation.color.argb)),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                stringResource(R.string.annotation_my_note),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AppIcon(AppSymbol.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Couleurs puis types, appliqués dès l'appui. Les cinq préréglages ; une couleur
 * personnalisée prend la tête pour rester visible et sélectionnée.
 */
@Composable
private fun StyleRow(annotation: Annotation, onSelectStyle: (AnnotationColor, AnnotationKind) -> Unit) {
    val colors = remember(annotation.color) {
        if (annotation.color in AnnotationColor.PRESETS) {
            AnnotationColor.PRESETS
        } else {
            listOf(annotation.color) + AnnotationColor.PRESETS.take(AnnotationColor.PRESETS.size - 1)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        colors.forEach { color ->
            val selected = color == annotation.color
            val label = stringResource(R.string.annotation_color_named, stringResource(color.label()))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelectStyle(color, annotation.kind) })
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .then(
                            if (selected) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape).padding(3.dp) else Modifier.padding(2.dp),
                        )
                        .clip(CircleShape)
                        .background(annotationMarkerColor(color.argb)),
                )
            }
        }
        Box(
            Modifier
                .padding(horizontal = InkToneSpacing.xs)
                .width(1.dp)
                .height(28.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        KINDS.forEach { (kind, icon, labelRes) ->
            val selected = kind == annotation.kind
            val label = stringResource(R.string.annotation_kind_named, stringResource(labelRes))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelectStyle(annotation.color, kind) })
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(
                        icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Mêmes symboles que le choix du type dans le menu de sélection (`AnnotationColorPicker`). */
private val KINDS = listOf(
    Triple(AnnotationKind.HIGHLIGHT, AppSymbol.Highlight, R.string.annotation_kind_highlight),
    Triple(AnnotationKind.UNDERLINE, AppSymbol.Underline, R.string.annotation_kind_underline),
    Triple(AnnotationKind.STRIKETHROUGH, AppSymbol.Strikethrough, R.string.annotation_kind_strikethrough),
)

@Composable
private fun CardDivider() {
    HorizontalDivider(modifier = Modifier.padding(horizontal = InkToneSpacing.lg), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.CardAction(icon: AppSymbol, label: String, color: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = InkToneSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xs),
    ) {
        AppIcon(icon, contentDescription = null, tint = color)
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Au-dessus du passage s'il y a la place, sinon dessous ; jamais collée aux bords de l'écran. */
private class NearBoundsPositionProvider(
    private val boundsInWindow: Rect,
    private val verticalGapPx: Int,
    private val edgeMarginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val centerX = (boundsInWindow.left + boundsInWindow.right) / 2f
        val maxX = (windowSize.width - popupContentSize.width - edgeMarginPx).coerceAtLeast(0)
        val x = (centerX - popupContentSize.width / 2f).toInt().coerceIn(edgeMarginPx.coerceAtMost(maxX), maxX)

        val y = if (boundsInWindow.top >= popupContentSize.height + verticalGapPx) {
            (boundsInWindow.top - popupContentSize.height - verticalGapPx).toInt()
        } else {
            (boundsInWindow.bottom + verticalGapPx).toInt()
        }
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}
