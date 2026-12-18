package com.inktone.app

import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import com.inktone.feature.importer.OpenWithDialog
import com.inktone.feature.importer.OpenWithIntent
import com.inktone.feature.importer.OpenWithViewModel
import com.inktone.feature.player.system.AppShortcutActions
import com.inktone.feature.player.system.ShortcutLaunchIntent
import com.inktone.feature.player.system.ShortcutLaunchViewModel
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.AppThemeMode
import com.inktone.core.designsystem.InkToneTheme
import com.inktone.core.designsystem.LocalWindowSizeClass
import com.inktone.feature.settings.AppThemeViewModel
import dagger.hilt.android.AndroidEntryPoint

/**
 * Point d'entrée de l'app (Tâche 9bis.2, révision) — héberge maintenant
 * `InkToneNavHost` (routes typées) au lieu de l'état `AppScreen` à 3 cas
 * (Phase 7), lui-même une extension consciente de l'état minimal posé en
 * Tâche 7.1bis, pas une réécriture qui jette ce travail : `AppScreen
 * .Library`/`Reader`/`Search` deviennent `LibraryRoute`/`ReaderRoute`/
 * `SearchRoute` (`Routes.kt`), le back stack manuel (`BackHandler`
 * répété par écran) est remplacé par le back stack réel de `NavHost`.
 *
 * Lot 10 — le scaffolding de marche à blanc (`BootstrapAndOpenFixture`,
 * insertion automatique d'une publication fixture à chaque lancement
 * debug, Phase 3) est retiré : hérité d'avant que l'import réel
 * (`feature/import`) n'existe, il polluait silencieusement la
 * bibliothèque de tout build debug et rendait l'état vide impossible à
 * vérifier sur appareil (retour Issa). `ReaderIntent
 * .BootstrapAndOpenFixture`/`fixture-marche-a-blanc.epub` retirés avec.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val openWith: OpenWithViewModel by viewModels()
    private val shortcutLaunch: ShortcutLaunchViewModel by viewModels()

    /** « Ouvrir avec InkTone » : un EPUB, un PDF ou un TXT reçu d'une autre application. */
    private fun handleOpenWith(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        openWith.onIntent(OpenWithIntent.Open(uri.toString()))
    }

    /** Raccourci de l'icône : reprendre le livre en cours, ou l'écouter. */
    private fun handleShortcut(intent: Intent?) {
        when (intent?.action) {
            AppShortcutActions.RESUME_READING -> shortcutLaunch.onIntent(ShortcutLaunchIntent.ResumeReading)
            AppShortcutActions.LISTEN -> shortcutLaunch.onIntent(ShortcutLaunchIntent.Listen)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpenWith(intent)
        handleShortcut(intent)
    }

    // Touches de volume pour tourner la page (audit UX D75), avant le système : retourner vrai ici
    // l'empêche de régler le volume. `dispatchKeyEvent` est réservé à AndroidX (lint RestrictedApi).
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean =
        com.inktone.feature.reader.VolumeKeyPageTurn.consume(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean =
        com.inktone.feature.reader.VolumeKeyPageTurn.consume(event) || super.onKeyUp(keyCode, event)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        // targetSdk 35 : Android 15 impose l'edge-to-edge et rend
        // `window.statusBarColor` sans effet. On l'active explicitement plutôt
        // que de le subir — l'appel de compat produit le même comportement dès
        // API 21, donc la mise en page se vérifie sur n'importe quel appareil
        // et pas seulement sur Android 15.
        //
        // Les deux barres sont déclarées TRANSPARENTES : leur couleur vient
        // désormais du contenu dessiné DERRIÈRE elles (la `TopAppBar` peint
        // son fond jusqu'au bord haut), plus d'une propriété de fenêtre. Le
        // contraste des icônes système reste piloté par
        // `SystemBarIconsEffect`, qui le déduit de la couleur réellement
        // dessinée — `SystemBarStyle.auto` ne saurait, lui, que consulter le
        // mode sombre du SYSTÈME, que le thème d'InkTone peut contredire.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Pas à une recréation : l'intent d'origine serait importé une seconde fois.
        if (savedInstanceState == null) {
            handleOpenWith(intent)
            handleShortcut(intent)
        }
        // Sous-lot 2d, D5 — le splash couvre exactement le frame vide que
        // `hasSeenOnboarding == null` contournait deja plus bas (Lot 10) :
        // il reste a l'ecran tant que la preference n'est pas chargee.
        var isReady by mutableStateOf(false)
        splashScreen.setKeepOnScreenCondition { !isReady }
        setContent {
            // Tache 9.0.2 : calculee une seule fois ici, fournie a toute
            // l'arborescence via LocalWindowSizeClass (core:designsystem) -
            // fondation seulement, aucun layout existant ne la consomme
            // encore (pas de mode tablette double page, hors perimetre v1).
            val windowSizeClass = calculateWindowSizeClass(this)
            CompositionLocalProvider(LocalWindowSizeClass provides windowSizeClass) {
                val appThemeViewModel: AppThemeViewModel = hiltViewModel()
                val useDynamicColor by appThemeViewModel.useDynamicColor.collectAsStateWithLifecycle()
                val appTheme by appThemeViewModel.appTheme.collectAsStateWithLifecycle()
                LaunchedEffect(appTheme) { shareNightModeWithSystem(appTheme) }
                // Lot 10 — null tant que la préférence n'est pas encore
                // chargée depuis Room : un seul frame de retard plutôt
                // qu'un flash sur ReadingRoute avant redirection vers
                // l'onboarding (piège explicite du plan, Tâche 10.4).
                val hasSeenOnboarding by appThemeViewModel.hasSeenOnboarding.collectAsStateWithLifecycle()
                // Onglet de départ (Lecture) : le splash attend ses données,
                // plafonné pour qu'une base lente ne bloque jamais l'ouverture
                // (audit UX P0-7).
                var startContentReady by remember { mutableStateOf(false) }
                LaunchedEffect(hasSeenOnboarding, startContentReady) {
                    when (hasSeenOnboarding) {
                        null -> Unit
                        false -> isReady = true
                        true -> {
                            if (!startContentReady) delay(SPLASH_CONTENT_WAIT_MAX_MS)
                            isReady = true
                        }
                    }
                }
                InkToneTheme(useDynamicColor = useDynamicColor, appTheme = appTheme) {
                    Surface {
                        if (hasSeenOnboarding == null) return@Surface

                        // Figée au premier rendu : la fin de l'onboarding bascule
                        // `hasSeenOnboarding`, et un NavHost dont la destination de
                        // départ change empile une seconde entrée (deux retours
                        // pour quitter l'onglet de départ, contre D5).
                        val startDestination = remember {
                            if (hasSeenOnboarding == true) ReadingRoute else OnboardingRoute
                        }
                        InkToneNavHost(
                            startDestination = startDestination,
                            onStartContentReady = { startContentReady = true },
                            booksToOpen = openWith.bookToOpen,
                            shortcutLaunches = shortcutLaunch.effects,
                        )
                        val openWithState by openWith.state.collectAsStateWithLifecycle()
                        OpenWithDialog(
                            state = openWithState,
                            onCancel = { openWith.onIntent(OpenWithIntent.Cancel) },
                            onDismissFailure = { openWith.onIntent(OpenWithIntent.DismissFailure) },
                        )
                    }
                }
            }
        }
    }
}

private const val SPLASH_CONTENT_WAIT_MAX_MS = 1_000L

/**
 * Le splash est dessiné par le système avant le démarrage de l'app : sans ce relais, un
 * thème Clair ou Sombre choisi dans l'app, contraire à celui du téléphone, donnait un splash
 * de l'autre couleur puis un changement brutal de fond. Le système retient ce mode.
 */
private fun android.app.Activity.shareNightModeWithSystem(mode: AppThemeMode) {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return
    val uiModeManager = getSystemService(android.app.UiModeManager::class.java) ?: return
    uiModeManager.setApplicationNightMode(
        when (mode) {
            AppThemeMode.SYSTEM -> android.app.UiModeManager.MODE_NIGHT_AUTO
            AppThemeMode.LIGHT -> android.app.UiModeManager.MODE_NIGHT_NO
            AppThemeMode.DARK -> android.app.UiModeManager.MODE_NIGHT_YES
        },
    )
}
