package com.inktone.feature.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.BookShelfIllustration
import com.inktone.core.designsystem.InkToneBrand
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.NarrativeAccentFamily
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.cardContainer
import com.inktone.core.ui.multiplierText
import com.inktone.core.ui.resolve
import kotlinx.coroutines.launch

private const val PAGE_COUNT = 3

/** Thème réellement appliqué, pas celui du système : l'app peut forcer le clair ou le sombre. */
@Composable
private fun isAppInDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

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

@OptIn(ExperimentalLayoutApi::class)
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
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
        ) {
            listOf(
                R.string.onboarding_listen_offline,
                R.string.onboarding_listen_speed,
                R.string.onboarding_listen_layout,
            ).map { stringResource(it) }.forEach { label ->
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = InkToneSpacing.md, vertical = 7.dp),
                )
            }
        }
    }
}

/**
 * Page de livre figée en pleine narration, aux couleurs du surlignage du
 * Lecteur : phrase teintée, mots dits atténués, mot prononcé sur pastille.
 * Décor : le lecteur d'écran l'ignore, le texte de la page dit la même chose.
 */
@Composable
private fun NarrationDemo(accent: Color) {
    val colors = MaterialTheme.colorScheme
    val demoRead = stringResource(R.string.onboarding_demo_read)
    val demoWord = stringResource(R.string.onboarding_demo_word)
    val demoNext = stringResource(R.string.onboarding_demo_next)
    val demoRest = stringResource(R.string.onboarding_demo_rest)
    val demoAfter = stringResource(R.string.onboarding_demo_after)
    val wordStart = demoRead.length
    val wordEnd = wordStart + demoWord.length
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = colors.onSurfaceVariant.copy(alpha = 0.6f))) { append(demoRead) }
        withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append(demoWord) } // texte du livre
        withStyle(SpanStyle(color = accent.copy(alpha = 0.8f))) { append(demoNext) }
        append(demoRest)
        append(demoAfter)
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val pill = accent.copy(alpha = 0.18f)
    val sentenceTint = if (isAppInDarkTheme()) accent.copy(alpha = 0.14f) else Color(0xFFEDE8FA)
    val sentenceEnd = wordEnd + demoNext.length + demoRest.length

    Column(
        Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {}
            .clip(RoundedCornerShape(22.dp))
            .background(colors.cardContainer)
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
            .padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 14.dp),
    ) {
        Text(
            stringResource(R.string.onboarding_demo_chapter),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(InkToneSpacing.md))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = NarrativeAccentFamily, fontSize = 16.sp, lineHeight = 26.sp),
            color = colors.onSurface,
            onTextLayout = { layout = it },
            modifier = Modifier.drawBehind {
                val l = layout ?: return@drawBehind
                // Phrase en cours : une bande arrondie par ligne, comme dans le Lecteur.
                for (line in l.getLineForOffset(0)..l.getLineForOffset(sentenceEnd - 1)) {
                    val left = if (line == 0) l.getHorizontalPosition(0, true) else l.getLineLeft(line)
                    val right = if (line == l.getLineForOffset(sentenceEnd - 1)) l.getHorizontalPosition(sentenceEnd, true) else l.getLineRight(line)
                    drawRoundRect(
                        color = sentenceTint,
                        topLeft = Offset(left - 2.dp.toPx(), l.getLineTop(line)),
                        size = Size(right - left + 4.dp.toPx(), l.getLineBottom(line) - l.getLineTop(line)),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                }
                val box = if (l.getLineForOffset(wordStart) == l.getLineForOffset(wordEnd - 1)) {
                    l.getBoundingBox(wordStart).copy(right = l.getBoundingBox(wordEnd - 1).right)
                } else {
                    null
                }
                if (box != null) {
                    val pad = 3.dp.toPx()
                    drawRoundRect(
                        color = pill,
                        topLeft = Offset(box.left - pad, box.top),
                        size = Size(box.width + 2 * pad, box.height),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                }
            },
        )
        Spacer(Modifier.height(InkToneSpacing.md))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outlineVariant.copy(alpha = 0.4f)))
        Spacer(Modifier.height(InkToneSpacing.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(InkToneBrand.violet), contentAlignment = Alignment.Center) {
                Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.xs)) {
                    repeat(2) { Box(Modifier.size(width = 3.5.dp, height = 13.dp).clip(CircleShape).background(Color.White)) }
                }
            }
            Spacer(Modifier.width(InkToneSpacing.md))
            Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(colors.surfaceVariant)) {
                Box(Modifier.fillMaxWidth(0.38f).height(4.dp).clip(CircleShape).background(accent))
            }
            Spacer(Modifier.width(InkToneSpacing.md))
            Text(multiplierText(1.0f).resolve(), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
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
