# Lot Stockage allégé — index de recherche, pré-analyse, boucle de rafraîchissement

**Base :** `finition-visuelle` (`e3dd6488`). Branche à créer : `lot-stockage-allege`.
**Origine :** constat d'Issa du 2026-11-23 — 4,97 Go de données et 1,77 Go de
cache sur le téléphone, contre 110 Mo pour Moon+ Reader Pro avec une
bibliothèque comparable. Analyse complète : `~/Desktop/moonreader/RAPPORT_OUVERTURE_MOONREADER.md`
(hors dépôt), mesures reprises ci-dessous.

## Constat mesuré (2026-11-23, V2206, 538 livres)

Tout ce qui suit a été mesuré sur l'appareil ou sur une copie de sa base
(supprimée après analyse), pas déduit.

| Poste | Taille | Cause |
|---|---|---|
| `inktone.db` | 4,2 Go | table FTS4 `sentence_search` : segments 3,22 Go, contenu 0,91 Go, docsize 0,08 Go ; tout le reste < 2 Mo |
| `cache/preanalysis` | 1,5 Go | JSON par chapitre de chaque livre (Lot 22, palier A), ≈ 2,9 Mo par livre, plus que les EPUB eux-mêmes (0,6 Go) |
| `cache/tts` | 0,2 Go | audio de 2 livres épinglés (Lot 22, palier B) — normal, plafonné |
| APK | 61 Mo | — |

**Index de recherche.** La recherche n'interroge que la colonne du texte
(`SentenceFtsDao` : `WHERE text MATCH`), mais FTS4 indexe les cinq colonnes :
68 M jetons techniques (`publicationId`, `resourceHref`, `chapterIndex`,
`charOffset`) pour 70 M jetons de texte. L'index n'est jamais optimisé.
Reconstruction mesurée sur la copie, avec `notindexed` sur les quatre colonnes
techniques puis `optimize` : segments 3,22 → **0,37 Go**, base 4,2 → **≈ 1,35 Go**.
L'ancienne table `sentence_fts` est bien purgée ; `auto_vacuum` est actif,
aucune page libre.

**Pré-analyse.** Mesurée sur la variante `benchmark` (13 échantillons, chapitres
de 25 à 19 600 caractères) : chapitre lu depuis la pré-analyse **5–84 ms**,
analysé directement depuis l'EPUB **32–202 ms**. Gain réel : 120–150 ms sur le
chapitre affiché à l'ouverture. Ouverture complète d'un livre en benchmark :
0,42–0,58 s.

**Boucle au démarrage (bug).** `RefreshTextDerivedDataUseCase` retente à
chaque lancement « L'Art d'avoir toujours raison » et échoue toujours :
`Chapitre non trouvé dans le readingOrder : OEBPS/Text/titlepage.xhtml`. Le
`<guide>` de l'OPF désigne une page de titre **absente de l'archive** ;
`EpubGuideCoverResolver.findCoverHref` la retenait sans vérifier, et
`ReadiumPublicationParser` l'ajoutait en tête des chapitres. Le livre n'a ni
index de recherche (`searchIndexVersion = 0`) ni pré-analyse ; l'échec est
compté puis ignoré, donc retenté indéfiniment.

**Mesurer sur `benchmark`, jamais sur `debug`.** La version de débogage est
environ cinq fois plus lente (démarrage 6,97 s contre 1,1–1,5 s ; ouverture
2,2–3,1 s contre 0,42–0,58 s). Procédure : `./gradlew :app:installBenchmark`
(s'installe par-dessus l'app, données conservées), puis
`adb shell cmd package compile -m speed-profile -f com.inktone.app`.

## Contrat applicable

- Blueprint §6.9 : recherche plein texte en **SQLite FTS4 via Room** — inchangé.
- K1 (WAL), K4 (aucune migration destructive, test `MigrationTestHelper` dans le
  même commit), K2 (une seule ouverture ZIP par import).
