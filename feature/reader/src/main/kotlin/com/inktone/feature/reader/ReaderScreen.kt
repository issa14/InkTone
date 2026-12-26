package com.inktone.feature.reader

import java.io.File
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import com.inktone.feature.reader.rendering.LocalBookFonts
import com.inktone.feature.reader.rendering.LocalTextColumnWidthPx
import com.inktone.feature.reader.rendering.BookFonts
import com.inktone.feature.reader.rendering.LocalTableLayouts
import com.inktone.feature.reader.rendering.LocalTableViewer
import com.inktone.feature.reader.rendering.TableViewer
import com.inktone.feature.reader.rendering.TableLayouts
import androidx.compose.ui.text.rememberTextMeasurer
import com.inktone.domain.model.PageTapZones
import com.inktone.domain.model.progressionPercent
import com.inktone.feature.reader.rendering.ImageViewer
import com.inktone.feature.reader.rendering.LocalImageViewer
import com.inktone.feature.reader.rendering.LocalReaderImageFilter
import com.inktone.core.ui.resolve
import com.inktone.core.ui.NaturalVoiceOfferSheet
import com.inktone.core.ui.R as UiR
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.animateScrollBy
import com.inktone.core.designsystem.InkToneSpacing

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.feature.reader.transition.ChapterTransitionConnection
import com.inktone.feature.reader.transition.ChapterTransitionDirection
import com.inktone.feature.reader.transition.ChapterTransitionIndicator
import com.inktone.feature.reader.transition.ChapterTransitionMath
import com.inktone.feature.reader.transition.ChapterTransitionState
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.rememberAppHaptics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneErrorState
import com.inktone.core.designsystem.reducedMotionDuration
import com.inktone.core.designsystem.WindowBackgroundColorEffect
import com.inktone.core.designsystem.SystemBarIconsEffect
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.model.Bookmark
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.PdfLayout
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingTheme
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.sliceChapterText
import com.inktone.feature.reader.pagination.rememberChapterPaginationState
import com.inktone.feature.reader.navigation.NavigationMode
import coil.ImageLoader
import coil.compose.LocalImageLoader
import coil.memory.MemoryCache
import com.inktone.feature.reader.rendering.LinkTarget
import com.inktone.feature.reader.rendering.LocalBookTextColors
import com.inktone.feature.reader.rendering.LocalLinkColor
import com.inktone.feature.reader.rendering.LocalLinkTapHandler
import com.inktone.feature.reader.rendering.isNoteCall
import com.inktone.feature.reader.rendering.resolveLinkTarget
import com.inktone.feature.reader.rendering.BookBlockItem
import com.inktone.feature.reader.rendering.BookBlockStyleMapper
import com.inktone.feature.reader.rendering.EpubImageFetcher
import com.inktone.feature.reader.rendering.EpubImageKeyer
import com.inktone.core.ui.launchDictionary
import com.inktone.core.ui.textAppLabel
import com.inktone.feature.reader.selection.LocalVisibleTextRegistry
import com.inktone.feature.reader.selection.SelectionHandlesOverlay
import com.inktone.feature.reader.selection.VisibleTextRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.positionText
import com.inktone.core.ui.resolve
import com.inktone.core.ui.QuoteCardContent
import com.inktone.core.ui.QuoteShare
import com.inktone.core.ui.QuoteShareSheet
import com.inktone.domain.model.cleanedAuthorsForDisplay
import com.inktone.domain.model.cleanedForDisplay
import com.inktone.core.ui.quoteShare
import com.inktone.core.ui.rememberTextFileExporter

