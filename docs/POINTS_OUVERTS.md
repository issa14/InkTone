# Points ouverts

Défauts, manques et idées repérés mais pas encore traités. Un point traité est
retiré de la liste dans le commit qui le règle. Un point n'est pas une
décision : il se rediscute sur ses mérites au moment de le prendre.

Chaque point dit où le constater. Avant de s'y fier, vérifier qu'il est
toujours ouvert dans le code.

## Ordre de priorité

Ordre de traitement proposé : **P0**, prérequis de publication ; **P1**,
fiabilité du parcours de lecture ; **P2**, capacités utiles du lecteur et de la
bibliothèque ; **P3**, extensions non bloquantes.

1. **P1 — EPUB à mise en page fixe** : préserver sa pagination au lieu de le
   traiter comme un livre recomposable.
2. **P2 — Choix du genre par le lecteur** : la plupart des livres sans genre
   n'ont aucun sujet dans leur EPUB, seul un choix manuel les classe.
3. **P2 — Genre repris d'un autre tome de la série** : déduction sûre pour un
   livre sans genre.
4. **P2 — Puces et numéros des listes**, avec petites capitales et texte
   préformaté : quelques heures, gain sur de nombreux livres.
5. **P2 — Temps restant dans la ligne de statut** : la vitesse de lecture est
   déjà mesurée.
6. **P2 — Thème de lecture qui suit le mode sombre du système.**
7. **P2 — Export des surlignages d'un livre.**
8. **P2 — Minuterie « fin du chapitre ».**
9. **P2 — Session média Media3** : Android Auto, montre, reprise par le système.
10. **P2 — Police importée et espacement des lettres.**
11. **P2 — Dictionnaire hors ligne en fenêtre.**
12. **P2 — Double page des EPUB en paysage.**
13. **P3 — Le reste des manques**, selon l'usage : formats, widget, dossier
    surveillé, gestes, intégration au système.

## Défauts

- **Aucune mise en valeur sur un EPUB à une page par fichier** : un résultat
  de recherche y est bien atteint, mais `ChapterLayoutCompleted` n'arrive
  jamais et la cible en attente expire (`armPendingHighlight`). Constaté le
  2026-12-11 sur « L'Attentat » (fichiers `page-N`, ligne d'état
  « Page 27 / 682 »).

## Manques

Repérés en comparant le code au haut de gamme (Kindle, Apple Books, Kobo,
Moon+ Reader, KOReader, ReadEra, ElevenReader), le 2026-12-15.

### Rendu des EPUB

Le moteur de rendu ne connaît que quatre sortes de blocs : paragraphe, titre,
image, séparateur (`domain/model/BookBlock.kt`). Les manques ci-dessous en
découlent pour la plupart.

- **Listes sans puce ni numéro** : un `<li>` devient un paragraphe ordinaire
  (`JsoupChapterParser.kt`, branche `"p", "blockquote", "li", "td", "th"`),
  sans marqueur ni niveau d'imbrication. Une recette, un essai ou un manuel
  perdent leur structure. Marqueur `•` ou numéro réel (`<ol start>`, `type`),
  retrait par niveau.
- **Tableaux aplatis** : une rangée de cellules simples devient une ligne de
  texte avec séparateur (`tableRowBlock`), une cellule à contenu de bloc
  devient une suite de paragraphes. Rien d'une grille : colonnes alignées,
  défilement horizontal d'un tableau large, ou rendu du tableau en image.
- **CSS réduit à six propriétés** : `font-style`, `font-weight`, `display`,
  `text-align`, `text-indent`, `visibility` (`parseDeclarations`,
  `CssStyling.kt`). Ignorés : `font-size` (petits caractères, titres
  relatifs), `font-variant: small-caps`, `text-transform`, `color`, `margin`
  (citations et poèmes en retrait), `font-family`, et les `@font-face` sont
  retirés : les polices intégrées au livre ne servent jamais.
- **Petites capitales absentes** : ni `font-variant` ni `<span class="sc">`
  usuel ; `SpanStyles` (`domain/model/SpanStyles.kt`) n'a pas de style pour
  elles. Courantes en début de chapitre dans l'édition française.
- **Texte préformaté sans chasse fixe** : les blancs de `<pre>` sont gardés
  (`isInsidePre`), mais aucun style ne met `<pre>` ni `<code>` en police à
  chasse fixe (`SpanStyles` sans style de code).
