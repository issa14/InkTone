# Points ouverts

Défauts, manques et idées repérés mais pas encore traités. Un point traité est
retiré de la liste dans le commit qui le règle. Un point n'est pas une
décision : il se rediscute sur ses mérites au moment de le prendre.

Chaque point dit où le constater. Avant de s'y fier, vérifier qu'il est
toujours ouvert dans le code.

## Ordre de priorité

Ordre de traitement proposé : **P0**, prérequis de publication ; **P1**,
fiabilité du parcours de lecture ; **P2**, capacités utiles du lecteur et de la
bibliothèque ; **P3**, extensions non bloquantes. Les vérifications restent
des incertitudes, pas des défauts confirmés.

1. **P0 — OAuth Google** : sortir du mode Test, qui expire les autorisations
   après 7 jours, et vérifier la synchronisation.
2. **P0 — Accessibilité et adaptation** : vérifier TalkBack et les cibles de
   la fenêtre de sélection avant publication. Rotation paysage et échelle de
   texte 2,0 vérifiées sur V2206; les actions restent accessibles après
   défilement.
3. **P1 — Synchronisation de la narration** : vérifier le suivi du temps audio
   par le surlignage mot à mot.
4. **P1 — EPUB à mise en page fixe** : préserver sa pagination au lieu de le
   traiter comme un livre recomposable.
5. **P2 — Retour à la citation** : conserver le Locator pour rouvrir le passage
   cité depuis une note.
6. **P2 — Sélection multiple** : la rendre disponible dans les détails de
   séries, genres et auteurs.
7. **P2 — Métadonnées de livre** : permettre de corriger titre et auteur,
   particulièrement pour les TXT.
8. **P2 — Démo audio de l'onboarding** : redéfinir le scénario avant de
   réintroduire une démo réelle.
9. **P3 — Étiquettes** : construire cette capacité après la sélection multiple.
10. **P3 — Dictionnaire hors ligne** : extension facultative après la définition
    par application externe.
11. **P3 — Catalogue natif BEQ** : évaluer son coût et son modèle avant de
    remplacer la vue web existante.

## Défauts

- **Aucune mise en valeur sur un EPUB à une page par fichier** : un résultat
  de recherche y est bien atteint, mais `ChapterLayoutCompleted` n'arrive
  jamais et la cible en attente expire (`armPendingHighlight`). Constaté le
  2026-12-11 sur « L'Attentat » (fichiers `page-N`, ligne d'état
  « Page 27 / 682 »).
- **Résultats de recherche indiscernables** : une phrase répétée dans un
  chapitre (refrain, chapitre 59 du livre où « Un ange tombé du ciel. »
  revient deux fois) donne deux lignes identiques, sans position ni contexte
  pour les distinguer (`SearchResultItem`, `SearchScreen.kt`).

## Manques

- **Sélection multiple hors de Livres** : dans le détail d'une série, d'un
  genre ou d'un auteur, l'appui long ouvre encore le menu du livre
  (`PublicationListRow` sans `onLongClick`).
- **Citation sans retour au passage** : un passage cité dans une note libre
  n'est que du texte (`formatHighlightQuote`, `FreeNoteMarkdown.kt`) ; il ne
  garde pas le `Locator` de l'annotation, et rien ne ramène de la note au
  passage dans le livre.
- **Étiquettes** : aucun concept d'étiquette dans le modèle ni dans la base.
  Lot à part, à brancher sur la sélection multiple (table, migration et son
  test, filtre, gestion des étiquettes).
- **Modifier le titre et l'auteur d'un livre** : rien ne le permet, quel que
  soit le format. Utile surtout pour les TXT, titrés par leur nom de fichier.
- **EPUB à mise en page fixe** (`pre-paginated`, ex. « Gagner aux échecs ») :
  affiché comme un livre recomposable ; il faudrait des pages fixes. Lot à
  chiffrer.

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

## Vérifications UX

Les observations restant à vérifier sur l'appareil ne sont pas nécessairement
des défauts confirmés.

- **Synchronisation de la narration** : confirmer que le surlignage suit
  l'horloge audio et pas seulement des délais cumulés (`TtsHighlightRenderer`).
- **Accessibilité et adaptation** : TalkBack et les cibles de la fenêtre de
  sélection de texte restent à vérifier. Rotation paysage et échelle de texte
  2,0 vérifiées sur V2206; après défilement, les actions restent accessibles.

## Publication Play Store

- **OAuth Google en mode Test** : les autorisations expirent au bout de 7 jours.
  Définir le statut de l'écran de consentement et vérifier le parcours de
  synchronisation avant publication.

## Idées

- **Démo audio de l'onboarding** : la démo réelle a été révoquée (`fb1bb2a0`).
  Redéfinir le scénario avant de la réimplémenter, en tenant compte du poids
  embarqué et de la licence Siwis.
- **Dictionnaire hors ligne** (Wiktionnaire) : étape possible après « Définir »
  par application externe. Non décidé.
- **Connecteur natif de la BEQ** (`beq.ebooksgratuits.com`, plan Catalogues
  web, tâche 2.2 écartée le 2026-12-09) : parcourir la Bibliothèque
  électronique du Québec dans l'interface d'InkTone plutôt qu'en vue web
  (ADR-033). Gain : couvertures, interface uniforme. Coût : pages HTML faites
  à la main (titres en `<font color>`, liens de format réduits à des icônes,
  œuvres en plusieurs tomes sous un seul titre, collection « À tous les
  vents » de 620 Ko et 4 000 liens), encodage `windows-1252` non annoncé par
  le serveur, aucune recherche côté site. Demanderait de renommer la nature
  `OPDS` en `NATIVE` (migration), un repli « Ouvrir en mode site web » et la
  lecture du `<meta charset>` des pages HTML.