/**
 * `effectiveSettings` (theme, taille de police) arrive déjà résolu dans
 * `state` — calculé par ReaderViewModel via
 * `EffectiveReadingSettings.resolve()` (Tâche 1.3/4.7). Ce Composable ne
 * connaît ni `ReadingOverrides` ni `UserPreferences` séparément, il
 * n'affiche qu'un résultat déjà tranché — ne jamais recalculer cette
 * cascade de précédence ici.
 *
 * **Rendu continu du chapitre (Tâche 7.0, révision)** — jusqu'ici (Phases
 * 3/4), cet écran n'affichait qu'une seule `Sentence` à la fois (squelette
 * de marche à blanc pour le pipeline TTS), pas la « lecture visuelle »
 * que le Blueprint exige en complément du mode audio. Le chapitre entier
 * est maintenant rendu — toutes les `Sentence` du chapitre, un
 * `Paragraph` par item de `LazyColumn`.
 *
 * **Migration `verticalScroll` → `LazyColumn` (virtualisation).** Le rendu
 * SCROLL a longtemps été un `FlowRow` dans un `Modifier.verticalScroll`,
 * choix assumé à l'époque pour imiter le texte continu. Conséquence
 * mesurée sur appareil (V2206, Android 14) avant migration : composition
 * EAGER du chapitre entier, donc des centaines de `BasicTextField`
 * simultanés — **100 % de frames en gigue, médiane à 150 ms, 99e centile à
 * 600 ms**, pour seulement 3-7 ms de GPU (tout le coût en
 * composition/layout CPU). Le palier 3f.3bis (grain phrase → paragraphe)
 * avait réduit le facteur sans traiter la cause : le nombre d'instances
 * restait proportionnel à la LONGUEUR DU CHAPITRE, pas à ce qui est
 * visible. `LazyColumn` le rend proportionnel à l'écran.
 *
 * Deux conséquences structurelles de la virtualisation, traitées ici :
 * un item est DÉTRUIT hors écran (l'état de sélection est donc hissé au
 * ViewModel, en offsets absolus — la sortie de composition n'efface rien), et un
 * lazy layout n'expose aucun offset absolu de contenu (l'auto-scroll TTS
 * et la détection de position visent donc l'ITEM, plus un pixel).
 *
 * **Sélection libre.** `ReaderUiState.freeSelectionRange` (offsets de
 * caractère absolus au chapitre) est le seul état, commun aux deux modes.
 * En PAGED, un `BasicTextField` en lecture seule par page
 * (`PagedChapterContent.PageBlock`) délègue à la sélection native de Compose :
 * une sélection survit au changement de page et s'étend depuis une autre
 * page par « Étendre la sélection jusqu'ici » (D50). En SCROLL,
 * moteur maison (ADR-029) : paragraphes en `Text`, poignées, loupe et défilement
 * automatique portés par `SelectionHandlesOverlay` à partir du
 * `VisibleTextRegistry` ; une sélection peut franchir les paragraphes.
 *
 * Pendant la lecture TTS, la vue suit la phrase lue (effet d'auto-défilement
 * plus bas, qui cède à un geste manuel).
 *
 * [isForeground] — vrai tant que le Lecteur est la destination COURANTE de
 * la navigation. Il retombe à faux dès le début d'une transition sortante
 * (retour à la Bibliothèque, ouverture des Réglages ou de la Recherche),
 * alors que cet écran reste composé jusqu'à la FIN du fondu. Tout ce que le
 * Lecteur impose à la FENÊTRE (barres système masquées, fond de fenêtre,
 * contraste des icônes, luminosité, écran maintenu allumé) en dépend : lié
 * à la seule durée de vie du composable, ce réglage n'était rendu qu'après
 * l'animation, et l'écran d'arrivée se dessinait pendant tout le fondu sur
 * le fond coloré du thème de lecture, sans barre de statut.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel = hiltViewModel(),
    onSearchClick: () -> Unit = {},
    /** Recherche dans ce livre, lancée sur un texte sélectionné. */
    onSearchText: (String) -> Unit = {},
    onBack: () -> Unit = {},
    onOpenPronunciationRules: () -> Unit = {},
    onOpenDictionaryCatalog: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    /** Réglages ouverts sur la carte de la voix neuronale (audit UX A7). */
    /** Reçoit le code de la langue de la voix proposée (`fr`, `en`). */
    isForeground: Boolean = true,
) {
    // État du ViewModel, gardé en `State` : les champs VIVANTS (phrase
    // courante, minuteur, audio actif, compte à rebours, décalage PDF) n'y
    // sont lus qu'aux endroits précis qui les affichent ou y réagissent —
    // effets en `snapshotFlow`, `WithLiveValue` —, jamais dans le corps de
    // l'écran.
    val isSystemDark = isSystemInDarkTheme()
    LaunchedEffect(isSystemDark) {
        viewModel.onIntent(ReaderIntent.SetSystemDarkMode(isSystemDark))
    }

    val uiState = viewModel.state.collectAsStateWithLifecycle()
    // Vue STRUCTURELLE de ce même état : ne change pas quand seul un champ
    // vivant change (voir `ReaderUiState.isStructurallyEquivalentTo`). C'est
    // elle que lit tout le corps de l'écran : un paragraphe franchi, une
    // phrase lue ou un tic du minuteur ne le recomposent plus (mesuré : 60 %
    // des images > 32 ms du défilement venaient de ces recompositions).
    //
    // Ses champs vivants sont donc PÉRIMÉS par construction : ne jamais y
    // lire `currentSentenceIndex`, `bookProgression`, `sleepTimer`,
    // `eyeRestReminderCountdownS`, `pageOffsetY` ni
    // `isCurrentPageBookmarked` — passer par `uiState.value`.
    val state by remember(uiState) { derivedStateOf(ReaderStructuralPolicy) { uiState.value } }
    // §3.3 — le surlignage mot-à-mot est collecté séparément : sa cadence
    // (un mot prononcé, 3 à 5 fois/s) ne recompose plus le corps de l'écran.
    // Gardé en `State` et jamais lu ici : seuls le dessin des blocs et des
    // collecteurs le lisent. Le déléguer (`by`) et le lire dans le corps de
    // l'écran recomposait toute la zone de lecture à chaque mot.
    val highlightedWordRangeState = viewModel.highlightedWordRange.collectAsStateWithLifecycle()

    // P1 — la notification média est la voie de contrôle en arrière-plan et
    // sur écran verrouillé. Sur Android 13+, elle n'apparaît qu'avec
    // POST_NOTIFICATIONS : demandée ici, au moment précis où l'utilisateur
    // lance une narration, jamais au lancement de l'application.
    val requestNotificationPermission = rememberTtsNotificationPermissionRequest()
    val togglePlayback = {
        if (!state.isPlaying) requestNotificationPermission()
        viewModel.onIntent(if (state.isPlaying) ReaderIntent.Pause else ReaderIntent.PlayCurrentSentence)
    }

    // ───── Lot Sessions : pause/reprise sur changement de visibilité ─────
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.onAppBackground()
                Lifecycle.Event.ON_START -> viewModel.onAppForeground()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // ───── Fin Lot Sessions ─────

    // États d'affichage (HUD, panneaux, dialogues, popups) : voir
    // ReaderChromeState, qui porte aussi leurs règles de bascule.
    val chrome = rememberReaderChromeState()

    // Correctif Lot 21, tâche 5 — la note de signet n'ouvre plus un
    // AlertDialog modal à CHAQUE création (le plan proscrit d'en faire un
    // dialogue obligatoire) : un Snackbar transitoire porte l'action
    // « Ajouter une note », même patron que OpdsEffect.DownloadComplete
    // (CatalogDashboardScreen). La saisie ne s'ouvre que si l'utilisateur
    // la demande explicitement.
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    val bookmarkAddedMessage = stringResource(R.string.reader_bookmark_added)
    val addNoteLabel = stringResource(R.string.notes_add_note)
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val fileExporter = rememberTextFileExporter()
    // Passage en cours de partage : la feuille d'aperçu propose l'image ou le texte.
    var quoteToShare by remember { mutableStateOf<QuoteShare?>(null) }
    quoteToShare?.let { share ->
        QuoteShareSheet(content = share.card, shareText = share.text, onDismiss = { quoteToShare = null })
    }
    LaunchedEffect(viewModel, clipboardManager) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is ReaderEffect.CopyPassage -> {
                    clipboardManager.setText(AnnotatedString(effect.text))
                    snackbarHostState.showSnackbar(
                        resources.getString(if (effect.isComplete) UiR.string.passage_copied else UiR.string.passage_excerpt_only),
                    )
                }
                is ReaderEffect.SharePassage -> {
                    val passage = effect.passage
                    quoteToShare = quoteShare(
                        resources,
                        passage.text,
                        passage.bookTitle?.cleanedForDisplay(),
                        listOfNotNull(passage.authors.cleanedAuthorsForDisplay().ifBlank { null }),
                        passage.coverUri,
                        effect.note,
                    )
                    if (!passage.isComplete) snackbarHostState.showSnackbar(resources.getString(UiR.string.passage_excerpt_only))
                }
                ReaderEffect.PassageUnavailable -> snackbarHostState.showSnackbar(resources.getString(UiR.string.passage_unavailable))
                is ReaderEffect.FontImportMessage -> snackbarHostState.showSnackbar(effect.message.resolve(resources))
                is ReaderEffect.ExportAnnotations -> {
                    val file = effect.export.toTextFile(effect.format, resources)
                    if (effect.share) fileExporter.share(file) else fileExporter.save(file)
                }
                ReaderEffect.NothingToExport ->
                    snackbarHostState.showSnackbar(resources.getString(UiR.string.annotations_export_empty))
                // Lancé à part : attendre la réponse ne doit pas retenir les effets suivants.
                is ReaderEffect.AnnotationDeleted -> launch {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.annotation_deleted),
                        actionLabel = resources.getString(R.string.annotation_undo),
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.onIntent(ReaderIntent.RestoreAnnotation(effect.annotation))
                    }
                }
            }
        }
    }
    LaunchedEffect(state.pendingBookmarkNoteId) {
        if (state.pendingBookmarkNoteId == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = bookmarkAddedMessage,
            actionLabel = addNoteLabel,
        )
        if (result == SnackbarResult.ActionPerformed) {
            chrome.showBookmarkNoteDialog = true
        } else {
            // Ignoré ou expiré : le signet reste sans note, comme avant.
            viewModel.onIntent(ReaderIntent.DismissBookmarkNotePrompt)
        }
    }

    // Audit UX D40 — échec de la narration : message passager, la page reste.
    LaunchedEffect(state.narrationError) {
        val message = state.narrationError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message.resolve(resources))
        viewModel.onIntent(ReaderIntent.DismissNarrationError)
    }


    LaunchedEffect(state.isPlaying) {
        if (!state.isPlaying) chrome.onPlaybackStopped()
    }

    // Un toucher de la page ferme d'abord un message affiché, sans basculer
    // le HUD dans le même geste.
    val onReadingAreaTap = {
        val shown = snackbarHostState.currentSnackbarData
        if (shown != null) shown.dismiss() else chrome.onReadingAreaTap(state.isPlaying)
    }

    ImmersiveReaderChrome(
        isHudVisible = chrome.isHudVisible,
        hudActivityTick = chrome.hudActivityTick,
        immersive = isForeground,
        onAutoHide = { chrome.onHudAutoHide(state.isPlaying) },
    ) {
    // 3d.3 — applique la luminosité choisie à la fenêtre du lecteur
    // seulement, restaurée à la sortie (voir ReaderBrightnessEffect).
    val haptics = rememberAppHaptics()
    // Armé ou non : change rarement, contrairement au temps restant (une
    // valeur par seconde), lu seulement par le panneau du minuteur.
    val isSleepTimerArmed by remember(uiState) { derivedStateOf { uiState.value.sleepTimer != null } }
    // Effets de FENÊTRE ci-dessous : appelés seulement tant que le Lecteur
    // est au premier plan (voir [isForeground]). Leur sortie de composition
    // déclenche leur `onDispose` — restauration immédiate, au début de la
    // transition sortante plutôt qu'à sa fin.
    if (isForeground) {
    ReaderBrightnessEffect(value = state.readerBrightness)
    // P4 — retiré avec l'écran de lecture (DisposableEffect) : le maintien ne
    // doit jamais survivre au Lecteur.
    KeepScreenOnEffect(enabled = state.keepScreenOn)
    ReaderOrientationEffect(orientation = state.readerOrientation)
    // Le Lecteur masque les barres système, mais l'inset de barre de statut
    // reste consommé : le fond de FENÊTRE (crème `brand_background` de
    // `themes.xml`) transparaissait dans cette bande, au-dessus de la barre
    // du haut, quel que soit le thème de lecture. Colorer `statusBarColor`
    // n'y pouvait rien — la barre est masquée, c'est le fond de fenêtre qui
    // peint là. La bande suit donc le HUD : la couleur de la barre du haut
    // quand elle est visible (les deux se confondent), celle de la page
    // sinon — `barSurface` est un lerp à 10 % vers la couleur du texte,
    // nettement visible en bande claire sur un fond noir sans HUD.
    // Seule exception au contraste centralisé par `InkToneNavHost` : celui du
    // Lecteur dépend du thème de LECTURE, que le NavHost ne connaît pas.
    // Aucun conflit d'écriture possible — le drawer n'est jamais ouvrable
    // depuis cet écran, et dès que le Lecteur n'est plus au premier plan cet
    // effet n'est plus appelé : le `SystemBarIconsEffect` du NavHost
    // redevient seul écrivain, y compris pendant le fondu de sortie (où cet
    // écran recompose encore). Sert les barres qui reparaissent
    // transitoirement au balayage.
    SystemBarIconsEffect(ThemeColors.barSurface(state.resolvedTheme))
    WindowBackgroundColorEffect(
        if (chrome.isHudVisible) {
            ThemeColors.barSurface(state.resolvedTheme)
        } else {
            ThemeColors.background(state.resolvedTheme)
        },
    )
    }

    // Box plutôt que Column — la zone de lecture occupe
    // désormais toute la surface disponible en permanence (fillMaxSize,
    // ci-dessous), et le HUD (barre du haut, panneau/pilule, ligne de
    // statut) flotte PAR-DESSUS en pur overlay (`Modifier.align`), sans
    // jamais redistribuer cet espace. Avant ce correctif, ReaderTopBar et
    // UnifiedControlPanel étaient montés/démontés dans la même Column que
    // la zone de lecture (`Modifier.weight(1f)`) : chaque bascule du HUD
    // redimensionnait donc la zone de lecture, ce qui redéclenchait une
    // remesure complète de la pagination (`readingAreaSize` → `styleKey`,
    // voir `ChapterPaginationState`) pendant que l'utilisateur lisait —
    // cause racine du clignotement de page documenté dans cette note.
    // Touches de volume : tournent la page ou font défiler le texte quand le réglage est
    // actif (audit UX D75), par l'activité qui les intercepte avant le système.
    val volumeKeysActive = volumeKeysDriveReading(
        enabled = state.volumeKeysTurnPages,
        readingMode = state.readingMode,
        isPdf = state.publicationFormat.hasFixedPages,
        isPlaying = state.isPlaying,
    )
    val pageTurnRequests = remember { kotlinx.coroutines.flow.MutableSharedFlow<Int>(extraBufferCapacity = 8) }
    DisposableEffect(volumeKeysActive) {
        if (volumeKeysActive) VolumeKeyPageTurn.handler = { delta -> pageTurnRequests.tryEmit(delta) }
        onDispose { VolumeKeyPageTurn.handler = null }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ThemeColors.background(state.resolvedTheme))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { onReadingAreaTap() },
    ) {
        // A.3 — État d'erreur : affiché quand le parsing ou l'ouverture
        // échoue. Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, B3) : deux
        // boutons RÉELS — « Réessayer » relance l'ouverture de la
        // publication, « Retour à la bibliothèque » navigue réellement
        // (avant l'audit, un seul bouton mal libellé effaçait l'erreur
        // sans rien faire, laissant un écran vide).
        val errorMessage = state.errorMessage
        if (errorMessage != null) {
            ErrorState(
                message = errorMessage.resolve(),
                onRetry = { viewModel.onIntent(ReaderIntent.RetryOpen) },
                onBack = onBack,
            )
            return@Box
        }

        // Migration LazyColumn (voir doc de tête) : l'état de défilement du
        // mode SCROLL est désormais un `LazyListState` — un paragraphe = un
        // item, jamais plus tout le chapitre composé d'un coup.
        val scrollState = rememberLazyListState()
        // ADR-029 — paragraphes composés et leur mise en page, pour les poignées et le popup.
        val selectionRegistry = remember(state.currentChapterIndex) { VisibleTextRegistry() }
        // Haut fenêtre de la zone de texte du défilement (marge comprise) : la ligne qui s'y
        // trouve est la position, et l'ancrage y ramène la ligne de la position.
        val scrollContentTopInWindow = remember { mutableFloatStateOf(0f) }
        // L'effet d'ancrage vit plus longtemps qu'un registre, recréé à chaque chapitre.
        val latestSelectionRegistry = rememberUpdatedState(selectionRegistry)

        /**
         * Met la ligne du caractère [offset] en haut de la zone de texte. Attend que le
         * paragraphe [block] soit posé en tête (ou la fin atteinte) : mesurée sur la mise en
         * page d'avant le saut, la ligne donnerait un écart faux.
         */
        suspend fun alignLineToTop(block: Int, offset: Int?) {
            if (offset == null) return
            withTimeoutOrNull(LINE_ALIGN_WAIT_MS) {
                snapshotFlow { scrollState.firstVisibleItemIndex == block || !scrollState.canScrollForward }.first { it }
                while (true) {
                    withFrameNanos { }
                    val lineTop = latestSelectionRegistry.value.lineTopInWindow(offset) ?: continue
                    val delta = lineTop - scrollContentTopInWindow.floatValue
                    if (abs(delta) >= 1f) scrollState.scrollBy(delta)
                    break
                }
            }
        }
        var isDraggingSelectionHandle by remember { mutableStateOf(false) }

        val freeSelectedRange = state.freeSelectionRange

        // Saisie d'un numéro de page (PDF), audit UX B4.
        var showGoToPage by remember { mutableStateOf(false) }

        // A.1 / Tache 9bis.3.6 - position Y de la phrase active, LOCALE au
        // paragraphe qui la contient (voir BookBlockItem.onCurrentLineY) —
        // sert la réglette de lecture. N'est plus une cible de défilement :
        // un `LazyColumn` n'a pas d'offset absolu de contenu, l'auto-scroll
        // TTS vise désormais l'ITEM (voir ci-dessous).
        var currentLineYDp by remember { mutableStateOf(0.dp) }
        val density = LocalDensity.current

        // 3c.1 — drapeau posé explicitement autour du seul appel
        // programmatique au défilement (auto-scroll TTS), levé à sa fin.
        // Discrimine l'origine réelle du défilement pour la détection de
        // position ci-dessous : `isScrollInProgress` vaut `true` pour CE
        // défilement programmatique aussi bien que pour un drag
        // utilisateur — il ne permet donc pas de distinguer les deux.
        var isProgrammaticScroll by remember { mutableStateOf(false) }

        // Diagnostic reprise de lecture (mode SCROLL) — bug réel trouvé à
        // l'audit : `LaunchedEffect(state.currentChapterIndex) {
        // scrollState.scrollToItem(0) }` ramenait TOUJOURS la liste en haut
        // du chapitre à l'ouverture, y compris quand `currentSentenceIndex`
        // restauré (K3) pointait plus loin. Pire : `topmostVisibleSentenceIndex`
        // ci-dessous observait alors la phrase 0 réellement visible et
        // réémettait `UpdateScrollPosition(0)`, qui ÉCRASAIT en base la vraie
        // position sauvegardée — la position ne se contentait pas de ne pas
        // s'afficher, elle était détruite dès l'ouverture.
        //
        // Corrigé en donnant au mode SCROLL le même ancrage que
        // `PagedChapterContent` pour le mode PAGED (`pageIndexAt`, granularité
        // page) : ici, granularité bloc (paragraphe) — un `LazyColumn` ne
        // connaît qu'un index d'item, pas un offset caractère. Même garde
        // anti-écho (`lastManuallyEmittedSentenceIndex`) : distingue un
        // changement de `currentSentenceIndex` provoqué par NOTRE PROPRE
        // remontée de scroll manuel (topmostVisibleSentenceIndex plus bas) —
        // qu'il ne faut pas recontredire — d'une navigation externe (TTS,
        // signet, restauration) qui doit, elle, repositionner la liste.
        var lastManuallyEmittedSentenceIndex by remember { mutableStateOf<Int?>(null) }
        var previousChapterIndexForAnchor by remember { mutableStateOf<Int?>(null) }
        // Chapitre (instance, contenu compris) sur lequel la liste a été
        // ANCRÉE par l'effet ci-dessous. Tant qu'il diffère du chapitre
        // affiché, la liste montre une position qui n'est pas encore la
        // bonne, et `topmostVisibleSentenceIndex` ne remonte rien.
        //
        // Bug réel corrigé (progression qui avance puis recule) : au
        // changement de chapitre ou à l'arrivée de son contenu, la liste
        // gardait l'INDEX de paragraphe de l'état précédent (un LazyList qui
        // ne retrouve pas la clé conserve l'index), ou était encore en haut
        // alors que la cible était plus loin. La première mesure remontait
        // donc la phrase de CE paragraphe-là — trop loin (la progression
        // bondissait) ou trop tôt — puis l'ancrage repositionnait la liste et
        // la progression revenait. Pire : cette fausse position pouvait
        // être persistée, ou écraser la cible d'un signet.
        var anchoredChapter by remember { mutableStateOf<ChapterAnchorKey?>(null) }
        // Chapitre à ouvrir par sa fin : on y revient en tirant au-dessus du début du suivant.
        var landAtEndOfChapter by remember { mutableStateOf<Int?>(null) }
        // Position de la liste laissée par l'ancrage. Tant qu'elle n'a pas bougé, la position
        // reste la cible : en fin de chapitre la liste bute avant d'y amener la ligne, et la
        // ligne alors en haut ferait reculer d'une page au retour en mode paginé.
        var anchoredListPosition by remember { mutableStateOf<Pair<Int, Int>?>(null) }
        LaunchedEffect(anchoredListPosition) {
            val anchored = anchoredListPosition ?: return@LaunchedEffect
            snapshotFlow { scrollState.firstVisibleItemIndex to scrollState.firstVisibleItemScrollOffset }
                .first { it != anchored }
            anchoredListPosition = null
        }
        // Déclencheurs COLLECTÉS (`snapshotFlow`), jamais lus en clés
        // d'effet : une clé se lit pendant la composition et recomposait
        // tout l'écran à chaque phrase. `collectLatest` conserve la sémantique
        // de relance d'un effet (le traitement précédent est annulé).
        LaunchedEffect(scrollState) {
            snapshotFlow {
                val live = uiState.value
                // Clé de contenu (pas seulement `sentences.size`) : un chapitre
                // évincé puis rechargé garde ses phrases mais retrouve ses
                // blocs — la liste change, il faut ré-ancrer.
                Triple(live.currentChapterIndex, live.currentSentenceIndex, ChapterAnchorKey.of(live.currentChapter)) to
                    live.readingMode
            }.collectLatest { (key, readingMode) ->
            val (chapterIndex, sentenceIndex, _) = key
            val live = uiState.value
            // Hors défilement, la liste n'est pas affichée : rien à y caler, et la position
            // qu'elle garde ne vaut plus rien au retour. La remontée reste fermée jusqu'à
            // l'ancrage qui suivra ce retour, traité comme une arrivée dans le chapitre.
            if (readingMode != ReadingMode.SCROLL) {
                anchoredChapter = null
                previousChapterIndexForAnchor = null
                return@collectLatest
            }
            // L'auto-scroll TTS (effet suivant, `animateScrollToItem`) est
            // seul responsable pendant la lecture — ne pas le contredire ici.
            // La remontée manuelle est de toute façon ignorée pendant le TTS
            // (K3) : la porte peut rester ouverte.
            if (live.isPlaying) {
                landAtEndOfChapter = null
                anchoredChapter = ChapterAnchorKey.of(live.currentChapter)
                return@collectLatest
            }

            val chapterChanged = chapterIndex != previousChapterIndexForAnchor
            previousChapterIndexForAnchor = chapterIndex

            val lastBlock = live.currentChapter?.sentences?.lastOrNull()?.blockIndex?.takeIf { it >= 0 }
            if (landAtEndOfChapter == chapterIndex && lastBlock != null) {
                // La phrase en haut de l'écran sera remontée comme position, une fois la liste ancrée.
                landAtEndOfChapter = null
                // Défiler jusqu'au bout exige la mise en page des paragraphes de CE chapitre.
                snapshotFlow { scrollState.layoutInfo.shownChapter() }.first { it == chapterIndex }
                isProgrammaticScroll = true
                try {
                    scrollState.scrollToItem(lastBlock)
                    val step = scrollState.layoutInfo.viewportSize.height.toFloat().coerceAtLeast(1f)
                    while (scrollState.canScrollForward) scrollState.scrollBy(step)
                    anchoredChapter = ChapterAnchorKey.of(live.currentChapter)
                } finally {
                    isProgrammaticScroll = false
                }
                return@collectLatest
            }

            if (!chapterChanged && sentenceIndex == lastManuallyEmittedSentenceIndex) {
                // Écho de notre propre défilement : la liste est déjà là.
                lastManuallyEmittedSentenceIndex = null
                anchoredChapter = ChapterAnchorKey.of(live.currentChapter)
                return@collectLatest
            }

            val targetBlock = live.currentChapter?.sentences
                ?.getOrNull(sentenceIndex)?.blockIndex
                ?.takeIf { it >= 0 }
            if (targetBlock == null) {
                // Contenu du chapitre pas encore chargé (Rich vide) : sur un
                // vrai changement de chapitre, démarrer en haut le temps que
                // le contenu arrive — cet effet se redéclenchera dès que
                // `sentences.size` changera. Sur un simple chargement
                // asynchrone dans le MÊME chapitre, ne rien faire : ne pas
                // ramener une liste déjà positionnée en haut.
                if (chapterChanged) scrollState.scrollToItem(0)
                // Phrases présentes mais aucune cible exploitable (index hors
                // bornes, phrase sans bloc) : la liste est en haut, position
                // honnête — ouvrir la porte, sinon le défilement manuel de ce
                // chapitre ne serait plus jamais remonté.
                if (live.currentChapter?.sentences?.isNotEmpty() == true) anchoredChapter = ChapterAnchorKey.of(live.currentChapter)
                return@collectLatest
            }
            // Paragraphe, puis sa ligne : la position est un caractère, pas un début de paragraphe.
            // Seul un paragraphe a des lignes au registre ; un titre ou une image est déjà en tête.
            val lineOffset = live.viewportCharOffset.takeIf {
                (live.currentChapter?.content as? ChapterContent.Rich)?.blocks
                    ?.getOrNull(targetBlock) is BookBlock.ParagraphBlock
            }
            if (scrollState.layoutInfo.shownChapter() == chapterIndex) {
                isProgrammaticScroll = true
                try {
                    scrollState.scrollToItem(targetBlock)
                    alignLineToTop(targetBlock, lineOffset)
                    anchoredListPosition = scrollState.firstVisibleItemIndex to scrollState.firstVisibleItemScrollOffset
                } finally {
                    isProgrammaticScroll = false
                }
            } else {
                // La liste montre encore l'ancien chapitre : `scrollToItem` viserait ses
                // paragraphes. Appliqué à la prochaine mise en page, celle du chapitre visé.
                isProgrammaticScroll = true
                try {
                    scrollState.requestScrollToItem(targetBlock)
                    val shown = withTimeoutOrNull(LINE_ALIGN_WAIT_MS) {
                        snapshotFlow { scrollState.layoutInfo.shownChapter() }.first { it == chapterIndex }
                    }
                    if (shown != null) {
                        alignLineToTop(targetBlock, lineOffset)
                        anchoredListPosition = scrollState.firstVisibleItemIndex to scrollState.firstVisibleItemScrollOffset
                    }
                } finally {
                    isProgrammaticScroll = false
                }
            }
            anchoredChapter = ChapterAnchorKey.of(live.currentChapter)
            }
        }

        // A.1 — Auto-scroll vers la phrase active pendant la lecture TTS.
        // `animateScrollToItem` remplace `animateScrollTo(offsetAbsolu)` :
        // un lazy layout ne connaît pas la hauteur de ce qu'il n'a pas
        // composé, il ne peut donc pas viser un pixel absolu. Vise le
        // paragraphe porteur de la phrase — grain suffisant, et au passage
        // plus correct que l'ancien calcul qui passait un Y LOCAL au
        // paragraphe comme s'il était absolu au chapitre.
        LaunchedEffect(scrollState) {
            snapshotFlow { uiState.value.currentSentenceIndex }.collectLatest { sentenceIndex ->
                val live = uiState.value
                if (!live.isPlaying) return@collectLatest
                val targetBlock = live.currentChapter?.sentences
                    ?.getOrNull(sentenceIndex)?.blockIndex
                    ?.takeIf { it >= 0 } ?: return@collectLatest
                isProgrammaticScroll = true
                try {
                    scrollState.animateScrollToItem(targetBlock)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }

        // Index O(1) `blockIndex` → index de la première phrase de ce bloc,
        // construit UNE FOIS par chapitre. L'ancien
        // `sentences.firstOrNull { it.blockIndex == firstVisibleBlock }`
        // rescanait TOUTES les phrases du chapitre à chaque frame de
        // défilement (O(N) par frame) — coût réel sur les chapitres longs,
        // contribuant à la gigue du mode SCROLL.
        val firstSentenceIndexByBlock = remember(state.currentChapter) {
            buildMap {
                state.currentChapter?.sentences?.forEach { sentence ->
                    if (sentence.blockIndex >= 0) putIfAbsent(sentence.blockIndex, sentence.index)
                }
            }
        }
        val currentAnchorKey = ChapterAnchorKey.of(state.currentChapter)
        // Phrase et caractère de la ligne en haut de l'écran.
        val topmostVisiblePosition = remember(state.currentChapter) {
            derivedStateOf<Pair<Int, Int?>?> {
                if (isProgrammaticScroll) return@derivedStateOf null
                // Liste pas encore ancrée sur CE chapitre : sa position
                // visible n'est pas celle du lecteur, ne rien remonter.
                if (anchoredChapter != currentAnchorKey) return@derivedStateOf null
                if (anchoredListPosition != null) return@derivedStateOf null
                val firstVisibleBlock = firstReadBlockIndex(scrollState.layoutInfo.visibleItemsInfo, uiState.value.currentChapterIndex)
                    ?: return@derivedStateOf null
                val live = uiState.value
                val chapter = live.currentChapter ?: return@derivedStateOf null
                selectionRegistry.version
                // Un titre ou une image en tête n'est pas inscrit au registre : la ligne trouvée
                // serait celle du paragraphe suivant, et l'ancrage masquerait ce qui le précède.
                val topIsParagraph = (chapter.content as? ChapterContent.Rich)?.blocks
                    ?.getOrNull(firstVisibleBlock) is BookBlock.ParagraphBlock
                val atLine = selectionRegistry.lineStartBelow(scrollContentTopInWindow.floatValue)
                    ?.let(chapter::sentenceAtOffset)
                    ?.takeIf { (index, _) -> topIsParagraph || chapter.sentences[index].blockIndex == firstVisibleBlock }
                if (atLine != null) return@derivedStateOf atLine
                // Le paragraphe en tête est déjà celui de la phrase courante : la position ne
                // change pas. Remonter sa PREMIÈRE phrase ramenait le lecteur en arrière.
                val currentBlock = chapter.sentences.getOrNull(live.currentSentenceIndex)?.blockIndex
                if (currentBlock == firstVisibleBlock) live.currentSentenceIndex to live.currentCharOffset
                else firstSentenceIndexByBlock[firstVisibleBlock]?.let { it to null }
            }
        }

        // 3b.4bis — bug réel trouvé sur appareil : le compteur de la
        // ligne de statut restait figé à la page 1 pendant un scroll ou
        // un swipe manuels (sans TTS), car currentSentenceIndex n'est
        // mis à jour que par le TTS ou une navigation explicite — jamais
        // par le simple geste de lecture. Page réellement affichée en
        // mode pagé, remontée par PagedChapterContent (swipe manuel et changement
        // de chapitre inclus) :
        var pagedLivePageIndex by remember { mutableIntStateOf(0) }

        // 3c.4 — bornes fenêtre de la sélection active, par mode. SCROLL :
        // union des bornes des phrases sélectionnées (SnapshotStateMap,
        // ses écritures DOIVENT être observables ici — contrairement à
        // sentenceTopOffsetsPx en 3c.1, on veut justement que le popup
        // suive un défilement pendant que la sélection reste active).
        // PAGED : remonté par PagedChapterContent (conversion locale →
        // fenêtre via TextLayoutResult, seul capable de la produire).
        //
        // Bornes fenêtre de la sélection libre active, par mode : en PAGED,
        // celles de la page qui porte la sélection ; en SCROLL, l'union des
        // paragraphes visibles qu'elle touche (ADR-029).
        // Audit UX D50 (partie page) : sélection laissée sur une autre page, que le
        // mot choisi ici peut prolonger ; puis plage étendue et bornes du popup
        // gardées, la page n'ayant plus de sélection native à elle seule.
        var pagedExtendFrom by remember { mutableStateOf<IntRange?>(null) }
        LaunchedEffect(freeSelectedRange) {
            if (freeSelectedRange == null) {
                pagedExtendFrom = null
            }
        }
        // Bornes du menu de sélection posées par la page PDF elle-même (image de la page).
        var pdfSelectionBounds by remember { mutableStateOf<Rect?>(null) }
        LaunchedEffect(freeSelectedRange) { if (freeSelectedRange == null) pdfSelectionBounds = null }
        val pdfShowsImage = state.publicationFormat.hasFixedPages && state.pdfLayout != PdfLayout.TEXT
        val pdfShowsText = state.publicationFormat == PublicationFormat.PDF && state.pdfLayout == PdfLayout.TEXT
        val selectionBoundsInWindow = if (pdfShowsImage) {
            pdfSelectionBounds
        } else if (pdfShowsText) {
            freeSelectedRange?.takeUnless { isDraggingSelectionHandle }?.let { range ->
                selectionRegistry.version
                selectionRegistry.boundsInWindow(range)
            }
        } else when (state.readingMode) {
            // Masqué pendant un glissement de poignée ou un défilement, recalculé à l'arrêt.
            ReadingMode.SCROLL -> freeSelectedRange
                ?.takeUnless { isDraggingSelectionHandle || scrollState.isScrollInProgress }
                ?.let { range ->
                    selectionRegistry.version
                    selectionRegistry.boundsInWindow(range)
                }
            // Masqué pendant un glissement de poignée ou de page ; seule la page affichée compte.
            ReadingMode.PAGED -> freeSelectedRange
                ?.takeUnless { isDraggingSelectionHandle }
                ?.let { range ->
                    selectionRegistry.version
                    selectionRegistry.boundsInWindow(range)
                }
        }

        // Phase 4 — purge complète de l'état transitoire de sélection,
        // synchrone : état global effacé ET popup détruit dans le même
        // callback. C'est la disparition de ces bornes (jamais une
        // réaction différée à `freeSelectionRange`) qui démonte le popup,
        // exactement comme un `hide()` du toolbar natif ; la page ou les
        // paragraphes cessent de la dessiner à la même recomposition.
        fun clearSelectionAndPopup() {
            viewModel.onIntent(ReaderIntent.ClearFreeSelection)
            pagedExtendFrom = null
        }
        val selectedText = remember(freeSelectedRange, state.currentChapter) {
            val freeRange = freeSelectedRange ?: return@remember ""
            val chapterSentences = state.currentChapter?.sentences ?: emptyList()
            sliceChapterText(chapterSentences, freeRange.first, freeRange.last + 1)
        }

        // 3b.1 — état de pagination hissé au-dessus du choix de mode :
        // sert la ligne de statut (3b.4, tous modes) ET PagedChapterContent
        // (mode pagé), un seul calcul. Mesuré au même endroit de
        // l'arborescence pour les deux modes (ce Box), formule unique de
        // hauteur utile (voir ChapterPaginationState).
        //
        // readingAreaSize mesure désormais la zone de lecture SEULE
        // (fillMaxSize du Box ci-dessous, plus jamais weight(1f) partagé
        // avec le HUD) : elle ne varie plus qu'au redimensionnement réel de
        // la fenêtre (rotation...) ou au changement de padding/police —
        // jamais à la bascule du HUD, dont chaque remesure de pagination
        // faisait clignoter la page affichée.
        var measuredAreaSize by remember { mutableStateOf(IntSize.Zero) }
        // Hors premier plan (fondu de sortie), la fenêtre peut changer de
        // taille sous cet écran — barres système rétablies, mini-lecteur qui
        // réapparaît sous le NavHost. Propager cette taille relancerait une
        // pagination complète du chapitre pour un écran qui disparaît : elle
        // est donc GELÉE à sa dernière valeur de premier plan.
        //
        // Gel dérivé ici, jamais en filtrant le callback de mesure : un
        // callback ignoré n'est pas rejoué. Filtré, il laissait la taille à
        // zéro si la première mesure tombait avant que le Lecteur soit
        // reconnu au premier plan — mode paginé vide jusqu'à la relayout
        // suivante (masquage du HUD, ~4 s).
        // Bande de la ligne de statut, superposée en bas : retirée de la zone
        // de lecture pour que la dernière ligne d'une page ne passe pas
        // dessous (audit UI P1-4).
        var statusLineHeightPx by remember { mutableIntStateOf(0) }
        // Hauteur de toute la pile basse (panneau ou pilule, ligne de statut) :
        // le snackbar se pose au-dessus au lieu de la recouvrir (audit UI P2-7).
        var hudBottomHeightPx by remember { mutableIntStateOf(0) }
        val frozenAreaSize = remember(isForeground) { if (isForeground) null else measuredAreaSize }
        val readingAreaSize = frozenAreaSize ?: measuredAreaSize
        // P4 — marge latérale réglable. UNE seule valeur, consommée à la fois
        // par la mesure de pagination et par le rendu (PagedChapterContent) :
        // deux sources distinctes feraient mesurer une page plus large que
        // celle réellement dessinée, donc déborder le texte.
        val readerMargin = readerMarginFor(state.readerMarginStep)
        val paginationPaddingPx = with(density) { readerMargin.roundToPx() }
        val paragraphSpacingEm = readerParagraphSpacingEm(state.paragraphSpacingStep)
        val paragraphSpacingDp = with(density) { (state.effectiveSettings.fontSize.sp.toPx() * paragraphSpacingEm).toDp() }
        val narrationColors = remember(state.resolvedTheme, state.isNarrationPaused) {
            ThemeColors.narration(state.resolvedTheme).let { if (state.isNarrationPaused) it.paused() else it }
        }
        // Phrase narrée, en offsets absolus du chapitre, lue en phase de dessin : toujours
        // visible pendant la lecture, même quand le mot tarde ou disparaît entre deux mots,
        // et en pause, où elle marque le point de reprise.
        val narratedSentenceRange = remember(uiState) {
            derivedStateOf {
                val live = uiState.value
                if (!live.isPlaying && !live.isNarrationPaused) return@derivedStateOf null
                live.currentChapter?.sentences?.getOrNull(live.currentSentenceIndex)
                    ?.takeIf { it.endOffset > it.startOffset }
                    ?.let { it.startOffset until it.endOffset }
            }
        }
        // 3d.2 — interligne en sp, combiné à fontSize (multiplicateur
        // global, voir UserPreferences.lineHeightMultiplier) : seul point de
        // calcul, consommé par la mesure de pagination (mode paginé) ET par le
        // style de rendu du mode défilement plus bas.
        val lineHeightSp = (state.effectiveSettings.fontSize * state.lineHeightMultiplier).roundToInt()
        // Lot 9 — police effective (préférence explicite si définie, sinon
        // celle du thème actif) : entre dans la clé d'invalidation de la
        // pagination via `baseTextStyle`, jamais les couleurs.
        val effectiveFontFamily = remember(
            state.effectiveSettings.fontFamily,
            state.resolvedTheme.fontFamily,
            state.customFontId,
            state.importedFonts,
        ) {
            val customFont = state.customFontId?.let { id ->
                state.importedFonts.firstOrNull { it.id == id }
            }?.let { font ->
                val file = File(font.filePath)
                if (file.isFile) {
                    androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.font.Font(file))
                } else {
                    null
                }
            }
            customFont ?: ThemeColors.toComposeFontFamily(ThemeColors.effectiveFontFamily(state.effectiveSettings, state.resolvedTheme))
        }
        // « Police du livre » : celles que déclare le CSS des chapitres chargés, extraites une fois.
        val bookFontsWanted = state.effectiveSettings.fontFamily == com.inktone.domain.model.FontFamily.PUBLISHER
        val declaredBookFonts = remember(state.chapters) { state.chapters.flatMap { it.fonts }.distinct() }
        val fontCacheDirectory = LocalContext.current.cacheDir
        val bookFonts by produceState(BookFonts.NONE, bookFontsWanted, declaredBookFonts, state.epubResourceResolver, state.publicationId) {
            val resolver = state.epubResourceResolver
            value = if (!bookFontsWanted || resolver == null || declaredBookFonts.isEmpty()) {
                BookFonts.NONE
            } else {
                withContext(Dispatchers.IO) {
                    BookFonts.load(state.publicationId, declaredBookFonts, resolver, File(fontCacheDirectory, BOOK_FONTS_DIRECTORY))
                }
            }
        }
        // Lot 12, tache 12.9 — jamais de mesure de pagination texte pour
        // un PDF (chapter = null neutralise rememberChapterPaginationState,
        // deja nullable) : ce format est rendu par FixedPageContent
        // (bitmap), la pagination EPUB/TXT n'a pas de sens pour lui.
        // Une BD (CBZ) partage tout l'affichage du PDF, sans texte ni mode Texte.
        val isPdf = state.publicationFormat.hasFixedPages
        val pagination = rememberChapterPaginationState(
            chapter = if (isPdf) null else state.currentChapter,
            nextChapter = if (isPdf) null else state.chapters.getOrNull(state.currentChapterIndex + 1),
            previousChapter = if (isPdf) null else state.chapters.getOrNull(state.currentChapterIndex - 1),
            currentSentenceIndex = { uiState.value.currentSentenceIndex },
            fontSizeSp = state.effectiveSettings.fontSize,
            lineHeightSp = lineHeightSp,
            viewportWidthPx = readingAreaSize.width,
            viewportHeightPx = readingAreaSize.height,
            paddingPx = paginationPaddingPx,
            fontFamily = effectiveFontFamily,
            // P4 — la césure change les points de coupure de ligne, donc la
            // pagination : elle doit faire partie du style de MESURE, jamais
            // seulement du rendu.
            justified = state.isTextJustified,
            hyphenationLanguage = state.contentLanguage.code,
            columns = spreadColumnsFor(state.readingMode, readingAreaSize.width, readingAreaSize.height, density),
            columnGapPx = paginationPaddingPx * 2,
            bookFonts = bookFonts,
            paragraphSpacingEm = paragraphSpacingEm,
            letterSpacingEm = state.letterSpacingEm,
            fontWeight = readerFontWeightFor(state.fontWeightStep), // texte du livre
        )

        // Lot Détour — index de page mesurés par la pagination réelle, jamais estimés : base de la
        // règle d'adoption à 3 pages. `null` tant que le chapitre n'est pas entièrement mesuré.
        val scrollPositionIntent: (Int, Int?) -> ReaderIntent = { sentenceIndex, charOffset ->
            val live = uiState.value
            val chapter = live.currentChapter
            val measured = chapter != null && pagination.isMeasurementComplete(chapter)
            val detourTarget = (live.navigationMode as? NavigationMode.Detour)?.target
                ?.takeIf { it.chapterIndex == live.currentChapterIndex }
            ReaderIntent.UpdateScrollPosition(
                sentenceIndex = sentenceIndex,
                pageIndex = if (measured) pagination.pageIndexAt(live.currentChapterIndex, sentenceIndex, charOffset) else null,
                detourTargetPageIndex = if (measured && detourTarget != null) {
                    pagination.pageIndexAt(live.currentChapterIndex, detourTarget.sentenceIndex)
                } else {
                    null
                },
                charOffset = charOffset,
            )
        }

        // 3c.1 — antipattern legacy corrigé : en mode SCROLL, seuls le TTS
        // ou une navigation explicite faisaient avancer currentSentenceIndex
        // ; un défilement manuel silencieux n'était jamais reflété, ni
        // persisté. Ignoré si `null` (aucune phrase encore mesurée) ou hors
        // mode SCROLL (le pager pilote sa propre remontée en mode PAGED).
        //
        // Collecté, jamais lu en clé : le premier paragraphe visible change à
        // chaque paragraphe franchi, et sa lecture en clé d'effet recomposait
        // tout l'écran à ce rythme (cause mesurée, en plus de l'état).
        LaunchedEffect(topmostVisiblePosition) {
            snapshotFlow { topmostVisiblePosition.value to uiState.value.readingMode }
                .collect { (position, readingMode) ->
                    if (position == null || readingMode != ReadingMode.SCROLL) return@collect
                    val (index, charOffset) = position
                    val live = uiState.value
                    // Garde anti-écho armée seulement si la phrase change : l'ancrage n'est
                    // relancé que par elle, et une garde sans écho avalerait la navigation suivante.
                    if (index != live.currentSentenceIndex) {
                        lastManuallyEmittedSentenceIndex = index
                        viewModel.onIntent(scrollPositionIntent(index, charOffset))
                    } else if (charOffset != live.currentCharOffset) {
                        viewModel.onIntent(scrollPositionIntent(index, charOffset))
                    }
                }
        }

        // Phrases de la page affichée, pour reconnaître un signet posé n'importe
        // où sur elle (audit UX D51). Mesure partielle : null, la phrase seule.
        // Lue à l'appel, jamais pendant la composition de l'écran.
        val currentPageSentences: () -> IntRange? = {
            state.currentChapter
                ?.takeIf { pagination.isMeasurementComplete(it) }
                ?.let { chapter ->
                    pagination.sentenceRangeOf(
                        chapter.index,
                        pagination.pageIndexAt(chapter.index, uiState.value.currentSentenceIndex, uiState.value.viewportCharOffset),
                    )
                }
        }

        // 3b.5 — barre du haut : appartient au HUD, apparaît/disparaît
        // avec le panneau, jamais indépendamment (même gate isHudVisible).
        // Overlay pur (`align(TopCenter)`) : ne modifie plus jamais les
        // bornes de la zone de lecture (voir commentaire de tête ci-dessus).
        // Lot 14 — masquée dès le lancement TTS (lecture immersive) ; ne
        // revient que via l'overlay panneau complet (showFullPanelOverlay),
        // qui conserve l'accès au bouton retour pendant la lecture.
        if (chrome.isHudVisible && (!state.isPlaying || chrome.showFullPanelOverlay)) {
            // Bug réel trouvé sur appareil : déclarée avant la zone de
            // lecture (Box.fillMaxSize() plus bas dans ce même Box), la
            // topbar se retrouvait dessous dans l'ordre d'empilement de
            // Compose (un enfant déclaré plus tard est peint ET intercepte
            // les taps AU-DESSUS des précédents, sans zIndex) — la flèche
            // retour ne recevait donc jamais le tap, absorbé par
            // onClick = handleReadingAreaTap() du bloc/pager en dessous.
            // zIndex la remonte au-dessus sans changer sa position.
            ReaderTopBar(
                title = state.title,
                author = state.author,
                onBack = onBack,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(1f)
                    .keepsHudVisibleOnPress(chrome),
                surfaceColor = ThemeColors.barSurface(state.resolvedTheme),
                contentColor = ThemeColors.barContent(state.resolvedTheme),
                // Action la plus fréquente d'un lecteur, à un geste (audit UI P2-9).
                isPageBookmarked = { uiState.value.bookmarkOnCurrentPage(currentPageSentences()) != null },
                onToggleBookmark = {
                    chrome.keepHudVisible()
                    haptics.confirm()
                    viewModel.onIntent(ReaderIntent.ToggleBookmarkOnPage(currentPageSentences()))
                },
                onSearch = { chrome.keepHudVisible(); onSearchClick() }.takeIf { state.publicationFormat.canHaveText },
            )
        }

        // Lot 21, tâche 9 — auto-scroll visuel (mode SCROLL uniquement),
        // corrigé (revue post-lot 21) : la boucle vit directement dans le
        // LaunchedEffect plutôt que dans un Job suivi à la main. Un `Job`
        // partagé entre l'effet (qui l'annule et le réaffecte) et son
        // propre `finally` (qui le remet à `null`) créait une course :
        // `cancel()` n'étant pas synchrone, le `finally` de l'ANCIEN job
        // s'exécutait après l'affectation du NOUVEAU et l'écrasait par
        // `null` — l'arrêt au toucher (pointerInput ci-dessous) ne
        // trouvait alors plus de job actif. Ici, Compose annule lui-même
        // la coroutine de l'effet à chaque re-clé ou sortie de
        // composition : aucune référence mutée depuis deux endroits.
        var autoScrollRunning by remember { mutableStateOf(false) }
        // Un appui sur la zone de lecture arrête l'auto-scroll pour la
        // vitesse/le mode courants ; remis à `false` par le panneau de
        // réglages quand l'utilisateur reclique un cran (même identique),
        // ce qui permet de relancer l'auto-scroll sans changer de valeur.
        var autoScrollUserStopped by remember { mutableStateOf(false) }
        LaunchedEffect(state.autoScrollSpeed, state.readingMode, state.reduceMotion, isPdf) {
            autoScrollUserStopped = false
        }
        LaunchedEffect(
            state.autoScrollSpeed, state.readingMode, state.reduceMotion, isPdf, autoScrollUserStopped,
        ) {
            autoScrollRunning = false
            if (
                state.autoScrollSpeed <= 0 || state.readingMode != ReadingMode.SCROLL ||
                state.reduceMotion || isPdf || autoScrollUserStopped
            ) {
                return@LaunchedEffect
            }
            val pxPerSecond = with(density) { autoScrollDpPerSecond(state.autoScrollSpeed).dp.toPx() }
            if (pxPerSecond <= 0f) return@LaunchedEffect
            autoScrollRunning = true
            try {
                // Cadence sur l'horloge de frame plutôt qu'un `delay` fixe
                // (16 ms dérive systématiquement au-dessus sous charge) :
                // le delta appliqué est calculé sur le temps réellement
                // écoulé entre deux frames, la vitesse en dp/s reste donc
                // fidèle quelle que soit la cadence de rendu effective.
                var lastFrameNanos = 0L
                // Vrai dès qu'un défilement a été possible : `canScrollForward`
                // faux signifie alors la fin du chapitre, pas une liste pas
                // encore mesurée (audit UX B18).
                var hasScrolled = false
                while (isActive) {
                    // `canScrollForward` est `false` tant que la LazyColumn
                    // n'a pas encore mesuré son contenu (chapitre en
                    // chargement lazy) : on attend sa première mesure,
                    // borné à 2 s, au lieu de sortir d'emblée — un
                    // auto-scroll réglé juste après l'ouverture d'un
                    // chapitre s'arrêtait autrefois net et ne repartait
                    // jamais. Une fois la boucle lancée, `false` signifie
                    // la fin du chapitre : on sort.
                    if (!scrollState.canScrollForward) {
                        if (hasScrolled) break
                        withTimeoutOrNull(2_000) {
                            snapshotFlow { scrollState.layoutInfo.totalItemsCount }.first { it > 0 }
                        } ?: break
                        // Une frame pour que la première mesure se reflète ; un
                        // chapitre qui tient à l'écran ne défile pas : on sort.
                        withFrameNanos { }
                        if (!scrollState.canScrollForward) break
                    }
                    hasScrolled = true
                    withFrameNanos { frameNanos ->
                        if (lastFrameNanos != 0L) {
                            val deltaSeconds = (frameNanos - lastFrameNanos) / 1_000_000_000f
                            // Delta brut sans animation : `LazyListState` n'a
                            // pas de `scrollBy` (contrairement à `ScrollState`)
                            // — `dispatchRawDelta` avance le défilement du
                            // delta en pixels sans course d'animation.
                            scrollState.dispatchRawDelta(pxPerSecond * deltaSeconds)
                        }
                        lastFrameNanos = frameNanos
                    }
                }
            } finally {
                autoScrollRunning = false
            }
        }

        // Lot 4, tâche 4.7 — signale la fin de mise en page du chapitre
        // affiché seulement quand la mesure couvre la totalité de ses
        // phrases (pas seulement la première page, mesurée en priorité —
        // voir ChapterPaginationState) : c'est ce qui rend le flash fiable
        // même sur un chapitre long où la mesure complète prend du temps.
        val pendingHighlightTarget = state.pendingHighlightTarget
        LaunchedEffect(pendingHighlightTarget, pagination.measurement, state.currentChapterIndex, state.currentChapter, state.isFixedPageReady) {
            val target = pendingHighlightTarget ?: return@LaunchedEffect
            val chapter = state.currentChapter ?: return@LaunchedEffect
            if (chapter.index != target.chapterIndex) return@LaunchedEffect
            // Une page de PDF n'a pas de pagination de texte à attendre : son texte suffit.
            val isLaidOut = if (isPdf) state.isFixedPageReady && chapter.sentences.isNotEmpty() else pagination.isMeasurementComplete(chapter)
            if (isLaidOut) {
                viewModel.onIntent(ReaderIntent.ChapterLayoutCompleted(chapter.index))
            }
        }

        // Bug réel trouvé sur appareil : aucune image EPUB ne s'affichait
        // jamais (ni couverture intégrée au flux, ni illustrations) — le
        // chaînon D5 du plan (construire un ImageLoader Coil avec
        // EpubImageFetcher.Factory(resolver) enregistré) n'était jamais
        // implémenté. AsyncImage retombait alors sur l'ImageLoader PAR
        // DÉFAUT de l'app, qui ignore totalement EpubImageKey (aucun
        // Fetcher.Factory compatible) — la requête échouait silencieusement,
        // BookBlockItem ne réagissant pas à l'état d'erreur de Coil.
        // null pour PDF/TXT (pas de resolver) : CompositionLocalProvider
        // n'est alors pas ouvert plus bas, Coil retombe sur son
        // ImageLoader par défaut — comportement inchangé pour ces formats.
        val context = LocalContext.current
        val epubImageLoader = remember(state.epubResourceResolver) {
            state.epubResourceResolver?.let { resolver ->
                ImageLoader.Builder(context)
                    .components {
                        add(EpubImageKeyer())
                        add(EpubImageFetcher.Factory(resolver))
                    }
                    // AUDIT_REACTIVITE_UX §5.1 — sans budget explicite, ce
                    // second cache mémoire (en plus de celui de l'ImageLoader
                    // par défaut, utilisé par les couvertures de la
                    // Bibliothèque) se dimensionne lui aussi à ~25% du tas
                    // disponible : les deux ensemble aggravent la pression
                    // mémoire sur un aller-retour Bibliothèque ↔ Lecteur, sur
                    // un appareil à faible mémoire. Borné explicitement, pas
                    // de mise en cache prématurée au-delà de ce qu'un
                    // chapitre illustré affiche réellement à l'écran.
                    .memoryCache { MemoryCache.Builder(context).maxSizePercent(0.10).build() }
                    .build()
            }
        }

        // Tap sur un lien (audit UX D15) : renvoi interne vers le chapitre visé, adresse
        // extérieure ouverte par le système. Un renvoi introuvable ne fait rien.
        val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
        val onLinkTapped: (String) -> Unit = { href ->
            // État lu à l'appui : le geste d'une page garde le rappel reçu à sa création, parfois
            // avant que le texte du chapitre soit chargé.
            val live = viewModel.state.value
            val chapter = live.currentChapter
            when (val target = resolveLinkTarget(href, chapter?.href.orEmpty(), live.chapters.map { it.href })) {
                is LinkTarget.Chapter -> {
                    val fragment = target.fragment
                    val isNote = fragment != null && chapter != null && isNoteCall(chapter, href)
                    viewModel.onIntent(if (isNote) ReaderIntent.OpenNote(target.index, fragment!!) else ReaderIntent.OpenLink(target.index, fragment))
                }
                is LinkTarget.External -> runCatching { uriHandler.openUri(target.url) }
                is LinkTarget.Resource -> viewModel.onIntent(ReaderIntent.OpenFootnote(target.path, target.fragment))
                LinkTarget.None -> Unit
            }
        }
        // Survit à la rotation : tourner le téléphone garde l'image ouverte, en paysage.
        var viewedImageHref by rememberSaveable { mutableStateOf<String?>(null) }
        var viewedImageAlt by rememberSaveable { mutableStateOf<String?>(null) }
        // Un renvoi suivi depuis le tableau mène ailleurs : la fenêtre se referme avec le départ en détour.
        var viewedTableId by rememberSaveable(state.currentChapterIndex, state.navigationMode == NavigationMode.Normal) { mutableStateOf<Int?>(null) }
        CompositionLocalProvider(
            LocalTableViewer provides { viewedTableId = it },
            LocalImageLoader provides (epubImageLoader ?: LocalImageLoader.current),
            LocalImageViewer provides { href, alt ->
                viewedImageHref = href
                viewedImageAlt = alt
            },
            LocalLinkTapHandler provides onLinkTapped,
            LocalLinkColor provides ThemeColors.link(state.resolvedTheme),
            LocalBookTextColors provides ThemeColors.bookText(state.resolvedTheme),
            LocalReaderImageFilter provides remember(state.resolvedTheme) { ThemeColors.imageFilter(state.resolvedTheme) },
            // Sélection et poignées à l'accent du thème de LECTURE, pas de l'app.
            LocalTextSelectionColors provides TextSelectionColors(
                handleColor = ThemeColors.accent(state.resolvedTheme),
                backgroundColor = ThemeColors.selectionBackground(state.resolvedTheme),
            ),
        ) {
        viewedImageHref?.takeIf { state.publicationId.isNotEmpty() }?.let { href ->
            ImageViewer(
                publicationId = state.publicationId,
                href = href,
                alt = viewedImageAlt,
                onDismiss = { viewedImageHref = null },
            )
        }
        viewedTableId?.let { tableId ->
            val rows = remember(tableId, state.currentChapter) {
                (state.currentChapter?.content as? ChapterContent.Rich)?.blocks.orEmpty()
                    .filterIsInstance<BookBlock.ParagraphBlock>().filter { it.tableRow?.tableId == tableId }
            }
            if (rows.isNotEmpty()) {
                TableViewer(
                    rows = rows,
                    baseTextStyle = pagination.baseTextStyle.copy(color = ThemeColors.text(state.resolvedTheme)),
                    fonts = bookFonts,
                    background = ThemeColors.background(state.resolvedTheme),
                    onDismiss = { viewedTableId = null },
                )
            }
        }
        // Colonne bornée et centrée sur écran large (audit UI P1-5). La borne
        // s'applique à la zone mesurée elle-même : pagination et rendu en
        // déduisent la même largeur. Une page PDF garde toute la largeur.
        val isPdfImage = isPdf && state.pdfLayout != PdfLayout.TEXT
        // Luminosité au bord gauche : appliquée à la fenêtre pendant le geste, enregistrée à sa fin.
        val brightnessView = LocalView.current
        var swipeBrightness by remember { mutableStateOf<Float?>(null) }
        val latestReaderBrightness = rememberUpdatedState(state.readerBrightness)
        val brightnessSwipeStart: () -> Float = remember(brightnessView) {
            { latestReaderBrightness.value ?: readSystemBrightness(brightnessView) }
        }
        val onBrightnessSwipe: (Float) -> Unit = remember(brightnessView) {
            { level ->
                swipeBrightness = level
                applyWindowBrightness(brightnessView, level)
            }
        }
        val onBrightnessSwipeEnd: (Float) -> Unit = remember(viewModel) {
            { level ->
                swipeBrightness = null
                viewModel.onIntent(ReaderIntent.SetReaderBrightness(level))
            }
        }
        val maxAreaWidth = if (isPdfImage) Dp.Unspecified else ReaderMaxMeasure + readerMargin * 2
        Box(
            modifier = Modifier
                .fillMaxSize()
                .wrapContentWidth()
                .widthIn(max = maxAreaWidth)
                .fillMaxWidth()
                // Encoche : le mode immersif masque la barre système, pas la
                // caméra. Réserves prises avant la mesure, donc communes à la
                // pagination et au rendu (audit UI P1-4).
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                )
                .padding(bottom = with(density) { statusLineHeightPx.toDp() })
                .onGloballyPositioned { coordinates -> measuredAreaSize = coordinates.size }
                .brightnessSwipe(
                    enabled = state.brightnessSwipeEnabled,
                    startValue = brightnessSwipeStart,
                    onChange = onBrightnessSwipe,
                    onEnd = onBrightnessSwipeEnd,
                ),
        ) {
            if (!isPdf) {
                ReaderPaperEffects(
                    modifier = Modifier.matchParentSize(),
                    showBinding = state.readingMode == ReadingMode.PAGED,
                )
            }

            // Pendant la narration seulement : la position vient du mot prononcé,
            // en lecture silencieuse la bande resterait figée en haut de page
            // (audit UX A17).
            if (state.isReadingRulerEnabled && !isPdf && state.isPlaying) {
                ReadingRuler(
                    currentLineY = {
                        readingRulerY(
                            lineYInParagraph = currentLineYDp,
                            readingMode = state.readingMode,
                            activeBlockIndex = uiState.value.currentChapter?.sentences
                                ?.getOrNull(uiState.value.currentSentenceIndex)?.blockIndex,
                            scrollLayout = scrollState.layoutInfo,
                            margin = readerMargin,
                            density = density,
                        )
                    },
                    enabled = true,
                )
            }

            // Mot lu, en offsets de la page lue ; nul hors de sa phrase (même règle qu'en défilement EPUB).
            val pdfNarratedWord = remember(uiState, highlightedWordRangeState, narratedSentenceRange) {
                derivedStateOf {
                    val live = uiState.value
                    val word = highlightedWordRangeState.value ?: return@derivedStateOf null
                    val sentence = live.currentChapter?.sentences?.getOrNull(live.currentSentenceIndex)
                        ?: return@derivedStateOf null
                    val sentenceEnd = narratedSentenceRange.value?.last
                    val range = (sentence.startOffset + word.first)..(sentence.startOffset + word.last)
                    if (word.first < 0 || (sentenceEnd != null && range.last > sentenceEnd)) null else range
                }
            }
            if (isPdf && state.pdfLayout == PdfLayout.TEXT) {
                val textStyle = remember(
                    state.effectiveSettings.fontSize,
                    lineHeightSp,
                    state.resolvedTheme,
                    effectiveFontFamily,
                    state.isTextJustified,
                ) {
                    scrollTextStyle(state, lineHeightSp, effectiveFontFamily)
                }
                val narratedBlockIndex = remember(uiState) {
                    derivedStateOf {
                        val live = uiState.value
                        live.currentChapter?.sentences?.getOrNull(live.currentSentenceIndex)?.blockIndex?.takeIf { it >= 0 }
                    }
                }
                PdfTextFlow(
                    chapters = state.chapters,
                    textlessPages = state.textlessPdfPages,
                    currentPageIndex = state.currentChapterIndex,
                    initialPageOffset = state.pageOffsetY,
                    isPlaying = state.isPlaying,
                    narratedBlockIndex = narratedBlockIndex,
                    textStyle = textStyle,
                    margin = readerMargin,
                    markerColor = ThemeColors.text(state.resolvedTheme).copy(alpha = 0.45f),
                    highlightedRange = pdfNarratedWord,
                    narratedSentenceRange = narratedSentenceRange,
                    narrationColors = narrationColors,
                    reduceMotion = state.reduceMotion,
                    onPageIndexChanged = { pageIndex -> viewModel.onIntent(ReaderIntent.JumpToChapter(pageIndex)) },
                    onPageOffsetChanged = { offset -> viewModel.onIntent(ReaderIntent.UpdatePageOffset(offset)) },
                    onPagesVisible = { pages -> viewModel.onIntent(ReaderIntent.LoadPdfPages(pages)) },
                    annotations = state.annotations,
                    selection = rememberUpdatedState(freeSelectedRange),
                    selectionRegistry = selectionRegistry,
                    onSelectionChanged = { anchor, focus -> viewModel.onIntent(ReaderIntent.SetFreeSelection(anchor, focus)) },
                    onSelectionCleared = { clearSelectionAndPopup() },
                    onAnnotationTapped = { annotation, bounds -> if (bounds != null) chrome.showAnnotationMenu(annotation, bounds) },
                    onDraggingSelectionChanged = { isDraggingSelectionHandle = it },
                    onTap = { onReadingAreaTap() },
                    pageTurnRequests = pageTurnRequests,
                )
            } else if (isPdf) {
                // Lot 12, tache 12.9 — branchement par format, jamais de
                // reflow (ADR-017). Le chrome (TopBar, panneaux, ligne de
                // statut) reste commun aux deux formats, defini plus bas
                // dans ce meme composable — aucune duplication.
                val isDarkTheme = isDarkBackground(state.resolvedTheme.backgroundColorHex)
                val pdfColors = remember(state.resolvedTheme) {
                    PdfPageRendition.entries.associateWith { pdfPageColors(it, state.resolvedTheme) }
                }
                FixedPageContent(
                    pageCount = state.chapters.size,
                    currentPageIndex = state.currentChapterIndex,
                    onPageIndexChanged = { pageIndex -> viewModel.onIntent(ReaderIntent.JumpToChapter(pageIndex)) },
                    onPageOffsetChanged = { offsetY -> viewModel.onIntent(ReaderIntent.UpdatePageOffset(offsetY)) },
                    pageSize = viewModel::pdfPageSize,
                    renderRegion = viewModel::renderPdfRegion,
                    onTap = { onReadingAreaTap() },
                    pageTurnRequests = pageTurnRequests,
                    tapZones = state.pageTapZones,
                    cropsMargins = state.cropsPdfMargins,
                    continuous = state.pdfLayout == PdfLayout.CONTINUOUS,
                    spreads = state.showsPdfSpreads,
                    rightToLeft = state.pagesRightToLeft,
                    pageLinks = viewModel::pdfPageLinks,
                    marksInput = PdfTextMarksInput(
                        selectionPage = state.currentChapterIndex,
                        selection = freeSelectedRange,
                        annotations = state.annotations,
                        selectionColor = ThemeColors.selectionBackground(state.resolvedTheme),
                        handleColor = ThemeColors.accent(state.resolvedTheme),
                    ),
                    narration = PdfNarration(state.currentChapterIndex, narratedSentenceRange, pdfNarratedWord, narrationColors),
                    textActions = remember(viewModel) {
                        PdfTextActions(
                            textOffsetAt = viewModel::pdfTextOffsetAt,
                            textAreas = viewModel::pdfTextAreas,
                            onSelectWord = { page, offset -> viewModel.onIntent(ReaderIntent.SelectPdfWord(page, offset)) },
                            onSelectionChanged = { anchor, focus -> viewModel.onIntent(ReaderIntent.SetFreeSelection(anchor, focus)) },
                            onSelectionBounds = { pdfSelectionBounds = it },
                            onAnnotationTapped = { annotation, bounds -> chrome.showAnnotationMenu(annotation, bounds) },
                            onSelectionCleared = { clearSelectionAndPopup() },
                        )
                    },
                    // Renvoi interne vers sa page ; adresse extérieure ouverte par le système (comme en EPUB).
                    onLinkTapped = { link ->
                        val target = link.targetPage
                        if (target != null) {
                            viewModel.onIntent(ReaderIntent.JumpToChapter(target))
                        } else {
                            link.uri?.let { runCatching { uriHandler.openUri(it) } }
                        }
                    },
                    initialPageOffset = state.pageOffsetY,
                    pageColors = { pageIndex ->
                        pdfColors.getValue(
                            pdfPageRendition(isDarkTheme, state.pdfPageHasText(pageIndex), state.forcePdfInversion),
                        )
                    },
                    reduceMotion = state.reduceMotion,
                    isRenderReady = state.isFixedPageReady,
                )
            } else {
                when (state.readingMode) {
                ReadingMode.SCROLL -> {
                    val chapter = state.currentChapter
                    val blocks = (chapter?.content as? ChapterContent.Rich)?.blocks.orEmpty()
                    // AUDIT_REACTIVITE_UX §6.3 — le style de rendu du mode
                    // défilement était reconstruit à chaque recomposition de
                    // l'écran (dont à chaque mot prononcé pendant le TTS, via
                    // §3.3), puis redistribué à chaque BookBlockItem visible.
                    // `remember` sur les valeurs dont il dérive : un changement
                    // de réglage le recrée, un mot prononcé ne le recrée plus.
                    val textStyle = remember(
                        state.effectiveSettings.fontSize,
                        lineHeightSp,
                        state.resolvedTheme,
                        effectiveFontFamily,
                        state.isTextJustified,
                    ) {
                        scrollTextStyle(state, lineHeightSp, effectiveFontFamily)
                    }

                    // Parité avec le mode PAGED (absoluteHighlightedRange dans
                    // PagedChapterContent) : offset absolu (espace chapitre)
                    // du mot TTS actif, dérivé de Chapter.sentences —
                    // aligné avec ChapterTextMeasurer depuis la correction
                    // du séparateur de bloc (voir ChapterTextMeasurer.kt).
                    val currentSentenceStart = remember(uiState) {
                        derivedStateOf {
                            val live = uiState.value
                            live.currentChapter?.sentences?.getOrNull(live.currentSentenceIndex)?.startOffset
                        }
                    }
                    // Lues en phase de dessin (drawWithContent dans
                    // BookBlockItem), jamais en paramètre direct — un mot
                    // prononcé n'invalide donc que le dessin, jamais la
                    // mesure du BasicTextField (même contrainte que PageBlock).
                    val scrollHighlightedRangeState = remember(highlightedWordRangeState, narratedSentenceRange) {
                        derivedStateOf {
                            val wordRange = highlightedWordRangeState.value ?: return@derivedStateOf null
                            val sentenceStart = currentSentenceStart.value ?: return@derivedStateOf null
                            // Nulle hors narration : le flash d'arrivée et le mot d'une pause restent visibles.
                            val sentenceEnd = narratedSentenceRange.value?.last
                            val absStart = sentenceStart + wordRange.first
                            val absEnd = sentenceStart + wordRange.last
                            if (wordRange.first < 0 || (sentenceEnd != null && absEnd > sentenceEnd)) return@derivedStateOf null
                            absStart..absEnd
                        }
                    }
                    val scrollFreeSelectedRangeState = rememberUpdatedState(freeSelectedRange)

                    // Transition de chapitre par résistance spatiale (overscroll).
                    // État local au geste — jamais dans ReaderUiState (MVI) : la
                    // navigation réelle reste ReaderIntent.Next/PreviousChapter.
                    val chapterTransition = remember { ChapterTransitionState() }
                    LaunchedEffect(readingAreaSize) {
                        chapterTransition.thresholdPx = readingAreaSize.height * 0.25f
                    }

                    // Décalage visuel : suit le doigt instantanément (snapTo) pendant
                    // le tirage, puis rebond élastique (spring) au relâchement.
                    val visualPull = remember { Animatable(0f) }
                    // Lot 21 — même discipline qu'en mode paginé :
                    // Motion.gestureSpring + préférence applicative
                    // reduceMotion (tâche 4), plus de spring en dur.
                    // Calculée dans la composition (spec @Composable).
                    val pullBackSpec = gesturePullBackSpec(state.reduceMotion)
                    LaunchedEffect(chapterTransition.isDragging) {
                        if (chapterTransition.isDragging) {
                            snapshotFlow { chapterTransition.pullPx }.collect { visualPull.snapTo(it) }
                        } else {
                            visualPull.animateTo(0f, pullBackSpec)
                        }
                    }

                    val latestState = rememberUpdatedState(state)
                    val chapterTransitionConnection = remember(chapterTransition, scrollState) {
                        ChapterTransitionConnection(
                            state = chapterTransition,
                            orientation = Orientation.Vertical,
                            canPullPrevious = { !scrollState.canScrollBackward && latestState.value.hasPreviousChapter },
                            canPullNext = { !scrollState.canScrollForward && latestState.value.hasNextChapter },
                            // Bug réel trouvé à l'audit : sans cette garde, un
                            // glissement de sélection de texte au bord du
                            // chapitre pouvait être capté par ce geste de
                            // tirage plutôt que par le champ de texte.
                            isSelectionActive = { scrollFreeSelectedRangeState.value != null },
                            onCommit = { direction ->
                                val target = when (direction) {
                                    ChapterTransitionDirection.PREVIOUS ->
                                        (latestState.value.currentChapterIndex - 1).coerceAtLeast(0)
                                    ChapterTransitionDirection.NEXT ->
                                        (latestState.value.currentChapterIndex + 1)
                                            .coerceAtMost(latestState.value.chapters.lastIndex)
                                }
                                chapterTransition.beginLoading(target)
                                if (direction == ChapterTransitionDirection.PREVIOUS) landAtEndOfChapter = target
                                viewModel.onIntent(
                                    if (direction == ChapterTransitionDirection.PREVIOUS)
                                        ReaderIntent.PreviousChapter else ReaderIntent.NextChapter
                                )
                            },
                            onCancel = { chapterTransition.cancel() },
                        )
                    }

                    // Spinner maintenu jusqu'à ce que le chapitre cible soit prêt
                    // (parse paresseux), avec un minimum de 400 ms anti-flash.
                    LaunchedEffect(chapterTransition.isLoading) {
                        if (!chapterTransition.isLoading) return@LaunchedEffect
                        val target = chapterTransition.targetChapterIndex
                        fun isReady(): Boolean {
                            val chapter = latestState.value.chapters.getOrNull(target)
                            return chapter != null &&
                                (chapter.content as? ChapterContent.Rich)?.blocks?.isNotEmpty() == true
                        }
                        // Chapitre déjà chargé (préchargement des voisins) : aucune attente.
                        if (!isReady()) {
                            val startedAt = SystemClock.uptimeMillis()
                            snapshotFlow { isReady() }.first { it }
                            val elapsed = SystemClock.uptimeMillis() - startedAt
                            if (elapsed < ChapterTransitionMath.MIN_LOADING_MS) {
                                delay(ChapterTransitionMath.MIN_LOADING_MS - elapsed)
                            }
                        }
                        chapterTransition.finish()
                    }

                    val lineHeightPx = rememberUpdatedState(with(density) { lineHeightSp.sp.toPx() })
                    val volumeScrollMs = rememberUpdatedState(
                        if (state.reduceMotion) 0 else reducedMotionDuration(Motion.DURATION_STANDARD_MS),
                    )
                    LaunchedEffect(scrollState) {
                        pageTurnRequests.collect { delta ->
                            if (autoScrollRunning) autoScrollUserStopped = true
                            val chapterIndex = uiState.value.currentChapterIndex
                            // Liste encore sur le chapitre précédent, ou vide : sa fin n'est pas celle
                            // du chapitre affiché, un appui rapproché en sauterait un.
                            val showsChapter = scrollState.layoutInfo.visibleItemsInfo
                                .any { (it.key as? String)?.startsWith("$chapterIndex-") == true }
                            if (!showsChapter) return@collect
                            if (delta > 0 && !scrollState.canScrollForward) {
                                if (!uiState.value.hasNextChapter) return@collect
                                viewModel.onIntent(ReaderIntent.NextChapter)
                                withTimeoutOrNull(1_000) {
                                    snapshotFlow { uiState.value.currentChapterIndex }.first { it != chapterIndex }
                                }
                                return@collect
                            }
                            val distance = delta *
                                volumeKeyScrollDistance(scrollState.layoutInfo.viewportSize.height, lineHeightPx.value)
                            try {
                                if (volumeScrollMs.value == 0) {
                                    scrollState.scrollBy(distance)
                                } else {
                                    scrollState.animateScrollBy(
                                        distance,
                                        tween(volumeScrollMs.value, easing = Motion.StandardEasing),
                                    )
                                }
                            } catch (_: CancellationException) {
                                // Un geste ou un ancrage prend la main : les appuis suivants restent servis.
                                currentCoroutineContext().ensureActive()
                            }
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val tableMeasurer = rememberTextMeasurer()
                        val tableDensity = LocalDensity.current
                        val tableLayouts = remember(blocks, tableMeasurer, tableDensity, bookFonts) { TableLayouts(blocks, tableMeasurer, tableDensity, bookFonts) }
                        // Largeur du texte : celle de la liste moins ses marges, où se résolvent les retraits en pourcentage.
                        val textColumnWidthPx = (constraints.maxWidth - 2 * paginationPaddingPx).coerceAtLeast(0).toFloat()
                        CompositionLocalProvider(
                            LocalVisibleTextRegistry provides selectionRegistry,
                            LocalTableLayouts provides tableLayouts,
                            LocalBookFonts provides bookFonts,
                            LocalTextColumnWidthPx provides textColumnWidthPx,
                        ) {
                        LazyColumn(
                                state = scrollState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .onGloballyPositioned {
                                        scrollContentTopInWindow.floatValue = it.positionInWindow().y + paginationPaddingPx
                                    }
                                    .graphicsLayer { translationY = visualPull.value }
                                    .nestedScroll(chapterTransitionConnection)
                                    // Lot 21, tâche 9 — arrêt de l'auto-scroll
                                    // à la première interaction : tout appui
                                    // sur la zone défilable annule le job (le
                                    // down n'est pas consommé, le geste
                                    // utilisateur continue normalement).
                                    .pointerInput(autoScrollRunning) {
                                        if (autoScrollRunning) {
                                            awaitPointerEventScope {
                                                awaitFirstDown()
                                                autoScrollUserStopped = true
                                            }
                                        }
                                    },
                                // P4 — même marge qu'en mode paginé : un
                                // réglage de lecture ne doit pas dépendre du
                                // mode choisi. Cette valeur était en dur, si
                                // bien que le cran de marge n'avait aucun
                                // effet en défilement (défaut trouvé à la
                                // vérification device).
                                contentPadding = PaddingValues(readerMargin),
                                verticalArrangement = Arrangement.spacedBy(paragraphSpacingDp),
                            ) {
                                itemsIndexed(
                                    items = blocks,
                                    key = { index, block -> scrollBlockKey(state.currentChapterIndex, index, block) },
                                ) { _, block ->
                                    BookBlockItem(
                                        block = block,
                                        baseTextStyle = textStyle,
                                        resolver = state.epubResourceResolver,
                                        publicationId = state.publicationId,
                                        chapterIndex = state.currentChapterIndex,
                                        annotations = state.annotations,
                                        highlightedRange = scrollHighlightedRangeState,
                                        narratedSentenceRange = narratedSentenceRange,
                                        narrationColors = narrationColors,
                                        reduceMotion = state.reduceMotion,
                                        freeSelectedRange = scrollFreeSelectedRangeState,
                                        onFreeSelectionChanged = { anchor, focus ->
                                            viewModel.onIntent(ReaderIntent.SetFreeSelection(anchor, focus))
                                        },
                                        onFreeSelectionCleared = { clearSelectionAndPopup() },
                                        onClick = { onReadingAreaTap() },
                                        onAnnotationTapped = { annotation, bounds ->
                                            if (bounds != null) chrome.showAnnotationMenu(annotation, bounds)
                                        },
                                        isReadingRulerEnabled = state.isReadingRulerEnabled,
                                        onCurrentLineY = { y -> currentLineYDp = y },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        SelectionHandlesOverlay(
                            registry = selectionRegistry,
                            listState = scrollState,
                            selection = freeSelectedRange,
                            onSelectionChanged = { anchor, focus ->
                                viewModel.onIntent(ReaderIntent.SetFreeSelection(anchor, focus))
                            },
                            onDraggingChanged = { isDraggingSelectionHandle = it },
                        )

                        val transitionDirection = chapterTransition.direction
                        if (transitionDirection != null) {
                            ChapterTransitionIndicator(
                                direction = transitionDirection,
                                fraction = ChapterTransitionMath.fraction(
                                    visualPull.value,
                                    chapterTransition.thresholdPx,
                                ),
                                isLoading = chapterTransition.isLoading,
                                reduceMotion = state.reduceMotion,
                                contentColor = ThemeColors.text(state.resolvedTheme),
                                surfaceColor = ThemeColors.barSurface(state.resolvedTheme),
                                modifier = Modifier
                                    .align(
                                        if (transitionDirection == ChapterTransitionDirection.PREVIOUS)
                                            Alignment.TopCenter else Alignment.BottomCenter
                                    )
                                    .padding(vertical = InkToneSpacing.sm),
                            )
                        }
                    }
                }
                ReadingMode.PAGED -> {
                    PagedChapterContent(
                        pageTurnRequests = pageTurnRequests,
                        pagesRightToLeft = state.pagesRightToLeft,
                        tapZones = state.pageTapZones,
                        chapter = state.currentChapter,
                        pagination = pagination,
                        currentSentenceIndex = { uiState.value.currentSentenceIndex },
                        currentCharOffset = { uiState.value.viewportCharOffset },
                        highlightedWordRange = highlightedWordRangeState,
                        annotations = state.annotations,
                        currentChapterIndex = state.currentChapterIndex,
                        textColor = ThemeColors.text(state.resolvedTheme),
                        narratedSentenceRange = narratedSentenceRange,
                        narrationColors = narrationColors,
                        isReadingRulerEnabled = state.isReadingRulerEnabled,
                        contentPadding = readerMargin,
                        publicationId = state.publicationId.takeIf { state.epubResourceResolver != null },
                        onClick = { onReadingAreaTap() },
                        onNextChapter = { viewModel.onIntent(ReaderIntent.NextChapter) },
                        onPreviousChapter = { viewModel.onIntent(ReaderIntent.PreviousChapter) },
                        hasPreviousChapter = state.hasPreviousChapter,
                        hasNextChapter = state.hasNextChapter,
                        reduceMotion = state.reduceMotion,
                        onCurrentLineY = { y -> currentLineYDp = y },
                        onPageChanged = { pageIndex -> pagedLivePageIndex = pageIndex },
                        onManualPageChange = { sentenceIndex, charOffset ->
                            viewModel.onIntent(scrollPositionIntent(sentenceIndex, charOffset))
                        },
                        freeSelectedRange = freeSelectedRange,
                        onFreeSelectionChanged = { anchor, focus ->
                            viewModel.onIntent(ReaderIntent.SetFreeSelection(anchor, focus))
                        },
                        onFreeSelectionCleared = { viewModel.onIntent(ReaderIntent.ClearFreeSelection) },
                        onSelectionStartedAwayFrom = { previous -> pagedExtendFrom = previous },
                        onAnnotationTapped = { annotation, bounds -> if (bounds != null) chrome.showAnnotationMenu(annotation, bounds) },
                        selectionRegistry = selectionRegistry,
                        onSelectionGestureChanged = { isDraggingSelectionHandle = it },
                    )
                }
                }
            }

            // B.7 — Overlay visuel des captions retiré (UX §Lecture — couche
            // TTS : jugé trop encombrant, notamment sur les phrases longues).
            // L'annonce TalkBack par nœud liveRegion, ajoutée pour ne pas
            // perdre l'accessibilité, a été retirée après vérification sur
            // appareil (lot 1, point 11) : elle fait doublon avec la voix
            // TTS déjà active et les deux se chevauchent à l'oreille.
            swipeBrightness?.let { level ->
                BrightnessSwipeIndicator(
                    level,
                    Modifier.align(Alignment.TopCenter).padding(top = InkToneSpacing.xl),
                )
            }
        }
        }

        // 3c.4 — remplace AnnotationColorPicker (position fixe basse
        // d'écran, Confirmer/Annuler) par le popup Copier/Surligner/Note
        // positionné près de la sélection réelle.
        //
        // Le popup n'est monté que si des bornes existent : une sélection
        // active sans bornes = glissement de poignée ou défilement en cours,
        // rien à l'écran, la loupe reste dégagée.
        if (freeSelectedRange != null && selectionBoundsInWindow != null) {
            ReadingThemeScope(state.resolvedTheme) {
SelectionActionPopup(
                selectedText = selectedText,
                selectionBoundsInWindow = selectionBoundsInWindow,
                // Lot 24, tâche 2 — application immédiate SANS purger la
                // sélection : le popup reste ouvert (décision 1, Lot 24),
                // un tap suivant sur une autre couleur/type modifie la même
                // annotation (`ReaderViewModel.confirmAnnotation`,
                // `pendingAnnotationId`). Seule la fermeture externe du
                // popup (tap hors sélection, `onDismiss` ci-dessous) purge
                // désormais l'état — plus cette closure elle-même.
                onHighlight = { color, kind ->
                    viewModel.onIntent(ReaderIntent.ConfirmAnnotation(color = color, kind = kind))
                },
                onAddNote = {
                    val color = state.recentAnnotationColors.firstOrNull() ?: AnnotationColor.YELLOW
                    viewModel.onIntent(ReaderIntent.ConfirmAnnotation(color = color))
                    // Lu avant la purge de la sélection, qui l'efface.
                    chrome.annotationAwaitingNote = viewModel.state.value.pendingAnnotationId
                    clearSelectionAndPopup()
                },
                onReadAloud = state.currentChapter?.takeIf { state.supportsTts }?.let { chapter ->
                    {
                        viewModel.onIntent(
                            ReaderIntent.ReadAloudFrom(
                                Locator(resourceHref = chapter.href, chapterIndex = chapter.index, charOffset = freeSelectedRange.first),
                            ),
                        )
                        clearSelectionAndPopup()
                    }
                },
                onSearchInBook = {
                    val query = selectedText.trim()
                    clearSelectionAndPopup()
                    onSearchText(query)
                },
                onShare = { text, message ->
                    quoteToShare = QuoteShare(
                        card = QuoteCardContent(passage = text, bookTitle = state.title, authors = state.author, coverUri = state.coverUri, note = null),
                        text = message,
                    )
                },
                onDismiss = { clearSelectionAndPopup() },
                // Lot 21, tâche 7 — contexte du partage : titre — auteur —
                // chapitre courant. Toujours au moins le chapitre/la page,
                // donc jamais vide. Extrait en fonction pure testable
                // (correctif) : c'était auparavant écrit en ligne dans ce
                // composable, donc invérifiable sans instrumentation.
                shareContext = buildShareContext(
                    title = state.title,
                    author = state.author,
                    // Chemin complet du sommaire : « Chapitre 3 » seul ne dit pas de quel tome d'une intégrale.
                    chapterTitle = tableOfContentsPath(
                        entries = state.tableOfContents,
                        chapterIndex = state.currentChapterIndex,
                        offset = freeSelectedRange.first,
                        anchorsOf = { index -> state.chapters.getOrNull(index)?.anchors.orEmpty() },
                        bookTitle = state.title,
                    ).joinToString(" › ").ifEmpty { state.currentChapter?.title.orEmpty() },
                    positionLabel = positionText(isFixedPage = isPdf, chapterIndex = state.currentChapterIndex).resolve(),
                ),
                recentColors = state.recentAnnotationColors,
                onExtend = pagedExtendFrom?.takeIf { state.readingMode == ReadingMode.PAGED }?.let { previous ->
                    {
                        val extended = minOf(previous.first, freeSelectedRange.first)..maxOf(previous.last, freeSelectedRange.last)
                        pagedExtendFrom = null
                        viewModel.onIntent(ReaderIntent.SetFreeSelection(extended.first, extended.last))
                    }
                },
                dictionaryChoice = state.dictionaryChoices[state.contentLanguage],
                assistantApp = state.assistantApp,
                hasDefinitions = state.installedDictionaries.any { it.defines(state.declaredLanguage) },
                onDefineInBook = { term ->
                    val charOffset = freeSelectedRange.first
                    clearSelectionAndPopup()
                    viewModel.onIntent(ReaderIntent.LookUpWord(term, charOffset))
                },
                onDefineElsewhere = { term -> viewModel.onIntent(ReaderIntent.RememberWord(term, freeSelectedRange.first)) },
                onDictionaryChosen = { choice -> viewModel.onIntent(ReaderIntent.ChooseDictionary(state.contentLanguage, choice)) },
                onAssistantAppChosen = { component -> viewModel.onIntent(ReaderIntent.ChooseAssistantApp(component)) },
            )
}
        }

        // Pile basse du HUD (panneau/pilule TTS, ligne de statut) : overlay pur
        // (`align(BottomCenter)`), plus jamais un enchaînement de siblings dans
        // la Column de lecture (voir commentaire de tête ci-dessus) ; le
        // panneau ou la pilule au-dessus de la ligne de statut.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { hudBottomHeightPx = it.height }
                    .keepsHudVisibleOnPress(chrome),
            ) {
                if (chrome.isHudVisible) {
                    // 3e.1 — pendant le TTS, la barre pilule remplace le panneau
                    // unifié (navigation par chapitre, retirée du panneau au lot
                    // 3b) ; le panneau complet ne revient que par l'overlay A5 ou
                    // à l'arrêt de la lecture.
                    // ADR-017 volet 2 — la barre pilule TTS suit desormais
                    // la disponibilite reelle de la narration, pas le format :
                    // un PDF qui porte du texte l'affiche comme un EPUB, un
                    // PDF entierement scanne ne la voit jamais (isPlaying
                    // reste faux, playCurrentSentence n'a aucune phrase).
                    if (state.isPlaying && !chrome.showFullPanelOverlay && state.supportsTts) {
                        // 3e.2 — repli en bouton unique après 4s (isPillCollapsed,
                        // voir onAutoHide plus haut).
                        //
                        // Bug réel trouvé à la vérification device : un Crossfade
                        // partagé sur une seule position centrée faisait replier le
                        // FAB au centre au lieu du coin inférieur droit attendu, et
                        // le redéploiement se voyait glisser du centre vers la
                        // gauche — Crossfade redimensionne sa boîte interne vers la
                        // taille de la cible pendant la transition, donc un enfant
                        // bien plus étroit (le FAB, 56dp) que l'autre (la barre,
                        // ~250dp) décale visuellement le centrage réel en cours de
                        // fondu. Deux éléments fixes dans un Box commun, tous deux
                        // centrés : le FAB replié (Pause) tombe sous le Pause de la
                        // barre, un appui visant Pause pendant le repli l'atteint.
                        // Chacun est animé en opacité seule via animateFloatAsState :
                        // aucune position n'est jamais interpolée, un pur fondu.
                        // AnimatedVisibility n'a pas d'overload BoxScope (seulement
                        // Column/RowScope) : inapplicable ici.
                        // P5 — deux signaux distincts et complémentaires :
                        // `state.reduceMotion` est la préférence APPLICATIVE,
                        // `Motion.tween` applique en plus le réglage SYSTÈME
                        // d'échelle d'animation. Remplacer l'un par l'autre
                        // ferait perdre un des deux.
                        val fadeSpec = if (state.reduceMotion) tween<Float>(0) else Motion.tween<Float>()
                        val barAlpha by animateFloatAsState(
                            targetValue = if (chrome.isPillCollapsed) 0f else 1f,
                            animationSpec = fadeSpec,
                            label = "TtsPillBarAlpha",
                        )
                        val fabAlpha by animateFloatAsState(
                            targetValue = if (chrome.isPillCollapsed) 1f else 0f,
                            animationSpec = fadeSpec,
                            label = "TtsPillBarCollapsedAlpha",
                        )
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (barAlpha > 0f) {
                                TtsPillBar(
                                    modifier = Modifier.align(Alignment.Center).graphicsLayer(alpha = barAlpha),
                                    isPlaying = state.isPlaying,
                                    hasPreviousChapter = state.hasPreviousChapter,
                                    hasNextChapter = state.hasNextChapter,
                                    onPreviousChapter = { chrome.keepHudVisible(); viewModel.onIntent(ReaderIntent.PreviousChapter) },
                                    onPreviousSentence = { chrome.keepHudVisible(); viewModel.onIntent(ReaderIntent.SkipToPreviousSentence) },
                                    onPlayPause = {
                                        chrome.keepHudVisible()
                                        togglePlayback()
                                    },
                                    onNextSentence = { chrome.keepHudVisible(); viewModel.onIntent(ReaderIntent.SkipToNextSentence) },
                                    onNextChapter = { chrome.keepHudVisible(); viewModel.onIntent(ReaderIntent.NextChapter) },
                                    // 3e.3 — balayage redéfini en pause (voir KDoc de
                                    // TtsPillBarCollapsed) : pas de keepHudVisible, le
                                    // passage à isPlaying=false referme déjà la barre
                                    // et fait revenir le panneau unifié.
                                    onSwipeDown = { viewModel.onIntent(ReaderIntent.Pause) },
                                    surfaceColor = ThemeColors.barSurface(state.resolvedTheme),
                                    accentColor = ThemeColors.accent(state.resolvedTheme),
                                    contentColor = ThemeColors.barContent(state.resolvedTheme),
                                    onAccentColor = ThemeColors.onAccent(state.resolvedTheme),
                                )
                            }
                            if (fabAlpha > 0f) {
                                TtsPillBarCollapsed(
                                    modifier = Modifier.align(Alignment.Center).graphicsLayer(alpha = fabAlpha),
                                    onPause = { viewModel.onIntent(ReaderIntent.Pause) },
                                    accentColor = ThemeColors.accent(state.resolvedTheme),
                                    onAccentColor = ThemeColors.onAccent(state.resolvedTheme),
                                )
                            }
                        }
                    } else {
                        UnifiedControlPanel(
                            isPlaying = state.isPlaying,
                            sleepTimerActive = isSleepTimerArmed,
                            onPlayPause = {
                                chrome.keepHudVisible()
                                togglePlayback()
                            },
                            onSleepTimerClick = { chrome.keepHudVisible(); chrome.showSleepTimerPanel = true },
                            onBookmarksClick = { chrome.keepHudVisible(); viewModel.onIntent(ReaderIntent.ToggleBookmarkList) },
                            onTocClick = {
                                chrome.keepHudVisible()
                                // PDF sans sommaire intégré : les vignettes directement.
                                if (isPdf && state.tableOfContents.isEmpty()) showGoToPage = true
                                else viewModel.onIntent(ReaderIntent.ToggleToc)
                            },
                            onAaClick = { chrome.keepHudVisible(); chrome.showSettingsPanel = true },
                            onTtsClick = { chrome.keepHudVisible(); chrome.showTtsPanel = true },
                            onReadingModeClick = { chrome.keepHudVisible(); viewModel.onIntent(ReaderIntent.ToggleReadingMode) },
                            readingMode = state.readingMode,
                            showTtsControls = state.supportsTts,
                            showReadingModeToggle = !isPdf,
                            // Audit v1.0.0 (M6) : pas de sommaire pour PDF/TXT.
                            showToc = state.publicationFormat == PublicationFormat.EPUB || isPdf,
                            tocContentDescription = stringResource(if (isPdf && state.tableOfContents.isEmpty()) R.string.reader_go_to_page else R.string.reader_contents),
                            surfaceColor = ThemeColors.barSurface(state.resolvedTheme),
                            accentColor = ThemeColors.accent(state.resolvedTheme),
                            contentColor = ThemeColors.barContent(state.resolvedTheme),
                            onAccentColor = ThemeColors.onAccent(state.resolvedTheme),
                            onMoreMenuOpenChange = chrome::onHudMenuOpenChange,
                        )
                    }
                }

                // 3b.4/3c.1 — ligne de statut persistante, hors HUD : visible en
                // permanence, y compris panneau masqué. Le compteur de pages vient
                // du contrat VirtualPagination (via l'état hissé ci-dessus),
                // jamais d'un calcul local.
                //
                // Bug réel trouvé sur appareil : dériver la page courante
                // uniquement de currentSentenceIndex (via pageIndexAt) la laissait
                // figée pendant un scroll/swipe manuel sans TTS, puisque
                // currentSentenceIndex n'était mis à jour que par le TTS ou une
                // navigation explicite. En pagé, la page réellement affichée par le
                // pager (pagedLivePageIndex, mise à jour aussi bien par un swipe
                // manuel que par le suivi TTS). En défilement, currentSentenceIndex
                // est désormais tenu à jour par le défilement manuel lui-même
                // (topmostVisibleSentenceIndex ci-dessus) : pageIndexAt en dérive
                // donc une page EXACTE, la même source que le mode pagé — plus
                // d'estimation par fraction de défilement, qui supposait à tort une
                // densité de texte uniforme sur le chapitre.
                state.currentChapter?.let { chapter ->
                    // Mesure complète uniquement : tant que la pagination
                    // n'a pas couvert toutes les phrases du chapitre,
                    // `pageCount` et `pageIndexAt` reflètent un préfixe
                    // borné (3a.3) — les présenter ferait un faux total
                    // (« Chapitre 12 (54/54) » alors que le chapitre
                    // continue). Sans compteur, seule la ligne « Chapitre N »
                    // est affichée (voir StatusLineBar.chapterCounterText).
                    //
                    // Valeurs vivantes (page courante, progression) calculées
                    // dans `WithLiveValue` : seule la ligne de statut se
                    // recompose quand elles changent, jamais l'écran.
                    val readingMode = state.readingMode
                    val tocFlat = remember(state.tableOfContents) { flattenTableOfContents(state.tableOfContents) }
                    val tocParents = remember(state.tableOfContents) { tableOfContentsParentTitles(state.tableOfContents) }
                    WithLiveValue({
                        val live = uiState.value
                        val complete = pagination.isMeasurementComplete(chapter)
                        // Section du sommaire en cours : titre et pages propres à la section, au lieu
                        // du « chapitre » (fichier) du livre (audit UX, ligne de statut).
                        val section = currentTocSection(
                            tocFlat,
                            state.currentChapterIndex,
                            chapter.sentences.getOrNull(live.currentSentenceIndex)?.startOffset ?: 0,
                            chapter.anchors,
                            tocParents,
                        )
                        val pageIndexInChapter = if (complete) {
                            when (readingMode) {
                                ReadingMode.PAGED -> pagedLivePageIndex
                                ReadingMode.SCROLL -> pagination.pageIndexAt(chapter.index, live.currentSentenceIndex, live.viewportCharOffset)
                            }
                        } else {
                            0
                        }
                        val sectionPages = if (complete && section != null) {
                            val startPage = pagination.pageIndexAtOffset(chapter.index, section.startOffset)
                            val lastPage = section.endOffset
                                ?.let { pagination.pageIndexAtOffset(chapter.index, it - 1) }
                                ?: (pagination.pageCount(chapter.index) - 1)
                            pageInSection(pageIndexInChapter, startPage, lastPage)
                        } else {
                            null
                        }
                        StatusLineValues(
                            pageInChapter = sectionPages?.first ?: (pageIndexInChapter + 1),
                            pageCountInChapter = sectionPages?.second ?: if (complete) pagination.pageCount(chapter.index) else 0,
                            showPageCounter = complete,
                            sectionTitle = section?.title,
                            // Le pourcentage affiché, arrondi une seule fois comme à l'accueil
                            // (audit UX 17) : la ligne ne se recompose qu'au changement d'un chiffre.
                            bookPercent = live.bookProgression?.let(::progressionPercent),
                            // À l'écoute, le temps restant du chapitre remplace le pourcentage.
                            narrationRemainingMinutes = live.narrationChapterRemainingMs
                                ?.takeIf { live.isPlaying }
                                ?.let(::narrationRemainingMinutes),
                        )
                    }) { values ->
                        StatusLineBar(
                            chapterNumber = state.currentChapterIndex + 1,
                            pageInChapter = values.pageInChapter,
                            // PDF : une page par « chapitre », le total de pages
                            // est celui du livre (audit UX B3).
                            pageCountInChapter = if (isPdf) state.chapters.size else values.pageCountInChapter,
                            bookPercent = values.bookPercent,
                            narrationRemainingMinutes = values.narrationRemainingMinutes,
                            showPageCounter = values.showPageCounter,
                            sectionTitle = values.sectionTitle,
                            isFixedPage = isPdf,
                            // Hors HUD, la page continue sous des chiffres atténués plutôt
                            // que sous un aplat teinté jamais masqué (audit UI P2-4).
                            contentColor = ThemeColors.barContent(state.resolvedTheme)
                                .copy(alpha = if (chrome.isHudVisible) 1f else 0.6f),
                            backgroundColor = if (chrome.isHudVisible) ThemeColors.barSurface(state.resolvedTheme) else Color.Transparent,
                            showClock = state.statusLineShowsClock,
                            showBattery = state.statusLineShowsBattery,
                            onBandHeightChanged = { statusLineHeightPx = it },
                        )
                    }
                }
            }
        }

        ReadingThemeScope(state.resolvedTheme) {
        if (showGoToPage) {
            val isDarkTheme = isDarkBackground(state.resolvedTheme.backgroundColorHex)
            val pdfColors = remember(state.resolvedTheme) {
                PdfPageRendition.entries.associateWith { pdfPageColors(it, state.resolvedTheme) }
            }
            GoToPageSheet(
                currentPageIndex = state.currentChapterIndex,
                pageCount = state.chapters.size,
                pageSize = viewModel::pdfPageSize,
                renderRegion = viewModel::renderPdfRegion,
                pageColors = { pageIndex ->
                    pdfColors.getValue(pdfPageRendition(isDarkTheme, state.pdfPageHasText(pageIndex), state.forcePdfInversion))
                },
                accentColor = ThemeColors.accent(state.resolvedTheme),
                onGo = { pageIndex ->
                    showGoToPage = false
                    viewModel.onIntent(ReaderIntent.JumpToChapter(pageIndex))
                },
                onDismiss = { showGoToPage = false },
            )
        }
        }

        // B.2/3d.2 — Panneau réglages de typographie in-reader (TT). Le
        // thème n'y vit plus (bascule cyclique du lot 3b, cartes devenues
        // redondantes) — seuls taille et interligne restent, avec un
        // aperçu du texte RÉELLEMENT en cours de lecture, pas un exemple
        // inventé.
        ReadingThemeScope(state.resolvedTheme) {
        if (chrome.showSettingsPanel) {
            val previewSentences = state.currentChapter?.sentences.orEmpty()
            val previewText = previewSentences
                .drop(uiState.value.currentSentenceIndex)
                .ifEmpty { previewSentences }
                .take(3)
                .joinToString(" ") { it.text }
            ReaderSettingsPanel(
                currentFontSize = state.effectiveSettings.fontSize,
                currentLineHeightMultiplier = state.lineHeightMultiplier,
                previewText = previewText,
                previewTextColor = ThemeColors.text(state.resolvedTheme),
                previewBackgroundColor = ThemeColors.background(state.resolvedTheme),
                previewFontFamily = effectiveFontFamily,
                onFontSizeChange = { size -> viewModel.onIntent(ReaderIntent.SetFontSize(size)) },
                // Les trois ambiances de référence, plus le thème actif s'il est personnalisé.
                themes = (ReadingTheme.CYCLE + state.resolvedTheme).distinctBy { it.id },
                currentThemeId = state.resolvedTheme.id,
                onThemeSelected = { id -> viewModel.onIntent(ReaderIntent.SetReadingTheme(id)) },
                readingThemeFollowsSystem = state.readingThemeFollowsSystem,
                onReadingThemeFollowsSystemChange = { enabled ->
                    viewModel.onIntent(ReaderIntent.SetReadingThemeFollowsSystem(enabled))
                },
                isBookSpecific = state.currentOverrides != null,
                onBookSpecificChange = { enabled -> viewModel.onIntent(ReaderIntent.SetBookSpecificSettings(enabled)) },
                onLineHeightChange = { multiplier -> viewModel.onIntent(ReaderIntent.SetLineHeight(multiplier)) },
                currentMarginStep = state.readerMarginStep,
                currentParagraphSpacingStep = state.paragraphSpacingStep,
                currentLetterSpacingEm = state.letterSpacingEm,
                currentFontWeightStep = state.fontWeightStep,
                isTextJustified = state.isTextJustified,
                keepScreenOn = state.keepScreenOn,
                // Correctif Lot 21 — sélecteur de police, jusqu'ici
                // inatteignable (aucune UI ne dispatchait
                // SettingsIntent.SetFontFamily). `effectiveSettings`
                // reflète déjà `UserPreferences.fontFamily`, aucune
                // surcharge par publication (voir EffectiveReadingSettings).
                currentFontFamily = state.effectiveSettings.fontFamily,
                currentCustomFontId = state.customFontId,
                importedFonts = state.importedFonts,
                // Lot 21, tâche 9 — auto-scroll visuel.
                autoScrollSpeed = state.autoScrollSpeed,
                reduceMotion = state.reduceMotion,
                isScrollMode = state.readingMode == ReadingMode.SCROLL,
                onMarginStepChange = { step -> viewModel.onIntent(ReaderIntent.SetReaderMarginStep(step)) },
                onParagraphSpacingStepChange = { step -> viewModel.onIntent(ReaderIntent.SetParagraphSpacingStep(step)) },
                onLetterSpacingChange = { em -> viewModel.onIntent(ReaderIntent.SetLetterSpacing(em)) },
                onFontWeightStepChange = { step -> viewModel.onIntent(ReaderIntent.SetFontWeightStep(step)) },
                onTextJustifiedChange = { justified -> viewModel.onIntent(ReaderIntent.SetTextJustified(justified)) },
                onKeepScreenOnChange = { enabled -> viewModel.onIntent(ReaderIntent.SetKeepScreenOn(enabled)) },
                isReadingRulerEnabled = state.isReadingRulerEnabled,
                onReadingRulerChange = { enabled -> viewModel.onIntent(ReaderIntent.SetReadingRulerEnabled(enabled)) },
                volumeKeysTurnPages = state.volumeKeysTurnPages,
                onVolumeKeysChange = { enabled -> viewModel.onIntent(ReaderIntent.SetVolumeKeysTurnPages(enabled)) },
                pageTapZones = state.pageTapZones,
                onPageTapZonesChange = { zones -> viewModel.onIntent(ReaderIntent.SetPageTapZones(zones)) },
                brightnessSwipeEnabled = state.brightnessSwipeEnabled,
                onBrightnessSwipeChange = { enabled -> viewModel.onIntent(ReaderIntent.SetBrightnessSwipeEnabled(enabled)) },
                readerOrientation = state.readerOrientation,
                onReaderOrientationChange = { orientation -> viewModel.onIntent(ReaderIntent.SetReaderOrientation(orientation)) },
                pageTapZonesApply = if (isPdf) state.pdfLayout == PdfLayout.PAGED else state.readingMode == ReadingMode.PAGED,
                statusLineShowsClock = state.statusLineShowsClock,
                statusLineShowsBattery = state.statusLineShowsBattery,
                onStatusLineShowsBatteryChange = { enabled -> viewModel.onIntent(ReaderIntent.SetStatusLineShowsBattery(enabled)) },
                onStatusLineShowsClockChange = { enabled -> viewModel.onIntent(ReaderIntent.SetStatusLineShowsClock(enabled)) },
                brightness = state.readerBrightness,
                onBrightnessChange = { value -> viewModel.onIntent(ReaderIntent.SetReaderBrightness(value)) },
                showPdfInversion = state.publicationFormat == PublicationFormat.PDF,
                pdfLayouts = if (state.publicationFormat.canHaveText) PdfLayout.entries else listOf(PdfLayout.PAGED, PdfLayout.CONTINUOUS),
                pagesRightToLeft = state.pagesRightToLeft,
                onPagesRightToLeftChange = { rightToLeft -> viewModel.onIntent(ReaderIntent.SetPagesRightToLeft(rightToLeft)) },
                showPdfMargins = isPdf,
                pdfLayout = state.pdfLayout,
                // Un PDF sans texte n'a rien à montrer en mode Texte.
                pdfTextAvailable = state.supportsTts,
                showsPdfSpreads = state.showsPdfSpreads,
                onPdfSpreadsChange = { shows -> viewModel.onIntent(ReaderIntent.SetPdfSpreads(shows)) },
                showTextSettings = !isPdf || state.pdfLayout == PdfLayout.TEXT,
                isFixedPage = isPdf,
                onPdfLayoutChange = { layout -> viewModel.onIntent(ReaderIntent.SetPdfLayout(layout)) },
                cropsPdfMargins = state.cropsPdfMargins,
                onPdfMarginsCroppedChange = { cropped -> viewModel.onIntent(ReaderIntent.SetPdfMarginsCropped(cropped)) },
                forcePdfInversion = state.forcePdfInversion,
                onForcePdfInversionChange = { viewModel.onIntent(ReaderIntent.ToggleForcePdfInversion) },
                onFontFamilyChange = { family -> viewModel.onIntent(ReaderIntent.SetFontFamily(family)) },
                onCustomFontSelect = { id -> viewModel.onIntent(ReaderIntent.SelectCustomFont(id)) },
                onImportFont = { uri -> viewModel.onIntent(ReaderIntent.ImportFont(uri)) },
                onDeleteImportedFont = { id -> viewModel.onIntent(ReaderIntent.DeleteImportedFont(id)) },
                onAutoScrollSpeedChange = { speed ->
                    // Reclique sur le même cran après un arrêt au toucher :
                    // relance sans attendre un changement de valeur.
                    autoScrollUserStopped = false
                    viewModel.onIntent(ReaderIntent.SetAutoScrollSpeed(speed))
                },
                onDismiss = { chrome.showSettingsPanel = false },
            )
        }
        }

        // B.3 — Panneau TTS in-reader
        ReadingThemeScope(state.resolvedTheme) {
        if (chrome.showTtsPanel) {
            ReaderTtsPanel(
                activeVoiceProfile = state.activeVoiceProfile,
                onSpeedChange = { speed -> viewModel.onIntent(ReaderIntent.SetTtsSpeed(speed)) },
                onOpenVoiceSettings = {
                    chrome.showTtsPanel = false
                    onOpenSettings()
                },
                onOpenPronunciationRules = onOpenPronunciationRules,
                onDismiss = { chrome.showTtsPanel = false },
            )
        }
        }

        // 3d.4/3d.5 — Panneau Minuteur (remplace le cycle sur l'icône Veille) + repos oculaire
        ReadingThemeScope(state.resolvedTheme) {
        if (chrome.showSleepTimerPanel) {
            WithLiveValue({ uiState.value.sleepTimer }) { live ->
                val byDuration = live?.takeUnless { it.endOfChapter }
                SleepTimerPanel(
                    remainingMs = byDuration?.remainingMs,
                    armedMinutes = byDuration?.let { (it.totalMs / 60_000L).toInt() },
                    onSetSleepTimer = { minutes -> viewModel.onIntent(ReaderIntent.SetSleepTimer(minutes)) },
                    chapterEndArmed = live?.endOfChapter == true,
                    chapterRemainingMs = state.narrationChapterRemainingMs,
                    onSetChapterEnd = { viewModel.onIntent(ReaderIntent.SetSleepTimerAtChapterEnd) },
                    eyeRestReminderEnabled = state.eyeRestReminderEnabled,
                    eyeRestReminderIntervalMinutes = state.eyeRestReminderIntervalMinutes,
                    onSetEyeRestReminderEnabled = { enabled -> viewModel.onIntent(ReaderIntent.SetEyeRestReminderEnabled(enabled)) },
                    onSetEyeRestReminderInterval = { minutes -> viewModel.onIntent(ReaderIntent.SetEyeRestReminderInterval(minutes)) },
                    onDismiss = { chrome.showSleepTimerPanel = false },
                    showSleepTimer = state.supportsTts,
                )
            }
        }
        }

        // 3d.5 — popup de rappel de repos oculaire, indépendant du HUD :
        // doit rester visible même si isHudVisible est déjà retombé à
        // faux (contrairement aux panneaux ci-dessus, ouverts par une
        // action HUD explicite).
        ReadingThemeScope(state.resolvedTheme) {
        if (state.isEyeRestReminderVisible) {
            WithLiveValue({ uiState.value.eyeRestReminderCountdownS }) { live ->
                EyeRestReminderDialog(
                    countdownSeconds = live,
                    onResume = { viewModel.onIntent(ReaderIntent.ResumeFromEyeRestReminder) },
                    onSnooze = { viewModel.onIntent(ReaderIntent.SnoozeEyeRestReminder) },
                )
            }
        }
        }

        // 3c.2 — Sommaire en bottom sheet : superposé, ne démonte plus le
        // lecteur (avant ce lot, `return@Column` remplaçait tout l'écran,
        // HUD compris). Même pattern que ReaderSettingsPanel/ReaderTtsPanel
        // ci-dessus : ModalBottomSheet se rend dans sa propre fenêtre, il
        // ne consomme pas d'espace dans cette Column.
        ReadingThemeScope(state.resolvedTheme) {
        if (state.isTocVisible) {
            TableOfContentsSheet(
                entries = displayedTableOfContents(
                    state.tableOfContents, state.chapters, isFixedPage = isPdf, bookTitle = state.title,
                    chapterFallbackTitle = { positionText(isFixedPage = false, chapterIndex = it).resolve(context.resources) },
                ),
                currentChapterIndex = state.currentChapterIndex,
                currentOffset = state.currentChapter?.sentences?.getOrNull(state.currentSentenceIndex)?.startOffset ?: 0,
                anchors = state.currentChapter?.anchors.orEmpty(),
                onEntryClick = { entry -> viewModel.onIntent(ReaderIntent.OpenTocEntry(entry.chapterIndex, entry.fragment)) },
                onClose = { viewModel.onIntent(ReaderIntent.ToggleToc) },
                isFixedPage = isPdf,
                onGoToPage = if (isPdf) {
                    {
                        viewModel.onIntent(ReaderIntent.ToggleToc)
                        showGoToPage = true
                    }
                } else null,
            )
        }
        }

        // 3c.3 — Marque-pages en panneau latéral (≈85% de la largeur,
        // depuis la gauche) : superposé, ne démonte plus le lecteur, même
        // principe que le Sommaire ci-dessus.
        //
        // Bug réel trouvé sur appareil pendant la vérification du lot 3c :
        // contrairement à TableOfContentsSheet (ModalBottomSheet, rendu
        // dans sa propre fenêtre via Popup), BookmarkPanel était appelé
        // directement comme enfant de cette Column. Une Column place ses
        // enfants les uns SOUS les autres, elle ne les superpose jamais —
        // un enfant `fillMaxSize()` en dernière position se voyait donc
        // placé sous UnifiedControlPanel/StatusLineBar (toujours visibles
        // pendant 4s, la ligne de statut apparaissant au-dessus du panneau)
        // plutôt que par-dessus tout l'écran. `Dialog` (comme
        // ModalBottomSheet en interne) rend dans une fenêtre séparée,
        // superposée par construction, indépendamment de sa position dans
        // cette Column.
        ReadingThemeScope(state.resolvedTheme) {
        if (state.isBookmarkListVisible) {
            Dialog(
                onDismissRequest = { viewModel.onIntent(ReaderIntent.ToggleBookmarkList) },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
            ) {
                BookmarkPanel(
                    bookmarks = state.bookmarks,
                    annotations = state.annotations,
                    onBookmarkClick = { bookmark -> viewModel.onIntent(ReaderIntent.OpenInDetour(bookmark.locator)) },
                    onAnnotationClick = { annotation -> viewModel.onIntent(ReaderIntent.OpenInDetour(annotation.startLocator)) },
                    onClose = { viewModel.onIntent(ReaderIntent.ToggleBookmarkList) },
                    onDeleteAnnotation = { annotation -> viewModel.onIntent(ReaderIntent.DeleteAnnotation(annotation.id)) },
                    onEditAnnotationNote = { annotation -> chrome.editingAnnotation = annotation },
                    onCopyPassage = { id -> viewModel.onIntent(ReaderIntent.CopyAnnotationPassage(id)) },
                    onSharePassage = { id -> viewModel.onIntent(ReaderIntent.ShareAnnotationPassage(id)) },
                    onDeleteBookmark = { bookmark -> viewModel.onIntent(ReaderIntent.DeleteBookmark(bookmark.id)) },
                    onEditBookmarkNote = { bookmark -> chrome.editingBookmark = bookmark },
                    onExportAnnotations = { format, share -> viewModel.onIntent(ReaderIntent.ExportAnnotations(format, share)) },
                )
            }
        }
        }

        // L'annotation suivie dans l'état : la carte reflète aussitôt couleur, type et note.
        val currentTappedAnnotation = chrome.tappedAnnotation?.let { tapped -> state.annotations.firstOrNull { it.id == tapped.id } }
        val currentTappedBounds = chrome.tappedAnnotationBounds
        if (currentTappedAnnotation != null && currentTappedBounds != null) {
            ReadingThemeScope(state.resolvedTheme) {
                AnnotationTapPopup(
                    annotation = currentTappedAnnotation,
                    boundsInWindow = currentTappedBounds,
                    onEditNote = {
                        chrome.editingAnnotation = currentTappedAnnotation
                        chrome.dismissAnnotationMenu()
                    },
                    onSelectStyle = { color, kind ->
                        viewModel.onIntent(ReaderIntent.UpdateAnnotationStyle(currentTappedAnnotation.id, color, kind))
                    },
                    onReadAloud = if (state.supportsTts) {
                        {
                            viewModel.onIntent(ReaderIntent.ReadAloudFrom(currentTappedAnnotation.startLocator))
                            chrome.dismissAnnotationMenu()
                        }
                    } else {
                        null
                    },
                    onCopy = {
                        viewModel.onIntent(ReaderIntent.CopyAnnotationPassage(currentTappedAnnotation.id))
                        chrome.dismissAnnotationMenu()
                    },
                    onShare = {
                        viewModel.onIntent(ReaderIntent.ShareAnnotationPassage(currentTappedAnnotation.id))
                        chrome.dismissAnnotationMenu()
                    },
                    onDelete = {
                        viewModel.onIntent(ReaderIntent.DeleteAnnotation(currentTappedAnnotation.id, offerUndo = true))
                        chrome.dismissAnnotationMenu()
                    },
                    onDismiss = { chrome.dismissAnnotationMenu() },
                )
            }
        }

        // Ouvre la saisie dès que le surlignage créé pour la note paraît dans l'état.
        LaunchedEffect(chrome.annotationAwaitingNote, state.annotations) {
            val id = chrome.annotationAwaitingNote ?: return@LaunchedEffect
            val created = state.annotations.firstOrNull { it.id == id } ?: return@LaunchedEffect
            chrome.annotationAwaitingNote = null
            chrome.editingAnnotationIsNew = true
            chrome.editingAnnotation = created
        }

        ReadingThemeScope(state.resolvedTheme) {
        chrome.editingAnnotation?.let { editing ->
            val isNew = chrome.editingAnnotationIsNew
            val close = {
                chrome.editingAnnotation = null
                chrome.editingAnnotationIsNew = false
            }
            EditNoteDialog(
                title = stringResource(if (editing.content.isNullOrBlank()) R.string.notes_add_note else R.string.notes_edit_note),
                initialNote = editing.content.orEmpty(),
                onSave = { note ->
                    val content = note.trim().ifBlank { null }
                    // Une note vide sur le surlignage créé pour elle : on y renonce.
                    if (isNew && content == null) {
                        viewModel.onIntent(ReaderIntent.DeleteAnnotation(editing.id))
                    } else {
                        viewModel.onIntent(ReaderIntent.UpdateAnnotationNote(editing.id, content))
                    }
                    close()
                },
                onDismiss = {
                    if (isNew) viewModel.onIntent(ReaderIntent.DeleteAnnotation(editing.id))
                    close()
                },
            )
        }
        }

        ReadingThemeScope(state.resolvedTheme) {
        if (chrome.editingBookmark != null) {
            EditNoteDialog(
                title = stringResource(if (chrome.editingBookmark?.note.isNullOrBlank()) R.string.notes_add_note else R.string.notes_edit_note),
                initialNote = chrome.editingBookmark?.note.orEmpty(),
                onSave = { note ->
                    viewModel.onIntent(ReaderIntent.EditBookmarkNote(chrome.editingBookmark!!.id, note))
                    chrome.editingBookmark = null
                },
                onDismiss = { chrome.editingBookmark = null },
            )
        }
        }

        // Lot 21, tâche 5 (corrigé) — saisie de note OPTIONNELLE : n'apparaît
        // que si l'utilisateur a explicitement demandé « Ajouter une note »
        // depuis le Snackbar ci-dessus, jamais imposée au geste de créer un
        // signet. Fermer (« Passer », tap hors champ) laisse le signet
        // sans note ; la note vide est enregistrée comme `null`.
        ReadingThemeScope(state.resolvedTheme) {
        if (chrome.showBookmarkNoteDialog && state.pendingBookmarkNoteId != null) {
            BookmarkNoteDialog(
                onSave = { note ->
                    viewModel.onIntent(ReaderIntent.SaveBookmarkNote(note))
                    chrome.showBookmarkNoteDialog = false
                },
                onDismiss = {
                    viewModel.onIntent(ReaderIntent.DismissBookmarkNotePrompt)
                    chrome.showBookmarkNoteDialog = false
                },
            )
        }
        }

        // Lot Détour — retour à la position engagée, affiché tant que dure le détour, HUD
        // visible ou non : c'est la seule sortie explicite du détour.
        var detourChipHeightPx by remember { mutableIntStateOf(0) }
        val inDetour = state.navigationMode is NavigationMode.Detour
        // En détour ouvert depuis le Lecteur, le Retour système ramène d'abord à la lecture, le
        // suivant quitte le Lecteur. Ouvert depuis l'onglet Notes, il y ramène directement : on n'y
        // lisait pas. La flèche du haut quitte toujours.
        val backReturnsToAnchor = (state.navigationMode as? NavigationMode.Detour)?.openedFromOutside == false
        BackHandler(enabled = backReturnsToAnchor) { viewModel.onIntent(ReaderIntent.ReturnToDetourAnchor) }
        if (inDetour) {
            DetourReturnChip(
                label = state.detourReturnLabel,
                containerColor = ThemeColors.barSurface(state.resolvedTheme),
                contentColor = ThemeColors.barContent(state.resolvedTheme),
                onClick = { viewModel.onIntent(ReaderIntent.ReturnToDetourAnchor) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = with(density) { hudBottomHeightPx.toDp() } + InkToneSpacing.sm)
                    .padding(horizontal = InkToneSpacing.screenHorizontal)
                    .onSizeChanged { detourChipHeightPx = it.height },
            )
        }

        // Couleurs inversées des barres du thème de lecture, pas celles de
        // l'interface : un snackbar violet sur une page sépia (audit UI P2-7).
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    bottom = with(density) {
                        (hudBottomHeightPx + if (inDetour) detourChipHeightPx else 0).toDp()
                    } + if (inDetour) InkToneSpacing.sm else 0.dp,
                ),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = ThemeColors.barContent(state.resolvedTheme),
                contentColor = ThemeColors.barSurface(state.resolvedTheme),
                actionColor = ThemeColors.barSurface(state.resolvedTheme),
                dismissActionContentColor = ThemeColors.barSurface(state.resolvedTheme),
            )
        }

        // Lot 10 (restauré au Lot 20) — proposition proactive de la voix
        // neuronale au premier usage réel du TTS. « Télécharger » ouvre
        // les Réglages (carte Lecture) où le téléchargement réel
        // (voix + modèle CTC si absent) se confirme et se suit —
        // pas de logique de téléchargement dupliquée ici.
        ReadingThemeScope(state.resolvedTheme) {
        state.footnote?.let { note ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { viewModel.onIntent(ReaderIntent.DismissFootnote) },
                title = { Text(stringResource(R.string.reader_footnote_title)) },
                text = { Text(note.text, modifier = Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { viewModel.onIntent(ReaderIntent.DismissFootnote) }) {
                        Text(stringResource(R.string.reader_close))
                    }
                },
                dismissButton = note.source?.let { source ->
                    {
                        androidx.compose.material3.TextButton(onClick = {
                            viewModel.onIntent(ReaderIntent.DismissFootnote)
                            viewModel.onIntent(source)
                        }) {
                            Text(stringResource(R.string.reader_footnote_open))
                        }
                    }
                },
            )
        }
        state.dictionaryLookup?.let { lookup ->
            val externalDictionary = state.dictionaryChoices[state.contentLanguage]?.app
            val install by viewModel.dictionaryInstall.collectAsStateWithLifecycle()
            DictionarySheet(
                lookup = lookup,
                onLookUp = { viewModel.onIntent(ReaderIntent.LookUpWord(it)) },
                onBack = { viewModel.onIntent(ReaderIntent.PreviousDictionaryWord) },
                onDismiss = { viewModel.onIntent(ReaderIntent.CloseDictionary) },
                externalName = remember(externalDictionary) { externalDictionary?.let { textAppLabel(context, it) } },
                onOpenExternal = { externalDictionary?.let { launchDictionary(context, it, lookup.term) } },
                install = install,
                onInstall = { viewModel.onIntent(ReaderIntent.InstallDictionary(it)) },
                onDownload = {
                    viewModel.onIntent(ReaderIntent.CloseDictionary)
                    onOpenDictionaryCatalog()
                },
            )
        }
        state.voiceOffer?.let { offer ->
            NaturalVoiceOfferSheet(
                english = offer.language == ContentLanguage.ENGLISH,
                replacesVoice = offer.replacesVoice,
                downloadMegabytes = offer.downloadMegabytes,
                onInstall = { viewModel.onIntent(ReaderIntent.AnswerVoiceOffer(install = true)) },
                onListenNow = { viewModel.onIntent(ReaderIntent.AnswerVoiceOffer(install = false)) },
                onDismiss = { viewModel.onIntent(ReaderIntent.DismissVoiceOffer) },
            )
        }
        }
    }
    }
}

