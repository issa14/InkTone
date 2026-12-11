package com.inktone.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * Palette de marque "Deadly Depths" (Sous-lot 2a) — violet signature
 * InkTone, remplace le bleu legacy. Contraste vérifié WCAG 2.x sur les
 * fonds réels (#F4EEE3 / #100E0C). En sombre, `primary` est un lavande
 * clair : Material l'emploie comme couleur de texte (boutons texte, liens,
 * onglets), il doit tenir 4,5:1 sur les surfaces. Le violet profond de la
 * marque y passe en `primaryContainer`.
 */
val InkToneLightColorScheme = lightColorScheme(
    primary = Color(0xFF2C1E67),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4DFF6),
    onPrimaryContainer = Color(0xFF19113B),
    // Violet désaturé : lu par défaut par les puces, onglets, tiroir et pistes
    // de progression, il doit rester dans la famille de `primary`.
    secondary = Color(0xFF5E5878),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE6E0F2),
    onSecondaryContainer = Color(0xFF1C1830),
    tertiary = Color(0xFF7A4D69),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF7D9EA),
    onTertiaryContainer = Color(0xFF2F1123),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    // Crème soutenu : les cartes ivoire s'en détachent en clair, posées dessus comme du papier.
    background = Color(0xFFF4EEE3),
    onBackground = Color(0xFF1B1B1F),
    surface = Color(0xFFF8F4EC),
    onSurface = Color(0xFF1B1B1F),
    // Rôles lus par défaut par les feuilles, cartes et menus : non définis, ils
    // retombaient sur la lavande de base Material, hors charte sur fond crème.
    surfaceDim = Color(0xFFE2DBCF),
    surfaceBright = Color(0xFFFFFDF9),
    surfaceContainerLowest = Color(0xFFFFFDF9),
    surfaceContainerLow = Color(0xFFFBF7F0),
    surfaceContainer = Color(0xFFF5F1E9),
    surfaceContainerHigh = Color(0xFFEFEBE3),
    surfaceContainerHighest = Color(0xFFE9E5DD),
    // Teinte crème chaude : alignée sur surface #F8F4EC, pas la baseline bleutée Material.
    surfaceVariant = Color(0xFFE9E3D8),
    onSurfaceVariant = Color(0xFF4A463F),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFCEC7BB),
    inverseSurface = Color(0xFF303033),
    inverseOnSurface = Color(0xFFF2F0F4),
    inversePrimary = Color(0xFF7661D1),
    scrim = Color.Black,
)

/** Variante sombre optimisée OLED (fond quasi noir). */
val InkToneDarkColorScheme = darkColorScheme(
    primary = Color(0xFFC8BFFF),
    onPrimary = Color(0xFF2C1E67),
    primaryContainer = Color(0xFF2C1E67),
    // Blanc : le lavande (#A698E1) paraissait terne sur le violet profond.
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFCAC3DE),
    onSecondary = Color(0xFF322D45),
    secondaryContainer = Color(0xFF3A3452),
    onSecondaryContainer = Color(0xFFE6E0F8),
    tertiary = Color(0xFFECB8D6),
    onTertiary = Color(0xFF47213A),
    tertiaryContainer = Color(0xFF603651),
    onTertiaryContainer = Color(0xFFFFD8EC),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    // Encre chaude, pendant sombre du papier crème du thème clair : des noirs bruns plutôt que
    // bleutés, sous lesquels le halo des couvertures garde sa couleur.
    background = Color(0xFF100E0C),
    onBackground = Color(0xFFECE6DC),
    surface = Color(0xFF211D19),
    onSurface = Color(0xFFECE6DC),
    surfaceDim = Color(0xFF100E0C),
    surfaceBright = Color(0xFF3A352E),
    surfaceContainerLowest = Color(0xFF0B0A08),
    surfaceContainerLow = Color(0xFF181613),
    surfaceContainer = Color(0xFF211D19),
    surfaceContainerHigh = Color(0xFF2A2621),
    surfaceContainerHighest = Color(0xFF35302A),
    surfaceVariant = Color(0xFF48433B),
    onSurfaceVariant = Color(0xFFBDB5A8),
    outline = Color(0xFF959087),
    outlineVariant = Color(0xFF48433B),
    inverseSurface = Color(0xFFECE6DC),
    inverseOnSurface = Color(0xFF211D19),
    inversePrimary = Color(0xFF7661D1),
    scrim = Color.Black,
)

internal val ColorScheme.isLight: Boolean get() = surface.luminance() >= 0.5f

/** Fond des cartes et de la barre d'onglets : toujours plus clair que [ColorScheme.background]. */
val ColorScheme.cardContainer: Color get() = if (isLight) surfaceContainerLowest else surfaceContainer

/**
 * Violet de marque, fixe : pour les écrans d'identité (onboarding) où la
 * couleur dynamique, si l'utilisateur l'active, ne garantirait plus la marque.
 * Ailleurs, lire `MaterialTheme.colorScheme`.
 */
object InkToneBrand {
    /** Accent700 — `primary` du thème clair. */
    val violet = Color(0xFF2C1E67)

    /** Cont.300 — accent lisible en texte sur fond sombre (7,23:1). */
    val violetLight = Color(0xFFA698E1)
}
