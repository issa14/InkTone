package com.inktone.feature.reader

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily as ComposeFontFamily
import com.inktone.core.designsystem.OpenDyslexicFamily
import com.inktone.core.designsystem.SourceSerifFamily
import com.inktone.core.designsystem.calculateContrastRatio
import com.inktone.core.designsystem.toColor
import com.inktone.domain.model.EffectiveReadingSettings
import com.inktone.domain.model.FontFamily as DomainFontFamily
import com.inktone.domain.model.ReadingTheme
import com.inktone.feature.reader.rendering.BookTextColors

/**
 * Extrait de ReaderScreen (Tâche 4.7) pour rester testable en JVM pur —
 * un Composable privé ne peut pas être appelé depuis un test JUnit
 * classique sans moteur de rendu Compose.
 *
 * Lot 9 — les couleurs viennent désormais du [ReadingTheme] résolu
 * (intégré ou personnalisé), plus d'un `when` exhaustif sur un enum fermé.
 */
object ThemeColors {
    fun background(theme: ReadingTheme): Color = theme.backgroundColorHex.toColor()
    fun text(theme: ReadingTheme): Color = theme.textColorHex.toColor()
    fun accent(theme: ReadingTheme): Color = theme.accentColorHex.toColor()
    fun highlight(theme: ReadingTheme): Color = theme.highlightColorHex.toColor()

