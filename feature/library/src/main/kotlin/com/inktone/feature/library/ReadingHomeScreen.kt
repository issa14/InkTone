package com.inktone.feature.library

import androidx.compose.ui.platform.LocalDensity
import com.inktone.core.ui.NaturalVoiceOfferSheet
import com.inktone.domain.valueobject.ContentLanguage
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.ReservedInsets
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneFirstBookState
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.NarrativeAccentFamily
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.cardContainer
import com.inktone.core.designsystem.reducedMotionDuration
import com.inktone.core.ui.UiText
import com.inktone.core.ui.durationText
import com.inktone.core.ui.percentText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.Publication
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Écran Lecture, onglet de départ (Lot Navigation basse, tâche B.1, maquette
 * « InkTone navigation basse ») : le livre en cours en grand, l'objectif du
 * jour, puis les livres récemment ouverts. La carte garde sa forme sans livre en cours (voir [HomeCard]).
 */
@Composable
fun ReadingHomeScreen(
    onNavigateToReader: (publicationId: String) -> Unit,
    onOpenStatistics: () -> Unit,
    // Vrai : il reste des livres jamais commencés, à montrer d'abord.
    onChooseBook: (showUnread: Boolean) -> Unit,
    onImportClick: () -> Unit,
    onFindFreeBooks: () -> Unit = {},
    // Signale le premier chargement terminé : le splash attend l'écran rempli
    // plutôt que de découvrir un écran vide (audit UX P0-7).
    onContentReady: () -> Unit = {},
    viewModel: ReadingHomeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) onContentReady()
    }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ReadingHomeEffect.NavigateToReader -> onNavigateToReader(effect.publicationId)
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(ReservedInsets.statusBars),
        ) {
            val bottomInset = LocalBottomBarInset.current
            // Teinte du livre mis en avant : halo et accents de la carte, anneau d'objectif en sombre.
            val hero = state.currentBook ?: state.finishedBook ?: state.suggestedBook
            val coverHue by rememberCoverHue(remember(hero?.coverUri) { hero?.coverModel() })
            val colors = rememberHomeColors(coverHue)
            when {
                // Premier chargement : rien plutôt qu'un squelette, le splash le couvre.
                state.isLoading -> Unit
                !state.hasBooks -> InkToneFirstBookState(
                    message = stringResource(R.string.home_first_book_message),
                    onImportClick = onImportClick,
                    onFindFreeBooks = onFindFreeBooks,
                    modifier = Modifier.padding(bottom = bottomInset),
                )
                else -> FillHeightColumn(
                    modifier = Modifier.fillMaxSize(),
                    spacing = 12.dp,
                    verticalPadding = InkToneSpacing.xs,
                    bottomInset = bottomInset,
                    // Objectif en tête : simple information, il fait descendre « Continuer » et
                    // « Écouter » vers la zone du pouce.
                    leading = {
                        state.goal?.let { goal ->
                            DailyGoalRow(
                                goal = goal,
                                colors = colors,
                                onClick = onOpenStatistics,
                                modifier = Modifier.padding(horizontal = InkToneSpacing.lg),
                            )
                        }
                    },
                    flexible = { availableHeight ->
                        HomeCard(
                            availableHeight = availableHeight,
                            state = state,
                            colors = colors,
                            onIntent = viewModel::onIntent,
                            onChooseBook = { onChooseBook(state.hasUnreadBooks) },
                        )
                    },
                ) {
                    val showsNewBooks = state.recentBooks.isEmpty()
                    BookStrip(
                        title = stringResource(if (showsNewBooks) R.string.home_recently_added else R.string.home_recently_opened),
                        books = if (showsNewBooks) state.newBooks else state.recentBooks,
                        areStarted = !showsNewBooks,
                        progressMap = state.progressMap,
                        onOpen = { viewModel.onIntent(ReadingHomeIntent.OpenPublication(it)) },
                    )
                }
            }
        }
    }
    state.voiceOffer?.let { pending ->
        NaturalVoiceOfferSheet(
            english = pending.offer.language == ContentLanguage.ENGLISH,
            replacesVoice = pending.offer.replacesVoice,
            downloadMegabytes = pending.offer.downloadMegabytes,
            onInstall = { viewModel.onIntent(ReadingHomeIntent.AnswerVoiceOffer(install = true)) },
            onListenNow = { viewModel.onIntent(ReadingHomeIntent.AnswerVoiceOffer(install = false)) },
            onDismiss = { viewModel.onIntent(ReadingHomeIntent.DismissVoiceOffer) },
        )
    }
}

