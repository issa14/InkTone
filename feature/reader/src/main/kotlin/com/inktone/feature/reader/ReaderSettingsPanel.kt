package com.inktone.feature.reader

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.model.PageTapZones
import com.inktone.domain.model.ReaderOrientation
import com.inktone.domain.model.ImportedFont
import java.io.File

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.inktone.core.designsystem.InkToneSectionHeader
import com.inktone.core.designsystem.InkToneSegmentedControl
import com.inktone.core.designsystem.InkToneSlider
import com.inktone.core.ui.R as UiR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.readingThemeNameText
import com.inktone.core.ui.resolve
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
    currentParagraphSpacingStep: Int = UserPreferences.PARAGRAPH_SPACING_STEP_DEFAULT,
    currentLetterSpacingEm: Float = UserPreferences.LETTER_SPACING_DEFAULT,
    currentFontWeightStep: Int = UserPreferences.FONT_WEIGHT_STEP_DEFAULT,
    isTextJustified: Boolean,
    keepScreenOn: Boolean,
    // Correctif Lot 21 — jusqu'ici aucun écran ne dispatchait
    // `SettingsIntent.SetFontFamily` : OpenDyslexic (hors préréglage
    // d'accessibilité) et Source Serif 4 étaient rendues mais
    // inatteignables. Valeurs par défaut pour ne pas casser les appelants
    // existants (tests inclus).
    currentFontFamily: DomainFontFamily = DomainFontFamily.DEFAULT,
    currentCustomFontId: String? = null,
    importedFonts: List<ImportedFont> = emptyList(),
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
    onParagraphSpacingStepChange: (Int) -> Unit = {},
    onLetterSpacingChange: (Float) -> Unit = {},
    onFontWeightStepChange: (Int) -> Unit = {},
    onTextJustifiedChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onAutoScrollSpeedChange: (Int) -> Unit,
    onFontFamilyChange: (DomainFontFamily) -> Unit = {},
    onCustomFontSelect: (String) -> Unit = {},
    onImportFont: (String) -> Unit = {},
    onDeleteImportedFont: (String) -> Unit = {},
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
    /** Dispositions proposées : une BD n'a pas de texte à recomposer. */
    pdfLayouts: List<PdfLayout> = PdfLayout.entries,
    pagesRightToLeft: Boolean = false,
    onPagesRightToLeftChange: (Boolean) -> Unit = {},
    pdfTextAvailable: Boolean = true,
    showsPdfSpreads: Boolean = false,
    onPdfSpreadsChange: (Boolean) -> Unit = {},
    // Taille, police, interligne… : sans effet sur l'image d'une page PDF.
    showTextSettings: Boolean = true,
    isFixedPage: Boolean = false,
    onPdfLayoutChange: (PdfLayout) -> Unit = {},
    cropsPdfMargins: Boolean = false,
    onPdfMarginsCroppedChange: (Boolean) -> Unit = {},
    // Audit UX A11 — réglette de lecture, réglage propre.
    isReadingRulerEnabled: Boolean = false,
    onReadingRulerChange: (Boolean) -> Unit = {},
    // Audit UX D75 — touches de volume pour tourner la page ou défiler.
    volumeKeysTurnPages: Boolean = false,
    onVolumeKeysChange: (Boolean) -> Unit = {},
    pageTapZones: PageTapZones = PageTapZones.EDGES,
    onPageTapZonesChange: (PageTapZones) -> Unit = {},
    // Faux en défilement : aucun appui n'y tourne de page.
    pageTapZonesApply: Boolean = true,
    brightnessSwipeEnabled: Boolean = false,
    readerOrientation: ReaderOrientation = ReaderOrientation.SYSTEM,
    onReaderOrientationChange: (ReaderOrientation) -> Unit = {},
    onBrightnessSwipeChange: (Boolean) -> Unit = {},
    // Audit UI P2-4 — l'heure système est masquée par le mode immersif ; la doubler est un choix.
    statusLineShowsClock: Boolean = true,
    statusLineShowsBattery: Boolean = true,
    onStatusLineShowsBatteryChange: (Boolean) -> Unit = {},
    onStatusLineShowsClockChange: (Boolean) -> Unit = {},
    // Luminosité du lecteur, `null` = celle du système (audit UI P1-6).
    brightness: Float? = null,
    onBrightnessChange: (Float?) -> Unit = {},
    // Ambiances proposées et thème actif : choisies d'un regard ici, au lieu du
    // bouton qui les faisait défiler à l'aveugle depuis le panneau du bas.
    themes: List<ReadingTheme> = emptyList(),
    currentThemeId: String? = null,
    onThemeSelected: (String) -> Unit = {},
    readingThemeFollowsSystem: Boolean = false,
    onReadingThemeFollowsSystemChange: (Boolean) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resources = LocalContext.current.resources
    val fontPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.toString()?.let(onImportFont)
    }
    // Libellés des menus déroulants, résolus ici : leur lambda n'est pas composable.
    val fontLabels = FONT_FAMILY_CHOICES.associateWith { stringResource(fontFamilyLabel(it)) }
    val orientationLabels = ReaderOrientation.entries.associateWith { stringResource(readerOrientationLabel(it)) }
    val tapZoneLabels = PageTapZones.entries.associateWith { stringResource(pageTapZonesLabel(it)) }
    val autoScrollLabels = UserPreferences.AUTO_SCROLL_SPEED_RANGE.associateWith { speed ->
        autoScrollSpeedLabel(speed)?.let { stringResource(it) }
    }

    var fontSizeDraft by remember(currentFontSize) { mutableFloatStateOf(currentFontSize.toFloat()) }
    var lineHeightDraft by remember(currentLineHeightMultiplier) { mutableFloatStateOf(currentLineHeightMultiplier) }
    var letterSpacingDraft by remember(currentLetterSpacingEm) { mutableFloatStateOf(currentLetterSpacingEm) }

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
                stringResource(R.string.reader_appearance),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(InkToneSpacing.lg))

            // En tête pour un PDF : c'est l'affichage de ses pages, pas le texte, qu'on y règle d'abord.
            if (showPdfMargins) {
                Text(stringResource(R.string.appearance_display), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(InkToneSpacing.sm))
                InkToneSegmentedControl(
                    options = pdfLayouts,
                    selected = pdfLayout,
                    onSelect = onPdfLayoutChange,
                    optionLabel = {
                        stringResource(
                            when (it) {
                                PdfLayout.PAGED -> R.string.appearance_pdf_layout_page
                                PdfLayout.CONTINUOUS -> R.string.appearance_pdf_layout_continuous
                                PdfLayout.TEXT -> R.string.appearance_pdf_layout_text
                            },
                        )
                    },
                    isEnabled = { it != PdfLayout.TEXT || pdfTextAvailable },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.lg))
                // Le rognage porte sur l'image des pages : sans objet en mode Texte, qui a ses propres marges.
                if (pdfLayout != PdfLayout.TEXT) {
                    Text(stringResource(R.string.appearance_margins), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(InkToneSpacing.sm))
                    InkToneSegmentedControl(
                        options = listOf(false, true),
                        selected = cropsPdfMargins,
                        onSelect = onPdfMarginsCroppedChange,
                        optionLabel = { cropped ->
                            stringResource(
                                if (cropped) R.string.appearance_pdf_margins_cropped else R.string.appearance_pdf_margins_original,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(InkToneSpacing.lg))
                }
                // Page à page seulement : en continu ou en mode Texte, les pages ne se tournent pas.
                if (pdfLayout == PdfLayout.PAGED) {
                    SettingSwitchRow(
                        label = stringResource(R.string.appearance_spreads),
                        supporting = stringResource(R.string.appearance_spreads_supporting),
                        checked = showsPdfSpreads,
                        onCheckedChange = onPdfSpreadsChange,
                    )
                    SettingSwitchRow(
                        label = stringResource(R.string.appearance_right_to_left),
                        supporting = stringResource(R.string.appearance_right_to_left_supporting),
                        checked = pagesRightToLeft,
                        onCheckedChange = onPagesRightToLeftChange,
                    )
                    Spacer(Modifier.height(InkToneSpacing.lg))
                }
            }

            // ── Aperçu en direct — le vrai texte du chapitre, dans la police de lecture ──
            if (showTextSettings) {
                Text(
                    previewText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(previewBackgroundColor, RoundedCornerShape(12.dp))
                        .padding(InkToneSpacing.lg),
                    color = previewTextColor,
                    fontFamily = previewFontFamily,
                    fontWeight = readerFontWeightFor(currentFontWeightStep), // texte du livre
                    letterSpacing = if (letterSpacingDraft > 0f) letterSpacingDraft.em else TextUnit.Unspecified,
                    fontSize = fontSizeDraft.sp,
                    lineHeight = (fontSizeDraft * lineHeightDraft).sp,
                    // Un aperçu qui ignorerait un réglage du même panneau mentirait sur son effet.
                    textAlign = if (isTextJustified) TextAlign.Justify else TextAlign.Unspecified,
                    maxLines = 5,
                )

                Spacer(Modifier.height(InkToneSpacing.sm))
            }

            // En tête : il décide où s'enregistre tout ce qui suit.
            SettingSwitchRow(
                label = stringResource(R.string.appearance_book_specific),
                // Décrit l'option, pas son état : le texte ne change pas de sens à la bascule.
                supporting = stringResource(R.string.appearance_book_specific_supporting),
                checked = isBookSpecific,
                onCheckedChange = onBookSpecificChange,
            )

            // ── Page ──
            InkToneSectionHeader(stringResource(R.string.appearance_section_page), startPadding = 0.dp)
            if (themes.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.lg)) {
                    themes.forEach { theme ->
                        ThemeSwatch(theme, selected = theme.id == currentThemeId, onClick = { onThemeSelected(theme.id) })
                    }
                }
                Spacer(Modifier.height(InkToneSpacing.sm))
                SettingSwitchRow(
                    label = stringResource(R.string.appearance_theme_follow_system),
                    supporting = stringResource(R.string.appearance_theme_follow_system_supporting),
                    checked = readingThemeFollowsSystem,
                    onCheckedChange = onReadingThemeFollowsSystemChange,
                )
                Spacer(Modifier.height(InkToneSpacing.sm))
            }
            Text(stringResource(R.string.appearance_brightness), style = MaterialTheme.typography.bodyLarge)
            ReaderBrightnessControl(value = brightness, onValueChange = onBrightnessChange)

            if (showTextSettings) {
                // ── Texte ──
                InkToneSectionHeader(stringResource(R.string.appearance_section_text), startPadding = 0.dp)
                // `onValueChangeFinished` : appliquer chaque valeur intermédiaire
                // repaginerait le chapitre à chaque pixel du geste.
                InkToneSlider(
                    label = stringResource(R.string.appearance_text_size),
                    value = fontSizeDraft,
                    range = 12f..32f,
                    onValueChange = { fontSizeDraft = it },
                    onValueChangeFinished = { onFontSizeChange(fontSizeDraft.roundToInt()) },
                )
                InkToneSlider(
                    label = stringResource(R.string.appearance_line_spacing),
                    value = lineHeightDraft,
                    range = 1.0f..2.0f,
                    onValueChange = { lineHeightDraft = it },
                    onValueChangeFinished = { onLineHeightChange(lineHeightDraft) },
                    displayFormatter = { UiText(UiR.string.format_multiplier_one_decimal, it).resolve(resources) },
                )
                InkToneSlider(
                    label = stringResource(R.string.appearance_letter_spacing),
                    value = letterSpacingDraft,
                    range = UserPreferences.LETTER_SPACING_RANGE,
                    onValueChange = { letterSpacingDraft = it },
                    onValueChangeFinished = { onLetterSpacingChange(letterSpacingDraft) },
                    displayFormatter = { value ->
                        if (value < 0.005f) {
                            resources.getString(R.string.appearance_letter_spacing_default)
                        } else {
                            resources.getString(R.string.appearance_letter_spacing_em, value)
                        }
                    },
                )
                Spacer(Modifier.height(InkToneSpacing.sm))
                Text(stringResource(R.string.appearance_font_weight), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(InkToneSpacing.sm))
                InkToneSegmentedControl(
                    options = UserPreferences.FONT_WEIGHT_STEP_RANGE.toList(),
                    selected = currentFontWeightStep,
                    onSelect = onFontWeightStepChange,
                    optionLabel = { stringResource(readerFontWeightLabel(it)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.sm))
                FontDropdown(
                    label = stringResource(R.string.appearance_font),
                    currentFontFamily = currentFontFamily,
                    currentCustomFontId = currentCustomFontId,
                    importedFonts = importedFonts,
                    fontLabels = fontLabels,
                    onSelectBuiltIn = onFontFamilyChange,
                    onSelectCustom = onCustomFontSelect,
                    onDeleteCustom = onDeleteImportedFont,
                    onImportClick = {
                        fontPickerLauncher.launch(
                            arrayOf(
                                "font/ttf",
                                "font/otf",
                                "application/x-font-ttf",
                                "application/x-font-otf",
                                "application/octet-stream",
                            ),
                        )
                    },
                )
                // Le segment choisi dit déjà la valeur : le libellé ne la répète pas.
                Spacer(Modifier.height(InkToneSpacing.sm))
                Text(stringResource(R.string.appearance_margins), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(InkToneSpacing.sm))
                InkToneSegmentedControl(
                    options = UserPreferences.MARGIN_STEP_RANGE.toList(),
                    selected = currentMarginStep,
                    onSelect = onMarginStepChange,
                    optionLabel = { stringResource(readerMarginLabel(it)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.md))
                Text(stringResource(R.string.appearance_paragraph_spacing), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(InkToneSpacing.sm))
                InkToneSegmentedControl(
                    options = UserPreferences.PARAGRAPH_SPACING_STEP_RANGE.toList(),
                    selected = currentParagraphSpacingStep,
                    onSelect = onParagraphSpacingStepChange,
                    optionLabel = { stringResource(readerParagraphSpacingLabel(it)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.sm))
                // La césure vient avec la justification, jamais séparément.
                SettingSwitchRow(
                    label = stringResource(R.string.appearance_justified),
                    supporting = stringResource(R.string.appearance_justified_supporting),
                    checked = isTextJustified,
                    onCheckedChange = onTextJustifiedChange,
                )
            }

            // ── Confort ──
            InkToneSectionHeader(stringResource(R.string.appearance_section_comfort), startPadding = 0.dp)
            // Sans effet sur l'image d'une page : ni défilement automatique, ni réglette.
            if (!isFixedPage) {
                // Mode défilement seulement, jamais sous mouvement réduit : l'explication
                // n'apparaît que lorsque le réglage est indisponible.
                SettingsDropdown(
                    label = stringResource(R.string.appearance_auto_scroll),
                    current = autoScrollSpeed,
                    optionLabel = { autoScrollLabels[it] ?: it.toString() },
                    options = UserPreferences.AUTO_SCROLL_SPEED_RANGE.toList(),
                    onSelect = onAutoScrollSpeedChange,
                    enabled = isScrollMode && !reduceMotion,
                    supporting = when {
                        !isScrollMode -> stringResource(R.string.appearance_auto_scroll_scroll_only)
                        reduceMotion -> stringResource(R.string.appearance_auto_scroll_reduced_motion)
                        else -> null
                    },
                )
                SettingSwitchRow(
                    label = stringResource(R.string.appearance_reading_ruler),
                    supporting = stringResource(R.string.appearance_reading_ruler_supporting),
                    checked = isReadingRulerEnabled,
                    onCheckedChange = onReadingRulerChange,
                )
            }
            SettingSwitchRow(
                label = stringResource(R.string.appearance_keep_screen_on),
                supporting = stringResource(R.string.appearance_keep_screen_on_supporting),
                checked = keepScreenOn,
                onCheckedChange = onKeepScreenOnChange,
            )
            SettingsDropdown(
                label = stringResource(R.string.appearance_tap_zones),
                current = pageTapZones,
                optionLabel = { tapZoneLabels.getValue(it) },
                options = PageTapZones.entries,
                onSelect = onPageTapZonesChange,
                enabled = pageTapZonesApply,
                supporting = if (pageTapZonesApply) {
                    stringResource(pageTapZonesSupporting(pageTapZones))
                } else {
                    stringResource(R.string.appearance_tap_zones_paged_only)
                },
            )
            SettingSwitchRow(
                label = stringResource(R.string.appearance_brightness_swipe),
                supporting = stringResource(R.string.appearance_brightness_swipe_supporting),
                checked = brightnessSwipeEnabled,
                onCheckedChange = onBrightnessSwipeChange,
            )
            SettingsDropdown(
                label = stringResource(R.string.appearance_orientation),
                current = readerOrientation,
                optionLabel = { orientationLabels.getValue(it) },
                options = ReaderOrientation.entries,
                onSelect = onReaderOrientationChange,
                supporting = stringResource(R.string.appearance_orientation_supporting),
            )
            SettingSwitchRow(
                label = stringResource(R.string.appearance_volume_keys),
                supporting = stringResource(R.string.appearance_volume_keys_supporting),
                checked = volumeKeysTurnPages,
                onCheckedChange = onVolumeKeysChange,
            )
            SettingSwitchRow(
                label = stringResource(R.string.appearance_show_clock),
                supporting = stringResource(R.string.appearance_show_clock_supporting),
                checked = statusLineShowsClock,
                onCheckedChange = onStatusLineShowsClockChange,
            )
            SettingSwitchRow(
                label = stringResource(R.string.appearance_show_battery),
                supporting = stringResource(R.string.appearance_show_clock_supporting),
                checked = statusLineShowsBattery,
                onCheckedChange = onStatusLineShowsBatteryChange,
            )
            if (showPdfInversion) {
                SettingSwitchRow(
                    label = stringResource(R.string.appearance_invert_scans),
                    supporting = stringResource(R.string.appearance_invert_scans_supporting),
                    checked = forcePdfInversion,
                    onCheckedChange = onForcePdfInversionChange,
                )
            }

            Spacer(Modifier.height(InkToneSpacing.xxl))
        }
    }
}