/**
 * Lot 21, tâche 7 (extrait, correctif) — contexte « titre — auteur —
 * chapitre » joint au texte partagé. Toujours au moins une entrée
 * ([positionLabel], « Page N » sur un PDF, jamais « Chapitre N »), donc
 * jamais vide.
 */
internal fun buildShareContext(
    title: String?,
    author: String?,
    chapterTitle: String?,
    positionLabel: String,
): String = buildList {
    title?.takeIf { it.isNotBlank() }?.let(::add)
    author?.takeIf { it.isNotBlank() }?.let(::add)
    add(chapterTitle?.takeIf { it.isNotBlank() } ?: positionLabel)
}.joinToString(" — ")

@Composable
private fun ErrorState(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    InkToneErrorState(
        message = message,
        onRetry = onRetry,
        secondaryActionLabel = stringResource(R.string.reader_library),
        onSecondaryAction = onBack,
    )
}

/**
 * Lot 22, tâche 11 — dialogue d'édition générique (annotation ou signet),
 * distinct de [BookmarkNoteDialog] : celui-ci ÉDITE une note déjà posée
 * (pré-remplie), quand [BookmarkNoteDialog] PROPOSE d'en ajouter une juste
 * après création (jamais pré-rempli, boutons différents).
 */
@Composable
private fun EditNoteDialog(
    title: String,
    initialNote: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var note by remember { mutableStateOf(initialNote) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                shape = InkToneTextField.shape,
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(note) }) { Text(stringResource(R.string.selection_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
        },
    )
}