/** La carte de l'écran : livre à continuer, dernier livre terminé, ou livre à commencer. */
@Composable
private fun HomeCard(
    availableHeight: Dp,
    state: ReadingHomeUiState,
    colors: HomeColors,
    onIntent: (ReadingHomeIntent) -> Unit,
    onChooseBook: () -> Unit,
) {
    val current = state.currentBook
    val finished = state.finishedBook
    val suggested = state.suggestedBook
    when {
        current != null -> HeroBookCard(
            availableHeight = availableHeight,
            publication = current,
            progressPercent = state.currentBookProgressPercent,
            colors = colors,
            showHalo = false,
            onOpen = { onIntent(ReadingHomeIntent.ContinueReading) },
        ) {
            ReadingProgress(state.currentBookProgressPercent, state.remainingMinutes, colors.accent)
            ReadActions(
                readLabel = stringResource(R.string.home_continue),
                isNarrating = state.isCurrentBookNarrating,
                onRead = { onIntent(ReadingHomeIntent.ContinueReading) },
                onToggleListening = { onIntent(ReadingHomeIntent.ToggleListening) },
            )
        }
        finished != null -> HeroBookCard(
            availableHeight = availableHeight,
            publication = finished,
            progressPercent = state.progressMap[finished.id],
            colors = colors,
            label = "Vous avez terminé",
            isFinished = true,
            onOpen = { onIntent(ReadingHomeIntent.OpenPublication(finished.id)) },
        ) {
            HeroButton(stringResource(R.string.home_choose_book), onChooseBook)
        }
        suggested != null -> HeroBookCard(
            availableHeight = availableHeight,
            publication = suggested,
            progressPercent = null,
            colors = colors,
            label = "Prêt à commencer",
            isStarted = false,
            onOpen = { onIntent(ReadingHomeIntent.OpenPublication(suggested.id)) },
        ) {
            ReadActions(
                readLabel = stringResource(R.string.home_start),
                isNarrating = false,
                onRead = { onIntent(ReadingHomeIntent.OpenPublication(suggested.id)) },
                onToggleListening = { onIntent(ReadingHomeIntent.ToggleListening) },
            )
        }
    }
}

@Composable
private fun HeroButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.padding(top = HeroActionsGap),
        contentPadding = PaddingValues(horizontal = InkToneSpacing.xl, vertical = 10.dp),
    ) {
        Text(text)
    }
}

