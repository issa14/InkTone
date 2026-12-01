# Audit UI — InkTone

Date : 2026-11-16 · Branche auditée : `lot-25-selection-defilement` (HEAD `f2846506`)
Périmètre : `core/designsystem`, `core/ui`, `feature/{library,reader,import,opds,statistics}` (+ `feature/player` pour le mini-lecteur).

Méthode : lecture directe du code. Les ratios de contraste ont été **calculés** (formule WCAG 2.x) à partir
des valeurs hexadécimales du code — thèmes de `domain/model/ReadingTheme.kt`, barres dérivées par
`ThemeColors.barSurface()` (`lerp(fond, texte, 0.10)`), alphas appliqués. Aucun point n'a été vérifié sur
appareil ; les deux points qui en dépendent sont marqués **[à confirmer sur appareil]**.

Références de ligne valables au commit `f2846506`.

**Complément du 2026-11-16 (§4 et §5)** — HEAD `60c3a8f7`, arbre de travail en cours sur `PagedChapterContent.kt`,
`ReaderScreen.kt`, `SelectionActionPopup.kt` (les lignes citées pour ces trois fichiers peuvent bouger de quelques
unités). Périmètre étendu à `feature:{settings,sync,onboarding,search}`, `app` (`InkToneNavHost`, dialogues de
sauvegarde) ; passe transversale sur **tous les textes visibles** (≈ 720 chaînes relevées), la terminologie, les
messages d'erreur, la densité, les espacements et les cibles tactiles.

---

## 1. Diagnostic du Design System (`core:designsystem` & `core:ui`)

### 1.1 Couleurs

| # | Constat (preuve) | Correction |
|---|---|---|
| DS-1 | **`Color.kt` : `InkToneLightColorScheme` / `InkToneDarkColorScheme` ne définissent aucun rôle `surfaceContainer*`** (BOM `2024.09.02` → M3 1.3). Ces rôles retombent sur la *baseline* Material (lavande `#F7F2FA`/`#ECE6F0` en clair, `#211F26`/`#2B2930` en sombre). Or ce sont eux que lisent par défaut **tous** les `ModalBottomSheet` (10 fichiers feature), `Card`, `ElevatedCard`, le tiroir de navigation, et explicitement `MiniPlayerBar.kt:112`, `ImportResultComponents.kt:123`, `AnnotationTapPopup.kt:60`, `SelectionActionPopup.kt:164`. Résultat sans couleur dynamique (API < 31 ou réglage désactivé) : feuilles et cartes violettes posées sur un fond crème `#FFFBF5` / bleu-gris `#0F1419`. | Ajouter aux deux schémas `surfaceDim`, `surfaceBright`, `surfaceContainerLowest`, `surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`, `surfaceContainerHighest`, dérivés de la teinte de `surface` (clair : `#FFFFFF`, `#FBF7F0`, `#F5F1E9`, `#EFEBE3`, `#E9E5DD` ; sombre : `#0B0F14`, `#141A24`, `#1A202C`, `#232A37`, `#2D3442`). Ajouter un test JVM dans `core/designsystem` qui vérifie que chaque rôle `surfaceContainer*` diffère de la baseline. |
| DS-2 | **`Color.kt:31-32` (clair)** : `surfaceVariant = #E1E2EC` et `outlineVariant = #C4C6D0` sont des gris *bleutés* de la baseline, sur fond crème chaud. `cardBackground` (ligne 85) renvoie ce `surfaceVariant`. | Réaligner sur la teinte chaude : `surfaceVariant = #E9E3D8`, `onSurfaceVariant = #4A463F` (contraste sur `#FFFBF5` ≥ 8:1), `outlineVariant = #CEC7BB`. |
| DS-3 | **`OnboardingScreen.kt:72-73`** : `val InkToneViolet = Color(0xFF2C1E67)` et `InkToneVioletLight = Color(0xFFA698E1)` sont des **doublons publics** de `primary` (clair) et `onPrimaryContainer` (sombre) de `Color.kt`, réutilisés ligne 270 avec `contentColor = Color.White`. Un changement de marque doit toucher deux modules. | Supprimer les deux `val` ; utiliser `MaterialTheme.colorScheme.primary` / `onPrimary`. Si l'onboarding doit rester en couleurs de marque même avec Material You, exposer `InkToneBrand.violet` dans `core/designsystem/Color.kt` et l'importer. |
| DS-4 | Couleurs de **graphiques** codées en dur dans la feature : `StatisticsScreen.kt:348` (`positiveGreen`), `:519-522` (`visualColor`, `ttsColor`, `baselineColor = #242320`). Les mêmes valeurs existent ailleurs (`#2E7D32` dans `ThemeStudioScreen.kt:295`, `BookCover.kt:320`, `AboutScreen.kt:338`). | Créer `core/designsystem/ChartColors.kt` : `@Immutable data class InkToneChartColors(visual, tts, baseline, positive)` + `@Composable fun chartColors()` qui choisit la variante d'après `MaterialTheme.colorScheme.surface.luminance() < 0.5f` (jamais `isSystemInDarkTheme()`, voir STAT-1). |
| DS-5 | Couleurs d'annotation dupliquées : `LibraryItemsScreen.kt:433-437` (`AnnotationColor.YELLOW -> #FBC02D` …) re-déclare une palette que `feature/reader/AnnotationColorPicker.kt` possède déjà. Deux listes = deux vérités pour la même annotation affichée dans le Lecteur et dans « Marque-pages et notes ». | Déplacer le mapping `AnnotationColor → Color` dans `core/designsystem/AnnotationPalette.kt` (le module ne dépend pas de `domain` : prendre la clé en `String`/`Int` ou faire la conversion dans chaque feature à partir d'une seule table exposée). |
| DS-6 | `core/ui/AboutScreen.kt:335-345` : badges de licence en `Color(0xFF1565C0)`, `#00695C`, `#2E7D32`, `#6A1B9A`, `#E65100` avec texte `Color.White` (ligne 395). Palette Material 2, hors charte. | `LicenseRow` : `containerColor = MaterialTheme.colorScheme.secondaryContainer`, texte `onSecondaryContainer`, `style = labelSmall`. Une seule couleur : la licence est une information, pas une catégorie à coder par couleur. |

### 1.2 Typographie