- **Pas de mode « styles de l'éditeur »** : aucun réglage ne laisse le livre
  imposer sa police, ses tailles et ses marges, comme le proposent Kindle
  (« police de l'éditeur ») ou Apple Books.
- **MathML ignoré** : `<math>` n'a pas de traitement dans
  `JsoupChapterParser.kt` ; il tombe dans la branche par défaut et seul son
  texte brut est repris.
- **Écriture de droite à gauche et texte vertical** : aucune lecture de `dir`
  ni de `writing-mode`. Hors de la cible francophone : à garder en tête si une
  langue de lecture s'ajoute.
- **EPUB à mise en page fixe** (`pre-paginated`, ex. « Gagner aux échecs ») :
  affiché comme un livre recomposable ; il faudrait des pages fixes, soit un
  second moteur de rendu (WebView par page ou navigateur Readium), sans
  narration synchronisée ni annotations : 2 à 4 semaines au moins. Étape
  intermédiaire d'environ un jour : détecter ces livres à l'import et prévenir
  d'un rendu approximatif, comme pour les DRM (K7).
- **Pas de double page pour les EPUB** : la planche de deux pages
  (`PageSpreads.kt`) ne sert qu'aux PDF (`FixedPageContent.kt`). Un EPUB en
  paysage ou sur tablette s'étale sur une seule colonne aux lignes trop
  longues.

### Formats

`detectPublicationFormat` (`domain/model/PublicationFormatDetection.kt`) et le
filtre « Ouvrir avec » du manifeste ne connaissent qu'EPUB, PDF et TXT.

- **MOBI et AZW3 sans DRM** : les anciennes bibliothèques Kindle ; Moon+,
  ReadEra et KOReader les ouvrent.
- **Bandes dessinées CBZ et CBR** : lecture image par image, double page,
  sens de lecture.
- **Autres formats texte** : FB2, DOCX, HTML, Markdown, RTF.

### Réglages de lecture

- **Police importée par le lecteur** : `FontFamily`
  (`domain/model/UserPreferences.kt`) est une liste fermée de cinq valeurs ;
  aucun import de fichier TTF ou OTF.
- **Espacement des lettres et des mots** : aucun réglage dans
  `UserPreferences`.
- **Graisse du texte** : aucun réglage pour épaissir le trait, utile sur un
  écran peu lumineux ou avec une police fine (Kindle, Kobo).
- **Thème de lecture qui suit le mode sombre** : le thème de lecture
  (`UserPreferences.theme`) ne bascule ni avec le mode sombre du système ni à
  heure fixe ; seul le thème de l'app suit le système (`appTheme`). Le soir, il
  faut changer de thème à la main.
- **Marges et espacement des paragraphes en trois crans** : choix motivé
  (commentaire de `readerMarginStep`), mais plus grossier que Kindle ou
  KOReader. À rediscuter si un livre précis le réclame.

### Pages et gestes

- **Zones de tap fixes** : 20 % de chaque bord (`EDGE_TAP_FRACTION`,
  `PagedChapterContent.kt`), sans réglage de taille ni option « tout l'écran
  avance », pratique pour la lecture à une main.
- **Luminosité par glissement** : la luminosité se règle seulement depuis le
  panneau (`ReaderBrightnessBar.kt`), pas par un glissement vertical au bord
  de l'écran.
- **Verrouillage de l'orientation** : aucun `requestedOrientation` dans l'app ;
  lire couché impose de verrouiller la rotation du téléphone entier.

### Ligne de statut

- **Temps restant dans le chapitre et dans le livre** : la ligne de statut
  (`StatusLineBar.kt`) montre la page dans le chapitre, le pourcentage et
  l'heure, pas de « 12 min restantes dans le chapitre » à la façon de Kindle.
  La vitesse de lecture visuelle est déjà mesurée (`VisualReadingCredit.kt`,
  statistiques).
- **Niveau de batterie** : absent de la ligne de statut, utile en mode
  immersif où la barre système est masquée.

### Annotations

- **Export des surlignages d'un livre** : les annotations ne sortent que par
  la sauvegarde chiffrée (`BackupManager.kt`) ou une à une par le partage
  (`LibraryItemsViewModel.deliverPassage`). Seules les notes libres
  s'exportent en Markdown (`FreeNoteEditorScreen.kt`). Exporter tout un livre
  en Markdown ou HTML (passage, note, chapitre, date), puis éventuellement vers
  Readwise ou Notion.
- **Citation partagée en image** : le partage n'envoie que du texte
  (`passageShareText`) ; pas de carte avec le passage, le titre et la
  couverture.
- **Annotations d'un PDF** : celles contenues dans le fichier sont dessinées
  sur la page (`renderAnnot = true`, `PdfRendering.kt`), mais pas importées
  comme annotations InkTone : absentes de l'onglet Notes et de la recherche.

### Dictionnaire et traduction

- **Dictionnaire hors ligne en fenêtre** : « Définir » envoie le mot à une
  autre app (`ACTION_PROCESS_TEXT`, `selection/SelectionTextApps.kt`) et quitte
  le livre. Kindle, Apple Books, KOReader et Moon+ montrent la définition dans
  une fenêtre, sans réseau. Piste : dictionnaires StarDict, Wiktionnaire
  français en premier.
- **Wikipédia et traduction dans le livre** : mêmes renvois vers une autre app,
  sans aperçu en fenêtre.
- **Carnet de vocabulaire** : les mots cherchés ne sont pas retenus (Kindle,
  « Vocabulary Builder »).

### Narration

- **Session média ancienne** : `AudioPlaybackService.kt` s'appuie sur
  `android.media.session.MediaSession`, pas sur Media3
  (`MediaLibraryService`). Sans navigateur de médias : pas d'Android Auto, pas
  de montre Wear OS, pas de reprise de la narration depuis les commandes média
  du système après fermeture de l'app.
- **Minuterie de sommeil limitée** : 15, 30 ou 45 minutes seulement
  (`SLEEP_TIMER_CHIP_MINUTES`, `SleepTimerPanel.kt`). Manquent « fin du
  chapitre », une durée libre et « secouer pour prolonger », courants dans les
  apps de livres audio.

### Bibliothèque

- **Choix du genre par le lecteur** : le genre est seulement déduit des sujets
  de l'EPUB (`domain/model/Genre.kt`) et l'édition des métadonnées ne touche
  que titre et auteurs. Sur « My library » (587 EPUB, 2026-12-15), 231 livres
  sortent sans genre, dont 214 sans aucun sujet ; enrichir la table n'en
  récupère que 3 ou 4. Choisir un ou plusieurs genres depuis la fiche et depuis
  la sélection multiple, le choix primant sur la déduction (colonne, migration
  et son test). Environ 1 à 2 jours. Les étiquettes du lecteur
  (`domain/model/Tag.kt`) n'y suppléent pas : elles classent à la façon du
  lecteur, hors de l'écran Genres.
- **Genre repris d'un autre tome de la série** : un livre sans genre prendrait
  celui des autres tomes de sa série (14 livres sur « My library »). Le genre
  d'un autre livre du même auteur, écarté : peu fiable (« Huis clos » rangé en
  roman).