@Composable
private fun HeroBookCard(
    availableHeight: Dp,
    publication: Publication,
    progressPercent: Int?,
    colors: HomeColors,
    showHalo: Boolean = true,
    onOpen: () -> Unit,
    label: String? = null,
    isFinished: Boolean = false,
    isStarted: Boolean = true,
    details: @Composable ColumnScope.() -> Unit,
) {
    // Format réel de la couverture : en grand, un recadrage au format commun coupait le nom
    // d'auteur ou la marque d'éditeur. Gardé par livre, pour ne pas sauter au retour sur l'onglet.
    var coverRatio by remember(publication.id) {
        mutableStateOf(HeroCoverRatios[publication.id] ?: CoverAspectRatio)
    }
    InkToneCard(modifier = Modifier.fillMaxWidth().padding(horizontal = InkToneSpacing.lg)) {
        CoverFillingLayout(
            targetHeight = availableHeight - CardVerticalPadding * 2,
            coverAspectRatio = coverRatio,
            coverExtraWidth = HeroCoverDepth,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (showHalo) Modifier.coverHalo({ colors.halo }, MaterialTheme.colorScheme.cardContainer)
                    else Modifier,
                )
                .padding(horizontal = InkToneSpacing.lg, vertical = CardVerticalPadding),
            cover = {
                Box(propagateMinConstraints = true) {
                    // Bloc de pages : il dépasse à droite seulement, en retrait de la couverture
                    // en haut et en bas, comme la tranche d'un livre broché vu de face.
                    Box(
                        Modifier
                            .matchParentSize()
                            .padding(vertical = HeroPageInset)
                            // Ombre portée vers le bas (celle de la lumière, au-dessus de l'écran),
                            // presque rien autour : un livre posé, pas une carte qui flotte.
                            .shadow(
                                HeroCoverElevation,
                                HeroCoverShape,
                                clip = false,
                                ambientColor = Color.Black.copy(alpha = HeroCoverAmbientShadowAlpha),
                            )
                            .background(heroPageEdgeColor(), HeroCoverShape)
                            .border(
                                0.5.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                                HeroCoverShape,
                            ),
                    )
                    BookCover(
                        publication = publication,
                        onClick = onOpen,
                        onToggleFavorite = {},
                        modifier = Modifier.padding(end = HeroCoverDepth),
                        progressPercent = progressPercent ?: 0,
                        isStarted = isStarted,
                        showTitle = false,
                        showOverlays = false,
                        physicalBookFinish = true,
                        decodeWidth = HeroCoverMaxWidth,
                        elevation = 0.dp,
                        aspectRatio = coverRatio,
                        onImageAspectRatio = { ratio ->
                            val clamped = ratio.coerceIn(HeroCoverMinRatio, HeroCoverMaxRatio)
                            HeroCoverRatios[publication.id] = clamped
                            coverRatio = clamped
                        },
                    )
                    if (isFinished) FinishedBadge()
                }
            },
        ) {
            if (label != null) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = InkToneSpacing.lg),
                )
            }
            Text(
                text = publication.title.cleanedForDisplay(),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 31.sp, fontFamily = NarrativeAccentFamily),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(top = if (label == null) InkToneSpacing.lg else 2.dp)
                    .then(
                        if (isFinished) Modifier.clickable(onClickLabel = stringResource(R.string.home_open_book), role = Role.Button, onClick = onOpen) else Modifier,
                    ),
            )
            if (publication.authors.isNotEmpty()) {
                Text(
                    text = publication.authors.cleanedAuthorsForDisplay(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            details()
        }
    }
}

/** Coche posée sur le coin de la couverture ; « Vous avez terminé » le dit déjà à TalkBack. */
@Composable
private fun FinishedBadge() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .wrapContentSize(Alignment.TopEnd)
            .padding(InkToneSpacing.sm)
            .size(28.dp)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .border(2.dp, MaterialTheme.colorScheme.cardContainer, CircleShape),
    ) {
        AppIcon(
            AppSymbol.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadActions(readLabel: String, isNarrating: Boolean, onRead: () -> Unit, onToggleListening: () -> Unit) {
    // En grande police, les boutons s'empilent, chacun sur toute la largeur : côte à côte,
    // « Écouter » était coupé en « Écout » (audit UX 7).
    val stacked = LocalDensity.current.fontScale > StackedButtonsFontScale
    val buttonWidth = if (stacked) Modifier.fillMaxWidth() else Modifier
    val scheme = MaterialTheme.colorScheme
    val readButtonColors = if (scheme.background.luminance() < 0.5f) {
        ButtonDefaults.buttonColors(
            containerColor = scheme.inversePrimary,
            contentColor = Color.White,
        )
    } else {
        ButtonDefaults.buttonColors()
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = HeroActionsGap),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.sm),
        maxItemsInEachRow = if (stacked) 1 else 2,
    ) {
        Button(
            onClick = onRead,
            modifier = buttonWidth.weight(1.25f),
            colors = readButtonColors,
            contentPadding = HeroButtonPadding,
        ) {
            Text(readLabel)
        }
        FilledTonalButton(
            onClick = onToggleListening,
            modifier = buttonWidth.weight(1f),
            // Neutre chaud plutôt que lavande : la couleur de la carte vient de la couverture.
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.primary,
            ),
            contentPadding = HeroButtonPadding,
        ) {
            AppIcon(
                if (isNarrating) AppSymbol.Pause else AppSymbol.Play,
                contentDescription = null,
                // Plein comme Pause, qui le remplace, et plus grand que l'icône de bouton standard :
                // le glyphe laisse de la marge, le triangle paraissait chétif à côté du texte.
                modifier = Modifier.size(22.dp),
                selected = true,
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(if (isNarrating) R.string.home_pause else DesignR.string.common_listen))
        }
    }
}

