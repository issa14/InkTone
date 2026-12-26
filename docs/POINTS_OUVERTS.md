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

8. **P2 — Android Auto et montre** : catalogue à parcourir sur la session Media3.
10. **P3 — Le reste des manques**, selon l'usage : formats, rendu, annotations,
    liseuses à encre électronique.

## Manques

Repérés en comparant le code au haut de gamme (Kindle, Apple Books, Kobo,
Moon+ Reader, KOReader, ReadEra, ElevenReader), le 2026-12-15.

### Rendu des EPUB

Le moteur de rendu ne connaît que quatre sortes de blocs : paragraphe, titre,
image, séparateur (`domain/model/BookBlock.kt`). Les manques ci-dessous en
découlent pour la plupart.

- **Tableaux hors grille** : un tableau dont une cellule porte une liste, un
  tableau ou une illustration reste aplati, une rangée par ligne de texte
  (`gridTableBlocks`). Une cellule fusionnée sur plusieurs rangées
  (`rowspan`) se pose dans la première, sans centrage vertical. Un tableau
  trop large se coupe au bord de la page et s'ouvre en grand (`TableViewer`) :
  la narration n'y surligne pas les cellules hors de la page.
- **Formules MathML sur une ligne** : `collectMath` les écrit comme un
  lecteur d'écran (`x2 + (a + b)/2`, exposants et indices en styles). Rien
  d'une mise en page à deux dimensions : barre de fraction, bornes empilées
  d'une somme, matrices. Il faudrait un moteur de formules, ou leur rendu en
  image.
- **Texte vertical** : le sens d'un paragraphe, ses marges et l'ordre des
  pages d'un livre de droite à gauche sont rendus, mais le texte vertical
  (`writing-mode`) n'a aucun rendu : Compose ne met pas de texte en colonnes
  verticales, il faudrait un moteur à part. Hors de la cible francophone.
- **EPUB à mise en page fixe** (`pre-paginated`, ex. « Gagner aux échecs ») :
  affiché comme un livre recomposable. Écarté par Issa le 2026-12-26,
  à ne pas reprendre sans sa demande : il faudrait des pages fixes, soit un
  second moteur de rendu (WebView par page ou navigateur Readium), sans
  narration synchronisée ni annotations : 2 à 4 semaines au moins. L'import
  les reconnaît déjà et prévient d'un rendu recomposé
  (`PublicationMetadata.isFixedLayout`).

### Formats

`detectPublicationFormat` (`domain/model/PublicationFormatDetection.kt`) et le
filtre « Ouvrir avec » du manifeste connaissent EPUB, PDF, TXT, CBZ et les
documents convertis (`ConvertibleDocument`).

- **KFX** : le format récent d'Amazon n'est pas lu ; un livre avec DRM ne le
  sera jamais. Les `.mobi`, `.azw` et `.azw3` sans DRM sont convertis.
- **Bandes dessinées CBR** (archives RAR) : refusées à l'import, y compris sous
  l'extension `.cbz` ; il faudrait un décodeur RAR.
- **Documents convertis à l'import** (`infrastructure/parser/.../convert/`) :
  les images distantes d'une page web, et les images WMF ou EMF d'un RTF ou d'un
  document Word, n'y entrent pas ; d'un `.doc` de Word 6 ou 95, seul le texte est lu ; une correction
  du convertisseur ne vaut que pour les prochains imports.

### Réglages de lecture

- **Marges et espacement des paragraphes en trois crans** : choix motivé
  (commentaire de `readerMarginStep`), mais plus grossier que Kindle ou
  KOReader. À rediscuter si un livre précis le réclame.

### Annotations

- **Export vers Readwise ou Notion** : l'export d'un livre sort en HTML ou
  Markdown (`AnnotationsExport.kt`), par le partage ou dans un fichier ; aucun
  envoi direct à ces services.

### Dictionnaire et traduction

- **Dictionnaire français de définitions à télécharger** : FreeDict, seule source
  proposée (`FreeDictCatalog`), n'a que des dictionnaires bilingues ; un
  dictionnaire français-français s'ajoute encore par fichier.
- **Wikipédia et traduction dans le livre** : renvois vers une autre app
  (`ACTION_PROCESS_TEXT`, `selection/SelectionTextApps.kt`), sans aperçu en
  fenêtre.
- **Carnet de vocabulaire** : les mots cherchés ne sont pas retenus (Kindle,
  « Vocabulary Builder »).

### Narration

- **Android Auto et montre** : la session Media3 (ADR-034) ne propose que le
  livre de reprise, sans catalogue à parcourir ; Android Auto n'est pas
  déclaré. Les commandes depuis une montre Wear OS n'ont jamais été vérifiées.

### Bibliothèque

- **Fiches en ligne, suite** : la recherche Open Library se fait livre par
  livre, sans série ni éditeur (Open Library mêle les éditeurs de toutes les
  éditions). Google Books couvrirait mieux les livres français mais refuse tout
  appel sans clé d'API (quota anonyme nul) : il faudrait une clé, jamais
  committée (K10).
- **Connexion sans fil à Calibre** : envoi des livres depuis Calibre sur le
  réseau local (« Smart Device App »). Le serveur de contenu de Calibre passe
  déjà par OPDS.

### Synchronisation

- **Synchronisation de KOReader** (serveur `kosync`) : positions partagées avec
  KOReader et ses liseuses. Besoin de niche.

### Intégration au système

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
