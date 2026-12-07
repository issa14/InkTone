# Lot Lecture anglaise — lire et écouter un livre en anglais

Branche : `lot-lecture-anglaise` (depuis `main`, b967cd2d).
Décision du 2026-12-07 : la lecture en anglais d'abord, l'interface en anglais
dans un lot suivant. iOS et desktop restent des possibilités sans échéance :
ce lot ne prépare rien pour eux (Blueprint §16.7).

## Constat (code au 2026-12-07)

- **Langue du livre** : `Publication.language` existe et est rempli à l'import
  (`ImportPublicationUseCase.kt:246`). Il n'est utilisé que par
  `VoiceProfile.withBookLanguage` (voix système) et `readsOtherLanguageThan`
  (avertissement), appelés dans `PlaybackOrchestrator.kt:432,681` et
  `ReaderViewModel.kt:1949,1963`.
- **Découpage en phrases** : `FrenchSentenceSplitter` est utilisé par les
  trois parseurs (`JsoupChapterParser.kt:872`, `TxtPublicationParser.kt:64`,
  `PdfTextExtraction.kt:55`), avec `BreakIterator` en `Locale.FRENCH` et une liste
  d'abréviations françaises. `ChapterParser.registerPublication` ne reçoit pas
  la langue.
- **Voix hors ligne** : le seul modèle est Piper VITS `fr_FR-upmc-medium`
  (`SherpaOnnxModelPaths.kt`, chemin et SHA figés). Le Blueprint (§8, l. 689)
  le marque pourtant « Écarté (ADR-022) » pour une raison de licence. Ce
  décalage entre code et documentation est à régler au palier 0, parce que
  la même question de licence (voix de base `lessac`) se pose pour la plupart
  des voix Piper anglaises.
- **Alignement mot à mot** : le modèle CTC est
  `nemo-fast-conformer-ctc-be-de-en-es-fr-hr-it-pl-ru-uk` (`CtcModelPaths.kt`,
  `SherpaOnnxVoiceModelDownloadService.kt:167`). Il couvre l'anglais, mais
  l'alignement en anglais n'a jamais été mesuré.
- **Edge** : seules des voix `fr-FR` sont proposées (`TtsVoiceCatalog.kt:23`,
  `EdgeTtsClient.kt:121-138`), et `xml:lang="fr-FR"` est figé dans le SSML et la
  configuration (`EdgeTtsClient.kt:172,181`).
- **Capacités** : les trois moteurs déclarent `languages = listOf("fr")`
  (`SherpaOnnxTtsEngine.kt:68`, `EdgeTtsEngine.kt:46`,
  `AndroidNativeTtsEngine.kt:63`). C'est faux pour la voix système, qui lit déjà
  la langue du livre.
- **Profil de voix** : un seul profil global (`VoiceProfile.defaultFor` →
  `language = "fr-FR"`), sans voix par langue.
- **Césure** : `LocaleList("fr")` est figée dans `ChapterPaginationState.kt:288`.
  Le commentaire juste au-dessus prévoit déjà de la brancher sur la langue du
  livre.
- **Cache de pré-analyse** : il est invalidé par `PARSER_VERSION`
  (`FilePreAnalysisStore.kt:170`, valeur 12).

## Décisions à prendre avant le palier 1

1. **Langue inconnue ou fausse** : beaucoup d'EPUB n'ont pas de `dc:language`,
   ou en ont un faux. Proposition : si la langue est absente, on garde le
   comportement français actuel, et l'utilisateur peut corriger la langue d'un
   livre depuis la fiche du livre. Pas de détection automatique dans ce lot.
2. **Voix anglaise hors ligne** : choisie au palier 0 selon trois critères :
   licence vérifiée à la source, RTF mesuré sur le V2206, et écoute.

## Paliers

### Palier 0 — Spike : voix anglaise hors ligne et alignement anglais

1. Candidats : voix Piper `en_US` et `en_GB` publiées par sherpa-onnx (vérifier
   pour chacune la voix de base et sa licence à la source primaire), et les voix
   anglaises de Kokoro (Apache-2.0, mais RTF ~4,7× mesuré en français).
2. Mesurer sur le V2206 le RTF et la latence jusqu'au premier son ; écoute par
   Issa sur un extrait commun.
3. Mesurer l'alignement CTC anglais sur 20 phrases (contractions `don't`,
   `I'm`, possessifs, nombres, tirets), avec la même méthode que
   `PROTOTYPE_ALIGNEMENT_CTC.md`.
4. Régler le décalage entre le Blueprint et le code sur la voix `upmc`.
5. Livrables : `SPIKE_VOIX_ANGLAISE.md` et ADR-030 (voix anglaise retenue,
   alternatives écartées).

Aucun code de production dans ce palier.

**Fait le 2026-12-07** : voix retenue `kristin` medium fp32 (ADR-030) ; l'aligneur
anglais fonctionne sans modification (`SPIKE_VOIX_ANGLAISE.md` §3).

### Palier 1 — Langue du livre dans le domaine

1. Un value object `ContentLanguage` dans `domain/valueobject`. Il porte la
   langue principale normalisée (`fr`, `en`), avec `require()` sur le format.
   Il remplace les `primaryLanguage()` privés, y compris celui de
   `VoiceProfile.kt`.
2. `Publication.contentLanguage` est dérivée de `language`. Si la langue est
   absente, illisible ou non prise en charge : `fr` (décision 1).
