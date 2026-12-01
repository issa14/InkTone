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

- [x] 3.1 Nettoyage du texte (lignes, césures, paragraphes, titres), réancrage
      et réindexation. Sert aussi la narration.
- [ ] 3.2 Bascule Original / Texte. Amende ADR-017.
- [ ] 3.3 Défilement vertical continu, zoom conservé d'une page à l'autre.
- [ ] 3.4 Rognage des marges.
- [ ] 3.5 Barre de miniatures.
- [ ] 3.6 Double page en paysage.

## Palier 4 — Interactivité

- [ ] 4.1 Sommaire du PDF, « Aller à la page » en complément.
- [ ] 4.2 Liens internes et externes.
- [ ] 4.3 Géométrie du texte, sélection et surlignage. Seul adressage : `Locator`.
- [ ] 4.4 Surlignage de la phrase lue (volet 2b d'ADR-017), jamais le mot
      sans `TtsCapabilities.wordTimestamps`.

Les points 3.2 à 3.6 et 4.1 ajoutent des commandes à l'écran : proposition à
Issa avant implantation.
