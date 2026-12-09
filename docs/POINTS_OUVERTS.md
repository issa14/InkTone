# Points ouverts

Défauts, manques et idées repérés mais pas encore traités. Un point traité est
retiré de la liste dans le commit qui le règle. Un point n'est pas une
décision : il se rediscute sur ses mérites au moment de le prendre.

Chaque point dit où le constater. Avant de s'y fier, vérifier qu'il est
toujours ouvert dans le code.

## Défauts

- **InkTone absent de « Ouvrir avec »** pour un EPUB, un PDF ou un TXT.
  L'activité ne déclare qu'un filtre `MAIN`/`LAUNCHER`, aucun `VIEW`
  (`app/src/main/AndroidManifest.xml`). Il faudrait un filtre `VIEW` par type
  MIME, puis importer le fichier reçu, ou ouvrir le livre s'il est déjà dans la
  bibliothèque. Repéré le 2026-12-09.
- **« Copier le passage » copie un extrait tronqué** : l'extrait d'une
  annotation est coupé à `Annotation.MAX_EXCERPT_LENGTH`
  (`ReaderViewModel.kt`, `take(Annotation.MAX_EXCERPT_LENGTH)`).
- **Pré-analyse retentée à chaque démarrage** : `RefreshStalePreAnalysesUseCase`
  échouait sur « L'Art d'avoir toujours raison » (page de titre hors
  `readingOrder`) et recommençait indéfiniment. Non revérifié depuis.
- **Lignes justifiées** : les positions Compose (`getBoundingBox`,
  `getPathForRange`) ignorent l'étirement des espaces ; les paragraphes à
  figurines sont pour l'instant alignés à gauche. Le surlignage de narration
  pourrait dériver de la même façon (non vérifié).

## Manques

- **Sélection multiple dans Livres** : chaque action passe par le menu d'un
  seul livre. Proposé le 2026-12-09 : l'appui long sélectionne (le ⋮ garde le
  menu d'un livre) ; actions Favori, Épingler, Supprimer, Tout sélectionner.
  En attente de décision.
- **Étiquettes** : aucun concept d'étiquette dans le modèle ni dans la base.
  Lot à part, après la sélection multiple (table, migration et son test,
  filtre, gestion des étiquettes).
- **Modifier le titre et l'auteur d'un livre** : rien ne le permet, quel que
  soit le format. Utile surtout pour les TXT, titrés par leur nom de fichier.
- **EPUB à mise en page fixe** (`pre-paginated`, ex. « Gagner aux échecs ») :
  affiché comme un livre recomposable ; il faudrait des pages fixes. Lot à
  chiffrer.

## Performances

- **Import** : après le correctif CSS, le poste suivant est l'index plein texte
  (27 s sur 84 s pour le coffret GoT), puis un import en deux temps. Mesure :
  `ImportProfilingTest` (`infrastructure/worker`, androidTest).

## Publication Play Store

- **Voix française** : la voix upmc publiée par sherpa est l'ancienne chaîne
  lessac, à usage non commercial (remplacée par siwis, ADR-031). Une version
  contenant siwis doit sortir avant toute publication : la 1.1.0 télécharge
  encore upmc.
- **espeak-ng (GPL-3.0)**, compilé dans sherpa-onnx avec `espeak-ng-data` :
  sources correspondantes et texte de la licence dans À propos (ADR-032
  proposé).
- **Edge** : API Microsoft non officielle (ADR-024), risque à trancher.
- **Fiches légales** : `docs/legal/DATA_SAFETY.md` et
  `docs/legal/POLITIQUE_CONFIDENTIALITE.md` à revérifier.

## Idées

- **Dictionnaire hors ligne** (Wiktionnaire) : étape possible après « Définir »
  par application externe. Non décidé.
