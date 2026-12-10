# Plan d'exécution — Audit UX 2026-12

Source : `docs/audit/ux-2026-12-09/RAPPORT_UX.md`, sections 4 (fiches) et 7 (recommandations
retenues). Le numéro de chaque tâche reprend celui du constat. Les règles de `CLAUDE.md` et du
skill `lot-execute` s'appliquent : un constat, une validation sur appareil, un commit.

## Prérequis

- **Base de branche.** Le constat 3 s'appuie sur la suggestion Gutenberg (`bc52d0f9`), qui n'existe
  que sur `lot-catalogues-web` (13 commits pas encore dans `main`). Recommandé : clore et intégrer
  ce lot dans `main`, puis créer `audit-ux-2026-12` depuis `main`. Sinon, créer la branche depuis
  `lot-catalogues-web`.
- **Vérifications sur appareil** : copie `com.inktone.app.verif` pour les états neufs (installation
  neuve, voix absente, bibliothèque vide). L'app d'Issa n'est installée qu'avec `adb install -r`.
- **Scripts** avant de déclarer un palier fini : tous les `scripts/check-*.sh`.

## Écarts au rapport, trouvés en préparant ce plan

- **Constat 14 (« Chapitre 9 »).** Le rapport attribue l'erreur au calcul `index + 1`. Ce n'est que
  le repli. Le titre du sommaire existe déjà (`ChapterHeadings.titleAt`, `ChapterHeadings.kt:35`)
  et la notification comme la liste des Notes s'en servent (`PlaybackOrchestrator.kt:227`,
  `LibraryItemsScreen.kt:394-396`). Ici, le titre manquait pour un livre fraîchement importé. La
  cause racine est donc en amont (repères absents à l'import, ou non trouvés), et la tâche 14
  commence par un diagnostic.
- **Constat 6 (couleurs de narration).** La teinte jaune vient de `blockColor = wordHighlightColor`
  (`BookBlockItem.kt:430`), utilisé quand une phrase n'a pas de repères par mot. Le voile posé sur
  le texte déjà lu (`readScrim`, `TtsHighlightRenderer.kt:229`) a la couleur du fond, pas une
  teinte : il reste. La traînée jaune pâle de la capture 06u doit être le fondu de sortie de ce bloc
  jaune ; à confirmer sur appareil après la tâche.

---

## Palier 1 — Narration honnête et sobre en données (constats 2, 4, 12)

### Tâche 12 — Clé de cache audio et modèle d'alignement
- **Constat** : les phrases synthétisées sans modèle d'alignement restent en cache sans repères par
  mot, même une fois le modèle installé.
- **Approche** : `SherpaOnnxTtsEngine` expose un `synthesisVersion` qui dépend de la présence du
  modèle d'alignement (`TtsEngine.kt:28`, valeur `2` aujourd'hui). La clé
  (`PlaybackOrchestrator.kt:908-916`) change quand le modèle arrive : les phrases sont
  resynthétisées. Aucune purge manuelle.
- **Tests** : unitaire sur la version de `SherpaOnnxTtsEngine` (modèle absent ou présent) ; test
  d'orchestrateur : deux versions donnent deux clés.
- **Appareil** : copie sans CTC, narrer 3 phrases, installer le CTC, renarrer : mot à mot actif.
- **Commit** : `Resynthétise les phrases en cache quand le modèle d'alignement arrive`