/**
 * Lot 21, tâche 5 — saisie de note OPTIONNELLE d'un signet venant d'être
 * créé. Le signet existe déjà (le toggle l'a créé) : ce dialogue ne
 * bloque jamais le geste — fermer (« Passer », tap hors champ) laisse
 * le signet sans note. La note vide est enregistrée comme `null`.
 */
@Composable
private fun BookmarkNoteDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var note by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reader_bookmark_note_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.reader_bookmark_note_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = note,
                    onValueChange = { note = it },
                    modifier = Modifier.fillMaxWidth().padding(top = InkToneSpacing.md),
                    placeholder = { Text(stringResource(R.string.reader_bookmark_note_placeholder)) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(note) }) { Text(stringResource(R.string.selection_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.reader_skip)) }
        },
    )
}


/**
 * Frontière de recomposition pour une valeur VIVANTE (voir
 * `ReaderLiveFields.kt`) : [read] est évalué dans un `derivedStateOf` propre
 * à ce composable, donc seule SA portée se recompose quand la valeur lue
 * change — jamais l'appelant, qui ne la lit pas. [content] reçoit la valeur.
 */
@Composable
private fun <T> WithLiveValue(read: () -> T, content: @Composable (T) -> Unit) {
    val latestRead = rememberUpdatedState(read)
    val value by remember { derivedStateOf { latestRead.value() } }
    content(value)
}

