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

## Défauts

- **Aucune mise en valeur sur un EPUB à une page par fichier** : un résultat
  de recherche y est bien atteint, mais `ChapterLayoutCompleted` n'arrive
  jamais et la cible en attente expire (`armPendingHighlight`). Constaté le
  2026-12-11 sur « L'Attentat » (fichiers `page-N`, ligne d'état
  « Page 27 / 682 »).

## Manques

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
- **EPUB à mise en page fixe** (`pre-paginated`, ex. « Gagner aux échecs ») :
  affiché comme un livre recomposable ; il faudrait des pages fixes, soit un
  second moteur de rendu (WebView par page ou navigateur Readium), sans
  narration synchronisée ni annotations : 2 à 4 semaines au moins. Étape
  intermédiaire d'environ un jour : détecter ces livres à l'import et prévenir
  d'un rendu approximatif, comme pour les DRM (K7).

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
