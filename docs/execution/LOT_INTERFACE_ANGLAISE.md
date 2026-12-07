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

- `core/designsystem` : formateurs de `FrenchTypography.kt` réécrits à partir
  des ressources (`plurals`), testés en français et en anglais ; puis
  `core/ui`, `app` (navigation basse, dialogues communs).
- Domaine : `voiceLabel` et `Genre.label` quittent le domaine. La présentation
  associe à chaque voix et à chaque genre sa chaîne.
- Infrastructure : erreurs affichées en valeurs typées (téléchargement de
  voix, synchronisation) ; noms des canaux de notification et notification de
  téléchargement en ressources.
- `BookActionsSheet` : le nom de la langue d'un livre suit la langue de
  l'interface.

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

### Palier 3 — Nettoyage et vérification complète

1. Liste tolérée vide ; relevé `en-XA` de tous les écrans sans un texte en dur.
2. `UserPreferences.language` retirée du domaine.
3. Blueprint §1.3 mis à jour (le constat « aucun strings.xml » devient faux).
4. Parcours complet sur le V2206 en anglais, puis en français. La lecture et la
   narration d'un livre ne dépendent pas de la langue de l'interface.

## Sortie du lot

- [ ] Aucune chaîne d'interface en dur : liste tolérée vide, relevé `en-XA`
      propre sur tous les écrans.
- [ ] L'app est entièrement en anglais quand l'app est en anglais, et
      inchangée en français (vérifié sur appareil par Issa).
- [ ] Un changement de langue à chaud met à jour tous les textes, y compris
      ceux des ViewModels.
- [ ] Ajouter une langue ne demande que ses fichiers `values-xx/strings.xml`.
- [ ] `./gradlew build` vert sur `HEAD`.

## Hors périmètre

- La langue par défaut d'un livre sans métadonnée reste le français. La faire
  dépendre de la langue de l'interface changerait le découpage d'un même livre
  selon le téléphone ; la fiche du livre permet déjà de la corriger.
- Le tri des titres, la normalisation de recherche, la voix du téléphone par
  défaut (voir le constat).
- La fiche Play Store, la politique de confidentialité et la fiche de
  sécurité des données en anglais : à faire avec la publication.
- iOS et ordinateur (Blueprint §16.7).