/**
 * Correctif Lot 21 — options du sélecteur de police : toutes les valeurs de
 * `DomainFontFamily` (une valeur ajoutée ne se retire jamais), aucun `when`
 * à maintenir en double.
 */
private val FONT_FAMILY_CHOICES = DomainFontFamily.entries.toList()

@StringRes
private fun readerOrientationLabel(orientation: ReaderOrientation): Int = when (orientation) {
    ReaderOrientation.SYSTEM -> R.string.appearance_orientation_system
    ReaderOrientation.PORTRAIT -> R.string.appearance_orientation_portrait
    ReaderOrientation.LANDSCAPE -> R.string.appearance_orientation_landscape
}

@StringRes
private fun pageTapZonesLabel(zones: PageTapZones): Int = when (zones) {
    PageTapZones.EDGES -> R.string.appearance_tap_zones_edges
    PageTapZones.WIDE_EDGES -> R.string.appearance_tap_zones_wide
    PageTapZones.ONE_HANDED -> R.string.appearance_tap_zones_one_handed
}

@StringRes
private fun pageTapZonesSupporting(zones: PageTapZones): Int = when (zones) {
    PageTapZones.EDGES -> R.string.appearance_tap_zones_edges_supporting
    PageTapZones.WIDE_EDGES -> R.string.appearance_tap_zones_wide_supporting
    PageTapZones.ONE_HANDED -> R.string.appearance_tap_zones_one_handed_supporting
}