/** Valeurs vivantes de la ligne de statut (page courante, progression). */
private data class StatusLineValues(
    val pageInChapter: Int,
    val pageCountInChapter: Int,
    val showPageCounter: Boolean,
    val sectionTitle: String?,
    val bookPercent: Int?,
    val narrationRemainingMinutes: Long? = null,
)

/**
 * Identité du CONTENU affiché d'un chapitre pour l'ancrage du mode
 * défilement : même chapitre, mêmes blocs, mêmes phrases. Comparaison en
 * O(1), là où l'égalité de [Chapter] (data class) comparerait tous ses blocs
 * à chaque image de défilement.
 */
private data class ChapterAnchorKey(val href: String, val blockCount: Int, val sentenceCount: Int) {
    companion object {
        fun of(chapter: Chapter?): ChapterAnchorKey? = chapter?.let {
            ChapterAnchorKey(
                href = it.href,
                blockCount = (it.content as? ChapterContent.Rich)?.blocks?.size ?: 0,
                sentenceCount = it.sentences.size,
            )
        }
    }
}

/**
 * Paragraphe en tête de lecture en mode défilement : le premier qui s'étend
 * sous le début de la zone de texte. Un paragraphe logé dans la marge haute
 * (`contentPadding`) compte comme visible pour Compose ; le retenir ferait
 * reculer la reprise d'un paragraphe à chaque ouverture (K3).
 */