- Lot 22, décision 1 (pré-analyse en fichier, pas Room) — inchangée. Sa
  portée (tous les livres, sans plafond) est rouverte par le fait nouveau
  ci-dessus : 1,5 Go pour 120–150 ms.

## Décisions recommandées (à valider par Issa avant exécution)

Chacune écarte une alternative réelle, pour une raison écrite.

1. **L'index garde le texte des phrases ; il cesse d'indexer les colonnes
   techniques et se fusionne en continu.** Nouvelle table FTS4 avec
   `notIndexed` sur `publicationId`, `chapterIndex`, `resourceHref`,
   `charOffset`, et l'option FTS4 `automerge` activée à la création :
   SQLite fusionne alors les segments au fil des insertions, sans tâche
   d'optimisation à planifier ni à oublier. Un `optimize` unique clôt la
   reconstruction. Cible mesurée : base ≈ 1,35 Go.
   *Écarté : l'index sans contenu (`content=""`) avec extraits relus dans
   l'EPUB.* Une recherche dans toute la bibliothèque devrait rouvrir une
   archive par livre trouvé pour afficher ses extraits — des dizaines
   d'ouvertures ZIP par requête, lentes et contraires à l'esprit de K2 —
   pour gagner 0,9 Go de plus. Le texte en base est la bonne place pour une
   donnée lue à chaque recherche.
2. **Reconstruction par copie, pas par réanalyse, et sans double lecture.**
   L'index est une donnée dérivée : la migration Room crée seulement la
   nouvelle table, vide (instantané, test `MigrationTestHelper`, K4). Un
   travail de fond unique (WorkManager, nom unique) copie l'ancienne table
   dans la nouvelle par publication (`INSERT … SELECT`, une transaction par
   livre, mesuré 68 s sur PC pour tout l'index), puis purge l'ancienne par lots
   en généralisant `LegacySearchIndexPurger`, puis lance `optimize`. Pendant
   ces quelques minutes, la recherche lit **uniquement la nouvelle table** et
   l'écran de recherche affiche l'avancement (« Mise à jour de l'index de
   recherche : 42 % ») plutôt que des résultats partiels présentés comme
   complets.
   *Écartés :* la copie dans la migration elle-même (ouverture de l'app
   bloquée plusieurs minutes) ; la réanalyse des 538 EPUB (des dizaines de
   minutes de CPU pour reproduire des données déjà en base) ; la lecture
   simultanée des deux tables pendant la transition (code de transition à
   maintenir puis à retirer, pour quelques minutes une seule fois).
   Pic de disque : +1,35 Go le temps de la purge (34 Go libres mesurés).
3. **La pré-analyse devient un vrai cache : par chapitre, à la demande,
   plafonné en octets.** Même principe que le cache audio du Lot 22
   (décision 3 : plafond, LRU par publication) : budget **100 Mo**, éviction
   du livre ouvert le moins récemment. Un chapitre analysé directement depuis
   l'EPUB est écrit dans le cache à ce moment-là (lecture différée,
   « cache-aside ») ; l'import ne persiste plus la pré-analyse de tout le livre
   — il continue d'analyser chaque chapitre, car l'index de recherche et les
   longueurs de chapitres en dépendent, mais n'en garde rien sur disque.
   Conséquences : un livre jamais rouvert ne coûte plus rien ; un livre
   ancien paie 120–150 ms à l'ouverture de chaque chapitre la première fois.
   `RefreshTextDerivedDataUseCase` ne régénère plus la pré-analyse de toute
   la bibliothèque à chaque évolution du parseur : une pré-analyse périmée est
   simplement supprimée et se reconstruit à la lecture ; le travail de fond
   ne garde que ce qui doit l'être (index de recherche, longueurs).
   *Écartés :* plafonner au nombre de livres (un livre de 2 000 pages et un
   de 20 ne pèsent pas pareil) ; compresser le JSON (on garderait 0,3 Go de
   données que personne ne relit) ; supprimer toute persistance (perte nette
   de 120–150 ms sur le livre en cours, sans gain de place notable une fois le
   plafond posé).
