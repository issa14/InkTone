# Lot « PDF premium »

Version révisée de `PDF_PREMIUM_PLAN.md`, après lecture du code et de l'API
réelle de `pdfiumandroid` 1.0.20. Quatre paliers ; dans chacun, un commit par
sujet, après validation sur appareil.

Ce lot rouvre volontairement le PDF, mis hors périmètre le 2026-11-15.

## Ce que la révision change

Défauts absents du plan initial :

| Défaut | Cause | Palier |
|---|---|---|
| Le zoom se défait seul 250 ms après le pincement | le bitmap HD est affiché à `scale / renderedScale`, alors que `ContentScale.Fit` l'a déjà ramené à l'écran | 1 |
| Aucun déplacement à un doigt une fois zoomé (pas seulement en X) | le pan exige `prevDistance > 0`, donc deux doigts | 1 |
| Décalage vertical enregistré à l'envers (haut de page = 1) | `(offsetY + max) / (2 max)` | 1 |
| En thème sombre, page blanche un instant à chaque swipe | une page voisine n'est pas chargée, donc tenue pour scannée | 1 |
| Rendu HD sans plafond de pixels : environ 290 Mo en paysage, au-delà de la limite de dessin d'Android | largeur du viewport × 3 | 1 |
| Rendus HD écrits sur disque, une entrée par facteur de zoom | `renderPdfPage` met tout en cache | 1 |
| Cache disque brut et sans borne (6,6 Mo par page, environ 6,5 Go pour 994 pages ; 119 Mo mesurés) | `RenderedPageCacheImpl` | 2 |
| Cache disque lu et écrit entier par entier, sur le thread principal | `renderPdfPage` n'a pas de dispatcher, `RenderedPageCacheImpl` non plus | 2 |
| `close()` peut croiser un rendu en cours | appelé hors du dispatcher PDFium | 2 |

Points du plan initial corrigés :

- **« Retourner directement un `Bitmap` »** : interdit dans `domain` (aucune
  dépendance Android). Le contrat devient un rendu dans un tampon fourni par
  l'appelant (`ByteBuffer` direct), sans type Android.
- **Formulaires** : `renderAnnot` n'affiche que les annotations. Les champs de
  formulaire demandent `FPDF_FFLDraw`, que la bibliothèque n'expose pas : hors lot.
- **`textPageGetFontSize`** s'appelle `PdfTextPage.getFontSize(index)`.
- **Teinte** : pas de cas particulier Sépia. Une matrice relie noir et blanc de
  la page au texte et au fond du thème : elle vaut pour tous les thèmes, y
  compris personnalisés.
- **Page entière à un seul `PdfPage.renderPageBitmap(bitmap, matrix, clip, …)`** :
  cette surcharge suffit au rendu par région, sans grille de tuiles.
- **Nettoyer le texte extrait décale les `charOffset`** des signets, annotations
  et de l'index de recherche. Cela exige le réancrage (ADR-027) et la
  réindexation (`RefreshTextDerivedDataUseCase`) dans le même commit.
- **Mode texte, défilement continu, sélection** contredisent ADR-017 : il est
  amendé dans le commit qui les introduit.
- **Sommaire** : les entrées PDF se mappent en `Locator` de page, jamais en
  « chapitres » (page = chapitre, décision du Lot 12).

## Palier 1 — Gestes, couleurs, annotations

- [x] 1.1 Zoom autour des doigts, déplacement X et Y borné à la page réelle,
      inertie, double appui animé, passage à la page voisine depuis un bord,
      rendu HD plafonné et non persisté, décalage vertical à l'endroit.
- [x] 1.2 Fond du thème, teinte papier en thème clair, nuit à teintes conservées
      en thème sombre, plus de page blanche au swipe.
- [x] 1.3 Annotations du PDF affichées ; cache disque antérieur écarté.
- [x] 1.4 Touches de volume en PDF.

## Palier 2 — Pipeline de rendu