### Tâche 4 — Téléchargement de la voix : Wi-Fi par défaut
- **Approche** :
  - `VoiceModelDownloadScheduler.start(language, allowMetered: Boolean = false)` (domaine).
    `WorkManagerVoiceModelDownloadScheduler.kt:25` passe en `UNMETERED`, ou `CONNECTED` si
    `allowMetered`.
  - Nouvel état `VoiceDownloadProgress.WaitingForUnmeteredNetwork` : aujourd'hui `ENQUEUED`
    devient `InProgress(0, 0)`, une barre vide qui ressemble à un blocage.
  - Réglages : « En attente du Wi-Fi » et, sur réseau mobile, l'action « Télécharger quand même
    (169 Mo) ». La taille vient du catalogue de voix, pas d'une constante.
  - Plus de proposition pendant la narration : la modale `showVoiceDownloadPrompt`
    (`ReaderViewModel.kt:2041-2060`, `ReaderScreen.kt:2112`) disparaît au profit de la feuille de
    la tâche 2.
- **Tests** : `WorkManagerVoiceModelDownloadSchedulerTest` (instrumenté), sur le modèle de
  `WorkManagerSyncSchedulerTest.kt:46` : contrainte `UNMETERED` par défaut, `CONNECTED` avec
  `allowMetered`. Unitaire sur le mapping `ENQUEUED` vers l'état d'attente.
- **Appareil** : 4G, Wi-Fi coupé : « En attente du Wi-Fi », aucun octet téléchargé. « Télécharger
  quand même » démarre. Wi-Fi rallumé : l'attente reprend seule.
- **Commit** : `Attend le Wi-Fi pour télécharger la voix, sauf accord explicite`

### Tâche 2 — La voix qui lit vraiment
- **2a. Réglages.**
  - La ligne « Type de voix » dit la voix qui lira, d'après
    `VoiceModelDownloadService.isVoiceInstalled` (déjà dans le domaine, `:25`).
  - Voix naturelle choisie mais absente : « Voix du système · la voix naturelle n'est pas
    installée », avec le bouton « Installer ».
  - La description « Chaque mot prononcé est surligné » (`SettingsScreen.kt:250-256`) ne
    s'affiche que pour le moteur effectif.
- **2b. Premier « Écouter » sans voix naturelle.**
  - Une feuille avant toute synthèse, avec deux choix :
    - « Écouter avec la voix du système maintenant » ;
    - « Installer la voix naturelle (169 Mo) ». Ce choix lance le téléchargement selon la règle de
      la tâche 4 et lit avec la voix du système en attendant, en le disant.
  - **Deux points d'entrée** : le Lecteur (`ReaderViewModel`) et l'accueil (`NarrationToggle.kt:20`
    via `ReadingHomeViewModel.kt:87`). La décision « faut-il proposer » devient un cas d'usage du
    domaine, réutilisé par les deux, à partir de la logique actuelle `voiceDownloadToPropose` et
    des drapeaux `hasPromptedVoiceDownload` et `hasPromptedEnglishVoiceDownload`. La feuille vit
    dans un module partagé par `library` et `reader` (`core/ui` ou `core/designsystem`, selon les
    dépendances admises).