    /**
     * Illustrations dans un thème sombre : ramenées à 85 % de leur luminosité, sans
     * inversion, pour qu'une image claire n'éblouisse pas au milieu d'une page noire
     * (audit UX 18). La sombreur se lit à la luminance du fond, thèmes personnalisés compris.
     */
    fun imageFilter(theme: ReadingTheme): ColorFilter? {
        if (background(theme).luminance() >= DARK_BACKGROUND_LUMINANCE) return null
        return ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(DARK_IMAGE_BRIGHTNESS, DARK_IMAGE_BRIGHTNESS, DARK_IMAGE_BRIGHTNESS, 1f) })
    }

    /**
     * Couleurs de la narration. Les thèmes intégrés ont chacun leur palette : un accent
     * unique à opacité fixe disparaît sur fond noir et se confond avec le texte en Sépia.
     * Un thème personnalisé la dérive de son accent ou de son surlignage.
     */
    fun narration(theme: ReadingTheme): NarrationColors {
        val background = background(theme)
        val text = text(theme)
        val palette = NARRATION_PALETTES[theme.id] ?: derivedPalette(theme)
        var scrim = READ_SCRIM_ALPHA
        while (scrim > 0f &&
            calculateContrastRatio(background, background.copy(alpha = scrim).compositeOver(text)) < NARRATION_MIN_CONTRAST
        ) {
            scrim -= WORD_HIGHLIGHT_ALPHA_STEP
        }
        return NarrationColors(
            text = text,
            word = palette.word,
            wordPill = palette.wordPill,
            sentence = palette.sentence,
            readScrim = background.copy(alpha = scrim.coerceAtLeast(0f)),
        )
    }

    private fun derivedPalette(theme: ReadingTheme): NarrationPalette {
        val background = background(theme)
        val text = text(theme)
        // La teinte la plus éloignée du texte : c'est elle qui fera ressortir le mot.
        val hue = listOf(accent(theme), highlight(theme)).maxBy { calculateContrastRatio(text, it) }
        val sentence = hue.copy(alpha = DERIVED_SENTENCE_ALPHA).compositeOver(background)
        val pill = hue.copy(alpha = DERIVED_PILL_ALPHA).compositeOver(sentence)
        var share = 0f
        while (share < 1f && calculateContrastRatio(pill, lerp(hue, text, share)) < NARRATION_MIN_CONTRAST) {
            share += WORD_HIGHLIGHT_ALPHA_STEP
        }
        return NarrationPalette(sentence, pill, lerp(hue, text, share.coerceAtMost(1f)))
    }

    private class NarrationPalette(val sentence: Color, val wordPill: Color, val word: Color)

    private val NARRATION_PALETTES: Map<String, NarrationPalette> = run {
        val ambre = NarrationPalette(Color(0xFF332A18), Color(0xFF704C08), Color(0xFFFFC04D))
        mapOf(
            ReadingTheme.PAPIER_CLAIR.id to NarrationPalette(Color(0xFFE6E1F4), Color(0xFFC6B8FB), Color(0xFF3F22BE)),
            ReadingTheme.OPEN_DYSLEXIC_ESPACEMENT.id to
                NarrationPalette(Color(0xFFEAE5F8), Color(0xFFCABDFC), Color(0xFF3F22BE)),
            ReadingTheme.SEPIA_VINTAGE.id to NarrationPalette(Color(0xFFF1D6A6), Color(0xFFFFB25A), Color(0xFF8C2A04)),
            ReadingTheme.SAUGE_OLIVE.id to NarrationPalette(Color(0xFFCFDCA9), Color(0xFFEBCB5C), Color(0xFF7A2C08)),
            ReadingTheme.OBSIDIENNE.id to ambre,
            ReadingTheme.NOIR_ABSOLU_AMOLED.id to ambre,
        )
    }

    internal const val NARRATION_MIN_CONTRAST = 4.5
    internal const val DARK_IMAGE_BRIGHTNESS = 0.85f
    private const val DARK_BACKGROUND_LUMINANCE = 0.2f
    private const val DERIVED_SENTENCE_ALPHA = 0.16f
    private const val DERIVED_PILL_ALPHA = 0.3f
    private const val READ_SCRIM_ALPHA = 0.4f

    internal const val WORD_HIGHLIGHT_MIN_CONTRAST = 7.0
    private const val LINK_MIN_CONTRAST = 4.5
    private const val LINK_STEP = 0.1f
    private const val WORD_HIGHLIGHT_ALPHA_STEP = 0.05f

    /**
     * Couleur des barres HUD (topbar, panneau de contrôle), dérivée du
     * thème de LECTURE actif plutôt que du thème CHROME de l'app
     * (`MaterialTheme.colorScheme.surface`).
     *
     * Bug réel rapporté sur appareil : les deux thèmes sont volontairement
     * découplés (voir Theme.kt), mais `colorScheme.surface` peut se
     * retrouver proche en luminosité du fond de page en dessous quand le
     * thème de lecture choisi diverge du mode chrome — la barre paraît
     * alors « presque transparente ». En dérivant la couleur de la barre
     * du fond de lecture lui-même (mélangé vers la couleur de texte du
     * même thème, qui est déjà garantie lisible dessus), le contraste
     * reste correct quel que soit le thème choisi, par construction.
     */
    fun barSurface(theme: ReadingTheme): Color =
        androidx.compose.ui.graphics.lerp(background(theme), text(theme), 0.10f)

    /** Couleur de contenu (texte, icônes) des barres HUD — voir [barSurface]. */
    fun barContent(theme: ReadingTheme): Color = text(theme)

    /**
     * Fond d'un élément sélectionné (chapitre en cours, puce) dans les panneaux
     * du Lecteur : teinté de l'accent, assez léger pour que le texte du thème
     * y reste lisible. Sans lui, le conteneur venait du thème de l'APP.
     */
    fun selectedContainer(theme: ReadingTheme): Color =
        androidx.compose.ui.graphics.lerp(barSurface(theme), accent(theme), SELECTED_CONTAINER_ACCENT)

    internal const val SELECTED_CONTAINER_ACCENT = 0.22f

    /**
     * Couleur des liens et appels de note : l'accent du thème, rapproché du texte tant
     * qu'il ne se lit pas sur le fond (4,5:1), comme sur un thème sombre à accent foncé.
     */
    fun link(theme: ReadingTheme): Color = readableOn(background(theme), text(theme), accent(theme))

    /** Couleurs du texte du livre, ajustées au fond de [theme]. */
    fun bookText(theme: ReadingTheme): BookTextColors = BookTextColors(background(theme), text(theme))

    /**
     * [color] rapprochée de [text] juste assez pour se lire sur [background] (4,5:1) ; la teinte
     * reste reconnaissable tant que le fond le permet.
     */
    fun readableOn(background: Color, text: Color, color: Color): Color {
        var fraction = 0f
        var result = color
        while (fraction < 1f && calculateContrastRatio(background, result) < LINK_MIN_CONTRAST) {
            fraction += LINK_STEP
            result = lerp(color, text, fraction.coerceAtMost(1f))
        }
        return result
    }

    /**
     * Fond de la sélection de texte : l'accent du thème, translucide. Un cyan
     * fixe sortait de la charte ; l'accent reste distinct des couleurs
     * d'annotation et du surlignage TTS, qui ont chacun leur canal.
     */
    fun selectionBackground(theme: ReadingTheme): Color = accent(theme).copy(alpha = SELECTION_ALPHA)

    internal const val SELECTION_ALPHA = 0.35f

    /**
     * Icône posée sur un bouton plein de couleur [accent] (Lecture/Pause) :
     * la surface de barre tant qu'elle reste lisible (3:1, élément
     * d'interface), sinon le texte du thème.
     */
    fun onAccent(theme: ReadingTheme): Color {
        val surface = barSurface(theme)
        return if (calculateContrastRatio(accent(theme), surface) >= 3.0) surface else text(theme)
    }

    /**
     * Police effectivement rendue (Tâche 9.2) : la préférence globale
     * explicite gagne quand elle est définie (ex. OpenDyslexic imposé par
     * le préréglage d'accessibilité) ; `FontFamily.DEFAULT` signifie
     * « pas de choix explicite », et c'est alors la police du thème actif
     * qui s'applique — c'est CE choix qui doit entrer dans
     * `PaginationStyleKey.fontFamilyKey` (via le `TextStyle` réellement
     * rendu, jamais la police en dur) pour que changer d'ambiance
     * recalcule la pagination quand elle change de famille, sans que les
     * couleurs (qui n'affectent jamais `TextStyle`) n'invalident quoi que
     * ce soit.
     */
    fun effectiveFontFamily(effectiveSettings: EffectiveReadingSettings, theme: ReadingTheme): DomainFontFamily =
        when (effectiveSettings.fontFamily) {
            // Police du livre : le texte qu'il n'écrit dans aucune de ses polices garde celle du thème.
            DomainFontFamily.DEFAULT, DomainFontFamily.PUBLISHER -> theme.fontFamily
            else -> effectiveSettings.fontFamily
        }

    fun toComposeFontFamily(fontFamily: DomainFontFamily): ComposeFontFamily = when (fontFamily) {
        DomainFontFamily.DEFAULT -> ComposeFontFamily.Default
        DomainFontFamily.SERIF -> ComposeFontFamily.Serif
        DomainFontFamily.SANS_SERIF -> ComposeFontFamily.SansSerif
        // Embarquée (core/designsystem) et imposée par le préréglage
        // d'accessibilité : jamais de repli silencieux en SansSerif.
        DomainFontFamily.OPEN_DYSLEXIC -> OpenDyslexicFamily
        // Lot 21, tâche 10 — Source Serif 4 (OFL), police de lecture
        // française à empattements.
        DomainFontFamily.SOURCE_SERIF -> SourceSerifFamily
        // Jamais la police de base (effectiveFontFamily) : celles du livre vont à ses passages.
        DomainFontFamily.PUBLISHER -> ComposeFontFamily.Default
    }
}