- [x] 2.1 Lecture par descripteur (un seul point d'ouverture), repli en mémoire
      si le fournisseur ne donne pas de fichier positionnable ; `close()` sur
      le dispatcher.
- [x] 2.2 Cache disque supprimé. Mesuré le 2026-12-01 sur 11 PDF réels, pages de
      1080 px, Snapdragon 680 : rendu 41 à 267 ms (médiane 66), lecture du cache
      301 à 420 ms, écriture 262 à 457 ms.
- [x] 2.3 Rendu dans un tampon direct réutilisé (contrat par région, sans type
      Android), page ajustée à sa taille affichée, paysage compris.
- [x] 2.4 Région visible rendue à la résolution de l'écran jusqu'à 8× ; la page
      entière reste dessous.
- [x] 2.5 Feuille au ratio de la page avant l'arrivée du rendu, fondu court.

## Palier 3 — Modes de lecture

- [x] 3.1 Texte nettoyé (lignes, mots coupés, paragraphes, répliques, titres),
      ré-ancrage et réindexation par `PDF_TEXT_VERSION` (8af44352). Sert aussi
      la narration.

Commandes validées par Issa le 2026-12-01. Un bloc en tête du panneau
**Apparence** d'un PDF, mémorisé par livre :

```text
Affichage    [ Page ]  [ Continu ]  [ Texte ]
Marges       [ Originales ]  [ Rognées ]
Double page en paysage              ( o)
```

Réglages enregistrés sur la publication, pas dans `ReadingOverrides` : celles-ci
s'effacent quand « Pour ce livre uniquement » est désactivé. Une colonne par
réglage, chacune avec sa migration et son test `MigrationTestHelper` dans le
commit qui l'introduit (K4) ; chaque commande n'apparaît qu'avec le point qui la
rend effective.

Ordre d'implantation : 3.4, 3.3, 3.2, 3.5, 3.6.

- [x] 3.4 Marges rognées (`cropsPdfMargins`, MIGRATION_47_48). Un même cadre pour
      les pages paires, un autre pour les impaires : le texte ne saute pas d'une
      page à l'autre ; une page dont l'encre en déborde l'élargit pour elle seule.
      Cadre cherché sur des vignettes de 160 px : 13 par ouverture, soit 0,2 à
      0,7 s avant la première page (mesuré sur 11 PDF réels, Snapdragon 680).
- [x] 3.3 Défilement vertical continu (`pdfLayout`, MIGRATION_48_49), 8 dp entre
      les pages, zoom conservé d'une page à l'autre. Position ancrée sur une page :
      la hauteur d'une page plus haut, connue tard, ne déplace pas la vue. Page
      lue : celle du tiers haut de l'écran. Amende ADR-017 (volet 3).
- [x] 3.2 Mode Texte (`PdfLayout.TEXT`, même colonne) : le PDF se lit comme un
      EPUB (police, taille, interligne, surlignage de la narration). Flux continu
      sur toutes les pages, et non le défilement EPUB, qui fait tirer d'un
      chapitre au suivant : une page par chapitre l'aurait exigé à chaque page.
      Repère « Page N » entre les pages ; texte des pages visibles chargé à la
      demande. Réglages de texte visibles dans ce mode seul, rognage masqué ; mode
      grisé pour un PDF sans texte. Amende ADR-017.
      Écart déclaré : pas de sélection ni d'annotation dans ce mode (palier 4).
- [x] 3.5 Miniatures. « Aller à une page » ouvre un panneau : bande de vignettes
      centrée sur la page courante (rendues à la demande, aux couleurs du thème,
      60 gardées), curseur qui fait défiler la bande, champ du numéro conservé.
- [x] 3.6 Double page (`showsPdfSpreads`, MIGRATION_49_50), en paysage et en mode
      Page seulement, couverture seule, désactivée par défaut. La page de gauche
      porte la position ; une page imposée (narration, « Aller à une page ») amène
      sa planche sans être renvoyée au Lecteur. Chaque page garde son zoom.

## Palier 4 — Interactivité

- [x] 4.1 Sommaire intégré du PDF dans le panneau Sommaire (option A, validée le
      2026-12-02) : numéro de page à droite, section en cours, « Aller à une page »
      en tête. Sans sommaire, le bouton ouvre directement les vignettes.
- [x] 4.2 Liens internes et externes, en mode Page et Continu, marges rognées comprises.
      Adresses web et courriel seulement ; pas de liens en mode Texte.
- [x] 4.3 Géométrie du texte, sélection et surlignage. Seul adressage : `Locator`.
      Correspondance texte nettoyé ↔ caractères PDFium gardée à l'extraction
      (`PdfPageTextMap`) ; rectangles et caractère sous le doigt par PDFium. Image
      de la page (Page, Continu, double page) : appui long, poignées, menu EPUB,
      surlignages et soulignés dessinés. Mode Texte : mécanique EPUB. Une
      annotation posée dans un mode se voit dans les autres (mêmes offsets).
- [x] 4.4 Surlignage de la phrase lue (volet 2b d'ADR-017), jamais le mot
      sans `TtsCapabilities.wordTimestamps`. Sur l'image de la page : teinte de la
      phrase et pastille du mot, fondues dans la page (multiplier sur page claire,
      écran sur page sombre) pour laisser l'encre lisible ; rectangles réunis par
      ligne (`mergeLines`), sans trou entre les mots.

Le point 4.1 et les gestes de 4.3 changent l'écran : proposition à Issa avant
implantation.

## Limites connues et points ouverts

- Un titre courant de la taille du texte est encore lu en haut de page : le
  reconnaître demande de comparer les pages entre elles.
- Les fautes de reconnaissance (OCR) d'un PDF scanné restent dans son texte.
- Supprimer les phrases d'un livre parcourt tout l'index de recherche (1,3 Go,
  `publicationId` non indexé). Défaut antérieur, commun aux EPUB : hors lot.
- Le dossier `cache/pdfpages-2` d'une installation antérieure au palier 2 n'a
  plus d'usage ; aucun code ne le supprime (supprimé à la main chez Issa).
