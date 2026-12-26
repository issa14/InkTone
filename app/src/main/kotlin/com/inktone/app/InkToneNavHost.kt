package com.inktone.app

import com.inktone.feature.library.AnnotationsExportSheetHost
import com.inktone.feature.library.LocalAnnotationsExport
import com.inktone.feature.library.LocalCoverChoice
import com.inktone.feature.library.rememberAnnotationsExport
import com.inktone.feature.library.rememberCoverChoice
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.inkToneTopAppBarColors
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.LocalBottomBarInset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.inktone.core.designsystem.Motion
import com.inktone.core.designsystem.ReservedInsets
import com.inktone.core.designsystem.SystemBarIconsEffect
import com.inktone.core.designsystem.reducedMotionDuration
import com.inktone.core.ui.AboutScreen
import com.inktone.core.ui.resolve
import com.inktone.feature.importer.ImportViewModel
import com.inktone.feature.library.GenresScreen
import com.inktone.feature.library.TagsScreen
import com.inktone.feature.library.LibraryDetailCategory
import com.inktone.feature.library.LibraryDetailScreen
import com.inktone.feature.library.SeriesScreen
import com.inktone.feature.library.FreeNoteEditorScreen
import com.inktone.feature.library.LibraryItemsScreen
import com.inktone.feature.library.LibraryScreen
import com.inktone.feature.library.PublicationInfoScreen
import com.inktone.feature.library.ReadingHomeScreen
import com.inktone.feature.onboarding.OnboardingScreen
import com.inktone.feature.player.system.ShortcutLaunchEffect
import com.inktone.feature.player.MiniPlayerBar
import com.inktone.feature.opds.CatalogDashboardScreen
import com.inktone.feature.opds.WebCatalogScreen
import com.inktone.feature.reader.ReaderIntent
import com.inktone.feature.reader.ReaderScreen
import com.inktone.feature.reader.ReaderViewModel
import com.inktone.feature.search.SearchScreen
import com.inktone.feature.settings.AboutViewModel
import com.inktone.feature.settings.DictionariesScreen
import com.inktone.feature.settings.DictionaryCatalogScreen
import com.inktone.feature.settings.VocabularyScreen
import com.inktone.feature.settings.PronunciationRulesScreen
import com.inktone.feature.settings.SettingsScreen
import com.inktone.feature.settings.PlusScreen
import com.inktone.feature.settings.ThemeGalleryScreen
import com.inktone.feature.settings.ThemeStudioScreen
import com.inktone.feature.statistics.BookStatisticsScreen
import com.inktone.feature.statistics.StatisticsScreen
import com.inktone.feature.statistics.ReadingJournalScreen
import com.inktone.feature.sync.SyncConfigurationScreen
import com.inktone.feature.sync.SyncConflictBottomSheet

/**
 * Tâche 9bis.2 — `NavHost` réel, remplace `AppScreen` (état à 3 cas,
 * Phase 7).
 *
 * Lot 10 — [startDestination] devient un paramètre (`OnboardingRoute` au
 * premier lancement, `ReadingRoute` ensuite, arbitré par l'appelant sur
 * `UserPreferences.hasSeenOnboarding` — voir `MainActivity`) plutôt qu'un
 * `LibraryRoute` figé. Aucun `BackHandler` n'intercepte le retour système
 * depuis la carte 1 de l'onboarding : avec un seul back stack entry, le
 * retour système ferme l'app normalement plutôt que de laisser un écran
 * vide — comportement par défaut de Navigation Compose, pas un cas
 * particulier à coder.
 *
 * Retour prédictif Android : activé au niveau manifeste
 * (`android:enableOnBackInvokedCallback="true"`) — Navigation Compose
 * 2.8 anime déjà la transition de pop de back stack sur ce flag, aucun
 * `PredictiveBackHandler` par écran n'est nécessaire ici puisqu'aucun
 * écran ne consomme le geste retour lui-même (pas de swipe interne à
 * distinguer du retour système, contrairement à un pager ou un drawer).
 */