/**
 * Les panneaux et boîtes de dialogue du Lecteur (luminosité, réglages, voix,
 * minuteur, sommaire, signets…) reprennent les couleurs du thème de LECTURE
 * plutôt que celles de l'interface (audit UX B17). Les couleurs de surface, de
 * texte et d'accent sont dérivées comme celles des barres du HUD.
 */
@androidx.compose.runtime.Composable
internal fun ReadingThemeScope(
    theme: ReadingTheme,
    content: @androidx.compose.runtime.Composable () -> Unit,
) {
    val base = androidx.compose.material3.MaterialTheme.colorScheme
    val surface = ThemeColors.barSurface(theme)
    val text = ThemeColors.barContent(theme)
    val scheme = base.copy(
        surface = surface,
        onSurface = text,
        surfaceVariant = surface,
        onSurfaceVariant = text.copy(alpha = 0.7f),
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surface,
        background = ThemeColors.background(theme),
        onBackground = text,
        primary = ThemeColors.accent(theme),
        onPrimary = ThemeColors.background(theme),
        primaryContainer = ThemeColors.selectedContainer(theme),
        onPrimaryContainer = text,
        secondary = ThemeColors.accent(theme),
        onSecondary = ThemeColors.background(theme),
        secondaryContainer = ThemeColors.selectedContainer(theme),
        onSecondaryContainer = text,
        tertiary = ThemeColors.accent(theme),
        onTertiary = ThemeColors.background(theme),
        outline = text.copy(alpha = 0.5f),
        outlineVariant = text.copy(alpha = 0.2f),
    )
    androidx.compose.material3.MaterialTheme(
        colorScheme = scheme,
        typography = androidx.compose.material3.MaterialTheme.typography,
        shapes = androidx.compose.material3.MaterialTheme.shapes,
        content = content,
    )
}
