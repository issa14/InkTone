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
import androidx.compose.ui.semantics.Role
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSlider
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.formatMultiplier
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.model.voiceLabel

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
            Text("Voix et vitesse", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(InkToneSpacing.sm))

            NavigationRow(
                title = activeVoiceProfile?.let { voiceName(it.voice) } ?: "Voix par défaut",
                supporting = activeVoiceProfile?.let(::voiceDetails),
                clickLabel = "Changer de voix dans les Réglages",
                onClick = onOpenVoiceSettings,
            )

            Spacer(Modifier.height(InkToneSpacing.md))

            InkToneSlider(
                label = "Vitesse",
                value = speedDraft.coerceIn(VoiceProfile.SPEED_RANGE),
                range = VoiceProfile.SPEED_RANGE,
                onValueChange = { speedDraft = it },
                onValueChangeFinished = { onSpeedChange(speedDraft) },
                steps = 5, // crans de 0,25
                displayFormatter = ::formatMultiplier,
            )

            Spacer(Modifier.height(InkToneSpacing.sm))

            NavigationRow(
                title = "Prononciation",
                supporting = "Corriger la lecture d'un mot",
                clickLabel = "Ouvrir les règles de prononciation",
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
internal fun voiceName(voice: String): String = voiceLabel(voice).replace(REGION_SUFFIX, "")

/** Moteur et langue de la voix : « Voix en ligne · Français de Suisse ». */
internal fun voiceDetails(profile: VoiceProfile): String =
    "${engineDisplayName(profile.engine)} · ${languageDisplayName(profile.language)}"

private val REGION_SUFFIX = Regex("""\s*\([A-Z]{2}\)$""")

private fun engineDisplayName(engine: TtsEngineId): String = when (engine) {
    TtsEngineId.SHERPA_ONNX -> "Voix naturelle"
    TtsEngineId.ANDROID_NATIVE -> "Voix du téléphone"
    TtsEngineId.PIPER -> "Piper"
    TtsEngineId.EDGE_TTS -> "Voix en ligne"
}

private fun languageDisplayName(languageCode: String): String {
    val code = languageCode.replace('_', '-')
    return when {
        code.equals("fr-CH", ignoreCase = true) -> "Français de Suisse"
        code.equals("fr-BE", ignoreCase = true) -> "Français de Belgique"
        code.equals("fr-CA", ignoreCase = true) -> "Français du Canada"
        code.startsWith("fr", ignoreCase = true) -> "Français"
        code.startsWith("en", ignoreCase = true) -> "English"
        code.startsWith("es", ignoreCase = true) -> "Español"
        code.startsWith("de", ignoreCase = true) -> "Deutsch"
        else -> languageCode
    }
}