/** Correctif Lot 21 — libellé court d'une police pour le menu déroulant. */
@StringRes
private fun fontFamilyLabel(family: DomainFontFamily): Int = when (family) {
    // DEFAULT ne désigne pas la police du téléphone : il suit celle du thème
    // de lecture (ThemeColors.effectiveFontFamily).
    DomainFontFamily.DEFAULT -> R.string.appearance_font_theme
    DomainFontFamily.SERIF -> R.string.appearance_font_serif
    DomainFontFamily.SANS_SERIF -> R.string.appearance_font_sans
    DomainFontFamily.OPEN_DYSLEXIC -> R.string.appearance_font_dyslexic
    DomainFontFamily.SOURCE_SERIF -> R.string.appearance_font_source_serif
    DomainFontFamily.PUBLISHER -> R.string.appearance_font_publisher
}

/**
 * Lot 21, tâche 9 — libellé d'un cran de vitesse d'auto-scroll.
 * `0` = désactivé, puis trois crans croissants.
 */
@StringRes
private fun autoScrollSpeedLabel(speed: Int): Int? = when (speed) {
    0 -> R.string.appearance_auto_scroll_off
    1 -> R.string.appearance_auto_scroll_slow
    2 -> R.string.appearance_auto_scroll_medium
    3 -> R.string.appearance_auto_scroll_fast
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FontDropdown(
    label: String,
    currentFontFamily: DomainFontFamily,
    currentCustomFontId: String?,
    importedFonts: List<ImportedFont>,
    fontLabels: Map<DomainFontFamily, String>,
    onSelectBuiltIn: (DomainFontFamily) -> Unit,
    onSelectCustom: (String) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onImportClick: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedCustom = currentCustomFontId?.let { id -> importedFonts.firstOrNull { it.id == id } }
    val currentLabel = selectedCustom?.displayName ?: fontLabels.getValue(currentFontFamily)
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor()
                .clickable { expanded = true }
                .padding(vertical = InkToneSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                currentLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(InkToneSpacing.xs))
            ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
        }
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            FONT_FAMILY_CHOICES.forEach { option ->
                val optionFont = if (option == DomainFontFamily.DEFAULT || option == DomainFontFamily.PUBLISHER) {
                    null
                } else {
                    ThemeColors.toComposeFontFamily(option)
                }
                DropdownMenuItem(
                    text = { Text(fontLabels.getValue(option), fontFamily = optionFont) },
                    onClick = {
                        expanded = false
                        onSelectBuiltIn(option)
                    },
                )
            }
            importedFonts.forEach { custom ->
                val composeFont = remember(custom.filePath) {
                    val file = File(custom.filePath)
                    if (file.isFile) androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(file)) else null
                }
                DropdownMenuItem(
                    text = { Text(custom.displayName, fontFamily = composeFont) },
                    trailingIcon = {
                        AppIcon(
                            AppSymbol.Delete,
                            contentDescription = stringResource(R.string.appearance_font_delete),
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { onDeleteCustom(custom.id) },
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelectCustom(custom.id)
                    },
                )
            }
            DropdownMenuItem(
                leadingIcon = { AppIcon(AppSymbol.Add, contentDescription = null, modifier = Modifier.size(20.dp)) },
                text = { Text(stringResource(R.string.appearance_font_import)) },
                onClick = {
                    expanded = false
                    onImportClick()
                },
            )
        }
    }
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
            Text(stringResource(R.string.appearance_swatch_sample), color = text, style = MaterialTheme.typography.titleMedium)
        }
        Text(
            readingThemeNameText(theme.id, theme.displayName).resolve(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = InkToneSpacing.xs),
        )
    }
}