@Composable
fun InkToneNavHost(
    navController: NavHostController = rememberNavController(),
    startDestination: Any = ReadingRoute,
    onStartContentReady: () -> Unit = {},
    /** Livres reçus par « Ouvrir avec », à ouvrir dans le Lecteur au-dessus de l'onglet Livres. */
    booksToOpen: Flow<String> = emptyFlow(),
    /** Raccourcis de l'icône : le Lecteur ou l'onglet Lecture, toujours au-dessus de celui-ci. */
    shortcutLaunches: Flow<ShortcutLaunchEffect> = emptyFlow(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentTab = currentDestination?.topLevelDestination()
    // Demande d'import (onboarding, écran Lecture vide), consommée par la
    // Bibliothèque à son arrivée : tenue ici, le demandeur quittant la
    // composition en naviguant.
    var openImportPickerOnLibrary by remember { mutableStateOf(false) }
    // « Choisir un livre » de l'écran Lecture : non lus ou tous, même principe.
    var showUnreadOnLibrary by remember { mutableStateOf<Boolean?>(null) }

    /**
     * Ouvre un onglet : `popUpTo<ReadingRoute>` avec `saveState`/`restoreState`
     * donne à chaque onglet sa propre pile, retrouvée telle quelle (défilement,
     * filtre, écran de détail), et le retour système ramène à l'onglet de
     * départ avant de fermer l'app (décision D5).
     *
     * L'ancre est `ReadingRoute` explicitement, pas
     * `graph.findStartDestination()` : au premier lancement la destination
     * de départ du graphe est `OnboardingRoute`, qui n'est plus dans le
     * back stack une fois l'onboarding terminé — `popUpTo` ne trouverait
     * rien à dépiler et la pile grossirait à chaque changement d'onglet.
     */
    fun navigateToTab(tab: TopLevelDestination) {
        navController.navigate(tab.route) {
            popUpTo<ReadingRoute> { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val openSettings: () -> Unit = { navController.navigate(SettingsRoute) }

    // Pendant l'accueil, le livre est importé mais pas ouvert : l'accueil reste à terminer.
    LaunchedEffect(booksToOpen) {
        booksToOpen.collect { publicationId ->
            if (navController.currentDestination?.hasRoute<OnboardingRoute>() == true) return@collect
            navigateToTab(TopLevelDestination.LIBRARY)
            navController.navigate(ReaderRoute(publicationId))
        }
    }

    LaunchedEffect(shortcutLaunches) {
        shortcutLaunches.collect { effect ->
            if (navController.currentDestination?.hasRoute<OnboardingRoute>() == true) return@collect
            navigateToTab(TopLevelDestination.READING)
            navController.popBackStack<ReadingRoute>(inclusive = false)
            if (effect is ShortcutLaunchEffect.OpenReader) navController.navigate(ReaderRoute(effect.publicationId))
        }
    }

    /** Ouvre un écran de l'onglet Plus au-dessus de celui-ci (D8) : retour vers Plus, puis Lecture. */
    fun openInMoreTab(route: Any) {
        navigateToTab(TopLevelDestination.MORE)
        navController.navigate(route) { launchSingleTop = true }
    }

    // Contraste des icônes système, décidé en un seul point : en edge-to-edge,
    // les barres du haut, toutes sur `surface`, peignent derrière la barre de
    // statut. Le Lecteur pose son propre effet par-dessus : réappliqué à
    // chaque destination, sinon l'appel à couleur inchangée serait sauté et
    // le contraste du thème de lecture resterait au retour du Lecteur.
    key(currentDestination) {
        SystemBarIconsEffect(MaterialTheme.colorScheme.surface)
    }
    // Transition d'écran UNIQUE, déclarée ici une fois pour toutes les
    // destinations — plus de surcharge par route.
    //
    // Sans elle, Navigation applique son fondu croisé par défaut de 700 ms :
    // les deux écrans y sont translucides en même temps, et c'est le fond de
    // FENÊTRE qui transparaît entre eux. En quittant le Lecteur, ce fond
    // portait encore la couleur du thème de lecture — la Bibliothèque
    // apparaissait teintée puis s'éclaircissait lentement (« ralentissement
    // en couleur »).
    //
    // Ici, un seul écran est animé à la fois et l'autre reste opaque dessous :
    // - aller : le nouvel écran apparaît en fondu PAR-DESSUS l'ancien, gardé
    //   opaque jusqu'à la fin (`screenHoldSpec` : aucune variation d'alpha
    //   avant le terme du fondu d'entrée — `ExitTransition
    //   .KeepUntilTransitionsFinished` est interne à compose-animation 1.8) ;
    // - retour : fondu enchaîné, les deux écrans animés. Filmé sur appareil,
    //   l'écran d'arrivée d'un retour est dessiné PAR-DESSUS celui qui part :
    //   affiché d'emblée, il masquait tout le fondu de sortie (coupe nette en
    //   quittant le Lecteur). Le fondu enchaîné tient quel que soit l'ordre.
    // Le fond de fenêtre ne transparaît qu'un instant, au milieu d'un retour.
    // `reducedMotionDuration` respecte l'échelle d'animation système.
    val screenDurationMs = reducedMotionDuration(Motion.DURATION_STANDARD_MS)
    val screenEnterSpec = tween<Float>(screenDurationMs, easing = Motion.EnterEasing)
    val screenExitSpec = tween<Float>(screenDurationMs, easing = Motion.StandardEasing)
    val screenSlideEnterSpec = tween<androidx.compose.ui.unit.IntOffset>(screenDurationMs, easing = Motion.EnterEasing)
    val screenSlideExitSpec = tween<androidx.compose.ui.unit.IntOffset>(screenDurationMs, easing = Motion.StandardEasing)
    val screenHoldSpec = tween<Float>(durationMillis = 0, delayMillis = screenDurationMs)
    // Passage d'un onglet à un autre : même fondu, avec un léger zoom d'entrée qui le
    // distingue de l'ouverture d'un écran dans l'onglet. Rien d'autre ne change : l'ancien
    // écran reste opaque dessous, le fond de fenêtre n'apparaît toujours pas.
    val tabEnter = fadeIn(animationSpec = screenEnterSpec) +
        scaleIn(animationSpec = screenEnterSpec, initialScale = TAB_ENTER_INITIAL_SCALE)
    val detailEnter = fadeIn(animationSpec = screenEnterSpec) +
        slideInHorizontally(animationSpec = screenSlideEnterSpec) { it / 16 }
    val detailPopExit = fadeOut(animationSpec = screenExitSpec) +
        slideOutHorizontally(animationSpec = screenSlideExitSpec) { it / 16 }
    // Barre d'onglets présente : elle flotte en pilule au-dessus du contenu, qui défile dessous
    // jusqu'au bord de l'écran. Elle prend l'encart de navigation système, consommé ici pour
    // que les `Scaffold` des écrans ne le réservent pas une seconde fois ; les écrans laissent
    // à la place, à la fin de leur contenu, la hauteur de ce qui flotte (LocalBottomBarInset).
    //
    // Sans barre d'onglets, le mini-lecteur garde sa bande sous le contenu (P2) : flottant, il
    // masquerait les actions ancrées en bas d'écrans qui ne le prévoient pas.
    val bottomInsetOwnedByTabBar = if (currentTab != null) {
        Modifier.consumeWindowInsets(WindowInsets.navigationBars)
    } else {
        Modifier
    }
    val density = LocalDensity.current
    var bottomOverlayHeight by remember { mutableStateOf(0.dp) }
    val reservedBottom = if (currentTab == null) bottomOverlayHeight else 0.dp
    // Au retour du Lecteur, l'onglet devient la destination courante dès l'appui : sans cela,
    // la barre d'onglets se posait sur la page du livre encore affichée. Elle reste en place
    // (rien ne bouge dessous) mais transparente tant que le Lecteur est à l'écran.
    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
    val readerOnScreen = visibleEntries.any { it.destination.hasRoute<ReaderRoute>() }
    val tabBarAlpha by animateFloatAsState(
        targetValue = if (readerOnScreen) 0f else 1f,
        animationSpec = if (readerOnScreen) snap() else tween(screenDurationMs, easing = Motion.EnterEasing),
        label = "tabBarAlpha",
    )
    // Au-dessus des écrans : la feuille d'actions d'un livre se ferme avant que l'export soit prêt.
    val annotationsExport = rememberAnnotationsExport()
    val coverChoice = rememberCoverChoice()
    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalBottomBarInset provides if (currentTab != null) bottomOverlayHeight else 0.dp,
            LocalAnnotationsExport provides annotationsExport,
            LocalCoverChoice provides coverChoice,
        ) {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = reservedBottom)
                // Le mini-lecteur porte déjà l'encart système, et le clavier le recouvre.
                .consumeWindowInsets(PaddingValues(bottom = reservedBottom))
                .then(bottomInsetOwnedByTabBar),
            enterTransition = {
                val from = initialState.destination.topLevelDestination()
                val to = targetState.destination.topLevelDestination()
                if (from != null && to != null && from != to) tabEnter else detailEnter
            },
            exitTransition = { fadeOut(animationSpec = screenHoldSpec) },
            popEnterTransition = { fadeIn(animationSpec = screenEnterSpec) },
            popExitTransition = { detailPopExit },
        ) {
        composable<OnboardingRoute> {
            OnboardingScreen(
                onDone = { importFirstBook ->
                    // Retire l'onboarding du back stack : un retour système
                    // depuis l'onglet de départ ne doit jamais y ramener
                    // (indicateur déjà posé, piège explicite du plan).
                    navController.navigate(ReadingRoute) {
                        popUpTo(OnboardingRoute) { inclusive = true }
                    }
                    // Le sélecteur d'import vit sur la Bibliothèque, ouverte
                    // au-dessus de l'onglet de départ pour garder l'ancre (D5).
                    if (importFirstBook) {
                        openImportPickerOnLibrary = true
                        navigateToTab(TopLevelDestination.LIBRARY)
                    }
                },
            )
        }
        composable<LibraryRoute> {
            val importViewModel: ImportViewModel = hiltViewModel()
            val importLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenMultipleDocuments(),
            ) { uris ->
                if (uris.isNotEmpty()) {
                    importViewModel.enqueueImport(uris.map { it.toString() })
                }
            }
            // « Importer un livre » de l'onboarding : le sélecteur s'ouvre à
            // l'arrivée, avec le lanceur de cet écran (audit UI P1-15).
            LaunchedEffect(openImportPickerOnLibrary) {
                if (openImportPickerOnLibrary) {
                    openImportPickerOnLibrary = false
                    importLauncher.launch(IMPORT_MIME_TYPES)
                }
            }
            LibraryScreen(
                onNavigateToReader = { publicationId, autoStartTts ->
                    navController.navigate(ReaderRoute(publicationId, autoStartTts = autoStartTts))
                },
                onNavigateToSeries = { navController.navigate(SeriesRoute) { launchSingleTop = true } },
                onNavigateToGenres = { navController.navigate(GenresRoute) { launchSingleTop = true } },
                onNavigateToTags = { navController.navigate(TagsRoute) { launchSingleTop = true } },
                onImportClick = { importLauncher.launch(IMPORT_MIME_TYPES) },
                onFindFreeBooks = { openInMoreTab(OpdsRoute(openFreeBooks = true)) },
                // Lot 19 — « Synchroniser avec le cloud » non configuré
                // bascule vers l'écran de configuration de la sync.
                onOpenSync = { openInMoreTab(SyncRoute) },
                onOpenTextSearch = { navController.navigate(SearchRoute()) },
                showUnreadRequest = showUnreadOnLibrary,
                onShowUnreadHandled = { showUnreadOnLibrary = null },
                onEditMetadata = { publicationId -> navController.navigate(PublicationInfoRoute(publicationId)) },
            )
        }
        composable<ReadingRoute> {
            ReadingHomeScreen(
                onContentReady = onStartContentReady,
                onNavigateToReader = { publicationId -> navController.navigate(ReaderRoute(publicationId)) },
                onOpenStatistics = { openInMoreTab(StatisticsRoute) },
                onChooseBook = { showUnread ->
                    showUnreadOnLibrary = showUnread
                    navigateToTab(TopLevelDestination.LIBRARY)
                    // L'onglet retrouve sa pile : une fiche de série ou de genre y masquerait la liste.
                    navController.popBackStack<LibraryRoute>(inclusive = false)
                },
                // Le sélecteur s'ouvre avec le lanceur de la Bibliothèque, à son arrivée.
                onImportClick = {
                    openImportPickerOnLibrary = true
                    navigateToTab(TopLevelDestination.LIBRARY)
                },
                onFindFreeBooks = { openInMoreTab(OpdsRoute(openFreeBooks = true)) },
            )
            // Lot 11, tâche 11.10 — présenté à la prochaine ouverture de
            // l'app (onglet de départ = première destination réelle après
            // l'onboarding) : un conflit détecté en arrière-plan ne se
            // résout jamais tout seul.
            SyncConflictBottomSheet()
        }
        composable<ReaderRoute> { entry ->
            val route = entry.toRoute<ReaderRoute>()
            val readerViewModel: ReaderViewModel = hiltViewModel()
            LaunchedEffect(route) {
                readerViewModel.onIntent(
                    ReaderIntent.OpenPublication(
                        publicationId = route.publicationId,
                        targetResourceHref = route.targetResourceHref,
                        targetChapterIndex = route.targetChapterIndex,
                        targetCharOffset = route.targetCharOffset,
                        targetParagraphIndex = route.targetParagraphIndex,
                        targetPageOffsetY = route.targetPageOffsetY,
                        targetTextBefore = route.targetTextBefore,
                        targetTextAfter = route.targetTextAfter,
                        flashOnArrival = route.flashOnArrival,
                        autoStartTts = route.autoStartTts,
                        asDetour = route.asDetour,
                    ),
                )
            }
            // Résultat choisi dans une recherche limitée à ce livre : déposé
            // ici par la recherche, qui se referme (audit UX A3).
            val searchTarget by entry.savedStateHandle
                .getStateFlow<String?>(SEARCH_TARGET_KEY, null)
                .collectAsStateWithLifecycle()
            LaunchedEffect(searchTarget) {
                val target = searchTarget?.split('|', limit = 3) ?: return@LaunchedEffect
                entry.savedStateHandle[SEARCH_TARGET_KEY] = null
                readerViewModel.onIntent(
                    ReaderIntent.GoToSearchResult(
                        resourceHref = target[2],
                        chapterIndex = target[0].toInt(),
                        charOffset = target[1].toInt(),
                    ),
                )
            }
            ReaderScreen(
                viewModel = readerViewModel,
                onSearchClick = { navController.navigate(SearchRoute(publicationId = route.publicationId)) },
                onSearchText = { query -> navController.navigate(SearchRoute(publicationId = route.publicationId, query = query)) },
                onBack = { navController.leaveReader() },
                onOpenPronunciationRules = { navController.navigate(PronunciationRulesRoute) },
                onOpenDictionaryCatalog = { navController.navigate(DictionaryCatalogRoute) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
                // Cible de la transition de CET écran : `Visible` dès sa
                // première frame, `PostExit` dès le DÉBUT d'une transition
                // sortante — alors que ce composable reste affiché jusqu'à sa
                // fin (voir KDoc de `ReaderScreen`). Pas `backStackEntry`
                // (`currentBackStackEntryAsState`) : collecté depuis un Flow,
                // il ne change qu'une frame plus tard et désignait encore la
                // Bibliothèque à la première composition du Lecteur.
                isForeground = transition.targetState == EnterExitState.Visible,
            )
        }
        composable<SearchRoute> { entry ->
            val route = entry.toRoute<SearchRoute>()
            BackScaffold(
                title = stringResource(if (route.publicationId != null) R.string.search_title_this_book else R.string.search_title_books),
                onBack = navController::popBackStack,
            ) {
                SearchScreen(
                    onNavigateToReader = { publicationId, resourceHref, chapterIndex, charOffset ->
                        val reader = navController.previousBackStackEntry
                        if (route.publicationId == publicationId && reader != null) {
                            // Recherche lancée depuis ce livre : on revient à
                            // son Lecteur au lieu d'en empiler un second.
                            reader.savedStateHandle[SEARCH_TARGET_KEY] = "$chapterIndex|$charOffset|$resourceHref"
                            navController.popBackStack()
                            return@SearchScreen
                        }
                        navController.navigate(
                            ReaderRoute(
                                publicationId = publicationId,
                                targetResourceHref = resourceHref,
                                targetChapterIndex = chapterIndex,
                                targetCharOffset = charOffset,
                            ),
                        )
                    },
                )
            }
        }
        composable<SettingsRoute> { backStackEntry ->
            // SettingsScreen porte son propre Scaffold et sa barre : pas de
            // BackScaffold générique ici.
            //
            // Lot 6, Palier B — carte Données : BackupManager vit dans :data,
            // invisible depuis feature/settings (Blueprint §12.4). Ce
            // ViewModel et les deux lanceurs SAF (CreateDocument/OpenDocument,
            // même patron que l'import de la Bibliothèque) restent donc ici, dans app.
            val backupViewModel: BackupViewModel = hiltViewModel()
            val dataOperationResult by backupViewModel.lastResult.collectAsStateWithLifecycle()
            // Lot 11, tâche 11.1 — le fichier est désormais chiffré E2EE.
            // Export : le mot de passe est demandé AVANT le choix de
            // l'emplacement. Le sélecteur `CreateDocument` crée le fichier
            // dès sa validation ; demandé après, un mot de passe annulé
            // laissait un fichier de sauvegarde vide de 0 octet à
            // l'emplacement choisi. Import : après le choix du fichier, rien
            // n'est créé. Reste ici (tâche 11.6) : la carte
            // « Fichier local » de l'écran Configuration Sync pointe vers
            // cet écran plutôt que de dupliquer le mot de passe/l'export
            // /import une seconde fois — un seul chemin, pas deux qui
            // divergeraient.
            var isExportPasswordDialogVisible by remember { mutableStateOf(false) }
            // Jamais persisté (pas de rememberSaveable) : un mot de passe ne
            // doit pas finir dans l'état sauvegardé de l'activité.
            var pendingExportPassword by remember { mutableStateOf<String?>(null) }
            var pendingImportUri by remember { mutableStateOf<android.net.Uri?>(null) }
            val exportLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/octet-stream"),
            ) { uri ->
                val password = pendingExportPassword
                pendingExportPassword = null
                if (uri != null && password != null) backupViewModel.exportTo(uri.toString(), password)
            }
            val importBackupLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument(),
            ) { uri -> pendingImportUri = uri }

            SettingsScreen(
                onBack = navController::popBackStack,
                dataOperationResult = dataOperationResult,
                onDismissDataOperationResult = backupViewModel::dismissResult,
                onExportData = { isExportPasswordDialogVisible = true },
                onImportData = {
                    importBackupLauncher.launch(arrayOf("application/octet-stream", "application/json", "*/*"))
                },
                onOpenPronunciationRules = { navController.navigate(PronunciationRulesRoute) },
                onOpenThemes = { navController.navigate(ThemeGalleryRoute) },
                onOpenDictionaries = { navController.navigate(DictionariesRoute) },
            )

            if (isExportPasswordDialogVisible) {
                BackupPasswordDialog(
                    title = stringResource(R.string.backup_export_password_title),
                    confirmLabel = stringResource(R.string.backup_export_choose_location),
                    showLossWarning = true,
                    onConfirm = { password ->
                        isExportPasswordDialogVisible = false
                        pendingExportPassword = password
                        exportLauncher.launch("inktone-backup-${java.time.LocalDate.now()}.rfbackup")
                    },
                    onDismiss = { isExportPasswordDialogVisible = false },
                )
            }
            pendingImportUri?.let { uri ->
                BackupPasswordDialog(
                    title = stringResource(R.string.backup_import_password_title),
                    confirmLabel = stringResource(R.string.backup_import),
                    showLossWarning = false,
                    onConfirm = { password ->
                        backupViewModel.importFrom(uri.toString(), password.ifBlank { null })
                        pendingImportUri = null
                    },
                    onDismiss = { pendingImportUri = null },
                )
            }
        }
        composable<OpdsRoute> { entry ->
            CatalogDashboardScreen(
                openFreeBooks = entry.toRoute<OpdsRoute>().openFreeBooks,
                onBack = navController::popBackStack,
                onOpenPublication = { publicationId -> navController.navigate(ReaderRoute(publicationId)) },
                onOpenWebCatalog = { catalogId -> navController.navigate(WebCatalogRoute(catalogId)) },
            )
        }
        composable<WebCatalogRoute> {
            WebCatalogScreen(
                onBack = navController::popBackStack,
                onOpenPublication = { publicationId -> navController.navigate(ReaderRoute(publicationId)) },
            )
        }
        composable<SyncRoute> {
            // Lot 11, tâche 11.6 — même pont que BackupViewModel : le
            // flux OAuth (Intent/ActivityResult) et l'écriture du compte
            // persisté sont hors de portée de feature/sync (jamais de
            // réseau/identifiants dans un module feature), donc pilotés
            // ici via SyncAuthViewModel (app -> infrastructure/sync + data).
            val syncAuthViewModel: SyncAuthViewModel = hiltViewModel()
            val isAuthenticating by syncAuthViewModel.isAuthenticating.collectAsStateWithLifecycle()
            val authError by syncAuthViewModel.authError.collectAsStateWithLifecycle()
            val isWebDavConnecting by syncAuthViewModel.isWebDavConnecting.collectAsStateWithLifecycle()
            val webDavError by syncAuthViewModel.webDavError.collectAsStateWithLifecycle()
            val authLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult(),
            ) { result -> syncAuthViewModel.onAuthorizationResult(result.data) }

            SyncConfigurationScreen(
                onBack = navController::popBackStack,
                onOpenLocalBackup = { navController.navigate(SettingsRoute) },
                isGoogleAuthenticating = isAuthenticating,
                isGoogleConfigured = syncAuthViewModel.isGoogleConfigured,
                onConnectGoogle = { authLauncher.launch(syncAuthViewModel.buildAuthorizationIntent()) },
                onDisconnectGoogle = syncAuthViewModel::disconnect,
                isWebDavConnecting = isWebDavConnecting,
                onConnectWebDav = syncAuthViewModel::connectWebDav,
                onDisconnectWebDav = syncAuthViewModel::disconnectWebDav,
            )

            authError?.let { message ->
                AlertDialog(
                    onDismissRequest = syncAuthViewModel::dismissError,
                    title = { Text(stringResource(R.string.sync_connection_failed_title)) },
                    text = { Text(message.resolve()) },
                    confirmButton = {
                        TextButton(onClick = syncAuthViewModel::dismissError) { Text(stringResource(DesignR.string.common_ok)) }
                    },
                )
            }
            webDavError?.let { message ->
                AlertDialog(
                    onDismissRequest = syncAuthViewModel::dismissWebDavError,
                    title = { Text(stringResource(R.string.sync_webdav_connection_failed_title)) },
                    text = { Text(message.resolve()) },
                    confirmButton = {
                        TextButton(onClick = syncAuthViewModel::dismissWebDavError) { Text(stringResource(DesignR.string.common_ok)) }
                    },
                )
            }
        }
        composable<PronunciationRulesRoute> {
            BackScaffold(title = stringResource(R.string.pronunciation_title), onBack = navController::popBackStack) {
                PronunciationRulesScreen()
            }
        }
        composable<DictionariesRoute> {
            BackScaffold(title = stringResource(R.string.dictionaries_title), onBack = navController::popBackStack) {
                DictionariesScreen(onOpenCatalog = { navController.navigate(DictionaryCatalogRoute) })
            }
        }
        composable<DictionaryCatalogRoute> {
            BackScaffold(title = stringResource(R.string.dictionary_catalog_title), onBack = navController::popBackStack) {
                DictionaryCatalogScreen()
            }
        }
        composable<VocabularyRoute> {
            BackScaffold(title = stringResource(R.string.vocabulary_title), onBack = navController::popBackStack) {
                VocabularyScreen(
                    onNavigateToReader = { publicationId, resourceHref, chapterIndex, charOffset ->
                        navController.navigate(
                            ReaderRoute(
                                publicationId = publicationId,
                                targetResourceHref = resourceHref,
                                targetChapterIndex = chapterIndex,
                                targetCharOffset = charOffset,
                                flashOnArrival = true,
                                asDetour = true,
                            ),
                        )
                    },
                )
            }
        }
        composable<PlusRoute> {
            PlusScreen(
                onOpenStatistics = { navController.navigate(StatisticsRoute) },
                onOpenJournal = {
                    val today = java.time.LocalDate.now()
                    navController.navigate(ReadingJournalRoute(today.year, today.monthValue))
                },
                onOpenLibrary = { navigateToTab(TopLevelDestination.LIBRARY) },
                onOpenSync = { navController.navigate(SyncRoute) },
                onOpenCatalogs = { navController.navigate(OpdsRoute()) },
                onOpenSettings = openSettings,
                onOpenAbout = { navController.navigate(AboutRoute) },
                onOpenVocabulary = { navController.navigate(VocabularyRoute) },
            )
        }
        composable<StatisticsRoute> {
            StatisticsScreen(
                onNavigateToBookDetail = { bookId ->
                    navController.navigate(BookStatisticsRoute(bookId))
                },
                onOpenJournal = { year, month -> navController.navigate(ReadingJournalRoute(year, month)) },
                onBack = navController::popBackStack,
            )
        }
        composable<ReadingJournalRoute> {
            ReadingJournalScreen(
                onBack = navController::popBackStack,
                onBookClick = { bookId -> navController.navigate(BookStatisticsRoute(bookId)) },
            )
        }
        composable<BookStatisticsRoute> { entry ->
            val route = entry.toRoute<BookStatisticsRoute>()
            BookStatisticsScreen(
                onBack = navController::popBackStack,
                onSelectBook = { bookId -> navController.navigate(BookStatisticsRoute(bookId)) },
            )
        }
        composable<BookmarksRoute> {
            LibraryItemsScreen(
                onNavigateToReader = { publicationId, resourceHref, chapterIndex, charOffset ->
                    navController.navigate(
                        ReaderRoute(
                            publicationId = publicationId,
                            targetResourceHref = resourceHref,
                            targetChapterIndex = chapterIndex,
                            targetCharOffset = charOffset,
                            // Lot 4, tâche 4.7 — flash différé du passage visé.
                            flashOnArrival = true,
                            asDetour = true,
                        ),
                    )
                },
                onOpenFreeNote = { noteId ->
                    navController.navigate(FreeNoteEditorRoute(noteId))
                },
            )
        }
        composable<FreeNoteEditorRoute> {
            FreeNoteEditorScreen(
                onBack = navController::popBackStack,
                onOpenLinkedBook = { publicationId ->
                    navController.navigate(ReaderRoute(publicationId = publicationId))
                },
                onOpenCitation = { target ->
                    navController.navigate(
                        ReaderRoute(
                            publicationId = target.publicationId,
                            targetResourceHref = target.resourceHref,
                            targetChapterIndex = target.chapterIndex,
                            targetCharOffset = target.charOffset,
                            targetParagraphIndex = target.paragraphIndex,
                            targetPageOffsetY = target.pageOffsetY,
                            targetTextBefore = target.textBefore,
                            targetTextAfter = target.textAfter,
                            flashOnArrival = true,
                            asDetour = true,
                        ),
                    )
                },
            )
        }
        composable<AboutRoute> {
            val aboutViewModel: AboutViewModel = hiltViewModel()
            val ttsEngineLabel by aboutViewModel.ttsEngineLabel.collectAsStateWithLifecycle()
            BackScaffold(title = stringResource(R.string.about_title), onBack = navController::popBackStack) {
                AboutScreen(
                    versionName = BuildConfig.VERSION_NAME,
                    ttsEngineLabel = ttsEngineLabel,
                )
            }
        }
        composable<ThemeGalleryRoute> {
            ThemeGalleryScreen(
                onBack = navController::popBackStack,
                onOpenStudio = { themeId -> navController.navigate(ThemeStudioRoute(themeId)) },
            )
        }
        composable<ThemeStudioRoute> { entry ->
            val route = entry.toRoute<ThemeStudioRoute>()
            ThemeStudioScreen(
                themeId = route.themeId,
                onSaved = navController::popBackStack,
                onDeleted = navController::popBackStack,
                onBack = navController::popBackStack,
            )
        }
        composable<GenresRoute> {
            GenresScreen(
                onNavigateToGenre = { genre -> navController.navigate(LibraryDetailRoute("genre", genre)) },
                onBack = navController::popBackStack,
            )
        }
        composable<TagsRoute> {
            TagsScreen(
                onNavigateToTag = { tag -> navController.navigate(LibraryDetailRoute("tag", tag)) },
                onBack = navController::popBackStack,
            )
        }
        composable<SeriesRoute> {
            SeriesScreen(
                onNavigateToSeries = { key -> navController.navigate(LibraryDetailRoute("series", key)) },
                onBack = navController::popBackStack,
            )
        }
        composable<LibraryDetailRoute> { entry ->
            val route = entry.toRoute<LibraryDetailRoute>()
            // Tache 2a.4 : LibraryDetailScreen possede son propre Scaffold
            // (titre a deux niveaux), pas de BackScaffold generique ici,
            // meme raison que SettingsScreen.
            LibraryDetailScreen(
                category = when (route.category) {
                    "series" -> LibraryDetailCategory.SERIES
                    "tag" -> LibraryDetailCategory.TAG
                    else -> LibraryDetailCategory.GENRE
                },
                value = route.value,
                onNavigateToReader = { publicationId -> navController.navigate(ReaderRoute(publicationId)) },
                onBack = navController::popBackStack,
                onEditMetadata = { publicationId -> navController.navigate(PublicationInfoRoute(publicationId)) },
            )
        }
        composable<PublicationInfoRoute> { entry ->
            val route = entry.toRoute<PublicationInfoRoute>()
            PublicationInfoScreen(
                publicationId = route.publicationId,
                onBack = navController::popBackStack,
            )
        }
    }
        } // CompositionLocalProvider
        // Ce qui flotte au bas de l'écran, mesuré pour que les écrans en tiennent compte.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .onSizeChanged { bottomOverlayHeight = with(density) { it.height.toDp() } },
        ) {
        // Masqué sur le Lecteur (qui a ses propres commandes TTS) et sur
        // l'onboarding (aucune narration possible avant le premier import).
        if (currentDestination?.hidesMiniPlayer() != true) {
            MiniPlayerBar(
                // Au-dessus de la pilule, il flotte comme elle.
                modifier = if (currentTab != null) {
                    bottomInsetOwnedByTabBar.padding(horizontal = InkToneSpacing.lg)
                } else {
                    bottomInsetOwnedByTabBar
                },
                shape = if (currentTab != null) MaterialTheme.shapes.large else RectangleShape,
                onOpenReader = { publicationId ->
                    navController.navigate(ReaderRoute(publicationId)) { launchSingleTop = true }
                },
                // L'écran Lecture est le seul à montrer le livre en cours avec
                // « Écouter » : c'est le seul où cette barre peut faire doublon
                // (voir MiniPlayerUiState.isRedundantWithCurrentBook).
                isCurrentBookShown = currentDestination?.hasRoute<ReadingRoute>() == true,
            )
        }
        if (currentTab != null) {
            InkToneNavigationBar(
                modifier = Modifier
                    .windowInsetsPadding(ReservedInsets.navigationBars)
                    .graphicsLayer { alpha = tabBarAlpha },
                selected = currentTab,
                onSelect = { tab ->
                    // Onglet déjà actif : retour à sa racine (Statistiques → Plus), comme
                    // dans les apps Android courantes, au lieu de ne rien faire.
                    if (tab == currentTab) {
                        navController.popBackStack(tab.route, inclusive = false)
                    } else {
                        navigateToTab(tab)
                    }
                },
            )
        }
        } // Column (mini-lecteur + barre d'onglets)
    } // Box (contenu + ce qui flotte au bas)
    AnnotationsExportSheetHost(annotationsExport)
}

