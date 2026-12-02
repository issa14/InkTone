package com.inktone.feature.reader

import com.inktone.core.designsystem.formatDecimal
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import com.inktone.domain.model.PdfLayout
import com.inktone.domain.model.ReadingTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inktone.core.designsystem.InkToneSectionHeader
import com.inktone.core.designsystem.InkToneSlider
import com.inktone.domain.model.FontFamily as DomainFontFamily
import com.inktone.domain.model.UserPreferences
import kotlin.math.roundToInt

/**
 * Panneau Apparence du Lecteur, en trois sections : Page (thème, luminosité),
 * Texte (taille, interligne, police, marges, justification), Confort.
 * L'aperçu montre le texte réellement en cours de lecture, dans sa police.
 *
 * L'aperçu suit la valeur *en cours de geste* des curseurs (état local) ;
 * l'intent n'est émis qu'au relâchement, pour ne pas repaginer à chaque pixel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSettingsPanel(
    currentFontSize: Int,
    currentLineHeightMultiplier: Float,
    // P4 — confort de lecture visuelle : le panneau n'exposait que la taille
    // et l'interligne.
    currentMarginStep: Int,
    isTextJustified: Boolean,
    keepScreenOn: Boolean,
    // Correctif Lot 21 — jusqu'ici aucun écran ne dispatchait
    // `SettingsIntent.SetFontFamily` : OpenDyslexic (hors préréglage
    // d'accessibilité) et Source Serif 4 étaient rendues mais
    // inatteignables. Valeurs par défaut pour ne pas casser les appelants
    // existants (tests inclus).
    currentFontFamily: DomainFontFamily = DomainFontFamily.DEFAULT,
    // Lot 21, tâche 9 — auto-scroll visuel (vitesse réglable, 0 = off).
    autoScrollSpeed: Int,
    reduceMotion: Boolean,
    isScrollMode: Boolean,
    previewText: String,
    previewTextColor: Color,
    previewBackgroundColor: Color,
    // Police réellement appliquée au livre : sans elle, l'aperçu s'affichait dans celle de l'interface.
    previewFontFamily: androidx.compose.ui.text.font.FontFamily? = null,
    onFontSizeChange: (Int) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onMarginStepChange: (Int) -> Unit,
    onTextJustifiedChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onAutoScrollSpeedChange: (Int) -> Unit,
    onFontFamilyChange: (DomainFontFamily) -> Unit = {},
    // Audit UX A8 — taille et thème propres à ce livre, ou réglages généraux.
    isBookSpecific: Boolean = false,
    onBookSpecificChange: (Boolean) -> Unit = {},
    // Audit UX B6 — inversion des pages scannées d'un PDF, qu'aucun écran ne
    // proposait : un PDF scanné restait blanc en thème sombre.
    showPdfInversion: Boolean = false,
    forcePdfInversion: Boolean = false,
    onForcePdfInversionChange: (Boolean) -> Unit = {},
    // Marges blanches d'un PDF : rognées pour grossir le texte, choix propre au livre.
    showPdfMargins: Boolean = false,
    pdfLayout: PdfLayout = PdfLayout.PAGED,
    pdfTextAvailable: Boolean = true,
    showsPdfSpreads: Boolean = false,
    onPdfSpreadsChange: (Boolean) -> Unit = {},
    // Taille, police, interligne… : sans effet sur l'image d'une page PDF.
    showTextSettings: Boolean = true,
    onPdfLayoutChange: (PdfLayout) -> Unit = {},
    cropsPdfMargins: Boolean = false,
    onPdfMarginsCroppedChange: (Boolean) -> Unit = {},
    // Audit UX A11 — réglette de lecture, réglage propre.
    isReadingRulerEnabled: Boolean = false,
    onReadingRulerChange: (Boolean) -> Unit = {},
    // Audit UX D75 — touches de volume pour tourner la page ou défiler.
    volumeKeysTurnPages: Boolean = false,
    onVolumeKeysChange: (Boolean) -> Unit = {},
    // Audit UI P2-4 — l'heure système est masquée par le mode immersif ; la doubler est un choix.
    statusLineShowsClock: Boolean = true,
    onStatusLineShowsClockChange: (Boolean) -> Unit = {},
    // Luminosité du lecteur, `null` = celle du système (audit UI P1-6).
    brightness: Float? = null,
    onBrightnessChange: (Float?) -> Unit = {},
    // Ambiances proposées et thème actif : choisies d'un regard ici, au lieu du
    // bouton qui les faisait défiler à l'aveugle depuis le panneau du bas.
    themes: List<ReadingTheme> = emptyList(),
    currentThemeId: String? = null,
    onThemeSelected: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var fontSizeDraft by remember(currentFontSize) { mutableFloatStateOf(currentFontSize.toFloat()) }
    var lineHeightDraft by remember(currentLineHeightMultiplier) { mutableFloatStateOf(currentLineHeightMultiplier) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Correctif — le panneau TT débordait de l'écran depuis
                // l'ajout du sélecteur de police (Lot 21, tâche 10) et de
                // l'auto-scroll (tâche 9) : justification, écran allumé et
                // auto-scroll étaient coupés en bas, inaccessibles. Le
                // scroll vertical ne gêne ni les Sliders (drag horizontal)
                // ni les segments de choix.
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.lg),
        ) {
            Text(
                "Apparence",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(InkToneSpacing.lg))

            // En tête pour un PDF : c'est l'affichage de ses pages, pas le texte, qu'on y règle d'abord.
            if (showPdfMargins) {
                Text("Affichage", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(InkToneSpacing.sm))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val layouts = listOf(PdfLayout.PAGED to "Page", PdfLayout.CONTINUOUS to "Continu", PdfLayout.TEXT to "Texte")
                    layouts.forEachIndexed { index, (layout, label) ->
                        SegmentedButton(
                            selected = pdfLayout == layout,
                            onClick = { onPdfLayoutChange(layout) },
                            enabled = layout != PdfLayout.TEXT || pdfTextAvailable,
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = layouts.size),
                        ) {
                            Text(label)
                        }
                    }
                }
                Spacer(Modifier.height(InkToneSpacing.lg))
                // Le rognage porte sur l'image des pages : sans objet en mode Texte, qui a ses propres marges.
                if (pdfLayout != PdfLayout.TEXT) {
                    Text("Marges", style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(InkToneSpacing.sm))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        listOf(false to "Originales", true to "Rognées").forEachIndexed { index, (cropped, label) ->
                            SegmentedButton(
                                selected = cropsPdfMargins == cropped,
                                onClick = { onPdfMarginsCroppedChange(cropped) },
                                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                            ) {
                                Text(label)
                            }
                        }
                    }
                    Spacer(Modifier.height(InkToneSpacing.lg))
                }
                // Page à page seulement : en continu ou en mode Texte, les pages ne se tournent pas.
                if (pdfLayout == PdfLayout.PAGED) {
                    SettingSwitchRow(
                        label = "Double page en paysage",
                        supporting = "Deux pages côte à côte, couverture seule",
                        checked = showsPdfSpreads,
                        onCheckedChange = onPdfSpreadsChange,
                    )
                    Spacer(Modifier.height(InkToneSpacing.lg))
                }
            }

            // ── Aperçu en direct — le vrai texte du chapitre, dans la police de lecture ──
            Text(
                previewText,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(previewBackgroundColor, RoundedCornerShape(12.dp))
                    .padding(InkToneSpacing.lg),
                color = previewTextColor,
                fontFamily = previewFontFamily,
                fontSize = fontSizeDraft.sp,
                lineHeight = (fontSizeDraft * lineHeightDraft).sp,
                // Un aperçu qui ignorerait un réglage du même panneau mentirait sur son effet.
                textAlign = if (isTextJustified) TextAlign.Justify else TextAlign.Unspecified,
                maxLines = 5,
            )

            Spacer(Modifier.height(InkToneSpacing.sm))

            // En tête : il décide où s'enregistre tout ce qui suit.
            SettingSwitchRow(
                label = "Pour ce livre uniquement",
                // Décrit l'option, pas son état : le texte ne change pas de sens à la bascule.
                supporting = "Taille et thème propres à ce livre",
                checked = isBookSpecific,
                onCheckedChange = onBookSpecificChange,
            )

            // ── Page ──
            InkToneSectionHeader("Page", startPadding = 0.dp)
            if (themes.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.lg)) {
                    themes.forEach { theme ->
                        ThemeSwatch(theme, selected = theme.id == currentThemeId, onClick = { onThemeSelected(theme.id) })
                    }
                }
                Spacer(Modifier.height(InkToneSpacing.lg))
            }
            Text("Luminosité", style = MaterialTheme.typography.bodyLarge)
            ReaderBrightnessControl(value = brightness, onValueChange = onBrightnessChange)

            if (showTextSettings) {
                // ── Texte ──
                InkToneSectionHeader("Texte", startPadding = 0.dp)
                // `onValueChangeFinished` : appliquer chaque valeur intermédiaire
                // repaginerait le chapitre à chaque pixel du geste.
                InkToneSlider(
                    label = "Taille du texte",
                    value = fontSizeDraft,
                    range = 12f..32f,
                    onValueChange = { fontSizeDraft = it },
                    onValueChangeFinished = { onFontSizeChange(fontSizeDraft.roundToInt()) },
                )
                InkToneSlider(
                    label = "Interligne",
                    value = lineHeightDraft,
                    range = 1.0f..2.0f,
                    onValueChange = { lineHeightDraft = it },
                    onValueChangeFinished = { onLineHeightChange(lineHeightDraft) },
                    displayFormatter = { "${formatDecimal(it.toDouble(), 1)}×" },
                )
                SettingsDropdown(
                    label = "Police",
                    current = currentFontFamily,
                    optionLabel = { fontFamilyLabel(it) },
                    // Chaque police s'affiche en elle-même : la comparaison se fait à l'œil.
                    optionFontFamily = { if (it == DomainFontFamily.DEFAULT) null else ThemeColors.toComposeFontFamily(it) },
                    options = FONT_FAMILY_CHOICES,
                    onSelect = onFontFamilyChange,
                )
                // Le segment coché dit déjà la valeur : le libellé ne la répète pas.
                Spacer(Modifier.height(InkToneSpacing.sm))
                Text("Marges", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(InkToneSpacing.sm))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    UserPreferences.MARGIN_STEP_RANGE.forEachIndexed { index, step ->
                        SegmentedButton(
                            selected = currentMarginStep == step,
                            onClick = { onMarginStepChange(step) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = UserPreferences.MARGIN_STEP_RANGE.count(),
                            ),
                        ) {
                            Text(readerMarginLabel(step))
                        }
                    }
                }
                Spacer(Modifier.height(InkToneSpacing.sm))
                // La césure vient avec la justification, jamais séparément.
                SettingSwitchRow(
                    label = "Texte justifié",
                    supporting = "Aligne les deux bords, avec césure",
                    checked = isTextJustified,
                    onCheckedChange = onTextJustifiedChange,
                )
            }

            // ── Confort ──
            InkToneSectionHeader("Confort", startPadding = 0.dp)
            // Mode défilement seulement, jamais sous mouvement réduit : l'explication
            // n'apparaît que lorsque le réglage est indisponible.
            SettingsDropdown(
                label = "Défilement automatique",
                current = autoScrollSpeed,
                optionLabel = { autoScrollSpeedLabel(it) },
                options = UserPreferences.AUTO_SCROLL_SPEED_RANGE.toList(),
                onSelect = onAutoScrollSpeedChange,
                enabled = isScrollMode && !reduceMotion,
                supporting = when {
                    !isScrollMode -> "En mode défilement uniquement"
                    reduceMotion -> "Désactivé par le mouvement réduit"
                    else -> null
                },
            )
            SettingSwitchRow(
                label = "Réglette de lecture",
                supporting = "Une bande suit la ligne narrée",
                checked = isReadingRulerEnabled,
                onCheckedChange = onReadingRulerChange,
            )
            SettingSwitchRow(
                label = "Garder l'écran allumé",
                supporting = "Pendant la lecture visuelle",
                checked = keepScreenOn,
                onCheckedChange = onKeepScreenOnChange,
            )
            SettingSwitchRow(
                label = "Touches de volume",
                supporting = "Tournent la page ou font défiler le texte",
                checked = volumeKeysTurnPages,
                onCheckedChange = onVolumeKeysChange,
            )
            SettingSwitchRow(
                label = "Afficher l'heure",
                supporting = "En bas de la page",
                checked = statusLineShowsClock,
                onCheckedChange = onStatusLineShowsClockChange,
            )
            if (showPdfInversion) {
                SettingSwitchRow(
                    label = "Inverser les pages scannées",
                    supporting = "Pour lire un PDF scanné en thème sombre",
                    checked = forcePdfInversion,
                    onCheckedChange = onForcePdfInversionChange,
                )
            }

            Spacer(Modifier.height(InkToneSpacing.xxl))
        }
    }
}

/**
 * Correctif Lot 21 — options du sélecteur de police. `DomainFontFamily`
 * ne comporte que 5 valeurs au total (Blueprint : une valeur ajoutée ne
 * se retire jamais) — toutes exposées ici, aucun `when` à maintenir en
 * double.
 */
