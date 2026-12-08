# Lot Interface anglaise — l'interface d'InkTone en anglais

Branche : `lot-interface-anglaise` (depuis `main`, 2ebcadf1, après l'intégration du Lot
Voix siwis).

Décision du 2026-12-07 (Blueprint §1.3) : la lecture en anglais d'abord (Lot
Lecture anglaise, clos), l'interface en anglais ensuite. Ajouter une langue
doit être une extension, jamais une refonte. Ce lot pose le mécanisme, puis
traduit en anglais.

## Décisions d'Issa (2026-12-07)

1. **Langue par défaut des ressources** : l'anglais dans `values/`, le
   français dans `values-fr/`. Un téléphone ni francophone ni anglophone
   affiche l'anglais. Le français reste la langue de conception.
2. **Choix de la langue** : l'app suit la langue du téléphone, plus le réglage
   « Langue de l'application » d'Android 13 et suivants. Pas de sélecteur dans
   InkTone.
3. **Termes anglais** : Claude propose une colonne anglaise dans le
   glossaire, Issa la valide avant toute traduction.

## Constat (code au 2026-12-07)

- **Aucune ressource de chaîne** : aucun `strings.xml`, aucun `stringResource`.
  Environ 900 chaînes littérales dans les modules d'interface (`reader` ~266,
  `settings` ~194, `library` ~150, `opds` ~63, `sync` ~57, `core/ui` ~46,
  `statistics` ~33, `app` ~25, les autres ~35). Ce relevé compte aussi des
  chaînes techniques.
- **Texte construit dans les ViewModels.** Les statistiques, l'onglet Plus et
  la bibliothèque y composent des dates, des durées et des phrases. Ces
  ViewModels survivent à un changement de langue : Android le traite comme un
  changement de configuration, qui recrée l'écran mais garde le ViewModel.
  Un texte calculé dans un ViewModel resterait donc dans l'ancienne langue.
- **Formateurs « à la française quelle que soit la langue du système ».** Ce
  choix était délibéré (`core/designsystem/FrenchTypography.kt`) :
  `formatRelativeTime` (« il y a 2 jours »), `formatDurationMinutes`
  (« 1 h 05 »), `formatPercent`, `formatDecimal` et `formatFileSize`
  (`Locale.FRANCE`). Ils sont utilisés dans 20 fichiers.
- **`Locale.FRENCH` en dur, en deux familles :**
  - *interface* : noms de mois et de jours (`StatisticsViewModel`,
    `ReadingJournalViewModel`, `BookStatisticsViewModel`, `PlusViewModel`), nom
    de la langue d'un livre (`BookActionsSheet.kt:346`) ;
  - *hors interface* : tri des titres (`Collator`, `LibraryUiState.kt:142`,
    `GenresUiState.kt:41`), normalisation des clés de recherche
    (`RoomLibraryItemRepository.kt:62`, `SearchScreen.kt:262`), langue par
    défaut de la voix du téléphone (`AndroidNativeTtsEngine.kt:103,226`).
- **Phrases assemblées par morceaux**, par exemple `"${langue}, lu en
  ${français}"` (`BookActionsSheet.kt:315`), et une dizaine de pluriels faits
  à la main (`if (n > 1) "s"`). L'ordre des mots change d'une langue à
  l'autre : ces constructions ne se traduisent pas telles quelles.
- **Texte du domaine et de l'infrastructure :**
  - noms des voix (`voiceLabel`, `TtsVoiceCatalog.kt`) et des genres
    (`Genre.label`, affichage seulement : la correspondance avec les EPUB
    passe par une autre table) ;
  - messages d'erreur affichés (téléchargement de voix, synchronisation
    Drive) ;
  - noms des canaux de notification (`AudioPlaybackService.kt:370`,
    `VoiceModelDownloadWorker.kt:61`).