/**
 * P2 — écrans où le mini-lecteur ne doit pas apparaître : le Lecteur, qui a
 * ses propres commandes TTS (une seconde barre ferait doublon et volerait de
 * la hauteur de page), et l'onboarding, où aucune narration ne peut exister.
 */
private fun NavDestination.hidesMiniPlayer(): Boolean =
    hasRoute<ReaderRoute>() || hasRoute<OnboardingRoute>()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        // Encart consommé : un `imePadding` du contenu ne le compte pas une seconde fois.
        Box(modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)) {
            content()
        }
    }
}

/** Cible de recherche transmise au Lecteur : « chapitre|offset|href ». */
private const val SEARCH_TARGET_KEY = "searchTarget"

/**
 * Quitte le Lecteur vers l'écran précédent ; sans écran précédent (Lecteur ouvert seul, par exemple
 * depuis une notification ou après une restauration), ouvre l'onglet de départ en vidant la pile :
 * `popBackStack()` seul laisserait un écran vide.
 */
private fun NavHostController.leaveReader() {
    if (previousBackStackEntry != null) {
        popBackStack()
    } else {
        navigate(ReadingRoute) { popUpTo(graph.id) { inclusive = true } }
    }
}

/**
 * Types proposés au sélecteur d'import. Android ne connaît pas l'extension `.fb2`, et bien des
 * fournisseurs de fichiers ne typent aucun livre : sans les deux derniers, ils y seraient grisés.
 */
private val IMPORT_MIME_TYPES = arrayOf(
    "application/epub+zip", "text/plain", "application/pdf",
    "application/vnd.comicbook+zip", "application/x-cbz",
    "text/html", "text/markdown",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/msword", "application/vnd.oasis.opendocument.text", "application/rtf", "text/rtf",
    "application/x-fictionbook+xml", "application/x-fictionbook",
    "application/x-mobipocket-ebook", "application/vnd.amazon.ebook", "application/vnd.amazon.mobi8-ebook",
    "application/zip", "application/octet-stream",
)

/** Zoom d'entrée d'un onglet : à peine perceptible, il signale le changement de contexte. */
private const val TAB_ENTER_INITIAL_SCALE = 0.96f
