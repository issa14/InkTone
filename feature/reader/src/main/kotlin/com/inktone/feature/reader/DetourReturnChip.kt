package com.inktone.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.ui.UiText
import com.inktone.core.ui.resolve

/** Texte de la puce : le repère ([label]) suit l'invitation, s'il est connu. */
internal fun detourReturnText(label: UiText?): UiText =
    if (label == null) UiText(R.string.nav_back_to_reading) else UiText(R.string.nav_back_to_reading_at, label)

/**
 * Puce affichée pendant un détour (lot Détour) : ramène à la position engagée. Une seule
 * ligne, tronquée ; le texte affiché est aussi celui lu par TalkBack.
 */
@Composable
internal fun DetourReturnChip(
    label: UiText?,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = 2.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
            modifier = Modifier.padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
        ) {
            AppIcon(AppSymbol.ReadingNow, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = detourReturnText(label).resolve(),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