internal fun firstReadBlockIndex(visibleItems: List<LazyListItemInfo>, chapterIndex: Int): Int? =
    visibleItems.firstOrNull { it.offset + it.size > 0 }
        // Liste pas encore recomposée sur ce chapitre : sa position n'est pas celle du lecteur.
        ?.takeIf { chapterOfScrollBlockKey(it.key) == chapterIndex }
        ?.index

/** Chapitre dont la liste du mode défilement montre les paragraphes, d'après leurs clés. */
private fun LazyListLayoutInfo.shownChapter(): Int? =
    visibleItemsInfo.firstOrNull()?.key?.let(::chapterOfScrollBlockKey)

/**
 * Hauteur de la réglette dans la zone de lecture (audit UX A17). En défilement,
 * la ligne prononcée est repérée dans son paragraphe : on y ajoute la position
 * du paragraphe dans la liste, `null` s'il n'est pas à l'écran. En mode paginé,
 * elle l'est dans la page, décalée de la marge.
 */
private fun readingRulerY(
    lineYInParagraph: Dp,
    readingMode: ReadingMode,
    activeBlockIndex: Int?,
    scrollLayout: LazyListLayoutInfo,
    margin: Dp,
    density: Density,
): Dp? = when (readingMode) {
    ReadingMode.PAGED -> margin + lineYInParagraph
    ReadingMode.SCROLL -> {
        val item = scrollLayout.visibleItemsInfo.firstOrNull { it.index == activeBlockIndex }
        item?.let { with(density) { (it.offset - scrollLayout.viewportStartOffset).toDp() } + lineYInParagraph }
    }
}

