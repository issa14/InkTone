package com.inktone.feature.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSlider
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.ui.R as UiR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.multiplierText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.model.isSystemVoice
import com.inktone.domain.model.voiceLabel
import java.util.Locale

/**
 * Panneau Voix et vitesse du Lecteur : la voix active (choisie dans les
 * Réglages, décision D74), la vitesse, et l'accès aux règles de prononciation.
 * Lecture/Pause et navigation par phrase n'y figurent pas : le bandeau les
 * porte déjà (audit UI P1-6). Le minuteur a son propre panneau.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderTtsPanel(
    activeVoiceProfile: VoiceProfile?,
    onSpeedChange: (Float) -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenPronunciationRules: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resources = LocalContext.current.resources
    val speed = activeVoiceProfile?.speed ?: 1.0f
    // Valeur suivie pendant le geste, transmise à la fin seulement : la
    // narration en cours est relancée à chaque changement (audit UX A6).
    var speedDraft by remember(speed) { mutableFloatStateOf(speed) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Grande police sur petit écran : le bas de la feuille sortait de l'écran.
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.lg),
        ) {
            Text(stringResource(R.string.reader_voice_and_speed), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(InkToneSpacing.sm))

            NavigationRow(
                title = activeVoiceProfile?.let { voiceName(it.voice).resolve() } ?: stringResource(R.string.reader_default_voice),
                supporting = activeVoiceProfile?.let { voiceDetails(it, LocalConfiguration.current.locales[0]).resolve() },
                clickLabel = stringResource(R.string.reader_change_voice),
                onClick = onOpenVoiceSettings,
            )

            Spacer(Modifier.height(InkToneSpacing.md))

            InkToneSlider(
                label = stringResource(R.string.reader_speed),
                value = speedDraft.coerceIn(VoiceProfile.SPEED_RANGE),
                range = VoiceProfile.SPEED_RANGE,
                onValueChange = { speedDraft = it },
                onValueChangeFinished = { onSpeedChange(speedDraft) },
                steps = 5, // crans de 0,25
                displayFormatter = { multiplierText(it).resolve(resources) },
            )

            Spacer(Modifier.height(InkToneSpacing.sm))

            NavigationRow(
                title = stringResource(R.string.reader_pronunciation),
                supporting = stringResource(R.string.reader_pronunciation_supporting),
                clickLabel = stringResource(R.string.reader_open_pronunciation_rules),
                onClick = onOpenPronunciationRules,
            )

            Spacer(Modifier.height(InkToneSpacing.lg))
        }
    }
}

/** Ligne qui mène ailleurs : titre, précision, chevron ; toute la ligne est la cible. */
@Composable
private fun NavigationRow(title: String, supporting: String?, clickLabel: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .padding(vertical = InkToneSpacing.md),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AppIcon(AppSymbol.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Prénom seul : la langue, précisée dessous, rendait le suffixe « (FR) » redondant. */
internal fun voiceName(voice: String): UiText =
    if (isSystemVoice(voice)) UiText(UiR.string.voice_system) else UiText.Verbatim(voiceLabel(voice).replace(REGION_SUFFIX, ""))

/** Moteur et langue de la voix : « Voix en ligne · Français de Suisse ». */
internal fun voiceDetails(profile: VoiceProfile, locale: Locale): UiText =
    UiText(R.string.reader_voice_details, engineDisplayName(profile.engine), languageDisplayName(profile.language, locale))

private val REGION_SUFFIX = Regex("""\s*\([A-Z]{2}\)$""")

private fun engineDisplayName(engine: TtsEngineId): UiText = when (engine) {
    TtsEngineId.SHERPA_ONNX -> UiText(UiR.string.voice_type_natural)
    TtsEngineId.ANDROID_NATIVE -> UiText(UiR.string.voice_type_device)
    TtsEngineId.PIPER -> UiText.Verbatim("Piper")
    TtsEngineId.EDGE_TTS -> UiText(UiR.string.voice_type_online)
}

/** Les variantes régionales du français ont leur nom ; les autres langues, celui de la plateforme. */
private fun languageDisplayName(languageCode: String, locale: Locale): UiText {
    val code = languageCode.replace('_', '-')
    return when {
        code.equals("fr-CH", ignoreCase = true) -> UiText(UiR.string.voice_language_fr_ch)
        code.equals("fr-BE", ignoreCase = true) -> UiText(UiR.string.voice_language_fr_be)
        code.equals("fr-CA", ignoreCase = true) -> UiText(UiR.string.voice_language_fr_ca)
        else -> {
            val name = Locale.forLanguageTag(code).getDisplayLanguage(locale)
            UiText.Verbatim(if (name.isBlank()) languageCode else name.replaceFirstChar { it.titlecase(locale) })
        }
    }
}
