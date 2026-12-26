package com.inktone.core.ui

import androidx.compose.ui.res.stringResource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.inktone.core.designsystem.R as DesignR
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
    val reportTitle = stringResource(R.string.about_report_problem)
    val reportSubject = stringResource(R.string.about_report_problem_subject)
    val noEmailApp = stringResource(R.string.about_no_email_app)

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
                stringResource(R.string.about_version, versionName),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(InkToneSpacing.md))
            Text(
                stringResource(R.string.about_tagline),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium.copy(lineBreak = LineBreak.Heading),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = InkToneSpacing.lg),
            )

            Spacer(Modifier.height(InkToneSpacing.xl))
            EngagementsGrid()

            InkToneSectionHeader(stringResource(R.string.about_help_section), modifier = Modifier.fillMaxWidth())
            InkToneCard(modifier = Modifier.fillMaxWidth()) {
                // Dans l'application, pas seulement sur la fiche du store : exigence de publication.
                // `main` du dépôt public, donc jamais une copie qui se désynchroniserait.
                InkToneEntryRow(
                    AppSymbol.Lock,
                    stringResource(R.string.about_privacy_policy),
                    stringResource(R.string.about_privacy_policy_subtitle),
                    onClick = { uriHandler.openUri("https://github.com/issa14/InkTone/blob/main/PRIVACY.md") },
                )
                InkToneEntryDivider()
                InkToneEntryRow(
                    AppSymbol.Article,
                    stringResource(R.string.about_repository),
                    "github.com/issa14/InkTone",
                    onClick = { uriHandler.openUri("https://github.com/issa14/InkTone") },
                )
                InkToneEntryDivider()
                InkToneEntryRow(
                    AppSymbol.WarningAmber,
                    reportTitle,
                    stringResource(R.string.about_report_problem_subtitle),
                    onClick = {
                        val intent = Intent(Intent.ACTION_SENDTO).apply {
                            data = Uri.parse("mailto:")
                            putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
                            putExtra(Intent.EXTRA_SUBJECT, reportSubject)
                            putExtra(Intent.EXTRA_TEXT, buildDiagnostics(versionName, ttsEngineLabel))
                        }
                        runCatching { context.startActivity(Intent.createChooser(intent, reportTitle)) }
                            .onFailure {
                                scope.launch { snackbarHostState.showSnackbar(noEmailApp) }
                            }
                    },
                )
                InkToneEntryDivider()
                LicensesEntry(versionName)
            }

            Spacer(Modifier.height(InkToneSpacing.lg))
            Text(stringResource(R.string.about_copyright, java.time.Year.now().value), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(InkToneSpacing.xxl))
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomBarInset.current),
        )
    }
}

/** Diagnostics système joints à l'e-mail de signalement d'un problème. Non traduits : lus par le support (glossaire). */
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
            title = stringResource(R.string.about_no_account),
            subtitle = stringResource(R.string.about_no_account_subtitle),
            modifier = Modifier.weight(1f),
        )
        EngagementPillar(
            icon = AppSymbol.Lock,
            title = stringResource(R.string.about_privacy),
            subtitle = stringResource(R.string.about_privacy_subtitle),
            modifier = Modifier.weight(1f),
        )
        EngagementPillar(
            icon = AppSymbol.CloudDisconnected,
            title = stringResource(R.string.about_offline),
            subtitle = stringResource(R.string.about_offline_subtitle),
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
private fun LicensesEntry(versionName: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showGplLicense by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    InkToneEntryRow(
        AppSymbol.Article,
        stringResource(R.string.about_licenses),
        stringResource(R.string.about_licenses_subtitle),
        onClick = { expanded = !expanded },
        trailing = {
            EntryRowGlyph(
                if (expanded) AppSymbol.KeyboardArrowUp else AppSymbol.KeyboardArrowDown,
                contentDescription = stringResource(if (expanded) DesignR.string.common_collapse else DesignR.string.common_expand),
            )
        },
    )
    if (expanded) {
        Column(Modifier.padding(bottom = InkToneSpacing.md)) {
            Column(Modifier.padding(horizontal = InkToneSpacing.lg)) {
                LicenseRow(stringResource(R.string.about_license_inktone), "MIT")
                LicenseRow(stringResource(R.string.about_license_readium), "BSD-3-Clause")
                LicenseRow(stringResource(R.string.about_license_pdfium), "BSD-3-Clause")
                LicenseRow("commonmark-java (Markdown)", "BSD-2-Clause")
                // CC-BY-4.0 impose cette attribution dans l'application distribuée.
                LicenseRow(stringResource(R.string.about_license_siwis), "CC-BY-4.0")
                LicenseRow(stringResource(R.string.about_license_nemo), "CC-BY-4.0")
                LicenseRow(stringResource(R.string.about_license_onnxruntime), "MIT")
                LicenseRow(stringResource(R.string.about_license_sherpa), "Apache-2.0")
                LicenseRow(stringResource(R.string.about_license_espeak), "GPL-3.0-or-later")
                LicenseRow("Jetpack Compose, Room, Hilt, Media3, WorkManager", "Apache-2.0")
                LicenseRow(stringResource(R.string.about_license_fonts), "SIL Open Font License 1.1")
            }
            InkToneEntryDivider()
            InkToneEntryRow(
                AppSymbol.Article,
                stringResource(R.string.about_espeak_gpl_text),
                stringResource(R.string.about_espeak_gpl_text_subtitle),
                onClick = { showGplLicense = true },
            )
            InkToneEntryDivider()
            InkToneEntryRow(
                AppSymbol.Article,
                stringResource(R.string.about_espeak_sources),
                stringResource(R.string.about_espeak_sources_subtitle),
                onClick = {
                    uriHandler.openUri(
                        "https://github.com/issa14/InkTone/blob/v$versionName/docs/legal/ESPEAK_NG_GPL_SOURCE.md",
                    )
                },
            )
        }
    }
    if (showGplLicense) {
        GplLicenseDialog(onDismiss = { showGplLicense = false })
    }
}

@Composable
private fun GplLicenseDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val licenseText = remember(context) {
        context.resources.openRawResource(R.raw.gpl_3_0).bufferedReader().use { it.readText() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.about_espeak_gpl_title)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SelectionContainer {
                    Text(licenseText, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.about_espeak_gpl_close))
            }
        },
    )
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
