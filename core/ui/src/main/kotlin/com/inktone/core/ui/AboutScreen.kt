package com.inktone.core.ui

import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.EntryRowGlyph
import com.inktone.core.designsystem.InkToneBrandMark
import com.inktone.core.designsystem.InkToneEntryDivider
import com.inktone.core.designsystem.InkToneEntryRow
import com.inktone.core.designsystem.InkToneIconBadge
import com.inktone.core.designsystem.InkToneSectionHeader
import com.inktone.core.designsystem.NarrativeAccentFamily
import kotlinx.coroutines.launch

private const val SUPPORT_EMAIL = "issadotnet@gmail.com"

/**
 * D.5 — Version dynamique, liens cliquables, mentions techniques corrigées.
 * Marque, engagements sans cadre, puis une seule carte pour les liens et les licences.
 *
 * [versionName] permet au caller (module `app`) de fournir
 * `BuildConfig.VERSION_NAME` — `core:ui` n'a pas `buildConfig` activé.
 * [ttsEngineLabel] est fourni de la meme facon (`AboutViewModel`) : le
 * diagnostic annoncait auparavant un moteur en dur, donc faux des que
 * l'utilisateur en changeait.
 */
@Composable
fun AboutScreen(
    versionName: String = "0.1.0",
    ttsEngineLabel: String = "Non déterminé",
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.lg)
                // Dans le défilement : le bas de page remonte au-dessus de la barre d'onglets.
                .padding(bottom = LocalBottomBarInset.current),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(InkToneSpacing.md))
            InkToneBrandMark(
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(72.dp),
            )
            Spacer(Modifier.height(InkToneSpacing.sm))
            Text(
                "InkTone",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = NarrativeAccentFamily,
            )
            // Pas de copie du diagnostic : « Signaler un problème » le joint
            // déjà à l'e-mail, seul usage qu'on en ait (retour Issa, P2-15).
            Text(
                "Version $versionName",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(InkToneSpacing.md))
            Text(
                "Lisez et écoutez vos livres sur votre téléphone, sans compte. " +
                    "La synchronisation, les catalogues en ligne et la voix en ligne sont facultatifs.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg),
            )

            Spacer(Modifier.height(InkToneSpacing.xl))
            EngagementsGrid()

            InkToneSectionHeader("Aide et ressources", modifier = Modifier.fillMaxWidth())
            InkToneCard(modifier = Modifier.fillMaxWidth()) {
                // Dans l'application, pas seulement sur la fiche du store : exigence de publication.
                // `main` du dépôt public, donc jamais une copie qui se désynchroniserait.
                InkToneEntryRow(
                    AppSymbol.Lock,
                    "Politique de confidentialité",
                    "Ce qui reste sur l'appareil ou en sort",
                    onClick = { uriHandler.openUri("https://github.com/issa14/InkTone/blob/main/PRIVACY.md") },
                )
                InkToneEntryDivider()
                InkToneEntryRow(
                    AppSymbol.Article,
                    "Dépôt GitHub officiel",
                    "github.com/issa14/InkTone",
                    onClick = { uriHandler.openUri("https://github.com/issa14/InkTone") },
                )
                InkToneEntryDivider()
                InkToneEntryRow(
                    AppSymbol.WarningAmber,
                    "Signaler un problème",
                    "E-mail prérempli avec le diagnostic",
                    onClick = {
                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:")
                            putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
                            putExtra(Intent.EXTRA_SUBJECT, "Problème InkTone")
                            putExtra(Intent.EXTRA_TEXT, buildDiagnostics(versionName, ttsEngineLabel))
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, "Signaler un problème")) }
                            .onFailure {
                                scope.launch { snackbarHostState.showSnackbar("Aucune application de messagerie disponible") }
                            }
                    },
                )
                InkToneEntryDivider()
                LicensesEntry()
            }

            Spacer(Modifier.height(InkToneSpacing.lg))
            Text("© ${java.time.Year.now().value} InkTone.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(InkToneSpacing.xxl))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomBarInset.current),
        )
    }
}

/** Diagnostics système joints à l'e-mail de signalement d'un problème. */
private fun buildDiagnostics(versionName: String, ttsEngineLabel: String): String = buildString {
    appendLine("Version : $versionName")
    appendLine("Modèle : ${android.os.Build.MODEL}")
    appendLine("OS : Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
    appendLine("Moteur TTS : $ttsEngineLabel")
}

@Composable
private fun EngagementsGrid() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
    ) {
        EngagementPillar(
            icon = AppSymbol.Device,
            title = "Sans compte",
            subtitle = "Aucune inscription",
            modifier = Modifier.weight(1f),
        )
        EngagementPillar(
            icon = AppSymbol.Lock,
            title = "Vie privée",
            subtitle = "Par défaut, rien n'est envoyé",
            modifier = Modifier.weight(1f),
        )
        EngagementPillar(
            icon = AppSymbol.CloudDisconnected,
            title = "Hors ligne",
            subtitle = "Aucune connexion requise",
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun EngagementPillar(icon: AppSymbol, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        InkToneIconBadge(icon)
        Spacer(Modifier.height(InkToneSpacing.sm))
        Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

/** Dernière rangée de la carte : se déplie sur place. */
@Composable
private fun LicensesEntry() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    InkToneEntryRow(
        AppSymbol.Article,
        "Licences",
        "Bibliothèques, voix et polices",
        onClick = { expanded = !expanded },
        trailing = {
            EntryRowGlyph(
                if (expanded) AppSymbol.KeyboardArrowUp else AppSymbol.KeyboardArrowDown,
                contentDescription = if (expanded) "Replier" else "Déplier",
            )
        },
    )
    if (expanded) {
        Column(Modifier.padding(start = InkToneSpacing.lg, end = InkToneSpacing.lg, bottom = InkToneSpacing.md)) {
            LicenseRow("InkTone (code source)", "MIT")
            LicenseRow("Readium (parseur EPUB)", "BSD-3-Clause")
            LicenseRow("Pdfium (rendu PDF)", "BSD-3-Clause")
            // Attribution obligatoire : la voix siwis et le modele d'alignement
            // force sont sous CC-BY-4.0, qui impose de crediter l'auteur dans
            // l'application distribuee, pas seulement dans le depot (THIRD_PARTY_NOTICES.md).
            LicenseRow("Voix Siwis, Piper VITS (données SIWIS, base Hi-Fi TTS 92)", "CC-BY-4.0")
            LicenseRow("NeMo FastConformer CTC, NVIDIA (alignement mot à mot)", "CC-BY-4.0")
            LicenseRow("ONNX Runtime (inférence)", "MIT")
            LicenseRow("sherpa-onnx (synthèse vocale)", "Apache-2.0")
            // Compilé dans la bibliothèque de sherpa-onnx et livré avec chaque voix (THIRD_PARTY_NOTICES.md).
            LicenseRow("espeak-ng (phonétisation)", "GPL-3.0")
            LicenseRow("Jetpack Compose, Room, Hilt, Media3, WorkManager", "Apache-2.0")
            LicenseRow("Polices Literata, Work Sans, OpenDyslexic, Source Serif 4", "SIL Open Font License 1.1")
        }
    }
}

@Composable
private fun LicenseRow(label: String, license: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(InkToneSpacing.sm))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                // Une seule couleur : la licence est une information, pas une catégorie.
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .padding(horizontal = InkToneSpacing.sm, vertical = 3.dp),
        ) {
            Text(license, color = MaterialTheme.colorScheme.onSecondaryContainer, style = MaterialTheme.typography.labelSmall)
        }
    }
}