| # | Constat (preuve) | Correction |
|---|---|---|
| DS-7 | **`Type.kt:81`** `labelSmall = 10.sp / 14.sp`. Ce style porte **en permanence** l'heure, le compteur de chapitre et le pourcentage de la ligne de statut du Lecteur (`StatusLineBar.kt:78,82,91`), les axes des graphiques (`StatisticsScreen.kt`), l'auteur de la grille détaillée (`LibraryScreen.kt` `BookGridCell`). 10 sp est sous le minimum M3 (11 sp) et illisible en lecture de nuit. | Passer `labelSmall` à `11.sp / 16.sp, letterSpacing = 0.5.sp` (valeur M3). Pour la ligne de statut, utiliser `labelMedium` (12 sp) : c'est la seule information affichée en continu. |
| DS-8 | **`Type.kt:76`** `bodyLarge = 18.sp / 28.sp` dans la typographie **chrome** (M3 : 16/24). Toute `Text()` sans style hérite de `bodyLarge` via `LocalTextStyle` : ex. `LibraryScreen.kt:1127` (« Import en cours · 3/12 ») s'affiche en 18 sp, plus gros que le titre des cartes (`titleSmall` 14 sp). | Ramener `bodyLarge` à `16.sp / 24.sp` (la lecture longue a sa propre échelle, `ReadingTypography`). Puis corriger les `Text()` sans style (voir LIB-6). |
| DS-9 | **`Type.kt:89` `ReadingTypography` est du code mort** : aucun appel dans `feature/` (le Lecteur construit son `TextStyle` à la main, `ReaderScreen.kt:964-993`). | Soit le supprimer, soit en faire la base du `TextStyle` de lecture (`ReadingTypography.merge(TextStyle(fontSize=…, lineHeight=…, …))`) pour que `letterSpacing = 0.01.em` s'applique réellement. |
| DS-10 | **`core/ui/AboutScreen.kt`** : 15 `fontSize = N.sp` littéraux (lignes 96, 148, 181, 229, 230, 259, 260, 282, 283, 305, 306, 355, 372, 380, 387, 395), dont 10 sp et 11 sp. C'est le seul écran du module `core:ui`, et il ignore entièrement `InkToneTypography`. | Remplacer par les rôles : 26 sp → `headlineMedium` ; 14 sp SemiBold → `titleSmall` ; 12–13 sp → `bodySmall` ; 10–11 sp → `labelSmall` (après DS-7). Supprimer tous les `fontSize =` du fichier. |
| DS-11 | `BookCover.kt:165` `fontSize = 10.sp` dans un disque de 32 dp fixe (ligne 156) : « 100% » à `fontScale = 1.5` (15 sp gras) déborde du disque. | `style = MaterialTheme.typography.labelSmall`, et remplacer `.size(32.dp).clip(CircleShape)` par `.defaultMinSize(minWidth = 32.dp, minHeight = 24.dp).clip(RoundedCornerShape(50))` + `padding(horizontal = 6.dp)` (pastille qui s'élargit). |

### 1.3 Espacements, formes, mouvement, haptique

| # | Constat (preuve) | Correction |
|---|---|---|
| DS-12 | **`Spacing.kt` est quasiment inutilisé** : 16 références à `InkToneSpacing.` dans tout le dépôt, toutes dans `feature/statistics`, contre **641 littéraux `N.dp`** dans `feature/` et `core/ui`. Les marges latérales d'écran varient : 8 dp (`LibraryScreen` grilles, `ImportResultComponents`), 12 dp (`OpdsFeedScreen`, `CatalogDashboardScreen`), 16 dp, 20 dp (`screenHorizontal`), 24 dp (`ReaderTtsPanel`, `BookDetailSheet`). | (1) Ajouter une règle `checkArchitectureRules`-like ou Detekt custom interdisant `padding(…N.dp)` pour N ∈ {4,8,12,16,24,32} dans `feature/**` ; (2) migrer d'abord les marges d'écran vers `InkToneSpacing.screenHorizontal`. |
| DS-13 | `Spacing.kt:18` : le commentaire annonce une « grille 8dp » mais `md = 12.dp` et `screenHorizontal = 20.dp` n'en font pas partie. | Assumer une grille 4 dp (renommer le KDoc) et passer `screenHorizontal` à `16.dp` pour s'aligner sur les marges réellement majoritaires (M3 compact = 16 dp). |
| DS-14 | `Shape.kt:21-33` : `CardShape` (12 dp) = `InkToneShapes.medium`, `FabShape` (16 dp) = `large`, `ChipShape` (8 dp) = `small` — trois alias, et en parallèle **`RoundedCornerShape(N.dp)` littéral** dans `ReaderTopBar.kt:52` (20 dp), `UnifiedControlPanel.kt:98` (20 dp), `StatisticsScreen.kt` (16 dp, 6 dp), `TtsPillBar.kt:253` (1 dp). `BottomSheetShape` (20 dp) n'est pas celle des `ModalBottomSheet` M3 (28 dp). | Supprimer `CardShape`/`FabShape`/`ChipShape` au profit de `MaterialTheme.shapes.*`. Ajouter `InkToneShapes.hudTop = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)` et `hudBottom` pour les deux barres du Lecteur. |
| DS-15 | **`Haptics.kt` (`rememberAppHaptics()`) contourné** par les deux boutons Lecture du Lecteur : `UnifiedControlPanel.kt:134` et `TtsPillBar.kt:113` appellent `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.LongPress)` **sur un simple clic** — retour « appui long » pour une bascule. | `val haptics = rememberAppHaptics()` puis `haptics.confirm()` au clic Lecture/Pause. Interdire `HapticFeedbackType.LongPress` hors `onLongClick` par revue. |

### 1.4 Composants manquants ou dupliqués entre features

| # | Doublon constaté | Composant à créer dans `core/designsystem` |
|---|---|---|
| DS-16 | **États vides ×6, tous différents** : `LibraryScreen.kt:1157 EmptyState` (icône 96 dp, alpha 1, titre `titleMedium`), `RecentsScreen.kt:107 RecentsEmptyState` (64 dp, alpha 0.4, **pas de titre**), `LibraryItemsScreen.kt:219 LibraryItemsEmptyState` (64 dp, alpha 0.5, titre **Bold**), `BookmarkPanel.kt:442 EmptyTabMessage`, `OpdsFeedScreen.kt:91` (texte seul, pas d'icône), `CatalogDashboardScreen.kt:239` (texte seul avec `\n`). Aucun n'est défilable. | `InkToneEmptyState(icon: AppSymbol, title: String, message: String?, action: (@Composable () -> Unit)? = null)` : `Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp), Center)`, icône 72 dp `onSurfaceVariant`, titre `titleMedium`, message `bodyMedium` centré, action `FilledTonalButton`. |
| DS-17 | **États d'erreur ×4** : `LibraryScreen.kt:1222 ErrorState`, `ReaderScreen.kt:1924 ErrorState` (même nom, rendu différent : texte non centré, pas d'icône), `OpdsFeedScreen.kt:107 FeedError` (icône sans taille ni teinte, message non centré), et le message rouge plein texte de `ReaderScreen`. | `InkToneErrorState(message, onRetry, secondaryAction?)` sur le même squelette que DS-16, icône `AppSymbol.Error` teinte `error`, **message en `onSurfaceVariant`** (le texte d'erreur long en `colorScheme.error` sur `bodyLarge` est agressif et moins lisible). |
| DS-18 | **`TopAppBarDefaults.topAppBarColors(containerColor = primary, titleContentColor = onPrimary, navigationIconContentColor = onPrimary)` copié 8 fois** : `StatisticsScreen.kt:141`, `RecentsScreen.kt:68`, `LibraryDetailScreen.kt:99,138`, `LibraryItemsScreen.kt:146`, `LibraryScreen.kt:492,568`, `SyncConfigurationScreen.kt:127`, `CatalogDashboardScreen.kt:135`. Mais `SettingsScreen.kt:119` (`LargeTopAppBar`), `BookStatisticsScreen.kt:71` (`CenterAlignedTopAppBar`), `ThemeGalleryScreen.kt:75` et `ThemeStudioScreen.kt:85` ne l'appliquent pas → la barre change de couleur et de forme selon l'écran. | `@Composable fun InkToneTopAppBarColors(): TopAppBarColors` (+ `actionIconContentColor = onPrimary`) dans `core/designsystem/TopBar.kt`, appliqué aux 12 barres. Trancher une seule variante de barre pour les écrans de même rang. |
| DS-19 | **Bouton Lecture/Pause ×4** avec libellés TalkBack divergents : « Lire / Pause » (`UnifiedControlPanel.kt:143`, `TtsPillBar.kt:122`, `ReaderTtsPanel.kt:126`), « Reprendre la lecture / Mettre en pause » (`MiniPlayerBar.kt:153`), « Écouter la narration / Mettre la narration en pause » (`LibraryScreen.kt` `ResumeReadingCard`). Même action, trois vocabulaires. | `NarrationPlayButton(isPlaying, onClick, size = 56.dp, containerColor, contentColor)` dans `core/designsystem`, libellés uniques « Écouter » / « Mettre en pause », haptique `confirm()` (DS-15). |
| DS-20 | `LocalWindowSizeClass` est fourni (`MainActivity.kt:86`) mais **lu nulle part** dans `feature/`. Aucun écran ne s'adapte à la largeur. | Voir READ-6 (largeur de colonne de lecture) et LIB-8 (grilles). |
| DS-21 | `feature/import/ImportPickerButton.kt` : composable **public jamais appelé** en production (seule mention : un commentaire dans `InkToneNavHost.kt:361`). | Le supprimer, ou en faire le point d'entrée réel de LIB-7. |

---

## 2. Audit écran par écran

### 2.1 `feature:library`

- **[LibraryScreen.kt : PublicationListRow]** (l. 869-879) et **[LibraryScreen.kt : ResumeReadingCard]** (l. 988-998) — *Tap mort sur la couverture* : `BookCover(onClick = {})` applique quand même `.clickable(onClick = onClick)` (`BookCover.kt:124`). Le `clickable` le plus profond consomme l'appui : toucher la miniature affiche une ondulation **et ne fait rien** ; la ligne parente ne reçoit jamais le tap. La miniature est la plus grande cible de la ligne (72×102 dp). → **Rendre `onClick: (() -> Unit)?` dans `BookCover`, n'appliquer `.clickable` que si non nul, passer `onClick = null` aux deux appelants.** Dans le même changement, retirer `contentDescription = publication.title` de l'`AsyncImage` (l. 141) : la `semantics` du `Box` porte déjà le titre, TalkBack le lit deux fois.

- **[LibraryScreen.kt : BookGridCell]** (l. 780-836, `CAPTION_HEIGHT = 58.dp` appliqué l. 804) — *Auteur rogné même à `fontScale = 1.0`* : 2 lignes `bodySmall` (2×20 sp) + 1 ligne `labelSmall` (14 sp) + `padding(top = 6.dp)` = 60 dp > 58 dp. À `fontScale = 1.3` il faut 78 dp : l'auteur disparaît entièrement. → **Supprimer `.height(CAPTION_HEIGHT)` ; ajouter `minLines = 2` au titre et `minLines = 1` à l'auteur (toujours composé, `""` si absent).** La hauteur reste uniforme par rangée (objectif du KDoc) et suit `fontScale`.

- **[BookCover.kt : BookCover]** (l. 181-197) — *Menu « ⋮ » invisible sur couverture claire* : icône `Color.White` sans fond, contraste assuré par une ombre portée seule. Sur une couverture blanche (cas fréquent des éditions classiques), ≈ 1:1. → **Fond `Box(Modifier.size(32.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape))`** sous l'icône (même traitement que le badge de progression l. 158) ; supprimer les `shadow(spotColor = …)` des lignes 189-193, 213-218, 236-241.

- **[BookCover.kt : CoverPlaceholder]** (l. 296-308, palette l. 318-325) — *Titre de repli à 70 % d'opacité* (`Color.White.copy(alpha = 0.7f)`) sur dégradés Material 2 : sur l'orange `#F57C00`, blanc plein ≈ 2,9:1, à 70 % nettement moins. → **Texte blanc plein `labelLarge`, ajouter un voile `Brush.verticalGradient(Transparent, Black 0.35)` derrière le texte**, et assombrir les teintes claires de la palette (`#F57C00` → `#BF360C`, `#43A047` → `#2E7D32`).

- **[LibraryScreen.kt : ResumeReadingCard]** (l. 964-970) — *`ElevatedCard` à fond `Color.Transparent`* : l'ombre d'élévation est dessinée sous une surface transparente, elle « bave » à travers le dégradé ; le dégradé va de `primaryContainer @25%` vers `surface`, qui n'est pas la couleur du fond de l'écran (`background`). → **`Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow))`** sans dégradé, ou conserver le dégradé mais avec `elevation = 0.dp`. Remplacer le badge capitales « REPRENDRE LA LECTURE » (`labelSmall` + `letterSpacing = 0.8.sp`) par un `Text("Reprendre", style = labelMedium, color = primary)` : les capitales espacées en français sont lues lettre à lettre par certains moteurs TalkBack et pèsent visuellement plus que le titre.

- **[LibraryScreen.kt : ImportProgressBanner]** (l. 1118-1132) — *Texte sans style ni couleur* : `Text("Import en cours · …")` hérite de `bodyLarge` 18 sp (DS-8), sans marge, collé à la barre ; aucune annonce TalkBack de progression. → **`style = labelMedium, color = onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)`** ; poser `Modifier.semantics { liveRegion = LiveRegionMode.Polite }` sur la `Column`.

- **[LibraryScreen.kt : LibraryTopBar]** (l. 604) — *Import enfoui* : une fois la bibliothèque non vide, « Importer » n'existe plus que dans la feuille « Actions » (⋮ → feuille → ligne), au même rang que « Régénérer les couvertures ». C'est l'action de création principale de l'écran. → **`ExtendedFloatingActionButton(text = "Importer", icon = AppSymbol.Data, expanded = gridState.isScrollingUp())`** dans le `Scaffold` (l. 166), ou à défaut une `IconButton` dédiée dans les actions de la barre à la place de « Filtrer » (le filtre est déjà accessible par le titre déroulant).

- **[LibraryScreen.kt : LibraryContent]** (l. 701-703, 721-723, 741) — *Double marge* : `contentPadding = PaddingValues(8.dp)` + `Modifier.padding(8.dp)` sur chaque cellule = 16 dp au bord, 16 dp entre colonnes **et** entre rangées, alors que `InkToneSpacing.screenHorizontal` vaut 20 dp. → **`contentPadding = PaddingValues(horizontal = InkToneSpacing.screenHorizontal, vertical = 12.dp)`, `horizontalArrangement = Arrangement.spacedBy(12.dp)`, `verticalArrangement = Arrangement.spacedBy(16.dp)`**, retirer le `padding(8.dp)` des cellules.

- **[ImportResultComponents.kt : ImportResultSummary]** (l. 44-80) — *Texte écrasé en grands caractères* : `Row(Column(weight 1f), TextButton("Détails"), TextButton("OK"))`. À `fontScale = 2`, les deux boutons prennent ≈ 200 dp et la phrase de résumé tient sur ~5 caractères par ligne. Pluriels construits à la main (`"importé${if (n > 1) "s" else ""}"`). → **`Column { Text(résumé); Row(Modifier.align(End)) { TextButton… } }`** ; pluriels via `pluralStringResource` (aucune ressource de chaîne n'existe dans `feature/` aujourd'hui — c'est le premier cas qui le justifie).

- **[ImportResultComponents.kt : ImportResultRow]** (l. 176-195) — *Nom de fichier coupé net* : `maxLines = 1` **sans** `overflow = TextOverflow.Ellipsis` (l. 179), idem `maxLines = 2` du message. *Hiérarchie inversée* : la ligne « doublon » (purement informative) porte un `Button` plein `primary`, l'élément le plus saillant de la liste, alors que les lignes d'alerte n'en ont pas. → **Ajouter `overflow = TextOverflow.MiddleEllipsis`** (garde l'extension visible) — ou `Ellipsis` si la version Compose ne l'expose pas ; **remplacer le `Button` par `TextButton { Text("Ouvrir") }`** au style par défaut `labelLarge`. Icône du doublon : `AppSymbol.Reading` → une icône « déjà présent » (`AppSymbol.Info` ou équivalent dans `AppIcons.kt`).

- **[RecentsScreen.kt : RecentsEmptyState] / [LibraryItemsScreen.kt : LibraryItemsEmptyState]** — voir DS-16 ; en plus, `RecentsEmptyState` n'offre **aucune action** alors que l'écran n'a pas d'autre contenu. → `action = { FilledTonalButton(onClick = onOpenLibrary) { Text("Ouvrir la bibliothèque") } }`.

### 2.2 `feature:reader` (hors immersion/TTS, traités en §3)

- **[PagedChapterContent.kt : WordHighlightColor]** (l. 952) consommé par **[PagedChapterContent.kt]** l. 904 et **[BookBlockItem.kt]** l. 397 — *Le mot prononcé devient illisible dans les thèmes sombres* : surlignage **opaque `#FFEB3B` identique pour tous les thèmes**, dessiné derrière un texte qui garde la couleur du thème. Contraste texte/surlignage calculé : **Obsidienne 1,22:1, Noir Absolu AMOLED 1,08:1** (texte `#FFFFFF`/`#E0E0E0` sur jaune). Chaque `ReadingTheme` porte pourtant `highlightColorHex` (`ReadingTheme.kt:41,47,53…`) et `ThemeColors.highlight()` existe (`ThemeColors.kt:24`) — **il n'est appelé que par un test**. → **Supprimer `WordHighlightColor` ; passer `wordHighlightColor = ThemeColors.highlight(theme).copy(alpha = 0.40f)` en paramètre à `PagedChapterContent` et `BookBlockItem`.** Contraste obtenu avec ce réglage : Obsidienne 7,3:1, AMOLED 5,5:1, Papier 19:1, Sépia 10:1, Sauge 7,9:1. Ajouter à `ThemeColorTest` une assertion `contrast(text, highlight@40% sur fond) ≥ 4.5` pour chaque thème intégré.

- **[PagedChapterContent.kt : SelectionHighlightColor]** (l. 953, `#664FC3F7`) — même défaut de conception (cyan fixe), moins grave car temporaire. → dériver de `ThemeColors.accent(theme).copy(alpha = 0.30f)`.

- **[ReaderScreen.kt : ErrorState]** (l. 1924-1948) — *Colonne centrée verticalement mais pas horizontalement* (`verticalArrangement = Center` sans `horizontalAlignment`) : message rouge aligné à gauche, boutons à gauche ; aucune icône ; texte long entier en `colorScheme.error`. → `InkToneErrorState` (DS-17).

- **[ReaderScreen.kt : SnackbarHost]** (l. 1809-1812) — *Snackbar posé sur le HUD* : `align(BottomCenter)` sans décalage, il recouvre la ligne de statut et, HUD visible, la rangée basse du `UnifiedControlPanel` ou la pilule TTS (actions « Annuler »/« Revenir » du lien, l. 263-284). Il est aussi hors `ReadingThemeScope` : snackbar aux couleurs du chrome (violet/Material You) au-dessus d'une page sépia. → **`Modifier.align(BottomCenter).padding(bottom = hudBottomHeight)`** où `hudBottomHeight` est mesuré par `onSizeChanged` sur la `Column` de la pile basse (l. 1302) ; envelopper dans `ReadingThemeScope(state.resolvedTheme)`.

- **[ReaderScreen.kt : zone de lecture]** (l. 893-896 + `ChapterPaginationState.kt:295`) — **[à confirmer sur appareil]** *Aucune réserve pour la ligne de statut ni pour l'encoche* : la zone mesurée est `fillMaxSize()` sans inset ; la hauteur utile vaut `hauteur − 2 × marge` (16 dp par défaut). Or `StatusLineBar` (≈ 26 dp + inset de navigation, fond opaque `barSurface`) est superposée en bas, et rien n'écarte le texte de la découpe caméra en haut (`statusBarsIgnoringVisibility` n'est appliqué qu'à `ReaderTopBar`). Risque : dernière ligne de chaque page partiellement masquée, première ligne sous la caméra. → Mesurer la hauteur de `StatusLineBar` (`onSizeChanged`) et l'ajouter au `paddingPx` bas transmis à `rememberChapterPaginationState` et au `contentPadding` du `LazyColumn` (l. 1119) ; ajouter `WindowInsets.displayCutout.only(Top)` au padding haut. Une seule valeur pour mesure et rendu (règle déjà posée l. 712-715).

- **[TtsPillBar.kt / UnifiedControlPanel.kt]** — voir §3.

### 2.3 `feature:import`

- **[ImportPickerButton.kt : ImportPickerButton]** — *Composable public mort* (DS-21) ; son libellé « Importer des livres » diffère de celui de la bibliothèque (« Importer », « Importer votre premier livre »). → Supprimer le fichier, ou le brancher comme unique déclencheur (LIB FAB) pour n'avoir qu'un libellé.
- **[ImportViewModel.kt]** — aucun composable d'état : la progression et les résultats sont rendus par `feature:library` (`ImportProgressBanner`, `ImportResultSummary`, `ImportResultDetail`). Défauts traités en §2.1.

### 2.4 `feature:opds`

- **[OpdsFeedScreen.kt : FeedGrid]** (l. 161) — *Dossiers et livres mélangés dans la même grille adaptative* : `DirectoryCard` (icône + 2 lignes, ≈ 90 dp) et `BookCard` (couverture 2:3 + texte, ≈ 280 dp) partagent une rangée ; chaque rangée prend la hauteur de son plus grand élément → dossiers flottant au milieu de grands vides. → **Rendre les entrées `OpdsItem.Navigation` en pleine largeur** : `item(span = { GridItemSpan(maxLineSpan) }) { ListItem(headlineContent = …, leadingContent = AppIcon(AppSymbol.Folder…), trailingContent = AppIcon(ChevronRight)) }`.

- **[OpdsFeedScreen.kt : BookCard]** (l. 224) — *`Card(modifier = Modifier.clickable(…))`* : le `clickable` est appliqué **à l'extérieur** du clip de forme de la carte → ondulation rectangulaire qui dépasse les coins arrondis, pas d'état `pressed` de carte. Hauteurs irrégulières : titre `maxLines = 2` sans `minLines`, auteur optionnel, `DownloadControl` de hauteur variable (48 dp `IconButton` vs 16 dp texte). → **`Card(onClick = onOpenDetail, modifier = Modifier.semantics { onClick(label = "Voir la fiche…", action = null) })`** ; titre `minLines = 2`, auteur toujours composé, `DownloadControl` dans une `Box(Modifier.height(48.dp))`.

- **[OpdsFeedScreen.kt : FeedGrid]** (l. 140-150 + `OpdsViewModel.kt:232`) — *Échec de la page suivante invisible* : l'erreur de `loadMore` est écrite dans `state.error`, mais l'écran n'affiche l'erreur que si `items.isEmpty()` (l. 87). L'utilisateur voit la grille s'arrêter sans message ; le `LaunchedEffect` (clés `isLoadingMore`, `items.size`) relance alors la collecte, dont la première valeur `nearEnd = true` redéclenche immédiatement `onLoadNextPage` — boucle de requêtes tant que le réseau échoue. → **Ajouter un élément pleine largeur en pied de grille quand `state.error != null && items.isNotEmpty()`** : `Text(message) + TextButton("Réessayer")`, et ne relancer `onLoadNextPage` que sur ce bouton (ajouter `state.error == null` à la garde l. 141).

- **[OpdsFeedScreen.kt : OpdsFeedScreen]** (l. 89-94) et **[OpdsFeedScreen.kt : FeedError]** (l. 107-125) — état vide en texte seul ; erreur avec `AppIcon` sans taille ni teinte et message `error` non centré. → DS-16 / DS-17.

- **[CatalogDashboardScreen.kt : CatalogDashboardContent]** (l. 258) — *`Modifier.padding(12.dp)` sur la `LazyColumn`* au lieu de `contentPadding` : les cartes sont coupées 12 dp avant le bord pendant le défilement et l'effet de sur-défilement est décalé. → **`contentPadding = PaddingValues(InkToneSpacing.screenHorizontal)`**, retirer le `padding`.

- **[CatalogDashboardScreen.kt : CatalogDashboardContent]** (l. 233-253) — *État vide non défilable* : `Column(fillMaxSize, Center)` contenant un paragraphe + deux cartes de suggestion ; à `fontScale = 2` en paysage, la seconde suggestion sort de l'écran sans moyen de l'atteindre. Texte avec `\n` codé en dur. → `InkToneEmptyState` (DS-16) avec `verticalScroll`, titre « Aucun catalogue », message séparé.

- **[CatalogDashboardScreen.kt : CatalogCard]** (l. 315-322) — *Action destructive au même rang que l'édition* : `IconButton(Edit)` et `IconButton(Delete)` côte à côte sur chaque carte ; `AppSymbol.Article` sert d'icône à la fois aux catalogues (l. 307), aux dossiers (`OpdsFeedScreen.kt:198`) et au repli de couverture (`:243`). → Un seul `IconButton(MoreActions)` ouvrant un `DropdownMenu { Modifier, Supprimer }` ; icônes distinctes : catalogue = `AppSymbol.Cloud…`/bibliothèque distante, dossier = `Folder`, livre sans couverture = `CoverPlaceholder` de la bibliothèque (cohérence avec `BookCover`).

### 2.5 `feature:statistics`

- **[StatisticsScreen.kt : HistogramChart]** (l. 518) et **[Section2Charts]** (l. 348) — *Couleurs choisies sur le thème système, pas sur le thème de l'app* : `isSystemInDarkTheme()` ignore `AppThemeMode.LIGHT/DARK` (`Theme.kt:12`). Appareil en sombre + app forcée en clair → barres `#81C784` (vert pâle) sur fond clair ; l'inverse donne `#2E7D32` sur fond sombre. → `val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f`, puis DS-4.

- **[StatisticsScreen.kt : HistogramChart]** (l. 522) — *Ligne de base invisible en sombre* : `baselineColor = Color(0xFF242320)` fixe ; contraste sur la surface sombre `#1A202C` : **1,04:1**. Le repère « jour sans lecture » disparaît. → `MaterialTheme.colorScheme.outlineVariant`.

- **[StatisticsScreen.kt : HistogramChart]** (l. 507 `HISTOGRAM_LABEL_AREA_HEIGHT = 18.dp`) et **[HeatmapChart]** (l. 432 `Modifier.width(28.dp)`, l. 398 `HEATMAP_GRID_HEIGHT = 150.dp`) — *Graphiques à dimensions fixes en dp avec texte en sp* : à `fontScale = 1.5`, l'étiquette d'axe `labelSmall` (21 sp de hauteur de ligne) déborde de sa zone de 18 dp sur la légende ; « 14h » ne tient plus dans 28 dp. → Calculer ces dimensions en sp : `with(LocalDensity.current) { MaterialTheme.typography.labelSmall.lineHeight.toDp() + 4.dp }` ; colonne d'axe `Modifier.width(IntrinsicSize.Max)`.

- **[StatisticsScreen.kt : HeatmapChart / HistogramChart]** (l. 441, 569) — *Graphiques muets pour TalkBack* : deux `Canvas` sans `semantics`. → `Modifier.semantics { contentDescription = "Habitudes de lecture : pic ${peakLabel}…" }` et, pour l'histogramme, un résumé « 7 derniers jours : 3 h 20 dont 1 h 10 d'écoute ».

- **[StatisticsScreen.kt : légende]** (l. 633-642) — carrés de 10 dp + `labelSmall` : seul codage visuel vert/violet, indiscernable pour une deutéranopie (`#2E7D32` vs `#8E24AA` ≈ même luminance). → Ajouter un motif (hachures `PathEffect.dashPathEffect` sur la partie TTS) ou l'icône `AppSymbol.TtsListening` dans la légende et sur le segment.

---

## 3. Expérience de lecture & contrôles TTS (`feature:reader`)

### 3.1 Contraste du chrome de lecture — chiffré

Calcul sur les cinq thèmes intégrés, barre HUD = `lerp(fond, texte, 0.10)`, icônes = `accent @ 70 %` (`UnifiedControlPanel.kt:93 iconTint`) :

| Thème | Icônes HUD (`accent@0.7`/barre) | Bouton Lecture (icône `barSurface` sur `accent`) | Mot TTS (texte/`#FFEB3B`) |
|---|---|---|---|
| Papier Clair | **2,45:1** | 3,67:1 | 17,2:1 |
| Obsidienne | 5,51:1 | 10,0:1 | **1,22:1** |
| Sépia Vintage | **2,19:1** | 3,29:1 | 10,6:1 |
| Sauge & Olive | **1,81:1** | **2,43:1** | 9,0:1 |
| Noir Absolu AMOLED | 4,59:1 | 8,14:1 | **1,08:1** |

Seuil WCAG 1.4.11 (élément d'interface) : 3:1. Gras = sous le seuil.

- **[UnifiedControlPanel.kt : UnifiedControlPanel]** (l. 93) — *Neuf icônes sous 3:1 dans trois thèmes clairs sur cinq*. L'atténuation à 70 % de l'accent n'a pas de fonction (les icônes ne sont pas « secondaires », ce sont les seules commandes). → **`iconTint = ThemeColors.barContent(theme).copy(alpha = 0.87f)`** (texte du thème, déjà garanti lisible) et réserver `accentColor` aux états actifs (minuteur armé, mode courant). Contraste obtenu ≥ 7:1 dans les cinq thèmes.

- **[UnifiedControlPanel.kt : UnifiedControlPanel]** (l. 141-144) et **[TtsPillBar.kt]** (l. 117-123) — *Bouton Lecture sous 3:1 en Sauge (2,43:1)* : icône teinte `surfaceColor` sur conteneur `accent`. → Choisir la teinte d'icône par contraste : `if (contrast(background, accent) >= 3f) background else text` — `ContrastRatio.kt` existe déjà dans `core/designsystem`. Pour Sauge, foncer l'accent `#7C9070` → `#5E7252` dans `ReadingTheme.kt:63`.

- **[TtsPillBar.kt : TtsPillBar / TtsPillBarCollapsed]** (l. 67, 88, 173) — *La pilule TTS ignore le thème de lecture* : elle lit `MaterialTheme.colorScheme.surface` et `.primary`, mais elle est composée **hors** de tout `ReadingThemeScope` (`ReaderScreen.kt:1345-1380` ; le seul scope voisin, l. 1252, se referme sur `SelectionActionPopup`). Pendant la narration, page sépia + pilule aux couleurs du chrome (violet `#2C1E67`, ou couleur du fond d'écran avec Material You). Le `UnifiedControlPanel`, lui, reçoit les couleurs du thème de lecture : les deux états du même HUD n'ont pas la même palette. → **Envelopper le `Box` de la l. 1345 dans `ReadingThemeScope(state.resolvedTheme)`**, et passer `surfaceColor = ThemeColors.barSurface(theme)`, `accentColor = ThemeColors.accent(theme)` comme pour le panneau. Remplacer `PillAction` `contentColor = tint.copy(alpha = 0.7f)` (l. 273) par la règle du point précédent.

- **[TtsPillBar.kt : TtsPillBar]** (l. 74, 93) — *Débordement sur écran étroit* : `padding(horizontal = 32.dp)` + 4×48 dp + 56 dp + 2×4 dp + 16 dp de padding interne + onde ≈ 13 dp = **≈ 349 dp** de contenu fixe. Un téléphone de 360 dp en « Taille d'affichage : grande » (≈ 320 dp utiles) rogne le bouton « Chapitre suivant » — les `IconButton.size(48.dp)` ne rétrécissent pas. → `padding(horizontal = 16.dp)` et `Modifier.widthIn(max = 400.dp)` sur la `Surface`, onde déplacée **dans** le bouton Lecture (badge `Alignment.TopEnd`, comme `TtsPillBarCollapsed` l. 204-213).

### 3.2 Surcharge et redondance des contrôles

- **[UnifiedControlPanel.kt : UnifiedControlPanel]** — *Dix commandes icône-seule, sur deux rangées, sans libellé* (`SecondaryAction`, l. 204-230, libellés retirés « lot HUD »). Trois sont ambiguës : « Thème » (l. 150) **fait défiler** le thème au lieu d'ouvrir un choix — rien n'annonce l'effet ; « Haut-parleur » (l. 180) ouvre en réalité le panneau Voix/Vitesse ; « Mode » bascule pages/défilement sans confirmation. `SecondaryAction` n'a pas de `Role.Button` (`.clickable(onClick = onClick)` l. 219) : TalkBack ne dit pas « bouton ». → (1) `.clickable(role = Role.Button, onClickLabel = …)` ; (2) libellés `contentDescription` d'action : « Thème suivant : Sépia Vintage », « Voix et vitesse », « Passer en mode défilement » ; (3) **réduire la rangée basse à 4 entrées** en déplaçant « Luminosité » dans le panneau « Réglages du texte » (`ReaderSettingsPanel`, qui contient déjà marges, interligne, police) ; (4) libellé `labelSmall` sous chaque icône quand `fontScale ≤ 1.3` — la charge cognitive d'icônes sans texte pour 10 actions est supérieure au gain d'épure.

- **[ReaderTtsPanel.kt : ReaderTtsPanel]** (l. 95-133) — *Triple redondance* : phrase précédente/suivante et Lecture/Pause existent déjà dans `TtsPillBar` **et** `UnifiedControlPanel`. Le compteur « Phrase 412 / 3891 » (l. 105) n'est pas une information exploitable par un auditeur. Le panneau n'a **pas de `verticalScroll`** (seul des 5 panneaux du lecteur dans ce cas) alors que `skipPartiallyExpanded = true` : à `fontScale = 2` sur un petit écran, « Ajouter une règle de prononciation » sort de la feuille. → **Supprimer les deux premières rangées** ; garder Voix · Vitesse · Règles ; y ajouter le **minuteur de sommeil** (aujourd'hui un bouton séparé du HUD, `UnifiedControlPanel.kt:171-176`) puisque c'est un réglage de narration ; ajouter `Modifier.verticalScroll(rememberScrollState())` sur la `Column` l. 83.

- **[ReaderTopBar.kt : ReaderTopBar]** (l. 37-98) — barre réduite à Retour + titre/auteur (`titleSmall` 14 sp, auteur `bodySmall` à 75 % d'opacité). Rien à retirer ; en revanche, l'action « marque-page sur cette page » (la plus fréquente d'un e-reader) n'est accessible que via le panneau Marque-pages (2 taps + choix). → `IconButton(AppSymbol.Bookmark, selected = pageHasBookmark)` en action de fin de barre.

### 3.3 Immersion

- **[StatusLineBar.kt : StatusLineBar]** (l. 60-74 ; appel `ReaderScreen.kt:1524-1525`) — *Bandeau opaque permanent* : `backgroundColor = ThemeColors.barSurface(theme)` est passé par l'appelant alors que le défaut du composable est `Color.Transparent` ; c'est le seul élément de chrome jamais masqué, et il découpe le bas de chaque page par un aplat teinté. Texte `labelSmall` 10 sp à 100 % d'opacité, donc aussi saillant que le texte du livre en luminance. → **Fond transparent quand le HUD est masqué** (`backgroundColor = if (chrome.isHudVisible) barSurface else Color.Transparent`), texte `labelMedium` à `contentColor.copy(alpha = 0.6f)` (≥ 4,5:1 dans les 5 thèmes vu les ratios texte/fond ≥ 9:1, sauf à reverifier pour un thème personnalisé via `ContrastRatio.kt`). Option dans `ReaderSettingsPanel` : « Afficher l'heure » (l'horloge système est déjà masquée par le mode immersif, la doublonner est un choix, pas une obligation).

- **[ReaderScreen.kt : ReaderTopBar gate]** (l. 662) — la barre du haut disparaît pendant la narration mais la `StatusLineBar` reste : cohérent. Pas de changement.

- **[ThemeColors.kt / ReadingTheme.kt : PAPIER_CLAIR, OBSIDIENNE]** (`ReadingTheme.kt:38-48`) — *Contraste maximal 21:1 (noir pur sur blanc pur, blanc pur sur noir pur)* pour les deux thèmes par défaut du cycle (`CYCLE`, l. 104). Sur OLED, le blanc pur sur noir pur produit un halo (« halation ») marqué pour les lecteurs astigmates, et le blanc `#FFFFFF` est la luminance maximale de l'écran en lecture longue. → Papier Clair : fond `#FBFAF7`, texte `#1C1B1A` (≈ 17:1) ; Obsidienne : texte `#E6E3DE` (≈ 16:1). Conserver « Noir Absolu AMOLED » pour qui veut le noir pur. Les thèmes intégrés sont résolus par `id` depuis le code : changer leurs valeurs n'exige pas de migration.

### 3.4 Largeur de colonne et grands écrans

- **[ReaderComfort.kt : readerMarginFor]** (l. 28-32) et **[ReaderScreen.kt]** (l. 716) — *Aucune limite de longueur de ligne* : marges 8/16/32 dp quelle que soit la largeur ; `LocalWindowSizeClass` n'est jamais lu (DS-20). Sur tablette ou téléphone pliable déplié (~840 dp), à 18 sp, une ligne dépasse 90 caractères — au-delà de la plage de confort de 45-75. → `val maxMeasure = 640.dp ; val margin = max(readerMarginFor(step), (areaWidthDp - maxMeasure) / 2)` calculé **une seule fois** dans `ReaderScreen` et transmis à la pagination et au rendu (contrainte déjà documentée l. 712-715).

### 3.5 Ce qu'il faut supprimer ou masquer

1. `ReaderTtsPanel` : rangées navigation de phrase + Lecture/Pause (l. 95-133).
2. `UnifiedControlPanel` : bouton « Luminosité » (l. 196-198) → déplacé dans `ReaderSettingsPanel`.
3. `TtsPillBar` : `TtsSoundWave` comme élément de rangée (l. 141-143) → badge sur le bouton Lecture.
4. `StatusLineBar` : fond opaque hors HUD.
5. `BookProgressBar` du panneau (`UnifiedControlPanel.kt:106-108`) **doublonne** le pourcentage de la `StatusLineBar` visible juste en dessous : la conserver seulement si elle devient un curseur de navigation (`Slider` « Aller à … % »), sinon la retirer.

---

## 4. Écrans non couverts par la première passe

### 4.0 Transversal : le violet `primary` sombre est illisible comme couleur de texte

- **[Color.kt : InkToneDarkColorScheme]** (l. 48) — `primary = #7661D1`. Le commentaire d'`OnboardingScreen.kt:69-70` le dit déjà : cette teinte est « sous le seuil WCAG AA texte ». Or M3 l'utilise **par défaut** comme couleur de texte : tous les `TextButton` (« Annuler », « Enregistrer », « Supprimer »… de chaque dialogue), `OutlinedButton`, liens, onglets actifs. Et le code l'applique explicitement à du texte : titres de section des Réglages (`SettingsScreen.kt:666`), valeurs des lignes de réglage (`:693`), « Connecté » (`SyncConfigurationScreen.kt:284,391`), « (Cet appareil) » (`:667`), titre du livre dans les résultats de recherche (`SearchScreen.kt:131`), pourcentage de `ResumeReadingCard` (`LibraryScreen.kt:1059`), minuteur « Actif — … » (`SleepTimerPanel.kt:96`). Contrastes calculés : **3,88:1** sur `background #0F1419`, **3,01:1** sur la surface de dialogue (baseline `#2B2930`), 3,58:1 sur `surfaceContainerLow`. Seuil texte : 4,5:1. → **`primary = #C8BFFF`, `onPrimary = #2C1E67`** en sombre (contraste 8,45:1 sur dialogue ; 8,3:1 pour `onPrimary` sur `primary`). Les barres d'application peintes en `primary` (DS-18) deviennent alors lavande clair avec texte violet foncé : si la marque veut garder une barre violet saturé en sombre, la peindre en `primaryContainer #2C1E67` + `onPrimaryContainer` (et non en `primary`), ce qui se règle dans `InkToneTopAppBarColors()` (DS-18) une seule fois. Ajouter au test de DS-1 : `contrast(primary, surfaceContainerHigh) ≥ 4.5` pour les deux schémas.

### 4.1 `feature:settings` — `SettingsScreen.kt`

**Architecture de l'information.** Sept cartes dont les titres ne disent pas ce qu'elles contiennent :

| Carte actuelle | Contenu réel | Problème |
|---|---|---|
| « Présets rapides » (l. 215) | 2 interrupteurs | « Préset » n'est pas français (« préréglage ») ; « Mode sombre » double la ligne « Thème » de la carte suivante |
| « Lecture » (l. 245) | moteur, voix, téléchargement, vitesse, intonation, extrait | Ne contient **que** de la narration ; les réglages de lecture visuelle sont ailleurs (panneau Aa du Lecteur) |
| « Appareil » (l. 338) | thème de l'interface, couleurs dynamiques, animations, rapports de crash | Rien n'y concerne « l'appareil » |
| « Performance & bien-être » (l. 500) | objectif quotidien, repos oculaire | Aucune performance |
| « Dictionnaire phonétique (n) » (l. 948) | règles de prononciation | Troisième nom pour la même chose (« Règles de prononciation » dans `InkToneNavHost.kt:484`, « Ajouter une règle de prononciation » dans `ReaderTtsPanel.kt:168`) |
| « À propos » (l. 527) | une ligne « InkTone — Voir » | Carte entière pour un lien déjà présent dans le tiroir |

→ **Regrouper en 5 sections** : **Narration** (voix, vitesse, intonation, voix naturelle à télécharger, extrait, règles de prononciation en une ligne « Règles de prononciation · 3 » qui ouvre l'écran dédié) · **Apparence** (thème de l'interface, couleurs dynamiques, réduire les animations, profil Accessibilité) · **Habitudes de lecture** (objectif quotidien, repos oculaire) · **Données** · **Confidentialité** (rapports de plantage). Supprimer la carte « À propos » (le tiroir y mène) et le préréglage « Mode sombre » (doublon de Thème : Sombre). Garder « Accessibilité » comme **bouton** « Appliquer le profil Accessibilité » plutôt qu'un interrupteur dont l'état se désactive tout seul dès qu'un des cinq réglages bouge (l. 205-213) — un interrupteur qui change sans action de l'utilisateur est déroutant.

**Textes.**

- **[SettingsScreen.kt : ligne « Moteur de synthèse »]** (l. 247, valeurs l. 1107-1113, description l. 1116-1121) — Valeurs « Sherpa-ONNX (UPMC) », « Edge (cloud) » ; dialogue titré « Moteur TTS » (l. 534) alors que la ligne dit « Moteur de synthèse ». Nom de bibliothèque logicielle et nom de modèle exposés. → Valeurs : **« Voix naturelle (hors ligne) »**, **« Voix du téléphone »**, **« Voix en ligne (Microsoft) »** ; titre du dialogue = libellé de la ligne. Descriptions courtes, sans `·` en chapelet : « Surlignage mot à mot. » / « Surlignage mot à mot si le moteur du téléphone le permet. » / « Connexion requise ; bascule sur une voix locale hors ligne. »
- **[SettingsScreen.kt : VoiceDownloadRow]** (l. 790-830) — Trois textes pour une action : description « Voix neuronale locale (Jessica & Pierre). La lecture reste disponible sans cela. », bouton « Télécharger une voix neuronale », dialogue « Moteur Sherpa-ONNX (voix UPMC upmc-medium — Jessica & Pierre) : environ 183 Mo au total (voix 80 Mo + alignement mot à mot 102 Mo). Téléchargé une seule fois, réutilisable hors ligne ensuite. » (l. 827-829). « Neuronale » est un terme d'ingénierie ; le détail 80 + 102 Mo n'aide aucune décision. → Ligne : titre « Voix naturelle », sous-titre « Jessica et Pierre · 183 Mo » ; bouton « Télécharger ». Dialogue : « Télécharger la voix naturelle ? » / « 183 Mo, une seule fois. Elle fonctionne ensuite sans connexion et surligne chaque mot prononcé. » Même vocabulaire dans la proposition du Lecteur (`ReaderScreen.kt:1860-1862`, « Voix neuronale disponible » → « Voix naturelle disponible »).
- **[SettingsScreen.kt : Dossier des modèles]** (l. 414-440) — Ligne non interactive qui affiche un chemin absolu (`/data/user/0/…/files/…`), avec un cadenas « Lecture seule ». Aucune décision possible pour l'utilisateur. → **Supprimer la ligne** (l'information a sa place dans le diagnostic copiable d'« À propos »).
- **[SettingsScreen.kt : Exporter / Importer]** (l. 448, 455, 585-589) — Sous-titre d'export de 110 caractères (énumération de 7 types de données) ; dialogue d'import de **5 phrases / 70 mots**. → Export : « Signets, notes, positions et réglages. Les livres ne sont pas inclus. » Import, dialogue : « Les signets et notes du fichier s'ajoutent aux vôtres. Les positions de lecture et les thèmes du fichier remplacent ceux de l'appareil. » (les deux faits qui comptent ; supprimer « Les éléments liés à un livre absent… sont ignorés », déjà dit par le résultat d'import).
- **[SettingsScreen.kt : dataOperationResultText]** (l. 634-636) — « 3 élément(s) restauré(s). 2 ignoré(s) (référencent un livre absent de la bibliothèque). » : pluriels à parenthèses, « référencent » technique. → `pluralStringResource` ; « 2 éléments concernaient des livres absents de la bibliothèque. »
- **[SettingsScreen.kt : préréglage Accessibilité]** (l. 227) — « OpenDyslexic · 24 sp · … » : `sp` est une unité de développeur. → « Police adaptée à la dyslexie, grand texte, animations réduites, vue en liste ».
- **[SettingsScreen.kt : « Rapports de crash »]** (l. 390) — anglicisme. → « Rapports de plantage » (la description, elle, est exemplaire : à conserver mot pour mot).
- **[SettingsScreen.kt : « Thème »]** (l. 343) — même mot que le bouton « Thème » du Lecteur, qui change le thème **de lecture**. → « Thème de l'interface » (c'est déjà le titre du dialogue, l. 557).

**Composants et espacements.**

- **[SettingsScreen.kt : SettingRow / ToggleSetting / ActionRow]** (l. 689, 723, 862) — `Text(label)` sans style hérite de `bodyLarge` **18 sp** (DS-8) alors que la valeur est en `bodyMedium` 14 sp : les libellés des Réglages sont plus gros que les titres de section (`titleSmall` 14 sp, l. 665). → Réutiliser `ListItem` M3 (`headlineContent` `bodyLarge` 16 sp après DS-8, `supportingContent` `bodyMedium`, `trailingContent`), qui fixe aussi les hauteurs (56/72/88 dp) et les marges (16 dp) : les 5 composants maison (`SettingRow`, `ActionRow`, `PresetRow`, `ToggleSetting`, `StepperSetting`) disparaissent. Les marges deviennent 16 dp écran + 16 dp ligne au lieu de 16 + 20.
- **[SettingsScreen.kt : PickerDialog]** (l. 1137-1148) — Lignes `.clickable` sans `Role.RadioButton` ni `selectableGroup()` : TalkBack ne dit ni « sélectionné » ni « 1 sur 3 ». `confirmButton = {}` vide. → `Modifier.selectableGroup()` sur la `Column`, `Modifier.selectable(selected, role = Role.RadioButton)` sur chaque ligne, `RadioButton(onClick = null)`, `heightIn(min = 48.dp)`.
- **[SettingsScreen.kt : PronunciationRuleRow]** (l. 979-991) — `originalText → replacementText` + badge sur **une** `Row` sans `weight` ni `maxLines` : une expression régulière longue écrase le remplacement caractère par caractère (même défaut que celui corrigé sur le stepper, commenté l. 875-880). Trois cibles interactives imbriquées (ligne cliquable, interrupteur, corbeille). → Deux lignes : `Text(original, maxLines = 1, overflow = Ellipsis)` puis `Text("→ $replacement", bodySmall, onSurfaceVariant, maxLines = 1)` ; corbeille déplacée dans le dialogue d'édition (un seul geste destructif par écran, et déjà confirmé).

### 4.2 `feature:sync` — `SyncConfigurationScreen.kt`

- **[SyncConfigurationContent]** (l. 200-221) — **Pas de `verticalScroll`.** Trois cartes, dont WebDAV avec trois champs de saisie et un bouton : dès que le clavier s'ouvre (ou à `fontScale ≥ 1,3` sur un 360 dp), « Tester et connecter » et la carte « Fichier local » sont hors écran sans moyen de défiler. → `Modifier.verticalScroll(rememberScrollState()).imePadding()` sur la `Column`.
- **[ProfileHeader]** (l. 588-592) — **Texte faux** : « Google Drive actif » codé en dur, affiché aussi pour un compte WebDAV. Avec Google, `accountLabel = "Compte Google connecté"` (`SyncAuthViewModel.kt:62`) : l'en-tête affiche une pastille « C », « Compte Google connecté », « Google Drive actif » — trois fois la même information. → Libellé dérivé de `account.provider` (« Google Drive » / « WebDAV · ${hôte} ») ; pastille = icône du fournisseur, pas l'initiale d'une phrase.
- **[DeviceRow]** (l. 682) — Corbeille « Retirer de la liste » proposée **aussi sur la ligne de l'appareil courant**. → Masquer l'`IconButton` quand `isCurrent`. Le point de fraîcheur (l. 677-680, 8 dp) est le seul porteur de « vu récemment » : information portée par la couleur seule → retirer le point, « Vu il y a 3 h » suffit.
- **[StatusBadge / LocalBackupCard]** (l. 479, 499) — « ACTIF », « INACTIF », « AUTONOME » en capitales `labelSmall` 10 sp. « AUTONOME » ne veut rien dire pour l'utilisateur ; « ACTIF » double « Connecté » affiché juste en dessous (l. 282, 391). → Supprimer le badge ; état = bouton (« Se connecter » / « Déconnecter ») + ligne « Connecté à … ».
- **[GoogleDriveCard]** (l. 305-316) — Quand OAuth n'est pas configuré dans le build : phrase **en rouge erreur** + bouton désactivé, à chaque visite. Ce n'est pas une erreur de l'utilisateur, c'est une fonctionnalité absente. → Ne pas composer la carte (`if (!isConfigured) return`).
- **Textes** : titre « Configuration Sync » (l. 102) → « Synchronisation » dans les deux états ; « Connexion au service cloud... » / « Synchronisation en cours... » (l. 179, 613) : trois points au lieu de « … » ; « Dernière synchro » (l. 601) → « Dernière synchronisation » ; « Export/import chiffré, indépendant du cloud — géré depuis Réglages. » (l. 486) → « Sauvegarde chiffrée dans un fichier, sans compte en ligne. » + bouton « Ouvrir dans les Réglages ».
- **Espacements** : cartes à 16 dp internes, Réglages à 20 dp, titres de carte `titleMedium` + `FontWeight.Bold` (l. 261, 381, 476, 627, 748) alors que les Réglages utilisent `titleSmall` primaire hors carte. Deux écrans voisins (Réglages ↔ Sync, liés par « Gérer dans Réglages ») ont deux grammaires visuelles. → Même composant de section que §4.1.

### 4.3 `feature:onboarding` — `OnboardingScreen.kt`

- **Textes de marque vagues, fonction principale absente** — « Une expérience de lecture unifiée qui s'adapte à votre rythme » (l. 165), « pour un confort visuel absolu » (l. 195), « commencez l'expérience InkTone » (l. 261). Aucun écran ne dit ce qui distingue InkTone : la voix qui suit le texte mot à mot, et la reprise à l'oreille là où les yeux se sont arrêtés. Rien ne dit **quels fichiers** importer. Proposition (en respectant la règle des capacités TTS : le surlignage mot à mot dépend de la voix) :
  1. « Bienvenue sur InkTone » — « Lisez vos livres, ou écoutez-les : la voix reprend exactement là où vous vous êtes arrêté. »
  2. « Conçu pour votre confort » → « Lire et écouter » — « **Votre mise en page** · Thème, police, taille et marges, réglables sans quitter le livre. » / « **Une voix qui lit pour vous** · Hors ligne. Avec la voix naturelle, chaque mot prononcé est surligné. »
  3. « Ajoutez votre premier livre » — « EPUB, PDF ou TXT depuis votre téléphone, ou depuis un catalogue en ligne. » Bouton **« Importer un livre »** qui termine l'onboarding **et** ouvre le sélecteur, plus un `TextButton` « Plus tard ». Aujourd'hui « Commencer » mène à une bibliothèque vide dont le bouton dit « Importer votre premier livre » : un écran de trop.
- **[WelcomeCard / FeaturesCard / ReadyCard]** (l. 150, 177, 232) — `Column(fillMaxSize, Center)` sans défilement dans une carte de hauteur fixe. Page 3 à `fontScale = 2` : 140 dp d'illustration + titre `headlineMedium` sur 2-3 lignes + paragraphe + bouton + 64 dp d'espaces → **[à confirmer sur appareil]** le bouton « Commencer » sort de la carte, et c'est la seule sortie de l'onboarding avec « Passer ». → `verticalScroll` dans chaque page, illustration réduite à 120 dp quand `fontScale > 1.3`.
- **[OnboardingScreen]** (l. 116-137) — « Passer » (haut) et « Suivant » (bas) sont posés **par-dessus** la carte, l'indicateur de pages aussi, à 24/32 dp des bords écran : ils chevauchent le contenu de la carte dès que le texte s'allonge. L'indicateur n'a pas de `semantics` (« Page 2 sur 3 »). → Barre basse hors carte : `Row { TextButton("Passer"); Spacer(weight); Indicators; Spacer(weight); TextButton("Suivant") }`, la carte prenant `weight(1f)` au-dessus.
- **[WelcomeCard]** (l. 157) — `contentDescription = "Icône InkTone"` sur une image décorative : TalkBack lit « Icône InkTone » avant « Bienvenue sur InkTone ». → `null`.
- **[BodyText]** (l. 288) — `bodyLarge.copy(fontSize = 15.sp, lineHeight = 24.sp)` : taille hors échelle. → `bodyLarge` (16 sp après DS-8). `accentColor()` (l. 76) et `isDark` (l. 244) lisent `isSystemInDarkTheme()` : même défaut que STAT-1 quand l'app est forcée en clair/sombre.

### 4.4 `feature:search` — `SearchScreen.kt`

- **[highlightSnippet]** (l. 145-161) — **Le terme trouvé n'est pas surligné quand il porte un accent.** Le moteur ignore accents et casse (`RoomSearchServiceTest.kt:108`), le surlignage ne compare qu'en `lowercase()` : chercher « eleve » trouve « élève » mais n'en surligne rien. → Normaliser les deux chaînes (`Normalizer.Form.NFD` + suppression des diacritiques) **en conservant la table d'index** vers la chaîne d'origine pour poser le `SpanStyle`. Test JVM : « eleve » surligne « élève ».
- **[highlightSnippet]** (l. 154) — Jaune `#66FFEB3B` fixe : 4,32:1 en thème sombre (texte `onSurface` sur jaune 40 % composé sur `#0F1419`), et même défaut de conception que P0-1. → `MaterialTheme.colorScheme.tertiaryContainer` + `onTertiaryContainer`, ou `SpanStyle(fontWeight = Bold, background = primary.copy(alpha = 0.16f))`.
- **[SearchResultItem]** (l. 124-138) — Un résultat = titre du livre (recherche globale) + extrait. **Aucune indication de position** : en recherche dans un livre, 40 résultats indiscernables. Pas de marge horizontale propre (collés au bord du champ), pas de séparateur, pas de nombre de résultats. → `ListItem(overlineContent = "Chapitre ${chapterIndex + 1}" ou titre de section, headlineContent = extrait, supportingContent = titre du livre en recherche globale)` ; en-tête « 40 résultats » (`liveRegion = Polite`).
- **Textes redondants** : titre de barre « Rechercher dans ce livre » (`InkToneNavHost.kt:329`) + étiquette du champ « Rechercher dans ce livre » (l. 74) + placeholder « Rechercher... » (l. 73). Trois fois la même chose ; trois points. Le seuil de 2 caractères (l. 91) n'est annoncé nulle part : taper « a » ne fait rien. → Supprimer l'étiquette ; placeholder « Mot ou expression » ; sous 2 caractères, `supportingText` « Au moins 2 caractères ».
- **Spinner** (l. 86-88) — `CircularProgressIndicator` aligné à gauche sous le champ. → `LinearProgressIndicator(Modifier.fillMaxWidth())` collé sous le champ, qui ne décale pas la liste.

### 4.5 Écrans secondaires déjà dans le périmètre mais non lus pour leur texte

- **[ThemeGalleryScreen.kt]** — Titre « Galerie de thèmes » + sous-titre « Personnalisation du rendu du livre » (l. 78-80) : le sous-titre répète le titre en jargon. « Appui long pour tester » (l. 102) : geste caché annoncé par un texte permanent. Chevron « Appliquer » (l. 336) : l'icône chevron signifie « ouvrir », pas « appliquer ». → Supprimer le sous-titre ; tap = appliquer avec aperçu immédiat (le lecteur peut revenir en arrière), pas d'appui long.
- **[ThemeStudioScreen.kt]** — Bouton « Sauvegarder » (l. 94) alors que partout ailleurs « Enregistrer ». Indicateur « WCAG AAA (7,2:1) » / « WCAG AA » (l. 274-276) : norme technique. → « Très lisible », « Lisible », « Peu lisible », le ratio en `bodySmall` derrière. « Accent & Progression » (l. 124) → « Couleur d'accent ».
- **[core/ui/AboutScreen.kt]** — Paragraphe de 6 lignes (l. 112-117) mêlant promesse et architecture (« narration TTS neuronale synchronisée mot à mot », « catalogues OPDS ») ; tuiles « Local par défaut · Inférence CPU », « Vie Privée · Stockage isolé », « Hors-Ligne · Services en ligne optionnels » (l. 197-210) ; « Architecture Tech & Licences » (l. 322). Diagnostic copiable seulement par **appui long** sur la version, annoncé par un snackbar au tap (l. 101) : geste caché. → Une phrase (« Lisez et écoutez vos livres, sur votre téléphone, sans compte. ») ; tuiles « Fonctionne hors ligne », « Vos livres restent sur l'appareil » ; section « Licences » ; bouton visible « Copier les informations de diagnostic ». « Email pré-rempli » (l. 306) → « E-mail prérempli ».
- **[LibraryScreen.kt : tiroir]** (l. 319) — Accroche « Votre compagnon de voyage » : hors sujet pour un lecteur (aucune notion de voyage dans l'app). → Supprimer, ou « Lire et écouter ».
- **[LibraryScreen.kt : feuille « Actions »]** (l. 604-622) — Sept entrées au même rang, dont trois actions de **maintenance** (« Couverture par défaut », « Reconstruire les couvertures ») et un gadget (« Ouvrir un livre au hasard »). « Couverture par défaut » ouvre un dialogue « Réinitialiser les couvertures ? » : le libellé ne dit pas l'action. « Synchroniser avec le cloud » est proposé **même sans compte configuré**. → Feuille réduite à : Importer (si pas de FAB, LIB-7), Rechercher dans les livres, Synchroniser (seulement si un compte est lié). Couvertures → Réglages › Données, libellés « Régénérer les couvertures » / « Rétablir les couvertures d'origine ».
- **[OpdsFeedScreen / CatalogDashboardScreen]** — Étiquettes de champ trop longues pour un `OutlinedTextField` : « Nom d'utilisateur (laisser vide pour conserver) » (`CatalogDashboardScreen.kt:440`) est tronquée une fois le champ focalisé (l'étiquette flottante est sur une ligne). « URL racine » (l. 433). → Étiquette « Nom d'utilisateur », consigne dans `supportingText` ; « Adresse du catalogue ». Titre « Catalogues OPDS » (l. 107, tiroir `LibraryScreen.kt:364`) → « Catalogues en ligne » (OPDS reste dans l'aide du dialogue d'ajout).
- **[StatisticsScreen.kt]** — KPI « Visuel » / « TTS » (l. 214, 218), légende « Écoute TTS » (l. 642) ; « Série en cours · régularité en construction / modérée / élevée » (`StatisticsViewModel.kt:146-148`) : jugement chiffré sans chiffre. Export « Format JSON — Données brutes d'événements » (l. 767-768). → « Lecture » / « Écoute » ; « 4 jours d'affilée » (le chiffre suffit) ; « Tableur (CSV) » / « Données complètes (JSON) ».
- **[ReaderSettingsPanel.kt]** — Polices « Serif », « Sans-serif », « Empattée FR », « Dyslexie », « Système » (l. 315-319) : « serif » **est** « empattée » — deux choix au nom synonyme. Pire, d'après `ThemeColors.kt:62-64`, « Système » (`FontFamily.Default`) et « Sans-serif » (`FontFamily.SansSerif`) se résolvent **tous deux** en Roboto sur Android : deux options qui rendent le même texte. Section « Auto-scroll » (l. 277). → Quatre options : « Police du téléphone », « Empattée » (`Serif`), « Source Serif », « OpenDyslexic » — retirer `SANS_SERIF` de la liste proposée (garder la valeur du domaine pour les préférences existantes, résolue comme `DEFAULT`) ; chaque option rendue dans sa propre police ; « Défilement automatique ».
- **[ReaderTtsPanel.kt]** — Titre « Contrôle vocal » (l. 89) : évoque la commande vocale (parler à l'app). → « Narration ».
- **[ReaderScreen.kt]** — Snackbar « Renvoi suivi » (l. 281) → « Note de bas de page ouverte » ; dialogue « Note sur ce signet » avec bouton « Plus tard » (l. 2021-2041) : on ne reporte pas une note facultative, on la passe → « Passer ». Bouton « Retour à la bibliothèque » (l. 1969) → « Bibliothèque ».
- **[EyeRestReminderDialog.kt]** (l. 30) — « dans ${countdownSeconds}s » → « dans 10 s » (espace, voir §5.4).
- **[SleepTimerPanel.kt]** (l. 80) — `Column` sans `verticalScroll` contenant puces, roue de durée et section repos oculaire. **[à confirmer sur appareil]** à `fontScale = 2`. Le repos oculaire y est réglable **et** dans les Réglages (§4.1) avec deux libellés (« Intervalle » / « Intervalle de pause ») : un seul endroit suffit — le Lecteur, où l'on en a besoin.

---

## 5. Contenu, terminologie et densité (transversal)

### 5.1 Un même objet, plusieurs noms

| Objet | Noms trouvés dans l'app | Nom à retenir |
|---|---|---|
| Repère de page | « Marque-pages et notes » (tiroir, `LibraryItemsScreen.kt:124`, `BookmarkPanel.kt:179`), « Signets » (onglet `BookmarkPanel.kt:81`, filtre `LibraryItemsScreen.kt:258`), « Signet ajouté » (`ReaderScreen.kt:266`), « Marquer cette page » / « Page marquée — retirer » | **Signet** partout (déjà choisi pour l'onglet, plus court) : « Signets et notes », « Signet ajouté », « Ajouter un signet » / « Retirer le signet » |
| Synthèse vocale | Narration, TTS, Écoute TTS, Contrôle vocal, Haut-parleur, voix neuronale, Moteur TTS, Moteur de synthèse | **Narration** pour l'activité (« Écouter », « Narration en pause »), **Voix** pour le réglage. « TTS » jamais visible |
| Réglages | « Réglages » (titre d'écran, `ReaderTtsPanel` « Changer de voix dans les Réglages », Sync « Gérer dans Réglages »), « Paramètres » (tiroir `LibraryScreen.kt:394`), « Réinitialiser les paramètres » | **Réglages** |
| Statistiques | « Statistiques de lecture » (tiroir), « Statistiques » (titre) | « Statistiques » |
| Recherche plein texte | « Rechercher dans le texte des livres » (feuille), « Rechercher dans les livres » (titre), « Rechercher dans vos livres » (champ) | « Rechercher dans les livres » |
| Étiquette | « Tags » (`LibraryTitleFlyout.kt:63`, placeholder « Titre, auteur, série, tag… ») | « Étiquettes » |
| Filtres d'état | « Non lu » / « Terminé » (`LibraryFilterDialog.kt:51-53`), « Non lus » / « Terminés » (`LibraryScreen.kt:1103-1105`) | Pluriel (ce sont des ensembles de livres) |
| Valider un formulaire | « Enregistrer », « Sauvegarder » (Studio), « Valider » (objectif, minuteur), « Appliquer », « OK » | **Enregistrer** (crée/modifie une donnée), **Appliquer** (réglage visuel), **OK** (prendre acte) — jamais « Sauvegarder » (réservé à la sauvegarde de données) |
| Livre | « Publication introuvable. » (`ReaderViewModel.kt:781`), « Ouvrage supprimé » (`LibraryItemsScreen.kt:390`) | **Livre** |

→ Consigner ce glossaire dans `docs/` (une table, 20 lignes) et le citer dans `CONTRIBUTING.md` ; c'est aussi la base des futures ressources de chaînes.

### 5.2 Messages d'erreur techniques montrés tels quels

Huit chemins affichent `exception.message` (texte anglais de bibliothèque, chemin de fichier ou code HTTP) directement à l'utilisateur :
`SettingsViewModel.kt:278` (aperçu de voix), `SettingsScreen.kt:794` (« Échec : ${progress.message} »), `PlaybackOrchestrator.kt:686`, `LibraryViewModel.kt:302`, `StatisticsViewModel.kt:195`, `OpdsViewModel.kt:97` (`$cause`), `LibraryScreen.kt:1256` (échec de synchro), `DataOperationResult.ImportFailed/ExportFailed.message` (`SettingsScreen.kt:632,639`). S'y ajoutent des textes rédigés en jargon : « Erreur de parsing inconnue. », « Format non supporté : ${result.format} » (`ReaderViewModel.kt:978-979`), titre « Erreur » seul (`LibraryScreen.kt:1232`).
→ Chaque ViewModel traduit ses échecs en **message utilisateur fermé** (ce qui s'est passé + ce qu'on peut faire : « Ce fichier n'a pas pu être ouvert. Il est peut-être endommagé. ») et journalise le détail technique. Le message d'exception ne quitte jamais la couche ViewModel ; le diagnostic copiable d'« À propos » suffit pour le support.

### 5.3 Textes trop longs ou inutiles

Règle proposée : **sous-titre de ligne ≤ 60 caractères, corps de dialogue ≤ 2 phrases**, information unique.

| Où | Longueur | Correction |
|---|---|---|
| Import de sauvegarde (`SettingsScreen.kt:585`) | 5 phrases | §4.1 |
| Téléchargement de voix (`SettingsScreen.kt:827`, `ReaderScreen.kt:1862`) | 3 phrases, noms de modèles | §4.1 |
| Export (`SettingsScreen.kt:448`) | 110 car. | §4.1 |
| « À propos » (`AboutScreen.kt:112`) | 6 lignes | §4.5 |
| Description du moteur système (`SettingsScreen.kt:1118`) | 105 car. | §4.1 |
| Bandeau d'échec de synchro auto (`SyncConfigurationScreen.kt:563`) « … Réessayez manuellement ci-dessous. » | renvoi spatial | « La synchronisation automatique a échoué. » + bouton « Réessayer » **dans** le bandeau |
| Bibliothèque vide filtrée (`LibraryScreen.kt:1196`) « Aucun livre de votre bibliothèque ne correspond au filtre choisi. » | redit le titre « Aucun livre dans ce filtre » | supprimer le message, garder le titre + « Afficher tous les livres » |
| Récents vides (`RecentsScreen.kt:117`) « …récente, ouvrez un livre… » | virgule entre deux phrases | « Aucune lecture récente. » + bouton (DS-16) |
| Retrait d'un livre (`BookActionsSheet.kt:124`) | correct mais n'indique pas si le **fichier** est effacé | « Le livre, ses signets et ses notes seront supprimés de l'app. » |

Textes à supprimer purement : sous-titre de la Galerie, accroche du tiroir, compteur « Phrase 412 / 3891 » (déjà §3.2), badges ACTIF/INACTIF/AUTONOME, ligne « Dossier des modèles », « Appui long pour tester ».

### 5.4 Typographie française et casse

- **Casse « titre » anglaise** dans des titres français : « Mes Thèmes Personnalisés », « Confort & Accessibilité » (`ThemeGalleryScreen.kt:120,135`), « Studio de Thème » (`ThemeStudioScreen.kt:86`), « Ressources & Support », « Vie Privée », « Hors-Ligne », « Architecture Tech & Licences » (`AboutScreen.kt`), « Marque-pages et Notes » (tiroir, alors que l'écran dit « notes »). → Capitale initiale seule ; « et » plutôt que « & » dans les titres.
- **Capitales espacées** : « REPRENDRE LA LECTURE », « ACTIF », « INACTIF », « AUTONOME ». → Casse normale (TalkBack les épelle, cf. §2.1).
- **Espace avant `%`, `:`, `?`, `!`** : « 42% » (`LibraryScreen.kt:922,1057`, `BookCover.kt:163`, `StatisticsViewModel.kt:163`), « 10s » (`EyeRestReminderDialog.kt:30`). → Espace fine insécable ` ` (« 42 % », « 10 s ») via une fonction `formatPercent()` dans `core/designsystem` (à côté de `formatMultiplier`).
- **Points de suspension** : « ... » ×3 (`SearchScreen.kt:73`, `SyncConfigurationScreen.kt:179,613`) contre « … » partout ailleurs.

### 5.5 Densité, espacements, tailles

- **Marges d'écran mesurées sur les 4 nouveaux modules** : Réglages 16 + 20 dp dans les cartes ; Sync 16 + 16 ; Recherche 16, résultats sans marge propre ; Onboarding 24 + 24 (texte à 32) ; panneaux du Lecteur 24. À ajouter à DS-12 : la cible 16 dp vaut pour l'écran, et le contenu d'une carte s'aligne sur le texte de la barre d'application (16 dp aussi), pas 20.
- **Titres de section : 4 styles différents** — `titleSmall` + `primary` (Réglages), `titleMedium` + `Bold` (Sync, panneaux Lecteur), `titleMedium` + `SemiBold` (Statistiques), `labelLarge` (Studio, Galerie, `ReaderTtsPanel`). **52 surcharges `fontWeight = FontWeight.*`** dans `feature/` et `core/ui` : le poids est réglé écran par écran au lieu de l'être dans `Type.kt`. → `InkToneSectionHeader(text)` dans `core/designsystem` (`titleSmall`, `primary`, `padding(start = 16, top = 24, bottom = 8)`), et `titleMedium` avec son poids de l'échelle pour les titres de carte ; interdire `fontWeight =` dans `feature/**` hors texte de livre (même règle statique que DS-12).
- **Formes de carte** : 16 dp littéral (Réglages `SettingsScreen.kt:670,956`), 12 dp (`Card` par défaut, Sync), 24 dp (Onboarding `OnboardingScreen.kt:103`). → `MaterialTheme.shapes.medium` partout (DS-14).
- **Cibles tactiles sous 48 dp** : pastilles de couleur d'annotation **36 dp** (`AnnotationColorPicker.kt:167` personnalisée, `:280` palette) sans `Role` ni état sélectionné annoncé. → `Modifier.size(48.dp)` de zone tactile avec un disque visuel de 36 dp centré, `selectable(selected, role = Role.RadioButton)` dans un `selectableGroup()`. Les autres cibles relevées (`SecondaryAction`, `BookCover` ⋮, bouton de `ResumeReadingCard`, `StepperSetting`, `IconButton`) atteignent 48 dp — point vérifié, rien à changer.
- **Défilement manquant** (s'ajoute à `ReaderTtsPanel` et à l'état vide des catalogues) : `SyncConfigurationContent` (**certain**, §4.2), pages d'onboarding et `SleepTimerPanel` (**[à confirmer sur appareil]**). Règle : toute `Column` de contenu dont la hauteur dépend du texte défile.
- **Interrupteurs à état implicite** : le préréglage Accessibilité (§4.1) et « Pour ce livre uniquement » (`ReaderSettingsPanel.kt:151`, description qui change de sens selon l'état : « Désactiver pour revenir… » / « …s'appliquent à tous les livres ») — la description doit décrire **l'option**, pas l'état : « Taille et thème propres à ce livre. »

---

## 6. Plan d'action priorisé

### P0 — Critique / gains rapides (≤ ½ jour chacun, effet visible ou accessibilité)

| ID | Action | Fichiers | Vérif. |
|---|---|---|---|
| P0-1 | Surlignage TTS dérivé du thème (`ThemeColors.highlight(theme)` @ 40 %) ; supprimer `WordHighlightColor` | `PagedChapterContent.kt:904,952`, `BookBlockItem.kt:397`, `ReaderScreen.kt` | Test JVM contraste ≥ 4,5:1 × 5 thèmes ; appareil : narration en Obsidienne |
| P0-2 | Icônes HUD : teinte `barContent @ 0.87` au lieu de `accent @ 0.7` ; pilule TTS dans `ReadingThemeScope` avec couleurs du thème de lecture | `UnifiedControlPanel.kt:93`, `TtsPillBar.kt:67,88,173,273`, `ReaderScreen.kt:1345` | Appareil : Sépia et Sauge, HUD + narration |
| P0-3 | `BookCover(onClick: (() -> Unit)?)` ; supprimer le tap mort des miniatures | `BookCover.kt:124`, `LibraryScreen.kt:875,994` | Appareil : mode Liste, tap sur la miniature ouvre le livre |
| P0-4 | Légende de grille détaillée : `minLines` au lieu de `CAPTION_HEIGHT` | `LibraryScreen.kt:780-836` | Appareil : `fontScale` 1,0 et 1,3 |
| P0-5 | `surfaceContainer*` des deux schémas de marque | `Color.kt` | Couleur dynamique désactivée : feuilles d'action bibliothèque, mini-lecteur |
| P0-6 | Statistiques : `isSystemInDarkTheme()` → luminance de `surface` ; `baselineColor` → `outlineVariant` | `StatisticsScreen.kt:348,518,522` | App forcée en clair sur système sombre |
| P0-7 | Haptique `confirm()` sur Lecture/Pause | `UnifiedControlPanel.kt:134`, `TtsPillBar.kt:113` | — |
| P0-8 | `Role.Button` + libellés d'action sur `SecondaryAction` | `UnifiedControlPanel.kt:204-230` | TalkBack |
| P0-9 | `contentPadding` au lieu de `padding` sur la liste des catalogues ; ellipses manquantes des résultats d'import | `CatalogDashboardScreen.kt:258`, `ImportResultComponents.kt:179` | — |
| P0-10 | `primary` sombre lisible comme texte (`#C8BFFF` / `onPrimary #2C1E67`) + test de contraste | `Color.kt:48-49` (§4.0) | Thème sombre : dialogue des Réglages, boutons « Annuler » |
| P0-11 | Écran Sync défilable avec le clavier ouvert | `SyncConfigurationScreen.kt:200` | Appareil : saisie WebDAV, atteindre « Tester et connecter » |
| P0-12 | En-tête Sync : fournisseur réel au lieu de « Google Drive actif » ; pas de corbeille sur l'appareil courant | `SyncConfigurationScreen.kt:572-594,682` | Compte WebDAV lié |
| P0-13 | Surlignage de recherche insensible aux accents | `SearchScreen.kt:145-161` | Test JVM « eleve » → « élève » |
| P0-14 | Retirer « Sherpa-ONNX », « UPMC », « TTS », « neuronale » des textes visibles | `SettingsScreen.kt:534,794-829,1107-1121`, `ReaderScreen.kt:1860-1862`, `StatisticsScreen.kt:218,642`, `ReaderTtsPanel.kt:89` | Relecture des écrans |
| P0-15 | ~~Supprimer l'option de police « Sans-serif » (identique à « Système »)~~ **Corrigé 2026-11-16 : constat faux.** `DEFAULT` suit la police du thème de lecture (`ThemeColors.effectiveFontFamily`), pas celle du téléphone : les deux options ne rendent pas le même texte. Le défaut réel est le libellé « Système » ; options renommées et rendues chacune dans leur police. | `ReaderSettingsPanel.kt` | — |

### P1 — Structurel (refactoring de composants, refonte de layouts)

| ID | Action | Fichiers |
|---|---|---|
| P1-1 | `InkToneEmptyState` + `InkToneErrorState` défilables, migration des 6 + 4 variantes | DS-16, DS-17 |
| P1-2 | `InkToneTopAppBarColors()` et une seule variante de barre par rang d'écran | DS-18 |
| P1-3 | `NarrationPlayButton` partagé, vocabulaire TalkBack unique | DS-19 |
| P1-4 | Réserve de la ligne de statut et de l'encoche dans la pagination **[à confirmer sur appareil d'abord]** | `ReaderScreen.kt:893-1119`, `ChapterPaginationState.kt:295` |
| P1-5 | Largeur de colonne de lecture bornée à 640 dp | `ReaderComfort.kt`, `ReaderScreen.kt:716` |
| P1-6 | Allègement du HUD : `ReaderTtsPanel` sans doublons + minuteur, Luminosité vers `ReaderSettingsPanel`, `verticalScroll` | §3.2, §3.5 |
| P1-7 | OPDS : dossiers en pleine largeur, `Card(onClick)`, pied d'erreur de pagination sans boucle de relance | `OpdsFeedScreen.kt:140-261`, `OpdsViewModel.kt:232` |
| P1-8 | Graphiques dimensionnés en sp + `semantics` | `StatisticsScreen.kt:398,432,441,507,569` |
| P1-9 | Typographie : `labelSmall` 11 sp, `bodyLarge` chrome 16 sp, `AboutScreen` sans `fontSize` | `Type.kt:76,81`, `AboutScreen.kt` |
| P1-10 | Thèmes Papier Clair / Obsidienne adoucis ; accent Sauge foncé | `ReadingTheme.kt:38-63` |
| P1-11 | Import en action principale (FAB étendu) ; suppression d'`ImportPickerButton` | `LibraryScreen.kt:166,604`, `ImportPickerButton.kt` |
| P1-12 | Réglages en 5 sections, lignes en `ListItem` M3, suppression du dossier des modèles, de la carte À propos et du préréglage Mode sombre | §4.1 |
| P1-13 | Messages d'erreur fermés dans chaque ViewModel, jamais `exception.message` à l'écran | §5.2 (8 chemins) |
| P1-14 | Glossaire (signet, narration, réglages, enregistrer…) appliqué à toutes les chaînes ; document dans `docs/` | §5.1 |
| P1-15 | Onboarding : textes recentrés sur la narration synchronisée, CTA « Importer un livre », barre basse hors carte, pages défilables | §4.3 |
| P1-16 | Résultats de recherche : position (chapitre), nombre, `ListItem`, couleur de surlignage du thème | §4.4 |
| P1-17 | Feuille « Actions » de la Bibliothèque réduite ; maintenance des couvertures vers Réglages › Données | §4.5 |
| P1-18 | `InkToneSectionHeader` + interdiction de `fontWeight =` dans `feature/**` | §5.5 |

### P2 — Polish

| ID | Action | Fichiers |
|---|---|---|
| P2-1 | Migration des 641 `N.dp` vers `InkToneSpacing` + règle statique anti-littéraux | DS-12, DS-13 |
| P2-2 | Nettoyage des alias de formes, `hudTop`/`hudBottom` | DS-14 |
| P2-3 | `ChartColors` / `AnnotationPalette` centralisés ; légende non chromatique | DS-4, DS-5, §2.5 |
| P2-4 | `StatusLineBar` transparente hors HUD, texte atténué, option « Afficher l'heure » | §3.3 |
| P2-5 | `ResumeReadingCard` sans `ElevatedCard` transparente ni capitales espacées | `LibraryScreen.kt:964-1020` |
| P2-6 | Couvertures : fond du menu ⋮, pastille de progression extensible, placeholder contrasté | `BookCover.kt:156-197,296-325` |
| P2-7 | Snackbar du Lecteur au-dessus du HUD et dans `ReadingThemeScope` | `ReaderScreen.kt:1809` |
| P2-8 | `BookProgressBar` → curseur de navigation ou suppression | `UnifiedControlPanel.kt:106-108` |
| P2-9 | Action marque-page directe dans `ReaderTopBar` | `ReaderTopBar.kt` |
| P2-10 | `CatalogCard` : menu ⋮ au lieu de Modifier/Supprimer côte à côte ; icônes distinctes catalogue/dossier/livre | `CatalogDashboardScreen.kt:303-345` |
| P2-11 | Typographie française : casse de phrase, `formatPercent()` avec espace fine, « … » | §5.4 |
| P2-12 | Textes raccourcis (≤ 60 car. par sous-titre, ≤ 2 phrases par dialogue) et textes inutiles supprimés | §5.3 |
| P2-13 | Pastilles de couleur 48 dp + `selectable` ; `PickerDialog` en `selectableGroup` | `AnnotationColorPicker.kt:167,280`, `SettingsScreen.kt:1137` |
| P2-14 | Sync : badges supprimés, carte Google masquée sans OAuth, même grammaire de section que les Réglages | §4.2 |
| P2-15 | Galerie / Studio / À propos : gestes cachés remplacés par des boutons, « WCAG » → libellés de lisibilité | §4.5 |
| P2-16 | Repos oculaire réglé à un seul endroit (Lecteur) ; `SleepTimerPanel` défilable | §4.5 |