/**
 * Style du texte en défilement, EPUB comme PDF en mode Texte : un réglage de
 * lecture s'applique de la même façon partout.
 */
internal fun scrollTextStyle(
    state: ReaderUiState,
    lineHeightSp: Int,
    effectiveFontFamily: androidx.compose.ui.text.font.FontFamily?,
): TextStyle = TextStyle(
    fontSize = state.effectiveSettings.fontSize.sp,
    // Bug réel signalé à la vérification device : le
    // réglage d'interligne n'avait AUCUN effet en mode
    // défilement. `lineHeightSp` n'alimentait que la mesure
    // de pagination (mode paginé) ; le style de rendu du
    // défilement ne le posait nulle part, et le commentaire
    // de sa déclaration affirmait pourtant le contraire —
    // resté vrai à l'époque de `ParagraphText`, faux depuis
    // la migration vers LazyColumn/BookBlockItem.
    lineHeight = lineHeightSp.sp,
    color = ThemeColors.text(state.resolvedTheme),
    fontFamily = effectiveFontFamily,
    fontWeight = readerFontWeightFor(state.fontWeightStep), // texte du livre
    letterSpacing = if (state.letterSpacingEm > 0f) state.letterSpacingEm.em else TextUnit.Unspecified,
    // P4 — mêmes règles qu'en mode paginé (où elles
    // viennent de `pagination.baseTextStyle`) : un réglage
    // de lecture ne doit jamais dépendre du mode choisi.
    textAlign = if (state.isTextJustified) TextAlign.Justify else TextAlign.Unspecified,
    hyphens = if (state.isTextJustified) Hyphens.Auto else Hyphens.None,
    lineBreak = if (state.isTextJustified) LineBreak.Paragraph else LineBreak.Unspecified,
    // Lot 21 (correctif) — même locale que le style de
    // MESURE (`pagination.baseTextStyle`), y compris la
    // condition `justified` : une divergence ferait
    // césurer le rendu différemment de la mesure, donc
    // déborder les pages calculées. Voir le commentaire
    // de `ChapterPaginationState.kt` pour le choix de
    // ne pas l'appliquer hors justification.
    localeList = if (state.isTextJustified) LocaleList(state.contentLanguage.code) else null,
)

