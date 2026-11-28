# Lot Navigation basse — quatre onglets à la place du tiroir

**Base :** `main` à `da6ac3d8` (audit UX intégré). Branche : `lot-navigation-basse`.
**Origine :** point P1 « Navigation » de l'audit UX sur appareil (2026-11-19),
écarté puis repris par Issa après la maquette « InkTone navigation basse »
(artifact du 2026-11-19 : Lecture · Bibliothèque · Notes · Statistiques).

## État d'avancement (2026-11-23, paliers A, B et C)

| Tâche | État | Commit |
|---|---|---|
| A.1–A.3 Icônes, barre, branchement | Validé sur appareil | `471027c1` |
| A.4 Section « Plus » des Réglages | Validé sur appareil | `4f8abf22` |
| A.5 Retrait du tiroir | Validé sur appareil | `e3c69663` |
| A.6 Barres du haut neutres | Validé sur appareil (Issa) | `7861cf32` |
| Réglages dans la feuille ⋮ de la Bibliothèque | Vérifié sur appareil | `301ecc02` |
| A.7 Mise à jour de la cible | Fait | `06b762a8` |
| A.8 Vérification du palier A | Fait | `75eafea9`, `0858b83e` (défauts corrigés) |
| B.1 Écran Lecture | Vérifié sur appareil | `8d276cc1` |
| B.2 Lecture onglet de départ | Vérifié sur appareil | `1a2ce51e` |
| B.3 Carte « Reprendre » retirée | Vérifié sur appareil | `d2da289f` |
| B.4 Vérification du palier B | Fait | `01143e14` (défaut corrigé) |
| C.1–C.3 Icône, écran Plus, onglet | Vérifié sur appareil | `e59ddf6f` |
| C.4 Un seul chemin vers les Réglages | Vérifié sur appareil | `1ed93e8a` |
| C.5 Mise à jour de la cible | Fait | `2c2a5279` |
| C.6 Vérification du palier C | Fait (reste build complet et push) | `3392f0aa` (test de la barre adapté) |

Paliers A et B poussés le 2026-11-22 ; palier C (depuis `2ecb94fe`) non
poussé. Avant push : `./gradlew build` complet, lancé par Issa.