- **Tests** : cas d'usage (voix installée : rien ; absente et jamais proposée : feuille ; déjà
  proposée : rien) ; `SettingsViewModel` (libellé effectif) ; `ReaderViewModel` et
  `ReadingHomeViewModel` (l'intent n'ouvre la narration qu'après le choix).
- **Appareil** : copie neuve sans voix, « Écouter » depuis l'accueil puis depuis le Lecteur ;
  Réglages avant et après installation.
- **Commits** : `Affiche dans les Réglages la voix qui lit réellement`, puis `Propose la voix
  naturelle au premier « Écouter », avant la lecture`.

---

## Palier 2 — Trouver et filtrer ses livres (constats 3, 5, 11, 23, 27, 7, 8)

### Tâche 3 — « Trouver des livres gratuits » dans l'état vide
- **Approche** : `InkToneFirstBookState` (`FirstBookState.kt:36`) reçoit une action secondaire
  facultative. `LibraryScreen` et `ReadingHomeScreen` la câblent vers une route qui ouvre
  directement le catalogue Gutenberg en français : navigation dans `app`, point d'entrée dans
  `feature/opds`. Si Gutenberg n'est pas encore ajouté, l'écran l'ajoute depuis la suggestion
  existante, sans saisie.
- **Tests** : `OpdsViewModel`, ouverture directe d'un catalogue suggéré ; aperçu Compose de l'état
  vide.
- **Appareil** : copie neuve, au plus 2 appuis jusqu'à une liste de livres téléchargeables.
- **Commit** : `Ouvre les livres gratuits depuis la bibliothèque vide`

### Tâche 5 — Filtre de format visible
- **Approche** : un format actif devient une pilule « PDF × » en tête de `SlidingFilterRow`. Les
  comptes (`LibraryFilterChips.kt:72`) se calculent dans ce format. « × » retire le filtre.
- **Tests** : unitaire sur les comptes avec et sans format ; `LibraryViewModel`, retrait du filtre.
- **Commit** : `Montre le filtre de format actif dans la rangée de la bibliothèque`

### Tâche 11 — Import d'un seul livre
- **Approche** : `ImportProgressBanner` (`LibraryScreen.kt:984-993`). Pour un seul livre : barre
  continue et « Import de *titre*… ». Le compteur n'apparaît qu'à partir de 2 livres.
- **Commit** : `Montre l'import d'un seul livre sans compteur figé`

### Tâche 23 — Noms des formats
- **Approche** : `LibraryFilterDialog.kt:124-142` remplace `format.name` par des chaînes
  « Livres », « PDF », « Textes ». L'onboarding dit « Livres numériques, PDF et textes ».
- **Commit** : `Nomme les formats de fichier sans jargon`

### Tâche 27 — Grille en grande police
- **Approche** : grille de `LibraryScreen.kt:564-575` en `GridCells.Adaptive`, largeur minimale
  proportionnelle à l'échelle de police : 3 colonnes à 1,0, 2 colonnes à 2,0.
- **Commit** : `Adapte le nombre de colonnes de la bibliothèque à la taille du texte`

### Tâche 7 — « Écouter » coupé en grande police
- **Approche** : `ReadingHomeScreen.kt:343-373`. Les `weight` ne s'appliquent que si les deux
  boutons tiennent sur une ligne. Sinon, chacun prend toute la largeur.
- **Commit** : `Garde « Écouter » entier sur l'accueil en grande police`

### Tâche 8 — Zones tactiles de 48 dp
- **Approche** : pilules de filtre (`SlidingFilterRow.kt:198`), lignes de tri, sommaire, feuille
  d'actions. L'apparence ne change pas ; la zone tactile passe à 48 dp
  (`minimumInteractiveComponentSize` ou `heightIn(min = 48.dp)` sur la zone cliquable).
- **Appareil** : dump uiautomator, aucune cible sous 90 px de haut.
- **Commit** : `Porte à 48 dp les zones tactiles des filtres et des listes`

---

## Palier 3 — Lecteur (constats 1, 6, 9, 13, 19, 20, 18)

### Tâche 1 — Mode Pages par défaut
- **Approche** : `"SCROLL"` devient `"PAGED"` dans `UserPreferences.kt:43` et
  `UserPreferencesEntity.kt:25`. On ne touche ni `Migrations.kt:82` ni
  `DatabaseMigrationTest.kt:253` : ils décrivent l'historique. Pas de changement de schéma.
- **Tests** : unitaire sur la valeur par défaut ; tests existants qui supposaient `SCROLL`, à
  repérer par `grep`.
- **Appareil** : copie neuve, un appui à droite tourne la page.
- **Commit** : `Ouvre les livres en mode Pages par défaut`

### Tâche 6 — Couleurs de narration distinctes des surlignages
- **Approche** : `blockColor` (`BookBlockItem.kt:430`) prend la palette de narration
  (`ThemeColors.narration`), plus `ThemeColors.wordHighlight`. Vérifier les autres consommateurs
  de `wordHighlight` (PDF : `PdfTextFlow.kt:106`) et supprimer la fonction si elle n'a plus
  d'usage.
- **Tests** : `ThemeColorsTest`, contraste du bloc de phrase et écart de teinte avec le jaune
  d'annotation, pour chaque thème intégré.
- **Appareil** : Papier Clair, voix sans repères par mot, à côté d'un surlignage jaune.
- **Commit** : `Distingue la narration des surlignages par la couleur du thème`

### Tâche 9 — Repère en pause
- **Approche** : `ReaderScreen.kt:725` garde la phrase quand la narration est en pause (état
  `Paused`, pas seulement `isPlaying`). `TtsHighlightRenderer` la dessine atténuée ; le mot
  disparaît.
- **Tests** : unitaire sur la plage narrée en pause.
- **Commit** : `Garde la phrase en cours visible quand la narration est en pause`

### Tâche 13 — Onde sonore figée
- **Approche** : retirer `TtsSoundWave` de `TtsPillBar.kt:113-117`, et la fonction si elle n'a plus
  d'usage.
- **Commit** : `Retire l'onde sonore figée de la barre de narration`

### Tâche 19 — Fenêtre de note rognée
- **Approche** : `SelectionActionPopup.kt:336` et `:397`. `width(260.dp)` devient une largeur
  adaptée au contenu, plafonnée à l'écran moins les marges.
- **Commit** : `Laisse la fenêtre de note contenir toutes ses couleurs`

### Tâche 20 — Pastille « Auto »
- **Approche** : `ReaderBrightnessBar.kt:105-116`. Contraste d'au moins 4,5:1 et sémantique
  `selected` (ou `Role.Switch` avec état).
- **Commit** : `Rend lisible et annonce l'état de la luminosité automatique`

### Tâche 18 — Images en thème sombre
- **Approche** : `AsyncImage` de `BookBlockItem.kt:199-204`. Dans un thème sombre, filtre de
  luminosité d'environ 85 % (`ColorFilter` matrice), sans inversion. La sombreur du thème vient de
  la luminance du fond, pas d'une liste de thèmes. À vérifier aussi : les images en ligne
  (`drawInlineImages`) et le rendu PDF, à exclure ou à traiter de la même façon.
- **Appareil** : Obsidienne, illustration de *L'œil du monde* (capture 05e).
- **Commit** : `Atténue les illustrations dans les thèmes sombres`

---

## Palier 4 — Annotations (constats 10, 16)

### Tâche 10 — Surligner en un appui
- **Approche** : la barre de sélection (`SelectionActionPopup.kt:235-237`) montre 4 à 5 pastilles
  de couleur : les récentes d'abord (`recentAnnotationColors`, `AnnotationColorPicker.kt:113-124`),
  puis la palette. Un appui surligne et ferme. Le style (souligné, barré) et la couleur
  personnalisée passent par une action « Plus ». Le dump uiautomator ne voit pas cette fenêtre :
  mesurer les cibles sur capture.
- **Tests** : unitaire sur l'ordre des couleurs proposées.
- **Commit** : `Surligne en un appui depuis la barre de sélection`

### Tâche 16 — Repère de note dans le texte
- **Approche** : une icône Note (`AppSymbol.Note`) en fin de passage annoté, posée comme les images
  en ligne (`drawInlineImages`) pour ne pas modifier le texte mesuré par la pagination. Un appui
  ouvre la note.
- **Risque** : la pagination mesure le texte. Si l'icône prend de la place, elle doit entrer dans
  la mesure ; sinon, elle se dessine dans la marge de fin de ligne. À trancher au début de la
  tâche, sur capture.
- **Commit** : `Signale les notes dans le texte par une icône`

---

## Palier 5 — Repères cohérents (constats 14, 15, 17)

### Tâche 14 — Titre de chapitre
- **Diagnostic d'abord** : pour *L'œil du monde* importé sur une copie neuve, lire
  `chapterHeadings` (base de la copie) et appeler `titleAt` sur la position. Les repères sont-ils
  absents (calculés seulement par `BackfillChapterHeadingsUseCase` et pas à l'import ?) ou
  présents mais non trouvés ?
- **Correction** : à la racine trouvée. Pour le repli « Chapitre N », s'il reste, choisir un libellé
  qui ne prétend pas être un numéro de chapitre du livre (décision au moment du diagnostic).
- **Tests** : unitaire sur la cause trouvée (import ou `titleAt`).
- **Commit** : selon la cause.

### Tâche 15 — Durée factice de la notification
- **Approche** : `AudioPlaybackService.kt:193,203,403` ne déclarent ni durée
  (`PROGRESS_SCALE`) ni position tant qu'aucune durée réelle n'est connue. Android masque alors la
  barre.
- **Appareil** : notification sans « 00:00 sur 00:01 » (capture 06k).
- **Commit** : `Retire la durée factice de la notification de narration`

### Tâche 17 — Une seule progression
- **Approche** : l'accueil (`ProgressMap.kt:29`) et le Lecteur (`StatusLineBar.kt:190`) passent par
  la même fonction de domaine, depuis la même position. Le premier temps est de trouver pourquoi
  deux sources donnent 3 % et 4 % pour la même position : `progressionAt(locator)` contre la
  progression interne du Lecteur.
- **Tests** : unitaire, même position, même pourcentage.
- **Commit** : `Calcule la progression d'une seule façon pour l'accueil et le Lecteur`

---

## Palier 6 — Textes et zéro décoration (constats 21, 22, 25, 26)

### Tâche 21 — « Livres terminés »
- **Approche** : la tuile « livres lus » (`stats_books_read`) devient « livres terminés » et compte
  `booksRead.count { it.finishedInPeriod }` (`GetPeriodStatisticsUseCase.kt:84-95`). La liste des
  livres de la période et son seuil de 15 min restent ; leur titre est à revoir pour ne pas dire
  « lus ».
- **Tests** : `GetPeriodStatisticsUseCaseTest`, livre terminé contre livre entamé.
- **Commit** : `Compte les livres terminés dans les statistiques`

### Tâche 22 — Synchronisation expliquée
- **Approche** : lire d'abord ce que la synchronisation transporte réellement (charge utile, voir
  `SyncContract.kt`), puis écrire la phrase d'en-tête à partir de ce contenu. « WebDAV » devient
  « Serveur personnel (WebDAV) », avec une ligne d'aide. Fichier : `SyncConfigurationScreen.kt`.
- **Commit** : `Explique ce que synchronise InkTone`

### Tâche 25 — « 12 » de la galerie
- **Approche** : retirer `ThemeGalleryScreen.kt:223` ; nom du thème si l'aperçu en a besoin.
- **Commit** : `Retire le faux numéro de page des aperçus de thème`

### Tâche 26 — Fausses puces de l'onboarding
- **Approche** : `OnboardingScreen.kt:244-262`, texte précédé d'une icône, sans forme de bouton.
- **Commit** : `Présente les atouts de l'onboarding sans forme de bouton`

---

## Palier 7 — Démo d'onboarding (constat 24)

### Tâche 24a — Produire l'extrait
- **Licence** : `siwis` medium est sous CC BY 4.0 (ADR-031) : un extrait embarqué est permis, avec
  attribution. Vérifier que l'écran À propos la porte déjà.
- **Génération** : la phrase de démo est synthétisée par le vrai pipeline (Siwis et alignement
  CTC). Piste : récupérer l'audio et les repères par mot depuis le cache de synthèse de l'app,
  déjà au format que le Lecteur consomme. Sinon, un outil de génération dédié hors de l'APK. Le
  choix se fait au début du palier ; le format du fichier embarqué est fixé à ce moment-là.
- **Contrainte** : quelques centaines de Ko au plus dans l'APK.

### Tâche 24b — Lecteur de démo réel
- **Approche** : `NarrationDemo` (`OnboardingScreen.kt:273-357`) joue l'extrait.
  - Lecture et pause fonctionnent pour de vrai.
  - Le mot surligné suit les repères.
  - La barre suit la position.
  - Le « 1,0× » factice est retiré, ou il devient réel.
  - La sémantique vidée (`:297`) est rétablie.
  - Pas de lecture automatique : le son ne part qu'après un appui.
- **Tests** : unitaire sur le mot actif à un instant donné.
- **Appareil** : écoute réelle par Issa, que l'audit n'a pas pu faire.
- **Commit** : `Fait entendre une vraie narration dans l'onboarding`

---

## Retours de vérification d'Issa (2026-12-09, version debug 3e131d86)

Numéros de la liste de vérification, pas ceux de l'audit.

**Validés** : bibliothèque (1–5), accueil (6–7), 8, 9–14, 15, 17, 18, 19, 20, 21, 24, 25, 27.

**À reprendre**, dans cet ordre au retour d'Issa :

1. **Démo de l'onboarding (point 26, tâche 24)** : à révoquer. Annuler `3e131d86` par un
   commit de retour (`git revert`), puis rediscuter de la démo avec Issa avant tout nouvel essai.
2. **Statistiques (point 22, tâche 21)** : retirer le nombre de livres lus était une erreur.
   Issa : « tout lecteur veut savoir combien de livres il a lu dans l'année ou le mois ». Le
   compte revient. Reste à décider avec lui ce qu'il compte et comment il s'affiche à côté des
   livres terminés : le défaut d'origine était « 0 livres lus » après 12 min de lecture.
3. **Bouton « Auto » de la luminosité (point 16, tâche 20)** : non validé. On ne voit pas s'il
   est actif ou non. Il faut un état actif ou inactif lisible d'un coup d'œil.
4. **Synchronisation (point 23, tâche 22)** :
   - Avec Google connecté, l'ouverture de Synchronisation montre brièvement l'écran de
     configuration, avec la phrase d'en-tête, avant le tableau de bord du compte lié. Il faut
     ouvrir directement le bon écran.
   - La synchronisation Google Drive d'Issa échoue : cause à diagnostiquer. Aucune connexion
     ni manipulation de son compte sans son accord.
5. **Menu de sélection (point 15, remarque hors tâche)** : au-delà de 3 mots sélectionnés,
   « Définir » disparaît et rien ne le remplace : un espace vide reste. Proposition d'Issa :
   faire monter « Demander à l'IA » à cette place dans ce cas.

**Traités le 2026-12-10 et validés sur appareil par Issa** :

1. Démo de l'onboarding révoquée : `fb1bb2a0`. Une nouvelle démo reste à redéfinir avec Issa.
2. « Livres lus » rétabli : il compte les livres terminés dans la période (`d7264bf7`).
3. Bouton « Auto » : pastille pleine et cochée quand il est actif, barre atténuée (`999b1f27`).
4. Synchronisation :
   - l'écran s'ouvre sans montrer la configuration à un compte lié (`edf47198`) ;
   - l'échec venait de l'autorisation Google expirée : reconnexion faite par Issa ;
   - le bandeau dit désormais la cause et propose « Se reconnecter » (`e87cbb99`, MIGRATION_59_60).
   - Reste ouvert, hors code : l'application OAuth en mode Test dans Google Cloud fait expirer
     l'autorisation tous les 7 jours.
5. « Demander à l'IA » remplace « Définir » au-delà de 3 mots (`e26a73d2`).

---

## Clôture

- `./gradlew build` complet vert avant tout push, lancé par Issa.
- Le rapport d'audit et ses captures restent hors de git, sauf décision contraire d'Issa.
- Lot clos par Issa : supprimer ce plan dans un commit à part.