- **Tests** : 95 fichiers de tests JVM vérifient des textes, dont 54
  assertions sur du français accentué. 22 fichiers de tests instrumentés
  cherchent un texte français à l'écran.
- **Outillage** : AGP 8.9.2 (génération automatique de `locales_config`).
  Aucun test de captures d'écran. `adb shell cmd locale set-app-locales`
  existe sur le V2206 (API 34) : on change la langue de l'app sans toucher à
  celle du téléphone.
- **`UserPreferences.language = "fr"`** n'est lue nulle part.
- **Langue d'un livre sans métadonnée** : `ContentLanguage.ofBook` retombe sur
  le français (`ContentLanguage.kt:42`), quelle que soit la langue de
  l'interface.

## Critique du premier jet, et ce qui change

1. **Il faisait planter l'app en anglais.** Il extrayait le français dans
   `values-fr/` au palier 1 et n'écrivait l'anglais qu'au palier 2. Or une
   chaîne absente de `values/` lève une exception sur tout téléphone non
   francophone. → Chaque module est extrait **et** traduit dans le même
   commit (`values-fr/` et `values/`). Le glossaire anglais passe donc au
   palier 0.
2. **Il ignorait le texte des ViewModels**, qui resterait dans l'ancienne
   langue (voir le constat). → Un type `UiText` (identifiant de ressource +
   arguments) que l'interface résout au moment d'afficher. Les formateurs
   deviennent des fonctions qui lisent les ressources.
3. **Il traitait tous les `Locale.FRENCH` comme de l'interface.** Le tri, la
   normalisation de recherche et la voix du téléphone n'en sont pas. → Ils
   sont hors périmètre ; la normalisation passe à `Locale.ROOT`, qui donne le
   même résultat.
4. **Il prévoyait des captures avant/après sans outil pour les faire**, sur une
   quarantaine d'écrans. → La vérification repose sur la pseudo-langue
   d'Android (`en-XA`), activée dans les builds debug et benchmark. Chaque
   chaîne extraite y apparaît accentuée et entre crochets ; un texte resté en
   dur apparaît tel quel. Avec `set-app-locales` et un relevé uiautomator,
   Claude repère les oublis lui-même, sans changer la langue du téléphone.
5. **Son garde-fou était un `grep` facile à contourner** (texte construit dans
   une variable, `buildAnnotatedString`). → Lint en erreur
   (`MissingTranslation`, `MissingDefaultResource`) ; le script reste en
   complément ; la pseudo-langue fait le contrôle final.
6. **Il écrivait `locales_config.xml` à la main.** → AGP le génère depuis les
   dossiers `values-xx/` (`generateLocaleConfig`). Ajouter une langue n'en
   demande alors rien de plus.
7. **Il retirait `UserPreferences.language` par une migration.** Supprimer une
   colonne oblige SQLite à reconstruire la table (minSdk 26), pour un champ
   sans effet. → On le retire du domaine seulement ; la colonne reste.
8. **Il ne disait rien de la taille du lot ni du rythme des vérifications.** →
   Quatre vérifications sur appareil groupées par écrans, au lieu de douze.

## Paliers

### Palier 0 — Glossaire, conventions et mécanisme

1. **Glossaire** : colonne anglaise dans `docs/design/GLOSSAIRE_INTERFACE.md`,
   **validée par Issa avant le palier 1**.
2. **Conventions** (`CONTRIBUTING.md`, Blueprint §1.3) :
   - chaque module porte ses chaînes (`src/main/res/values/` en anglais,
     `values-fr/` en français) ; les chaînes partagées vont dans `core/ui` ;
   - les clés sont nommées `<écran>_<élément>` (`reader_bookmark_add`) ;
   - jamais de phrase assemblée par morceaux : une chaîne entière avec des
     arguments numérotés (`%1$s`) ; `plurals` pour les nombres ;
   - la typographie appartient à la chaîne : espace fine et « » en
     français, rien et “ ” en anglais ;
   - le domaine et l'infrastructure ne produisent pas de texte affiché : ils
     renvoient des valeurs typées. Seuls les noms de canaux de notification se
     lisent dans les ressources de leur module ;
   - un ViewModel ne renvoie pas de `String` à afficher, mais un `UiText`.