4. **Corriger la cause de la boucle, et rendre l'échec définitif par
   version.** `EpubGuideCoverResolver.findCoverHref` ne retient le href du
   guide que si l'entrée existe dans l'archive. Un livre qui échoue malgré
   tout est marqué en base avec la version du parseur et n'est plus retenté
   avant le prochain changement de version ; l'échec est journalisé avec sa
   cause.
   *Écarté :* corriger la seule cause — le prochain EPUB malformé recréerait
   la boucle sans que personne ne le voie.

## Tâches

### Palier A — Boucle de rafraîchissement (décision 4, priorité)

1. **Ignorer une page de couverture du guide absente de l'archive**
   (`EpubGuideCoverResolver`). Test instrumenté : un guide qui désigne une
   page absente n'ajoute aucun chapitre. — **Fait** (commit « Ignore une page de couverture du guide absente de l'archive ») : sur
   l'appareil, le livre est pré-analysé au démarrage suivant (526 → 527) et
   la recherche « eristique » le trouve.
2. **Marquer l'échec par version du parseur.** Colonne en base, migration
   avec test (K4) ; `RefreshTextDerivedDataUseCase` saute un livre marqué
   pour la version courante. Tests unitaires du use case (échec marqué, saut,
   nouvelle tentative après changement de version).
   Commit : `Cesse de retenter à chaque démarrage un livre en échec`.
   — **Fait** : colonne `refreshFailedFor` (`MIGRATION_42_43`, testée sur
   appareil et appliquée à la vraie base), clé `parser=N;index=M`, causes
   journalisées par `TextDerivedDataRefreshWorker` (étiquette `TextDerivedDataRefresh`).
3. Vérification sur appareil (benchmark) : deux démarrages à froid sans
   analyse d'EPUB en arrière-plan ; « L'Art d'avoir toujours raison » trouvé
   par la recherche.
   — **Fait** : après A.1, le livre est analysé et indexé au démarrage suivant,
   le worker de rafraîchissement se termine en `SUCCESS` sans échec, et la
   recherche « eristique » le trouve.

### Palier B — Index de recherche allégé (décisions 1 et 2)

4. **Nouvelle table FTS4** (`notIndexed` ×4, `automerge`) et migration qui la
   crée vide, avec test `MigrationTestHelper`. `SentenceFtsDao` et
   `SearchService` passent sur la nouvelle table.
5. **Reconstruction de fond** : copie par publication, purge par lots de
   l'ancienne table (purgeur généralisé, testé comme l'actuel), `optimize`
   final ; reprenable après interruption (état persisté, comme le purgeur
   actuel). Tests instrumentés : copie complète, reprise après interruption,
   ancienne table supprimée.
6. **Avancement visible** : `SearchService` expose l'état de reconstruction ;
   l'écran de recherche l'affiche tant qu'elle n'est pas finie.