**Palier B, écarts déclarés** (détail dans les messages de commit) :
Récents (écran, ViewModel, route, symbole) retiré dès B.1, que l'écran
Lecture remplace dans l'onglet ; livre en cours, auteur et récents lus dans la
source de Récents (`CurrentBookState` n'a ni auteur ni `Publication`) ;
objectif quotidien lu dans `PreferencesRepository`, comme aux Statistiques ;
la bande des récents exclut le livre en cours ; `SyncConflictBottomSheet` suit
l'onglet de départ ; la Bibliothèque affiche un indicateur à son premier
chargement, que le splash ne couvre plus ; l'anti-doublon du mini-lecteur
s'appelle désormais `isCurrentBookShown` / `isRedundantWithCurrentBook`.

**B.4, fait le 2026-11-22** :

- Tests : unitaires et `checkArchitectureRules` de `domain`, `feature:library`,
  `:player`, `:reader`, `app` ; instrumentés `feature:library` (29),
  `InkToneNavigationBarTest` (2, procédure manuelle), `MiniPlayerContentTest`
  (3 sur 4, voir ci-dessous).
- Sur appareil : trois démarrages à froid directement sur Lecture rempli (pas
  d'écran vide) ; « Continuer » ; « Écouter » puis « Pause » sur le livre en
  cours, mini-lecteur absent de Lecture et présent sur Livres ; temps restant
  identique aux Statistiques (26 h 15) ; objectif atteint, qui ouvre Stats ;
  vignette des récents qui ouvre le Lecteur et devient le livre en cours ;
  retour système Livres/Stats → Lecture → sortie ; clair et sombre.
- **Échec antérieur au lot** : `MiniPlayerContentTest.ramene_au_livre_reellement_narre_et_non_au_dernier_ouvert`
  (`expected:<pub-1> but was:<null>`) échoue de même sur `main` (worktree
  propre, 2026-11-22). Piste : `performClick` vise le centre de la rangée
  fusionnée, qui tombe sur un bouton.
- États vides et onboarding vérifiés sur une **copie de l'app installée à côté
  de l'app réelle** (paquet `com.inktone.app.verif`, données vierges, script
  d'initialisation Gradle hors dépôt, copie désinstallée ensuite) :
  onboarding → « Importer un livre » ouvre le sélecteur sur la Bibliothèque ;
  Lecture « Votre bibliothèque est vide » avec import ; un livre importé
  jamais ouvert → « Aucun livre ouvert » et « Parcourir la bibliothèque »
  vers Livres.
- **Défaut trouvé et corrigé** (`01143e14`, antérieur au lot, reproduit sur
  `main`) : après l'onboarding, deux retours étaient nécessaires pour quitter
  l'onglet de départ — le `startDestination` du NavHost changeait avec
  `hasSeenOnboarding`.

**Réglages dans la feuille ⋮** (décision d'Issa, 2026-11-22) : la barre du
haut de la Bibliothèque ne porte plus que recherche, filtre et ⋮ ; les trois
autres onglets gardent l'icône Réglages. Écart à la tâche A.5 (« l'icône
Réglages prend la place d'action à droite des barres d'onglet »), annoté dans
la cible.

**A.8, fait le 2026-11-22** (appareil piloté par adb) :

- Tests : unitaires et `checkArchitectureRules` de `app`, `core:designsystem`,
  `feature:library`, `:opds`, `:settings`, `:statistics`, `:sync` ;
  instrumentés `LibraryTopBarActionsSheetTest` (2), `SettingsSectionsTest` (3),
  `InkToneNavigationBarTest` (2, procédure manuelle) ;
  `check-icon-family.sh`, `check-no-emoji.sh`.
- Sur appareil, sombre puis clair : défilement et filtre de Livres conservés
  entre onglets ; retour système selon D5 (Notes → Livres, Lecture → Livres,
  Livres → sortie) ; Lecteur ouvert depuis Lecture, Livres et Notes puis
  refermé ; mini-lecteur au-dessus de la barre pendant une narration, masqué
  sur Livres au profit de la carte « Reprendre » ; « + » visible ; Thèmes,
  Synchronisation, Catalogues, À propos atteints depuis Réglages › Plus, sans
  barre d'onglets.
- **Défaut trouvé et corrigé** (`75eafea9`) : au retour d'un Lecteur à thème
  clair, les icônes de la barre de statut restaient sombres sur les onglets
  sombres. Régression de A.6 (couleur constante → appel sauté).
- Navigation à trois boutons et police système (faits le 2026-11-22 avec
  l'accord d'Issa, réglages d'origine remis : gestes, police 1,15). Sur ce
  vivo, le mode se règle par `settings secure navigation_gesture_on` (0
  boutons, 2 gestes), pas par l'overlay standard seul. Trois boutons : fond
  continu sous la barre d'onglets, « + » au-dessus. Police 1,3 : tout tient.
  Police 2,0 : « Lecture » tronqué en « Lectur » → libellés d'onglet plafonnés
  à 1,5 (`0858b83e`, décision d'Issa) ; « Écouter » coupé en plein mot sur
  l'écran Lecture → boutons en `FlowRow` (`5a45c27b`).

**C.6, fait les 2026-11-22 et 2026-11-23** :

- Tests : unitaires et `checkArchitectureRules` de `app`,
  `feature:library`, `:settings`, `:statistics`, `core:designsystem` ;
  instrumentés `LibraryTopBarActionsSheetTest`, `SettingsSectionsTest`,
  `InkToneNavigationBarTest` (3, dont libellés à 2,0).
- Sur appareil : onglet Plus, Statistiques depuis Plus et depuis l'objectif
  de Lecture avec retours D5, aucun engrenage dans les barres, feuille ⋮ sans
  Réglages, Réglages sans section « Plus » (Thèmes dans Apparence, À propos
  dans « InkTone »), barre d'onglets visible sur Réglages et Thèmes (D8) ;
  écran Plus en sombre et en clair (thème de l'interface laissé sur
  « Système ») ; police 1,3 : grille en une colonne, Réglages atteint en
  défilant ; police 2,0 : rien de coupé, chiffres des statistiques sur deux
  lignes ; navigation à trois boutons : fond continu sous la barre d'onglets,
  retour Plus → Lecture. Réglages système d'origine remis (gestes, police
  1,15, mode sombre).
- Reste : `./gradlew build` ; push.
- **Présentation en une colonne** (décision d'Issa, 2026-11-23) : les cartes
  Synchronisation et Catalogues gardaient la disposition verticale de la
  demi-carte (icône en haut, vide, titre en bas) ; elles prennent désormais
  la rangée de la carte Réglages. Vérifié sur appareil à 1,15 (deux colonnes
  inchangées), 1,3 et 2,0.
- **Lenteur de l'écran Plus** : ses cartes mettent environ 28 s à apparaître
  en build debug, même app déjà chargée (premières émissions des flux Room).
  Probablement la même cause que le point suivant. Non reproduit le
  2026-11-23 : cartes affichées en moins de 4 s.

Points ouverts hors lot :

- **Base de 4,3 Go** sur l'appareil d'Issa (`inktone.db`, 2026-11-22), pour
  une vingtaine de livres. Piste non confirmée : l'index FTS4
  `sentence_search` gonfle à chaque réindexation de
  `RefreshStalePreAnalysesUseCase` (un `DELETE` FTS4 ne rend pas la place ;
  un livre dont `searchIndexVersion` n'est jamais posé serait réindexé à
  chaque lancement) et tient la connexion d'écriture. Expliquerait la
  lenteur du Lecteur et de l'écran Plus. Ne pas copier la base sur l'hôte :
  le disque n'a que ~6 Go libres. À traiter en priorité, lot à part.

- **Lenteur d'ouverture du Lecteur** (mesurée le 2026-11-22, build debug,
  démarrage à froid, Reverend Insanity) : texte affiché en 3,2 à 3,9 s dans
  4 essais sur 6, en 13,5 s et plus de 23 s dans les 2 autres (page beige
  vide entre-temps). Piste relevée dans logcat le même jour : un
  `DELETE FROM sentence_search WHERE publicationId = ?` a tenu la connexion
  d'écriture 40 s (`SQLiteConnectionPool: unable to grant a connection`),
  WAL jusqu'à 82 Mo. Dans le cas lent, le passage affiché différait aussi de
  celui des cas rapides : position de reprise à vérifier (K3).
- **Libellé d'accessibilité des couvertures en vue liste** : « Non commencé »
  sur des livres à 2 % et 52 % dans Récents. `PublicationListRow`
  (`LibraryScreen.kt`) appelle `BookCover` sans `progressPercent` ni
  `isStarted`, qui prennent leur valeur par défaut.
- **KDoc de `AppIcons.kt`** (l. 81–89) : parle encore du tiroir.
- **Test instable du Lecteur** : au build complet du 2026-11-22,
  `ReaderViewModelNavigateToLocatorTest.le_retour_d_un_renvoi_ramene_a_la_position_quittee`
  (release) a échoué en `UncaughtExceptionsBeforeTest` : une coroutine de
  `PlaybackOrchestrator.run` sur `Dispatchers.IO`, lancée par un test
  précédent (`ReaderViewModelBackgroundTrackerTest`), touchait le dispatcher
  Main après sa réinitialisation. Non reproduit en relançant seul
  `:feature:reader:testReleaseUnitTest` (2 passages, 326 tests verts). Le lot
  n'a modifié que des commentaires dans `feature/reader`.
- **Build debug** : la base répond en plus d'une seconde, le splash se lève à
  son plafond avant les livres (écran vide quelques secondes). Normal en
  debug ; vérifié en build optimisé le 2026-11-19 (≈ 1 s).
- **Tests instrumentés du module `app`** : procédure manuelle ci-dessous
  (palier A), jamais `connectedDebugAndroidTest`.

## Contrat applicable (inchangé)

1. Atteignable · 2. Zéro décoration · 3. Testé · 4. Vérifié sur appareil · 5. Écart déclaré.

Un commit par tâche, après vérification ciblée verte et, pour une tâche
visible, validation d'Issa sur appareil. Claude Code ne déclare pas le lot
terminé. Discipline : skill `lot-execute`.

## Ce que le lot change, et ce qu'il défait

Le tiroir (Lot 18) porte neuf destinations au même niveau : six pairs
(Récents, Bibliothèque, Marque-pages et notes, Catalogues, Synchronisation,
Statistiques) et trois en pied (Réglages, Thèmes, À propos). Toutes sont à
deux gestes et invisibles tant qu'on ne l'ouvre pas. Le lot les répartit :

| Aujourd'hui (tiroir) | Après le lot |
|---|---|
| Récents | Onglet **Lecture** : liste des Récents au palier A, écran Lecture au palier B |
| Bibliothèque | Onglet **Livres** |
| Marque-pages et notes | Onglet **Notes** |
| Statistiques | Onglet **Stats** |

Libellés d'onglet courts (validé par Issa, 2026-11-19) : « Bibliothèque » était
coupé à 115 % de police système sur V2206, un quart de largeur par onglet ne
suffisant pas. Le titre de chaque écran garde le nom complet.
| Catalogues, Synchronisation, Thèmes, À propos | Section de l'écran Réglages, ouverts avec flèche de retour |
| Réglages | Icône en haut à droite des onglets |

Décisions antérieures que le lot **remplace** (à annoter dans la cible, tâche A.7) :

- `UX_FLOW_DESIGN.md` § Drawer : le tiroir lui-même, l'icône hamburger
  (« confirmée explicitement par Issa »), et la **couleur des barres du haut
  des six destinations en `primary`** (décision du Lot 18). Avec une barre
  d'onglets, l'identité violette passe par l'onglet actif, les puces et les
  boutons ; un bandeau plein en haut de chaque onglet ferait double
  signalétique.
- `UX_FLOW_DESIGN.md` § Récents : écran poussé « flèche de retour vers la
  Bibliothèque ».

Hors périmètre : le Lecteur (aucune barre d'onglets, inchangé), l'onboarding,
le contenu des écrans Notes et Statistiques, la recherche plein texte.

## Décisions (validées par Issa le 2026-11-19, telles que recommandées)

Le plan est écrit pour elles.

- **D1 — Onglet de départ.** Recommandé : **Bibliothèque au palier A**
  (l'attente du splash sur la grille remplie, `1e97a977`, reste valable
  telle quelle), **Lecture au palier B** (l'écran conçu pour l'ouverture ;
  le splash attend alors ses données à lui).
- **D2 — Quatrième onglet.** Recommandé : **Statistiques**, comme la
  maquette. Catalogues rejoint la section de Réglages. À inverser seulement
  si les catalogues servent plus souvent que les statistiques.
- **D3 — Accès aux écrans rares.** Recommandé : une **section en tête de
  Réglages** (Thèmes, Synchronisation, Catalogues, À propos), chaque ligne
  ouvrant son écran avec flèche de retour. Alternative écartée : une feuille
  « Plus » ; un écran de plus à maintenir pour quatre lignes.
- **D4 — Où la barre d'onglets est visible.** Recommandé : sur les quatre
  écrans d'onglet et leurs écrans de détail (statistiques d'un livre, détail
  Séries/Étiquettes) ; **masquée** sur le Lecteur, l'onboarding, la recherche,
  Réglages et tout ce qui s'ouvre depuis Réglages. Règle M3 : les destinations
  de premier niveau seules portent la barre.
- **D5 — Retour système.** Recommandé : depuis un onglet autre que celui de
  départ, retour à l'onglet de départ ; depuis l'onglet de départ, l'app se
  ferme. Chaque onglet garde sa pile, son défilement et son filtre.
- **D6 — Carte « Reprendre » (palier B).** Recommandé : **elle quitte la
  Bibliothèque**, l'écran Lecture la remplace (maquette). Annule la carte
  défilante de `9fcacae0`, au profit d'un écran dédié.

---

## Palier A — Barre d'onglets, sans nouvel écran

**Écarts de découpage (déclarés).** A.1, A.2 et A.3 forment un seul commit :
committées seules, les icônes (A.1) puis la barre (A.2) n'auraient eu aucun
chemin de code qui les exerce (zéro décoration). L'onglet porte dès le palier A
son libellé et son icône définitifs (« Lecture », `menu_book`) au lieu de
« Récents », pour que la barre ne change plus au palier B (demande d'Issa).
Glyphe Bibliothèque retenu sur capture : `shelves`. **Remplacé (finition, 2026-11-23)** : la variante
pleine de `shelves` ne se distinguait presque pas du contour, l'onglet actif se
repérait mal. Glyphes d'onglet, comparés sur planche : `auto_stories` (Lecture),
`library_books` (Livres), `bookmarks` (Notes), `grid_view` (Plus, inchangé).

**Tests instrumentés du module `app` : jamais `connectedDebugAndroidTest`.**
La tâche désinstalle `com.inktone.app` en fin de test, donc la bibliothèque
de l'appareil. Procédure : `:app:installDebug`, `:app:assembleDebugAndroidTest`,
`adb install -r -t` de l'APK de test, `adb shell am instrument -w -e class …`,
puis `adb uninstall com.inktone.app.test`.

### Tâche A.1 — Icônes d'onglet à deux états

La barre M3 affiche le glyphe plein sur l'onglet actif, le contour ailleurs.
Paires disponibles dans `AppSymbol` : `Reading` (`menu_book`), `Recents`
(`history`), `Stats` (`bar_chart`), `Settings`. Manquent : une paire pour
**Bibliothèque** (`Library` et `LibraryShelf` sont mono) et la variante
pleine de **Notes** (`Bookmarks`, `collections_bookmark`, ajouté en
`fcb9b66b`, mono).

Récupérer les glyphes **officiels** Material Symbols Rounded (FILL 0 et
FILL 1, wght 400, opsz 24) depuis `google/material-design-icons`, gabarit
des fichiers existants (grille 960, `translateY`, tracé repris tel quel).
Jamais de tracé synthétisé. Choix du glyphe Bibliothèque à proposer à Issa
sur capture (candidats : `library_books`, `local_library`, `shelves`).

`check-icon-family.sh` vert.

`Ajoute les variantes pleines des icônes d'onglet`

### Tâche A.2 — Composant de barre et table des onglets

Dans `app` (les routes y vivent) : `TopLevelDestination` (route, libellé,
symbole), qui remplace `DrawerDestination` (`feature/library`), et une
fonction `NavDestination.topLevelDestination()` qui rattache chaque route à
son onglet, détails compris (D4) — reprise de `toDrawerDestination()`.

Composant `InkToneNavigationBar` : `NavigationBar` M3 sur
`surfaceContainer`, indicateur `secondaryContainer` (violet sourd depuis
`ec0c5e4b`), libellés toujours visibles, glyphe plein sur l'onglet actif.

Tests : JVM sur la table (chaque route a au plus un onglet ; les détails
remontent à leur onglet ; Lecteur, onboarding, Réglages n'en ont pas). Le
module `app` n'a pas encore de jeu de tests : l'ajouter via son convention
plugin, sans dépendance nouvelle hors du catalogue.

`Ajoute la barre d'onglets et la table des destinations de premier niveau`

### Tâche A.3 — Brancher la barre dans `InkToneNavHost`

- Mise en page : contenu, puis mini-lecteur, puis barre d'onglets.
- Navigation entre onglets : `popUpTo(onglet de départ) { saveState = true }`,
  `launchSingleTop`, `restoreState` — mécanisme déjà employé par
  `navigateToDrawerDestination`, ancre explicite (pas
  `findStartDestination()`, qui vaut `OnboardingRoute` au premier lancement).
- Retour système selon D5.
- **Encarts système** : la barre d'onglets prend l'encart de navigation ; le
  mini-lecteur (`MiniPlayerBar.kt:130`, `navigationBarsPadding()`) et les
  `Scaffold` des écrans d'onglet ne doivent plus le reprendre, sinon bande
  vide doublée. Vérifier le bouton « + » de la Bibliothèque au-dessus de la
  barre et du mini-lecteur.
- Visibilité selon D4.

Tests : instrumenté sur `InkToneNavigationBar` (onglet actif annoncé
« sélectionné » à TalkBack, clic → rappel avec la bonne destination).

`Remplace la navigation par tiroir par la barre d'onglets`

### Tâche A.4 — Écrans rares sous Réglages

Section en tête de `SettingsScreen` (D3) : Thèmes, Synchronisation,
Catalogues, À propos, lignes `ListItem` avec chevron, titre de section par
`InkToneSectionHeader`. Synchronisation et Catalogues passent du hamburger à
la flèche de retour. L'action « Synchroniser avec le cloud » de la feuille
⋮ de la Bibliothèque reste : c'est l'action, pas l'écran.

`Regroupe les écrans rares dans une section des Réglages`

### Tâche A.5 — Retirer le tiroir

`LibraryDrawerContent`, `DrawerDestination`, `ModalNavigationDrawer`, les
paramètres `onMenuClick` des six écrans et leur icône hamburger,
`LibraryDrawerContentTest`. Récents perd le hamburger (onglet, pas de flèche).
L'icône Réglages prend la place d'action à droite des barres d'onglet.

Zéro décoration : tout ce qui ne servait qu'au tiroir disparaît, rien n'est
laissé « au cas où ».

`Retire le tiroir de navigation`

### Tâche A.6 — Barres du haut neutres

`InkToneTopBar` (violet plein en clair, `primaryContainer` en sombre) n'a
plus d'objet : les barres des onglets prennent la `TopAppBar` neutre par
défaut, comme les écrans ouverts par Retour. Retirer l'objet,
`usesPrimaryTopBar()` et le cas correspondant de `SystemBarIconsEffect`
(une seule couleur de barre à suivre), et les couleurs `onPrimary` forcées
sur les boutons de barre de Synchronisation (`SyncConfigurationScreen.kt:120`).
Les puces fixes de la Bibliothèque se posent alors sur un fond neutre :
vérifier qu'elles restent lisibles comme rangée.

`Passe les barres du haut sur une surface neutre`

### Tâche A.7 — Mettre la cible à jour

`UX_FLOW_DESIGN.md` : § Drawer et § Récents annotés « remplacé par le Lot
Navigation basse », avec la nouvelle répartition et les décisions D1–D6 ;
mention de la barre neutre à la place de la décision de couleur du Lot 18.
`IDENTITE_INKTONE.md` § 5 (registre des décisions) : une ligne.

Même commit que la tâche dont l'écart est constaté, ou commit propre s'il
porte sur l'ensemble du palier.

### Tâche A.8 — Vérification du palier A

Tests : unitaires et `checkArchitectureRules` des modules touchés ;
instrumentés modifiés ou supprimés (`LibraryTopBarActionsSheetTest`, et
les tests de `feature/settings` que la nouvelle section déplacerait, à
relever à la tâche A.4) relancés sur appareil ;
`check-icon-family.sh`, `check-no-emoji.sh`.

Sur appareil, clair et sombre : passage entre les quatre onglets avec retour
à la position et au filtre ; retour système (D5) ; Lecteur ouvert depuis
chaque onglet puis refermé ; mini-lecteur au-dessus de la barre pendant une
narration ; bouton « + » non masqué ; aucun écran de l'ancien tiroir
inaccessible ; navigation par gestes et à trois boutons ; police système
maximale (libellés d'onglet).

---

## Palier B — L'écran Lecture

### Tâche B.1 — Écran Lecture

`feature/library`, à côté de `RecentsScreen` qu'il remplace. MVI :
`ReadingHomeViewModel`, état unique. Contenu (maquette) :

- **Livre en cours** : couverture en grand, titre, auteur, progression,
  temps restant estimé (`estimatedRemainingReadingMs`, même règle que les
  Statistiques depuis `cee1508a`), boutons « Continuer » (ouvre le Lecteur)
  et « Écouter » (narration sans ouvrir le Lecteur, comme le bouton Lecture
  de l'ancienne carte). Livre en cours = `resumePublication()`, la règle
  déjà commune à la Bibliothèque et aux Statistiques.
- **Objectif du jour** : ligne compacte (atteint ou « 7 / 10 min »), qui
  ouvre l'onglet Statistiques.
- **Récemment ouverts** : bande horizontale de couvertures, règle de Récents
  (progression ≥ 1 %, ouverture décroissante, 30 au plus).
- **État vide** (aucun livre ouvert) : message et bouton vers la
  Bibliothèque ; bibliothèque vide : bouton d'import.

Données : uniquement des use cases existants (`GetCurrentBookUseCase`,
`GetStatisticsUseCase`, source de Récents). Si l'un manque d'un champ, le
signaler (écart déclaré) plutôt que d'interroger un repository depuis le
ViewModel.

Tests : unitaires du ViewModel (livre en cours, objectif atteint ou non,
liste récente, états vides).

`Ajoute l'écran Lecture`

### Tâche B.2 — Lecture devient l'onglet de départ

L'onglet Récents devient Lecture (glyphe `menu_book`) ; `RecentsScreen`,
`RecentsRoute` et leur ViewModel sont retirés si plus rien ne les ouvre.
Onglet de départ = Lecture (D1) ; `onLibraryContentReady` est remplacé par
le signal de premier chargement de l'écran Lecture, même plafond de 1 s.

`Ouvre l'app sur l'onglet Lecture`

### Tâche B.3 — Retirer la carte « Reprendre » de la Bibliothèque

D6. La Bibliothèque redevient la grille seule. Le drapeau
`isResumeCardVisible` du mini-lecteur (doublon avec la carte) passe à
l'onglet Lecture, qui montre le livre en cours.

`Retire la carte Reprendre de la Bibliothèque`

### Tâche B.4 — Vérification du palier B

Tests unitaires et instrumentés touchés. Sur appareil : démarrage à froid
directement sur Lecture rempli (aucun écran vide, cf. `1e97a977`) ;
« Continuer » et « Écouter » ; temps restant cohérent avec les Statistiques ;
objectif ; récents ; états vides (bibliothèque vide après une installation
neuve, aucun livre ouvert) ; mini-lecteur sans doublon sur Lecture.

Avant push : `./gradlew build` complet, lancé par Issa.

---

## Palier C — L'onglet Plus

**Origine.** Retour d'Issa (2026-11-22) : la navigation n'est « pas premium »,
surtout les Réglages atteints de plusieurs écrans (engrenage sur trois barres,
ligne de la feuille ⋮ de la Bibliothèque, section « Plus » en tête des
Réglages). Maquette retenue : variante B du canevas « InkTone onglet Plus »
(artifact du 2026-11-22). Même chantier, même branche (décision d'Issa).

Onglets après le palier : **Lecture · Livres · Notes · Plus**. « Plus » est un
écran, pas un pop-up : un onglet de barre M3 est une destination (onglet
surligné, retour D5, état conservé).

### Décisions (validées par Issa le 2026-11-22)

- **D7 — Contenu de Plus.** Variante B : carte Statistiques pleine largeur
  (anneau de l'objectif, objectif atteint ou « 7 min sur 10 min », série,
  lecture, écoute, vitesse), Synchronisation et Catalogues en ligne côte à
  côte, Réglages pleine largeur. Thèmes et À propos restent dans Réglages.
- **D8 — Barre d'onglets sous Plus.** Statistiques, statistiques d'un livre,
  Synchronisation, Catalogues, Réglages et leurs sous-écrans gardent la barre,
  onglet Plus surligné (écrans de détail, comme sous Livres). Remplace D4 pour
  Réglages. Restent sans barre : Lecteur, onboarding, recherche.
  *Révisé le 2026-11-28 :* seuls Statistiques et statistiques d'un livre,
  écrans que l'on consulte, gardent la barre. Réglages, Règles de
  prononciation, Thèmes, Studio de thème, Synchronisation, Catalogues et
  À propos sont des écrans de tâche, quittés par la flèche de retour : la
  pilule y recouvrait le contenu, invitait à partir en pleine modification
  et s'empilait avec le mini-lecteur au-dessus des formulaires.
- **D9 — Module.** L'écran Plus vit dans `feature/settings` : ses données
  viennent toutes du domaine (`GetStatisticsUseCase`, `PreferencesRepository`,
  `SyncAccountRepository`, `OpdsCatalogRepository`) ; aucun nouveau module,
  aucune dépendance entre features.
- **D10 — Grille adaptative.** Deux colonnes tant que « Synchronisation », le
  plus long mot des titres, tient dans une demi-carte (mesuré) ; une sinon,
  en rangées comme Réglages.
  Écart au plan : le seuil fixe de 1,3 coupait déjà le mot à 1,15.

### Tâche C.1 — Icône d'onglet Plus

Glyphe `grid_view` officiel Material Symbols Rounded, FILL 0 et FILL 1, même
gabarit que les autres paires (tâche A.1). `check-icon-family.sh` vert.

### Tâche C.2 — Écran Plus

`PlusScreen` + `PlusViewModel` (MVI, état unique) dans `feature/settings`,
selon D7, D9, D10. États : synchronisation non configurée, synchronisée (date
relative de `lastSyncAt`), en échec (`lastAutoSyncFailed`) ; catalogues : aucun
ou leur nombre. Tests : unitaires du ViewModel (objectif atteint ou non, états
de synchronisation, nombre de catalogues).

### Tâche C.3 — Plus remplace l'onglet Stats

`TopLevelDestination.MORE` (« Plus ») remplace `STATISTICS` ; routes
rattachées selon D8. Statistiques passe en écran de détail : flèche de retour,
plus d'engrenage. La ligne d'objectif de l'écran Lecture ouvre Statistiques
au-dessus de l'onglet Plus (retour : Plus, puis Lecture). Test JVM de la table
des onglets mis à jour.

### Tâche C.4 — Un seul chemin vers les Réglages

Retirer l'engrenage des barres de Lecture et de Notes, la ligne « Réglages »
de la feuille ⋮ de la Bibliothèque (et son test), la section « Plus » des
Réglages (et `SettingsSectionsTest` à ajuster). « Synchroniser avec le cloud »
de la feuille ⋮ reste : c'est l'action, pas l'écran.

### Tâche C.5 — Mettre la cible à jour

`UX_FLOW_DESIGN.md` : répartition des onglets, D7–D10, Réglages dans Plus ;
remplace l'icône Réglages des barres (tâche A.5) et la feuille ⋮ (tâche
« Réglages dans la feuille ⋮ »).

### Tâche C.6 — Vérification du palier C

Tests unitaires, `checkArchitectureRules`, instrumentés touchés. Sur appareil,
clair et sombre : écran Plus et ses quatre entrées ; aucun engrenage dans les
barres ; Statistiques depuis Plus et depuis la ligne d'objectif, retours D5 ;
barre d'onglets selon D8 ; police 1,3 et 2,0 (grille en une colonne) ;
navigation à trois boutons.

---

## Risques connus

- **Encarts doublés** (A.3) : trois composants les gèrent aujourd'hui chacun
  de leur côté (`Scaffold` d'écran, mini-lecteur, futur `NavigationBar`).
- **Tests instrumentés de navigation** : aucun n'existe dans `app` ; la
  vérification du retour système et de la conservation d'état par onglet
  reste manuelle, sur appareil.
- **Couleurs des barres système** : `SystemBarIconsEffect` déduit le
  contraste des icônes de la barre du haut ; avec des barres neutres partout,
  vérifier aussi la barre de navigation système sous la barre d'onglets.

## Finition de la barre (2026-11-23, branche `finition-navigation-basse`)

Demande d'Issa : meilleures icônes, meilleurs libellés, onglet actif, transitions.

- **Libellés** inchangés après critique : « En cours » est déjà une puce de filtre de la
  Bibliothèque, « Collection » désigne en français une série éditoriale et ne tient pas à
  150 % de police, « Vous » promettrait un compte qu'InkTone n'a pas.
- **Onglet actif** : pastille `primaryContainer`, glyphe plein en fondu, libellé `primary`
  en gras.
- **Transitions** : léger zoom d'entrée (96 → 100 %) entre onglets ; toucher l'onglet actif
  ramène à sa racine.
- **Barre en pilule flottante** (variante choisie par Issa sur captures, contre une barre
  ancrée à coins arrondis) : le contenu défile dessous, chaque écran ajoute
  `LocalBottomBarInset` à la fin de son contenu défilant et en décale boutons flottants et
  messages ; le mini-lecteur flotte arrondi au-dessus. Écart assumé avec la convention
  Material (barre ancrée) : choix d'identité.