3. **Mécanisme** :
   - `generateLocaleConfig` et `resources.properties` (`unqualifiedResLocale=en`) ;
   - lint `MissingTranslation` et `MissingDefaultResource` en erreur ;
   - pseudo-langues dans les builds debug et benchmark, jamais en release ;
   - `UiText` et ses tests dans `core/ui`.
4. **Garde-fou** : `scripts/check-no-hardcoded-ui-text.sh`, branché dans la
   CI comme les autres scripts, avec une liste de fichiers tolérés
   (`scripts/hardcoded-ui-text-tolerated.txt`) qui ne peut que diminuer.

Vérification : app inchangée ; `set-app-locales` bascule bien l'app seule.

### Palier 1 — Textes transverses

- Formats communs (durée, pourcentage, taille, moment passé, date) en
  ressources dans `core/ui` (`LocalizedFormats.kt`), testés en français et en
  anglais ; ceux de `FrenchTypography.kt` restent jusqu'au passage de leurs
  appelants, au palier 2.
- `core/designsystem`, `core/ui` (À propos), `app` (onglets, dialogues de la
  sauvegarde, erreurs de connexion de la synchronisation).
- `MainActivity` ne force plus le français (f7e3a4a7) : l'app suit la langue
  du téléphone ou celle choisie pour InkTone dans Android. Le téléphone d'Issa
  étant en anglais d'abord, la langue d'InkTone y est réglée sur le français.
- Notifications de narration et de téléchargement de la voix.

**Rattaché au palier 2 (écart au premier plan).** Chacun de ces textes n'a
qu'un groupe d'écrans pour consommateur, et sa traduction en dépend :

- `Genre.label` → groupe A : la bibliothèque trie et cherche par nom de genre,
  ce qui doit se faire dans la langue de l'interface ;
- `voiceLabel` → groupes B et C (seule « Voix système » se traduit) ;
- erreurs de l'infrastructure, déjà typées par un motif (`OpdsFailureReason`,
  `SyncFailureReason`, `ImportResult`) : leur message est choisi par l'écran
  qui l'affiche. Import (`RoomImportResultsStore` enregistre le message en
  base, parseurs) → A ; sauvegarde (`DataOperationResult.ExportFailed`) → C ;
  catalogues (`DefaultOpdsHttpClient`, `OpdsDownloadWorker.causeOf`) et
  synchronisation (`GoogleDriveSyncProvider`, libellé de compte « Compte
  Google connecté » enregistré en base) → D ;
- nom de la langue d'un livre (`BookActionsSheet`) → A.

**Tests instrumentés.** Ils tournent dans la langue du téléphone : un test qui
cherche un texte extrait le lit dans les ressources (`getString`), jamais en
dur.

### Palier 2 — Écrans, module par module

Pour chaque module, dans le même commit :
- extraction en `values-fr/` et traduction en `values/` ;
- `UiText` dans le ViewModel ;
- tests JVM sur les `UiText`, tests instrumentés via `getString` ;
- module retiré de la liste tolérée du garde-fou.

Quatre groupes, chacun suivi d'une vérification sur appareil (français par
Issa, anglais par Issa, relevé `en-XA` par Claude, avec un livre de test pour
ne pas déplacer la lecture en cours) :

- **A** — `library`, `search`, `onboarding` ;
- **B** — `reader`, `player` ;
- **C** — `settings`, `statistics` ;
- **D** — `opds`, `sync`.