- **Couverture choisie par le lecteur** : la couverture vient du livre ou de
  sa première page (`RegenerateCoversUseCase`) ; aucun moyen d'en choisir une
  image.
- **Dossier surveillé** : l'import passe par le sélecteur, fichier par fichier
  ou par lot ; aucun dossier dont les nouveaux livres s'importent seuls. Le
  Storage Access Framework le permet (`ACTION_OPEN_DOCUMENT_TREE` et
  permission persistante), sans enfreindre K5.
- **Métadonnées en ligne** : résumé, genre, série et couverture ne se
  complètent pas depuis Open Library ou Google Books. En option seulement :
  l'app est hors ligne par défaut (ADR-003, ADR-010).
- **Connexion sans fil à Calibre** : envoi des livres depuis Calibre sur le
  réseau local (« Smart Device App »). Le serveur de contenu de Calibre passe
  déjà par OPDS.

### Synchronisation

- **Synchronisation de KOReader** (serveur `kosync`) : positions partagées avec
  KOReader et ses liseuses. Besoin de niche.

### Intégration au système

- **Widget d'écran d'accueil** : aucun `AppWidgetProvider` ni Glance. Un
  widget « Reprendre » avec lancement de la narration irait avec l'identité de
  l'app.
- **Raccourcis de l'icône** : aucun `ShortcutManager` ; un appui long sur
  l'icône ne propose pas « Reprendre la lecture ».
- **Tuile des réglages rapides** : aucun `TileService` pour lancer ou mettre en
  pause la narration.
- **Liseuses à encre électronique** : aucun mode sans animation ni
  rafraîchissement d'écran (Boox, Meebook). Hors de la cible téléphone.

## Performances

- **Import** : coffret GoT (`ImportProfilingTest`, `infrastructure/worker`,
  androidTest) importé en 77 s une fois l'index plein texte regroupé, contre
  88 s avant (index : 26 s → 13 s). Le parsing des chapitres en prend
  désormais 60 s : prochain levier, un import en deux temps.
- **Fluidité pendant un import de masse** : import réel de 599 fichiers
  (679 Mo, build benchmark, V2206, 2026-12-11) en 19 min, sans plantage ni
  doublon manqué. Mais 45 % des images en retard (médiane 25 ms, 99e centile
  117 ms) pour 7 ms de GPU : le thread principal est saturé. Hypothèse non
  vérifiée : chaque livre inséré relance les requêtes de la bibliothèque et
  recompose la grille. Contexte : gros cœurs bridés à 1,34 GHz par la chaleur
  pendant 90 % de l'import, mémoire de l'app jusqu'à 558 Mo (340 Mo en
  moyenne). Mesure : `dumpsys gfxinfo com.inktone.app` remis à zéro avant
  l'import. À l'usage, Issa juge le défilement propre pendant l'import
  (2026-12-11) : piste d'optimisation, pas un défaut ressenti.