private val FONT_FAMILY_CHOICES = DomainFontFamily.entries.toList()

/** Correctif Lot 21 — libellé court d'une police pour le menu déroulant. */
private fun fontFamilyLabel(family: DomainFontFamily): String = when (family) {
    // DEFAULT ne désigne pas la police du téléphone : il suit celle du thème
    // de lecture (ThemeColors.effectiveFontFamily).
    DomainFontFamily.DEFAULT -> "Selon le thème"
    DomainFontFamily.SERIF -> "Classique"
    DomainFontFamily.SANS_SERIF -> "Moderne"
    DomainFontFamily.OPEN_DYSLEXIC -> "Adaptée à la dyslexie"
    DomainFontFamily.SOURCE_SERIF -> "Source Serif"
}

/**
 * Lot 21, tâche 9 — libellé d'un cran de vitesse d'auto-scroll.
 * `0` = désactivé, puis trois crans croissants.
 */
private fun autoScrollSpeedLabel(speed: Int): String = when (speed) {
    0 -> "Désactivé"
    1 -> "Lente"
    2 -> "Moyenne"
    3 -> "Rapide"
    else -> speed.toString()
}

/**
 * Correctif Lot 21 — ligne de réglage « libellé + valeur ▾ » ouvrant un
 * menu déroulant. Remplace les rangées de segments dont les libellés
 * longs débordaient du panneau (Police à 5 options, Vitesse d'auto-scroll
 * à 4). `enabled = false` affiche la valeur mais n'ouvre pas le menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SettingsDropdown(
    label: String,
    current: T,
    optionLabel: (T) -> String,
    options: List<T>,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    supporting: String? = null,
    optionFontFamily: (T) -> androidx.compose.ui.text.font.FontFamily? = { null },
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
                .clickable(enabled = enabled) { expanded = true }
                .padding(vertical = InkToneSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                if (supporting != null) {
                    Text(
                        supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                optionLabel(current),
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Spacer(Modifier.width(InkToneSpacing.xs))
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
        }
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option), fontFamily = optionFontFamily(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

/** Ligne libellé + interrupteur, toute la ligne étant cliquable (cible tactile). */
@Composable
private fun SettingSwitchRow(
    label: String,
    supporting: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                onValueChange = onCheckedChange,
                role = Role.Switch,
            )
            .padding(vertical = InkToneSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // `onCheckedChange = null` : la ligne entière porte déjà la
        // sémantique d'accessibilité (toggleable ci-dessus) — un second
        // gestionnaire ici annoncerait deux fois le même contrôle.
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Pastille d'un thème : sa page et son texte en miniature, son nom dessous ; l'actif est cerclé de son accent. */
@Composable
private fun ThemeSwatch(theme: ReadingTheme, selected: Boolean, onClick: () -> Unit) {
    val background = ThemeColors.background(theme)
    val text = ThemeColors.text(theme)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(InkToneSpacing.xs),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .background(background, CircleShape)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) ThemeColors.accent(theme) else text.copy(alpha = 0.2f),
                    shape = CircleShape,
                ),
        ) {
            Text("Aa", color = text, style = MaterialTheme.typography.titleMedium)
        }
        Text(
            theme.displayName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = InkToneSpacing.xs),
        )
    }
}