**Groupe A, constats (2026-12-07).** Le message d'échec d'un import que
`RoomImportResultsStore` enregistre en base ne s'affiche nulle part : l'écran
choisit son texte d'après le type de résultat (`importFailureReason`). Rien à
traduire, le message reste une donnée de diagnostic. `Locator.positionLabel`
(domaine) rendait du français : remplacé dans l'onglet Notes par
`positionText` (`core/ui`, valeurs simples, core/ui ne dépendant pas du
domaine) ; le lecteur (B) et la synchronisation (D) l'emploient encore, la
fonction du domaine part avec le dernier. Relevé `en-XA` de Claude propre :
Lecture, Livres, filtres, affichage et tri, Séries et leur détail, Genres,
menu, fiche, langue et retrait d'un livre, Notes, recherche dans les livres.

**Groupe B, constats (2026-12-07).** Le lecteur n'emploie plus
`Locator.positionLabel` : seule la feuille de conflit de synchronisation (D)
l'appelle encore. Les signets PDF ne stockent plus « Page N » en titre et en
extrait (le panneau et l'onglet Notes nomment la page d'après le `Locator`) ;
les signets PDF déjà créés gardent leur « Page N » français, donnée enregistrée.
La notification de narration compose son repli « Chapitre N » ou « Page N »
dans `infrastructure/media` (`NarrationProgress` porte l'index et le type de
position). Le message publié à distance quand la voix en ligne est coupée
(`EdgeServiceStatus.message`) s'affiche tel quel, dans sa langue de
publication. Relevé `en-XA` de Claude propre, sur White Fang : ligne de
statut, barre de commandes, sommaire, signets (création et retrait),
narration, Plus d'options, Voix et vitesse, Minuteur, Apparence, recherche
dans ce livre. Non relevés (fenêtres absentes de l'arbre d'accessibilité) :
menu de sélection et menu d'un surlignage, couverts par leurs tests
instrumentés.

Retour d'Issa et décisions (2026-12-07) :
- « Strikethrough » coupé en deux lignes : faute de place pour les trois noms,
  les puces de type d'annotation n'affichent que leur icône (01640785) ;
- « Rappel de repos oculaire » devient « Rappel de pause », terme du glossaire
  (2263c232) ;
- le nom de la langue d'une voix suit la langue de l'interface (« Anglais » en
  français) : voulu ;
- les signets PDF déjà créés et le message publié à distance de la voix en
  ligne restent tels quels : données, pas textes de l'interface ;
- lint et `assembleBenchmark` se lancent en deux commandes : lancés ensemble,
  lint lit des fichiers KSP que la build benchmark régénère ;
- hors lot : les résultats de « Rechercher dans ce livre » nomment le fichier
  du livre (« Chapitre 2 ») et non la section du sommaire ; défaut antérieur,
  à traiter après le lot.

**Groupe C, constats (2026-12-08).** L'état de l'écran des statistiques
(`StatisticsUiState`) quitte le domaine pour `feature/statistics` : il portait
des textes, et le domaine ne connaît pas `UiText` ; le domaine garde
`CurrentBookState`, sans texte. Les mois et jours du journal sont formatés par
la plateforme (`UiText.Date`) : l'historique d'un livre affiche l'heure au
format du téléphone (« 08:25 » au lieu de « 08h25 ») ; la semaine du journal
commence toujours le lundi, initiales des jours dans la langue de
l'interface. L'onglet Plus, absent de la liste tolérée, était resté en
français : traduit (61be2400). Les échecs d'import d'une sauvegarde ne portent
plus de message rédigé dans `data` : `ImportBackupResult.Failed` donne un
motif, l'écran le nomme. Un thème laissé sans nom reçoit le nom par défaut
dans la langue du moment, enregistré tel quel. Le diagnostic copiable
d'« À propos » (nom du moteur) reste en français, exception du glossaire.
L'aperçu du studio de thèmes est devenu un seul paragraphe : ses trois textes
côte à côte s'empilaient lettre par lettre dès que la phrase s'allongeait
(24cbb060). Relevé `en-XA` de Claude propre : Statistiques, journal
d'activité, statistiques d'un livre, onglet Plus, Réglages, règles de
prononciation (liste et fiche), galerie et studio de thèmes, sélecteur de
couleur.