3. Correction manuelle de la langue depuis la fiche du livre (`BookActionsSheet`).
   Changer la langue invalide la pré-analyse du livre.
4. Tests du domaine : normalisation (`en-US`, `EN`, `eng`, `fr_CA`, vide,
   `und`).

Commit : `Ajoute la langue de contenu d'une publication`.

### Palier 2 — Découpage en phrases selon la langue

1. Renommer `FrenchSentenceSplitter` en `SentenceSplitter`, avec la signature
   `split(text, language)`. `BreakIterator` utilise la locale de la langue. Les
   abréviations sont rangées par langue (anglais : `Mr`, `Mrs`, `Ms`, `Dr`, `St`,
   `Jr`, `Sr`, `vs`, `etc`, `e.g`, `i.e`, `No`, `Vol`, `Ch`…).
2. `ChapterParser.registerPublication` reçoit la langue, et les trois parseurs
   la transmettent.
3. Incrémenter `PARSER_VERSION` : les livres déjà importés sont ré-analysés à la
   prochaine ouverture.
4. Risque K3 : les frontières de phrase changent pour les livres anglais déjà
   importés. Vérifier que la reprise se réancre bien par le contexte textuel
   (ADR-027), avec un test sur un `Locator` enregistré avant le changement.
5. Tests : un jeu anglais ; les tests français existants doivent rester verts
   sans aucune modification.

Commit : `Découpe les phrases selon la langue du livre`.

### Palier 3 — Une voix par langue

1. Un profil de voix par langue prise en charge, au lieu d'un profil global.
   Les profils sont déjà en Room avec leur langue (`RoomVoiceProfileRepository`).
   Il reste à choisir le profil d'après la langue dans `RoomPreferencesRepository`.
   Si le schéma change, la migration et son test vont dans le même commit (K4).
   Le profil actuel devient le profil `fr`.
2. La narration choisit le profil d'après `Publication.contentLanguage`.
   L'avertissement `readsOtherLanguageThan` ne s'affiche plus que si aucune voix
   n'existe pour cette langue.
3. Capacités exactes, langue par langue : chaque moteur déclare les langues
   réellement installées ou disponibles. La voix système déclare les langues
   installées sur l'appareil.
4. Edge : voix `en-US` et `en-GB` (vérifier lesquelles le point d'accès rend
   encore, comme pour Denise et Rémy) ; `xml:lang` et `lang` pris dans
   `VoiceProfile.language`.
5. Sherpa : `kristin` medium fp32 (ADR-030), téléchargée à la demande (à la
   première ouverture d'un livre anglais, ou depuis les Réglages). Chemins et
   SHA séparés du modèle français. Si plusieurs moteurs sherpa-onnx sont
   chargés puis libérés dans un même processus, le 3e plante (spike §2.2) : un
   seul `OfflineTts` vivant à la fois, et le passage du français à l'anglais
   doit être testé plusieurs fois de suite sur appareil.
6. Réglages : une section « Voix anglaise » à côté de la voix française. La
   maquette est proposée avant d'être implantée.

Commits : un par moteur, puis un pour les Réglages.

### Palier 4 — Surlignage mot à mot en anglais

Réduit par le palier 0 : l'aligneur actuel aligne l'anglais sans modification
(110 mots sur 112 ; seuls les nombres en chiffres sont manqués, comme en
français).

1. Test de remappage sur le texte affiché, avec des contractions (`don’t`,
   `I’m`) et des guillemets typographiques.

Commit : `Aligne les mots des phrases anglaises`.

### Palier 5 — Rendu

1. Césure : `LocaleList` vient de la langue du livre. L'ajouter aux clés du
   `remember` et à `paginationStyleKeyFrom`, comme le prévoit le commentaire
   de `ChapterPaginationState.kt`.
2. `withUnbreakableElisions` est inoffensif en anglais (`don’t` ne se coupe pas) ;
   on le garde tel quel.

Commit : `Césure les livres selon leur langue`.

## Hors lot

- Les règles de prononciation restent communes à toutes les langues. On ajoutera
  une langue par règle seulement si le besoin apparaît à l'usage.
- La détection automatique de langue.
- L'interface en anglais : lot suivant (`LOT_INTERFACE_ANGLAISE.md`, à écrire).

## Sortie du lot

- [x] Un EPUB anglais importé se découpe correctement, se lit avec une voix
      anglaise hors ligne et avec Edge, et la reprise est exacte après
      réouverture (sur appareil). Pride and Prejudice validé sur le V2206
      le 2026-12-07 ; découpage 7cd9983a, voix f84568bc et 703c9090.
- [x] Le surlignage mot à mot est actif en anglais, ou désactivé et annoncé
      honnêtement (ADR-030). Actif : `SherpaOnnxLanguageSwitchTest`
      (e822ff7a) sur le V2206, et narration de Pride and Prejudice avec
      kristin validée sur appareil (2026-12-07).
- [x] Les livres français se comportent exactement comme avant (tests existants
      verts, contrôle sur appareil sans déplacer la lecture en cours). Contrôle
      sur le V2206 par Issa le 2026-12-07 ; tests unitaires des modules touchés
      verts avant chaque commit. La suite complète relève de la case suivante.
- [x] `./gradlew build` vert sur `HEAD` (837a2cd3, 2026-12-07, 6 min, aucune
      tâche en échec). Ce commit ne touche que ce document.