7. Vérification : taille de la base (cible ≈ 1,35 Go), mêmes résultats sur un
   échantillon de requêtes avant/après (relevés avant migration), durée de la
   reconstruction et temps de recherche mesurés sur benchmark.
   — **Fait sur l'appareil (2026-11-23, version de débogage)** : base
   **4,31 → 1,35 Go** ; reconstruction en ≈ 15 min (copie 5 min, purge de
   l'ancienne table 6 min, `optimize` 3 min), sans relance du worker ;
   9 requêtes relevées avant la migration (dont « eristique » 16,
   « ornithorynque » 11, « palimpseste » 5, « dirigeable » 67) donnent des
   résultats identiques après. Écart déclaré : l'avancement s'affiche en
   pourcentage de lignes copiées, pas en nombre de livres (la copie procède
   par plages de `docid`, pas livre par livre). Non mesuré : temps de
   recherche sur benchmark.

### Palier C — Pré-analyse en cache plafonné (décision 3)

> **Écart déclaré (2026-11-23), résolu par une conception corrigée.** La
> décision 3 supposait que seul le Lecteur lit la pré-analyse. Or
> `ReanchorLocatorsUseCase` (ADR-027) la lisait pour **chaque livre** afin de
> recaler positions, signets et annotations au changement de parseur, et
> `BackfillChapterLengthsUseCase` y lisait les longueurs. Plafonner le cache
> tel quel les aurait laissés en attente indéfiniment (K3). Réalisé à la place :

8. **Une passe en mémoire par livre en retard** : `RefreshTextDerivedDataUseCase`
   analyse en mémoire chaque EPUB dont l'index, l'ancrage des positions ou les
   longueurs sont en retard, et y fait réindexation, longueurs **et ré-ancrage**
   (`PublicationLocatorReanchorer`, extrait de `ReanchorLocatorsUseCase`, absorbé ;
   ADR-027 révisé). Il ne persiste la pré-analyse que pour un livre déjà ouvert.
   `BackfillChapterLengthsUseCase` ne traite plus que le TXT.
9. **Pré-analyse à la demande** : à l'ouverture d'un livre sans pré-analyse,
   le chapitre affiché est analysé directement et `PreAnalyzePublicationWorker`
   construit celle du livre entier ; l'import ne la persiste plus et ancre
   d'emblée le livre neuf pour le parseur courant.
10. **Plafond de 100 Mo, LRU par dernière lecture** (`FilePreAnalysisStore` :
    date du répertoire touchée à chaque chapitre lu, `trimToBudget` au
    démarrage et après chaque construction).
11. — **Fait et vérifié sur l'appareil (2026-11-23)** : cache 1,52 Go → 105 Mo
    au premier démarrage (40 livres gardés), rafraîchissement en `SUCCESS` sans
    réanalyse ; « Les vertueux » ouvert sur son texte, sa pré-analyse reconstruite
    par le worker ; positions de la Lecture et de la Bibliothèque identiques
    avant/après. Écart déclaré : la purge initiale a gardé les pré-analyses
    écrites le plus récemment, la date de dernière lecture n'étant pas
    enregistrée avant cette version. Tests : domaine (passe, ancrage porté de
    l'ancien test, pré-analyse à la demande), stockage (plafond, `exists`),
    6 tests instrumentés d'import du worker.

### Palier D — Vérification du lot

12. Tests et `checkArchitectureRules` des modules touchés, tests instrumentés
    (migrations, reconstruction), `./gradlew build` avant push.
13. Stockage de l'app relevé dans les Réglages Android avant/après ; mesures
    reportées dans ce document.
    — **Relevé (2026-11-23, `du` sur l'appareil)** :

    | | Avant | Après |
    |---|---|---|
    | Base (`databases`) | 4,31 Go | 1,32 Go |
    | Cache (`cache`) | 1,72 Go | 0,31 Go (pré-analyse ≈ 0,1 Go, audio TTS ≈ 0,2 Go) |
    | Livres et couvertures (`files`) | 0,64 Go | 0,64 Go |
    | **Total** | **6,67 Go** | **2,27 Go** |

    Reste, tâche 12 : `./gradlew build` complet avant push, lancé sur demande
    d'Issa.

## Hors périmètre (mesuré, non retenu)

- **Découpage des gros chapitres** et **couverture pendant l'ouverture**
  (mécanismes de Moon+) : l'ouverture prend déjà 0,42–0,58 s sur benchmark ;
  le gain ne justifie pas le chantier.
- **Composition Compose du Lecteur** : 50–80 ms sur benchmark, pas un goulot
  (les 0,4–0,55 s mesurés venaient de la version de débogage).