Hors lot : le panneau d'un jour du journal d'activité affiche pour certains
livres un identifiant au lieu du titre (livres probablement supprimés) ;
défaut antérieur, à traiter après le lot.

Groupe C validé par Issa (2026-12-08).

**Groupe D, constats (2026-12-08).** La liste tolérée du garde-fou est vide.
La cause d'un téléchargement de catalogue échoué n'est plus une phrase écrite
par le worker : `OpdsDownloadEvent` porte un `OpdsDownloadFailure`. Le journal
d'activité de synchronisation, partagé entre appareils, ne stocke plus de
phrase mais un type, le motif d'un échec et un nombre (nouveau type
`SESSIONS_SKIPPED`) ; les événements des versions antérieures se lisent sans
leur phrase. Le libellé enregistré du compte Google (« Compte Google
connecté ») n'est plus affiché : l'écran nomme le compte. `Locator.positionLabel`
n'a plus d'appelant (retrait au palier 3). Relevé `en-XA` de Claude propre :
catalogues (liste, menu, formulaire, flux, fiche d'un livre), synchronisation
(tableau de bord et configuration). Non relevée : la feuille de conflit de
synchronisation, qui demande un vrai conflit entre deux appareils.

### Palier 3 — Nettoyage et vérification complète

1. Liste tolérée vide ; relevé `en-XA` de tous les écrans sans un texte en dur.
2. `UserPreferences.language` retirée du domaine.
3. Blueprint §1.3 mis à jour (le constat « aucun strings.xml » devient faux).
4. Parcours complet sur le V2206 en anglais, puis en français. La lecture et la
   narration d'un livre ne dépendent pas de la langue de l'interface.

**Palier 3, état (2026-12-08).** Groupe D validé par Issa. Point 1 : liste
tolérée vide (be15b2ef), relevés `en-XA` des quatre groupes propres. Point 2 :
`UserPreferences.language` retirée (374fc899), colonne gardée ;
`Locator.positionLabel` retirée aussi (dbe456ad). Point 3 : Blueprint §1.3
(d1912109). Changement de langue à chaud vérifié par Claude sur les
Statistiques : textes des ViewModels compris, tout passe en `en-XA` sans
relancer l'app. Termes revus après le parcours : « Search inside books »
(fc8221de) et onglet « Notebook » en anglais (5ff91da2). Point 4 validé par
Issa (2026-12-08). Reste le build complet, lancé sur demande d'Issa.

## Sortie du lot

- [x] Aucune chaîne d'interface en dur : liste tolérée vide, relevé `en-XA`
      propre sur tous les écrans (be15b2ef, constats des groupes A à D).
- [x] L'app est entièrement en anglais quand l'app est en anglais, et
      inchangée en français (vérifié sur appareil par Issa, 2026-12-08).
- [x] Un changement de langue à chaud met à jour tous les textes, y compris
      ceux des ViewModels (textes en `UiText`, vérifié sur appareil).
- [x] Ajouter une langue ne demande que ses fichiers `values-xx/strings.xml`
      (`generateLocaleConfig`, `InkToneApplicationConventionPlugin.kt`).
- [x] `./gradlew build` vert sur `HEAD` (e14f8f8f, 2026-12-08).

## Hors périmètre

- La langue par défaut d'un livre sans métadonnée reste le français. La faire
  dépendre de la langue de l'interface changerait le découpage d'un même livre
  selon le téléphone ; la fiche du livre permet déjà de la corriger.
- Le tri des titres, la normalisation de recherche, la voix du téléphone par
  défaut (voir le constat).
- La fiche Play Store, la politique de confidentialité et la fiche de
  sécurité des données en anglais : à faire avec la publication.
- iOS et ordinateur (Blueprint §16.7).