/**
 * Clé d'un bloc dans la liste du mode défilement, préfixée du chapitre (lue par
 * l'avance au volume). Un bloc de texte a sa plage ; une image ou un séparateur
 * prend sa place dans le chapitre, car la même image peut y figurer deux fois.
 */
internal fun scrollBlockKey(chapterIndex: Int, index: Int, block: com.inktone.domain.model.BookBlock): String {
    val range = block.globalOffsetRange
    return if (range != null) "$chapterIndex-${range.first}" else "$chapterIndex-b$index"
}

/** Chapitre d'une clé de [scrollBlockKey] ; null pour une clé d'une autre forme. */
internal fun chapterOfScrollBlockKey(key: Any): Int? = (key as? String)?.substringBefore('-', "")?.toIntOrNull()

/** Attente maximale de la liste, puis de la ligne visée, avant d'y caler la position. */
private const val LINE_ALIGN_WAIT_MS = 1_000L

/**
 * Colonnes d'une page EPUB : deux en mode Pages quand l'écran est en paysage et que chacune garde
 * une ligne lisible, comme une double page de livre ; une sinon. Le défilement n'en a qu'une.
 */
internal fun spreadColumnsFor(readingMode: ReadingMode, widthPx: Int, heightPx: Int, density: Density): Int {
    if (readingMode != ReadingMode.PAGED || widthPx <= heightPx) return 1
    return if (with(density) { (widthPx / 2).toDp() } >= MIN_SPREAD_COLUMN_WIDTH) 2 else 1
}

/** Largeur d'une demi-page en dessous de laquelle la double page ne s'ouvre pas. */
private val MIN_SPREAD_COLUMN_WIDTH = 300.dp

/** Dossier du cache où les polices des livres sont extraites, une fois par fichier. */
private const val BOOK_FONTS_DIRECTORY = "book-fonts"
