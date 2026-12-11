package com.inktone.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.ReservedInsets
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.cardContainer

/**
 * Barre des onglets Livres et Notes : pas de titre, la recherche toujours visible en
 * pilule en tient lieu. Au toucher, la loupe devient un retour et le champ s'élargit sur
 * la place des [actions], qui s'effacent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SearchPillTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isActive: Boolean,
    onActiveChange: (Boolean) -> Unit,
    restPlaceholder: String,
    activePlaceholder: String,
    actions: @Composable RowScope.() -> Unit,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
) {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(isActive) {
        if (!isActive) focusManager.clearFocus()
    }
    val fieldEndPadding by animateDpAsState(if (isActive) InkToneSpacing.md else 0.dp, label = "searchEnd")
    TopAppBar(
        windowInsets = ReservedInsets.topAppBar,
        title = {
            val colorScheme = MaterialTheme.colorScheme
            val isLight = colorScheme.background.luminance() >= 0.5f
            val searchColors = InkToneTextField.searchColors(containerColor = colorScheme.cardContainer)
            val searchShape = InkToneTextField.searchShape
            val interactionSource = remember { MutableInteractionSource() }
            // Champ de base habillé du décor Material : le TextField impose 56 dp de haut,
            // trop massif en tête d'écran au-dessus des filtres.
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                interactionSource = interactionSource,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = fieldEndPadding)
                    .height(SearchFieldHeight)
                    .then(
                        if (isLight && isActive) {
                            Modifier.border(1.dp, colorScheme.primary.copy(alpha = SEARCH_ACTIVE_BORDER_ALPHA), searchShape)
                        } else {
                            Modifier
                        },
                    )
                    .onFocusChanged { if (it.isFocused && !isActive) onActiveChange(true) },
            ) { innerTextField ->
                TextFieldDefaults.DecorationBox(
                    value = query,
                    innerTextField = innerTextField,
                    enabled = true,
                    singleLine = true,
                    visualTransformation = VisualTransformation.None,
                    interactionSource = interactionSource,
                    placeholder = {
                        Text(
                            if (isActive) activePlaceholder else restPlaceholder,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Crossfade(targetState = isActive, label = "searchLeading") { active ->
                            if (active) {
                                IconButton(onClick = { onActiveChange(false) }) {
                                    AppIcon(
                                        AppSymbol.Back,
                                        contentDescription = stringResource(R.string.library_search_close),
                                        tint = if (isLight) colorScheme.primary else colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                AppIcon(
                                    AppSymbol.Search,
                                    contentDescription = null,
                                    tint = if (isLight) colorScheme.primary else colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    trailingIcon = if (isActive && query.isNotEmpty()) {
                        {
                            IconButton(onClick = { onQueryChange("") }) {
                                AppIcon(AppSymbol.Close, contentDescription = stringResource(R.string.library_search_clear))
                            }
                        }
                    } else {
                        null
                    },
                    shape = searchShape,
                    colors = searchColors,
                    contentPadding = TextFieldDefaults.contentPaddingWithoutLabel(top = 0.dp, bottom = 0.dp),
                )
            }
        },
        actions = {
            AnimatedVisibility(
                visible = !isActive,
                enter = fadeIn() + expandHorizontally(expandFrom = Alignment.Start),
                exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.Start),
            ) {
                Row(content = actions)
            }
        },
        // Pendant une recherche, le champ reste en place au défilement des résultats.
        scrollBehavior = if (isActive) null else scrollBehavior,
        colors = colors,
    )
}

private val SearchFieldHeight = 48.dp
private const val SEARCH_ACTIVE_BORDER_ALPHA = 0.55f
