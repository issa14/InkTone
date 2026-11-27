package com.inktone.core.designsystem

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable

/**
 * Couleurs neutres et épurées pour toutes les TopAppBar de l'app.
 * Fond neutre transparent/fondu dans l'arrière-plan (`background` / `surface`),
 * contenu sur `onSurface` : pas de bloc coloré lourd, esthétique fluide et élégante.
 * Lors du défilement, légère élévation tonale via `surfaceContainer`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun inkToneTopAppBarColors(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
    containerColor = MaterialTheme.colorScheme.background,
    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
    actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)