@Composable
private fun BookStrip(
    title: String,
    books: List<Publication>,
    areStarted: Boolean,
    progressMap: Map<String, Int>,
    onOpen: (String) -> Unit,
) {
    if (books.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = InkToneSpacing.xs),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(horizontal = InkToneSpacing.lg)
                .padding(bottom = InkToneSpacing.sm)
                .semantics { heading() },
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
            // Les vignettes glissent jusqu'au bord de l'écran.
            contentPadding = PaddingValues(horizontal = InkToneSpacing.lg),
        ) {
            items(books, key = { it.id }) { publication ->
                RecentBookTile(
                    publication = publication,
                    progressPercent = progressMap[publication.id] ?: 0,
                    isStarted = areStarted,
                    onClick = { onOpen(publication.id) },
                )
            }
        }
    }
}

/** Trait de progression et ses deux repères ; rien si ni l'un ni l'autre n'est connu. */
@Composable
private fun ReadingProgress(progressPercent: Int?, remainingMinutes: Long?, accent: Color) {
    if (progressPercent == null && remainingMinutes == null) return
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        progressPercent?.let { CoverProgressLine(it, thickness = 3.dp, color = accent) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = progressPercent?.let { stringResource(R.string.library_book_progress_read, percentText(it).resolve()) }.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = accent,
            )
            remainingMinutes?.let {
                Text(
                    text = stringResource(R.string.home_time_left, durationText(it).resolve()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyGoalRow(goal: DailyGoalState, colors: HomeColors, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Sans carte : en tête d'écran, une ligne d'information discrète plutôt qu'une bannière.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = stringResource(R.string.home_view_statistics), role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            val targetProgress = (goal.todayMinutes.toFloat() / goal.goalMinutes.coerceAtLeast(1)).coerceAtMost(1f)
            val animatedProgress by animateFloatAsState(
                targetValue = targetProgress,
                animationSpec = Motion.tween(Motion.DURATION_SLOW_MS),
                label = "dailyGoalProgress",
            )
            CircularProgressIndicator(
                progress = { animatedProgress },
                color = colors.ring,
                modifier = Modifier.size(36.dp),
                strokeWidth = 3.dp,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round,
            )
            if (goal.isReached) {
                AppIcon(
                    AppSymbol.Check,
                    contentDescription = null,
                    tint = colors.ring,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.width(InkToneSpacing.md))
        // FlowRow : la série passe à la ligne quand elle ne tient pas à côté de l'objectif.
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = goalLine(goal, MaterialTheme.colorScheme.onSurfaceVariant),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(end = InkToneSpacing.md),
            )
            streakLine(goal)?.let { streak ->
                Text(
                    text = streak.resolve().replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** « 1 h 07 sur 6 h 00 aujourd'hui » : le temps lu en avant, le reste en couleur secondaire. */
@Composable
private fun goalLine(goal: DailyGoalState, secondary: Color): AnnotatedString {
    val today = durationText(goal.todayMinutes).resolve()
    val line = if (goal.isReached) {
        stringResource(R.string.home_goal_reached, today)
    } else {
        stringResource(R.string.home_goal_progress, today, durationText(goal.goalMinutes.toLong()).resolve())
    }
    val start = line.indexOf(today).coerceAtLeast(0)
    val end = start + today.length
    return buildAnnotatedString {
        append(line)
        addStyle(SpanStyle(color = secondary), 0, start)
        addStyle(SpanStyle(color = secondary), end, line.length)
    }
}

@Composable
private fun RecentBookTile(publication: Publication, progressPercent: Int, isStarted: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(RecentCoverWidth)) {
        BookCover(
            publication = publication,
            onClick = onClick,
            onToggleFavorite = {},
            modifier = Modifier.width(RecentCoverWidth),
            progressPercent = progressPercent,
            isStarted = isStarted,
            showTitle = false,
            showOverlays = false,
        )
        // L'auteur est déjà dans l'annonce de la couverture. Le titre ouvre aussi le livre, sans
        // second arrêt pour le lecteur d'écran : la couverture l'annonce déjà.
        Text(
            text = publication.title.cleanedForDisplay(),
            style = MaterialTheme.typography.bodySmall,
            fontFamily = NarrativeAccentFamily,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
                .clickable(onClick = onClick)
                .padding(top = InkToneSpacing.sm),
        )
    }
}

private val RecentCoverWidth = 92.dp
private val HeroCoverMinWidth = 120.dp
private val HeroCoverMaxWidth = 200.dp
private val HeroCoverDepth = 3.dp

/** Retrait du bloc de pages sous la couverture, en haut et en bas. */
private val HeroPageInset = 2.dp

/** Tranche de pages : un papier chaud, sombre en thème sombre pour ne pas y faire une lumière. */
@Composable
private fun heroPageEdgeColor(): Color =
    if (MaterialTheme.colorScheme.cardContainer.luminance() >= 0.5f) HeroPageEdgeLight else HeroPageEdgeDark

private val HeroPageEdgeLight = Color(0xFFEDE5D3)
private val HeroPageEdgeDark = Color(0xFF4A443A)

/** Bornes du format réel : une image aberrante (bandeau, carré) retombe dans un format de livre. */
private const val HeroCoverMinRatio = 0.55f
private const val HeroCoverMaxRatio = 0.8f

/** Format réel des couvertures déjà affichées en grand, par livre, le temps du processus. */
private val HeroCoverRatios = ConcurrentHashMap<String, Float>()
private val HeroCoverElevation = 10.dp

/** Part gardée de l'ombre diffuse tout autour (Android 9 et plus ; ignoré avant). */
private const val HeroCoverAmbientShadowAlpha = 0.25f
private val HeroButtonPadding = PaddingValues(horizontal = InkToneSpacing.md, vertical = 10.dp)
private val CardVerticalPadding = 16.dp
private val HeroActionsGap = 14.dp

/**
 * Colonne défilante dont le bloc [flexible] reçoit la hauteur que [leading] et [trailing]
 * laissent libre dans l'écran : rempli sans vide sous le dernier bloc, l'écran ne défile que
 * si le contenu minimal ne tient pas. Les autres blocs sont mesurés d'abord. [bottomInset],
 * dans le défilement, laisse le contenu glisser sous la barre d'onglets.
 */
@Composable
private fun FillHeightColumn(
    modifier: Modifier,
    spacing: Dp,
    verticalPadding: Dp,
    bottomInset: Dp,
    leading: @Composable () -> Unit,
    flexible: @Composable (availableHeight: Dp) -> Unit,
    trailing: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        val viewportPx = constraints.maxHeight
        SubcomposeLayout(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { constraints ->
            val width = constraints.maxWidth
            val gap = spacing.roundToPx()
            val pad = verticalPadding.roundToPx()
            val inset = bottomInset.roundToPx()
            val loose = Constraints(maxWidth = width)
            val before = subcompose(FillSlot.Leading, leading).map { it.measure(loose) }
            val after = subcompose(FillSlot.Trailing, trailing).map { it.measure(loose) }
            val fixed = before + after
            val used = fixed.sumOf { it.height } + gap * fixed.size + 2 * pad + inset
            val available = (viewportPx - used).coerceAtLeast(0).toDp()
            val middle = subcompose(FillSlot.Flexible) { flexible(available) }.map { it.measure(loose) }
            val placeables = before + middle + after
            val height = placeables.sumOf { it.height } + gap * (placeables.size - 1).coerceAtLeast(0) + 2 * pad + inset
            layout(width, height) {
                var y = pad
                placeables.forEach {
                    it.placeRelative(0, y)
                    y += it.height + gap
                }
            }
        }
    }
}

private enum class FillSlot { Leading, Flexible, Trailing }

/**
 * Couverture au-dessus du reste de la carte, agrandie pour que l'ensemble atteigne
 * [targetHeight], entre [HeroCoverMinWidth] et [HeroCoverMaxWidth] de large. Au-delà du
 * plafond, le contenu est centré dans la hauteur visée.
 */
@Composable
private fun CoverFillingLayout(
    targetHeight: Dp,
    coverAspectRatio: Float,
    // Largeur ajoutée à la couverture (tranche de pages), pour que l'image garde son format.
    coverExtraWidth: Dp,
    modifier: Modifier,
    cover: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        contents = listOf(
            cover,
            { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, content = content) },
        ),
        modifier = modifier,
    ) { (coverMeasurables, contentMeasurables), constraints ->
        val width = constraints.maxWidth
        val target = targetHeight.roundToPx()
        val body = contentMeasurables.single().measure(Constraints(minWidth = width, maxWidth = width))
        val minCoverHeight = (HeroCoverMinWidth.toPx() / CoverAspectRatio).roundToInt()
        val maxCoverHeight = (HeroCoverMaxWidth.toPx() / CoverAspectRatio).roundToInt()
        val coverHeight = (target - body.height).coerceIn(minCoverHeight, maxCoverHeight)
        // Hauteur bornée au format commun, largeur au format réel : le texte dessous ne bouge pas.
        val coverWidth = ((coverHeight * coverAspectRatio).roundToInt() + coverExtraWidth.roundToPx()).coerceAtMost(width)
        val coverPlaceable = coverMeasurables.single().measure(Constraints.fixed(coverWidth, coverHeight))
        val total = coverHeight + body.height
        val height = constraints.constrainHeight(maxOf(total, target))
        layout(width, height) {
            val top = (height - total).coerceAtLeast(0) / 2
            coverPlaceable.placeRelative((width - coverWidth) / 2, top)
            body.placeRelative(0, top + coverHeight)
        }
    }
}

/**
 * Série et record côte à côte (« série de 4 j · record 7 j ») ; égaux, un seul chiffre qui
 * le dit. Abrégé en « j » : la ligne tient en grande police. `null` sans série ni record.
 */
internal fun streakLine(goal: DailyGoalState): UiText? = when {
    goal.streakDays <= 0 && goal.recordDays <= 0 -> null
    goal.streakDays <= 0 -> UiText(R.string.home_streak_record_only, goal.recordDays)
    goal.streakDays >= goal.recordDays -> UiText(R.string.home_streak_is_record, goal.streakDays)
    else -> UiText(R.string.home_streak_and_record, goal.streakDays, goal.recordDays)
}

private const val StackedButtonsFontScale = 1.3f

/** Couleurs que l'écran tire de la couverture mise en avant ; celles du thème sans couverture colorée. */
@Stable
private class HomeColors(halo: State<Color>, accent: State<Color>, ring: State<Color>) {
    val halo by halo
    val accent by accent
    val ring by ring
}

@Composable
private fun rememberHomeColors(coverHue: Float?): HomeColors {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.background.luminance() >= 0.5f
    val spec = tween<Color>(reducedMotionDuration(Motion.DURATION_SLOW_MS))
    val halo = animateColorAsState(coverHue?.let { coverHaloColor(it, light) } ?: Color.Transparent, spec, label = "coverHalo")
    val accent = animateColorAsState(coverHue?.let { coverAccent(it, scheme.cardContainer) } ?: scheme.primary, spec, label = "coverAccent")
    val ring = if (light) rememberUpdatedState(scheme.primary) else accent
    return remember(halo, accent, ring) { HomeColors(halo, accent, ring) }
}
