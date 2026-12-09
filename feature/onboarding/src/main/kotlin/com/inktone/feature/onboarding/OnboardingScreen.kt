package com.inktone.feature.onboarding

import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.AppIcon
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.BookShelfIllustration
import com.inktone.core.designsystem.InkToneBrand
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.NarrativeAccentFamily
import com.inktone.core.designsystem.R as DesignR
import kotlinx.coroutines.launch

private const val PAGE_COUNT = 3

/** Thème réellement appliqué, pas celui du système : l'app peut forcer le clair ou le sombre. */
@Composable
internal fun isAppInDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Violet de marque fixe sur cet écran d'identité : la couleur dynamique ne garantirait pas la marque. */
@Composable
private fun accentColor(): Color = if (isAppInDarkTheme()) InkToneBrand.violetLight else InkToneBrand.violet

/** Illustrations réduites à grande police, pour laisser la place au texte. */
@Composable
private fun isLargeFontScale(): Boolean = LocalDensity.current.fontScale > 1.3f

/**
 * Trois pages posées sur le fond, sans carte : « Passer » en haut à droite,
 * points et bouton plein largeur fixes en bas, à portée du pouce
 * (maquette onboarding validée le 2026-12-02).
 */
@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel = hiltViewModel(),
    onDone: (importFirstBook: Boolean) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val accent = accentColor()
    val isLastPage = pagerState.currentPage == PAGE_COUNT - 1

    LaunchedEffect(state.hasCompleted) {
        if (state.hasCompleted) onDone(state.importFirstBook)
    }

    Scaffold { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            Box(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = InkToneSpacing.sm),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (!isLastPage) {
                    TextButton(onClick = { viewModel.onIntent(OnboardingIntent.Complete()) }) {
                        Text(stringResource(R.string.onboarding_skip), color = accent)
                    }
                }
            }

            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().weight(1f)) { page ->
                when (page) {
                    0 -> WelcomePage(accent)
                    1 -> ListenPage(accent)
                    else -> FirstBookPage()
                }
            }

            Column(
                Modifier.fillMaxWidth().padding(start = InkToneSpacing.xl, end = InkToneSpacing.xl, top = InkToneSpacing.lg, bottom = InkToneSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PageIndicators(pageCount = PAGE_COUNT, currentPage = pagerState.currentPage, accent = accent)
                Spacer(Modifier.height(InkToneSpacing.xl))
                // Contraste forcé : violet de marque et texte blanc, lisibles en clair comme en sombre.
                val brandButton = ButtonDefaults.buttonColors(containerColor = InkToneBrand.violet, contentColor = Color.White)
                if (isLastPage) {
                    Button(
                        onClick = { viewModel.onIntent(OnboardingIntent.Complete(importFirstBook = true)) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                        colors = brandButton,
                    ) { Text(stringResource(DesignR.string.common_import_book), style = MaterialTheme.typography.titleMedium) }
                    TextButton(
                        onClick = { viewModel.onIntent(OnboardingIntent.Complete()) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.onboarding_later), color = accent) }
                } else {
                    Button(
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                        colors = brandButton,
                    ) { Text(stringResource(R.string.onboarding_next), style = MaterialTheme.typography.titleMedium) }
                    // Même hauteur que « Plus tard » : le bouton ne saute pas d'une page à l'autre.
                    Spacer(Modifier.heightIn(min = 48.dp))
                }
            }
        }
    }
}

/**
 * Contenu d'une page, centré quand il tient et défilable sinon : à grande
 * police, le texte sortait de l'écran (audit UI P1-15).
 */
@Composable
private fun OnboardingPage(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = InkToneSpacing.xl, vertical = InkToneSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

@Composable
private fun PageTitle(text: String, fontSize: Int = 30) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium.copy(
            fontFamily = NarrativeAccentFamily,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.15f).sp,
        ),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun BodyText(text: String) {
    Text(
        text,
        // Lignes équilibrées : pas de mot seul sur la dernière ligne.
        style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading),
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.widthIn(max = 320.dp),
    )
}

@Composable
private fun WelcomePage(accent: Color) {
    OnboardingPage {
        Image(
            painter = painterResource(com.inktone.core.designsystem.R.drawable.app_icon_monochrome),
            contentDescription = null,
            modifier = Modifier.size(if (isLargeFontScale()) 140.dp else 200.dp),
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(accent),
        )
        Spacer(Modifier.height(InkToneSpacing.lg))
        PageTitle("InkTone", fontSize = 44)
        Spacer(Modifier.height(InkToneSpacing.md))
        Text(
            stringResource(R.string.onboarding_welcome_tagline),
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = NarrativeAccentFamily, fontSize = 22.sp, lineHeight = 29.sp, letterSpacing = 0.sp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ListenPage(accent: Color) {
    OnboardingPage {
        NarrationDemo(accent)
        Spacer(Modifier.height(InkToneSpacing.xxl))
        PageTitle(stringResource(R.string.onboarding_listen_title))
        Spacer(Modifier.height(InkToneSpacing.md))
        // La promesse vise la voix naturelle seule : les autres moteurs n'ont pas de minutage par mot.
        BodyText(stringResource(R.string.onboarding_listen_body))
        Spacer(Modifier.height(InkToneSpacing.lg))
        // Des atouts à lire, pas à toucher : icône et texte, sans forme de bouton (audit UX 26).
        Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm)) {
            listOf(
                AppSymbol.CloudDisconnected to R.string.onboarding_listen_offline,
                AppSymbol.Speed to R.string.onboarding_listen_speed,
                AppSymbol.FormatSize to R.string.onboarding_listen_layout,
            ).forEach { (symbol, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(symbol, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(InkToneSpacing.sm))
                    Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

@Composable
private fun FirstBookPage() {
    OnboardingPage {
        val large = isLargeFontScale()
        Box(
            Modifier
                .size(if (large) 132.dp else 176.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center,
        ) {
            BookShelfIllustration(width = if (large) 90.dp else 120.dp)
        }
        Spacer(Modifier.height(InkToneSpacing.xxl))
        PageTitle(stringResource(R.string.onboarding_first_book_title))
        Spacer(Modifier.height(InkToneSpacing.md))
        BodyText(stringResource(R.string.onboarding_first_book_body))
    }
}

@Composable
private fun PageIndicators(pageCount: Int, currentPage: Int, accent: Color, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.onboarding_page_indicator, currentPage + 1, pageCount)
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val isActive = index == currentPage
            Box(
                Modifier
                    .size(width = if (isActive) 20.dp else 6.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(if (isActive) accent else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}
