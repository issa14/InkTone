# Lot Statistiques du lecteur — période, livres lus, calendrier

**Base :** `finition-ecrans` (`cffbfd48`, « Épure l'écran Statistiques »).
Branche à créer : `lot-statistiques-lecteur`.
**Origine :** revue de l'écran Statistiques avec Issa, 2026-11-27. L'écran
alignait des graphiques sans dire à quelle question de lecteur ils
répondaient. Les totaux « depuis toujours » perdent leur sens au bout de
quelques années, et l'histogramme par jour comme la grille heure × jour
montraient surtout du bruit.

## Ce que l'écran doit permettre

Trois questions, par ordre d'importance :

1. **Est-ce que je lis régulièrement ?** → le journal de lecture (calendrier).
2. **Qu'est-ce que j'ai lu ?** → le résumé de la période et l'étagère.
3. **Est-ce que je lis plus ou moins qu'avant ?** → la tendance mensuelle, en vue Année.

La part lecture / écoute et la vitesse de lecture sont secondaires : une
ligne grise, pas un graphique.

## Cible (validée par Issa le 2026-11-27)

De haut en bas :

1. **Objectif du jour.** Inchangé : il reste quotidien et ne dépend pas de
   la période choisie.
2. **Sélecteur de période.** `Mois | Année` et navigation `◀ novembre 2026 ▶`.
   Les périodes sont **calendaires** : un mois civil, une année civile. La
   flèche ▶ s'arrête à la période en cours.
3. **Résumé de la période**, sur deux lignes :
   - **« 7 livres lus, dont 2 terminés · 186 h »**
   - en petit, gris : **« dont 40 h d'écoute · 222 mots/min en lecture »**

   Règles d'affichage :
   - Chaque partie de la seconde ligne disparaît quand elle est nulle ou non
     mesurée (pas d'écoute, aucune séance de lecture visuelle).
   - « dont X terminés » n'apparaît que si X > 0 **et** que les dates de fin
     sont connues (palier E).
   - Une période sans lecture affiche « Aucune lecture en novembre 2026 ».
4. **Étagère des livres lus** dans la période : rangée horizontale de
   couvertures réduites.
   - Tri par temps passé dans la période, du plus lu au moins lu.
   - Sous chaque couverture, **le temps passé sur ce livre dans la
     période** (« 23 h »), sans libellé. Pas de vitesse par livre : elle ne
     dépend que de la part lue à l'écran, et elle est vide ou trompeuse pour
     un livre surtout écouté.
   - Une petite coche sur la couverture d'un livre **terminé dans la
     période** (palier E).
   - Un toucher ouvre la fiche du livre.
   - Étagère masquée si aucun livre n'est lu dans la période.
5. **Accès au journal de lecture** : une ligne « Calendrier › » sous
   Activité ouvre le journal (palier D) sur le mois affiché. Le détail jour
   par jour vit là, pas dans les Statistiques.
6. **Douze mois, en vue Année** : pour chaque mois, une barre fine du temps
   total, l'initiale du mois et ses jours lus. Le mois en cours en accent,
   les mois à venir estompés ; un toucher ouvre la vue Mois de ce mois.
   Ils remplacent des mini-calendriers jugés trop bruts sur appareil
   (revue d'Issa, 2026-11-27) : à l'échelle d'une année, 500 cases de jours
   montraient surtout du vide et ne se lisaient pas.
7. **Livre en cours.** Inchangé.

**Disparaissent :** la vue Semaine, l'histogramme par jour, la variation
« vs période précédente », les quatre tuiles et la grille Habitudes de
lecture (déjà retirée de l'écran par `cffbfd48`, mais encore calculée).

## Décisions

1. **« Livres lus »** : un livre compte s'il cumule **au moins 15 minutes**
   de lecture ou d'écoute dans la période. Pourquoi un seuil en temps
   plutôt qu'en pourcentage : 1 % d'une intégrale représente des heures,
   1 % d'une nouvelle une minute. Ce qu'on écarte, c'est le livre ouvert
   pour y jeter un œil. Le seuil est une constante nommée du domaine.
2. **« Terminés »** : un livre terminé **dans la période**. La définition de
   « terminé » ne change pas (dernier chapitre atteint, `FilterMode.READ`),
   mais elle n'a aujourd'hui **aucune date** : le palier E en ajoute une.
   Sans elle, ni la coche ni « dont X terminés » ne s'affichent.
3. **Heures** : lecture et écoute ensemble, comme pour l'objectif et la
   série. Format `formatDurationMinutes` existant (« 186 h 12 », « 45 min »).
4. **Vitesse** : moyenne des séances de lecture visuelle **de la période**
   (même filtre honnête que `getRecentSessionsWithWords`, audit UX D29 c),
   « mots/min en lecture ».
5. **Jour d'une séance** : celui de son début, heure locale, comme
   aujourd'hui (`getDailyStatsSince`).
6. **Calendrier partagé** : le modèle du calendrier quitte `feature:settings`
   pour `core:ui`, puisqu'un module de fonctionnalité ne dépend pas d'un
   autre ; l'onglet Plus et le journal de lecture s'en servent.

## Contrat applicable

- **K8 : une requête groupée, jamais de N+1.** Le temps par livre dans la
  période se calcule en une requête (`GROUP BY publicationId`), pas une
  requête par livre.
- **`ReadingState` ≠ `ReadingSession`.** Les temps viennent des séances,
  l'état « terminé » de l'état de lecture. Ne pas déduire l'un de l'autre,
  sauf pour reconstituer une seule fois les dates de fin passées (palier E,
  écart documenté).
- **K4.** La migration du palier E a son test `MigrationTestHelper` dans le
  même commit. Aucune migration destructive.
- **MVI.** Période sélectionnée et navigation passent par des intents du
  ViewModel, jamais par un état local de l'écran.
- Règle de commit : un commit par sujet, validé sur appareil quand il a un
  effet visible.

## Données : ce qui existe, ce qui manque

| Besoin | Source |
|---|---|
| Minutes par jour (calendrier, résumé, tendance) | `getDailyStatsSince` existe ; à borner par une fin (`until`) |
| Temps par livre dans la période | **nouvelle requête** groupée par `publicationId`, bornée, avec seuil `HAVING` |
| Vitesse sur la période | **nouvelle requête** : `getRecentSessionsWithWords` bornée par dates au lieu de `LIMIT` |
| Titre et couverture des livres lus | `PublicationRepository`, en un appel pour la liste d'identifiants |
| Date de fin d'un livre | **n'existe pas** : palier E |

## Paliers et commits

### Palier A — Calendrier partagé (sans effet visible)

1. Déplacer `ReadingMonth`, `ReadingDay`, `ReadingDayState`,
   `buildReadingMonth` et le composable `ReadingCalendar` hors de
   `feature:settings`. Cible à vérifier au moment du palier : `core:ui` si
   le module peut porter un modèle sans type du domaine (le constructeur
   prend alors des minutes par date, pas `DailyReadingStats`), sinon le
   modèle dans `domain` et le composable dans `core:ui`.
2. Ajouter un niveau de teinte par jour (rien, < 50 %, < 100 %, objectif
   atteint) et un mois quelconque, plus seulement le mois en cours.
3. Tests unitaires du constructeur (déplacés et complétés : mois passé,
   mois à cheval sur l'heure d'été, premier jour un dimanche).
4. L'onglet Plus est visuellement inchangé.

Commit : `Partage le calendrier de lecture entre l'onglet Plus et les Statistiques`.

### Palier B — Statistiques d'une période (domaine et données)

1. `StatsPeriod` devient `Month(yearMonth)` | `Year(year)`, avec début et
   fin en millisecondes locales.
   *Écart déclaré :* la période est un nouveau type, `ReadingPeriod`
   (domaine). `StatsPeriod` (Semaine/Mois glissants) reste en place pour
   l'écran actuel et disparaît avec lui au palier C.
2. Nouveau cas d'usage (ou `GetStatisticsUseCase` scindé) qui renvoie pour
   une période : temps de lecture, temps d'écoute, vitesse, livres lus avec
   leur temps, minutes par jour et totaux par mois.
3. Requêtes DAO bornées (voir le tableau). Aucune migration.
4. Retirer le calcul de la grille Habitudes : `computeHeatmapSlots`,
   `computePeakSlotIndex`, `getHeatmapStatsSince` et leurs tests.
5. Tests unitaires : bornes de mois et d'année en heure locale, seuil de
   15 minutes (14 min exclues, 15 min incluses), vitesse limitée à la
   période, période vide, tri par temps passé.

Commit : `Calcule les statistiques d'un mois ou d'une année civile`.

### Palier C — Écran

1. **Sélecteur et résumé** : intents `SelectPeriodKind`, `PreviousPeriod`,
   `NextPeriod` ; résumé sur deux lignes selon les règles de la cible ;
   suppression des tuiles, de la vue Semaine et de la variation.
   Commit : `Résume la période choisie dans les Statistiques`.
   *Écart déclaré :* l'histogramme par jour part dès ce commit, avec
   `StatsPeriod` et la variation qui le cadraient ; l'adapter aux périodes
   civiles pour le retirer deux commits plus tard aurait été du travail
   jeté. Le point 4 ne fait donc qu'ajouter la tendance annuelle.
2. **Étagère des livres lus** : couvertures, temps dans la période,
   toucher vers la fiche du livre.
   Commit : `Montre les livres lus dans la période`.
3. **Douze mois de l'année** : rangée des douze mois en vue Année,
   toucher vers le mois. *Écart déclaré :* les points 3 et 4 du plan
   initial fusionnent, et le calendrier de la vue Mois, un temps construit
   (grille teintée selon l'objectif), est retiré avant commit : il ferait
   doublon avec le journal de lecture (palier D), décidé avec Issa le
   2026-11-27.
   Commit : `Résume l'année en douze mois dans les Statistiques`.

Chaque sous-palier est validé sur appareil, capture à l'appui, avant son
commit.

### Palier D — Journal de lecture (décidé avec Issa le 2026-11-27)

Un calendrier où chaque jour montre **les couvertures des livres lus ce
jour-là**. C'est l'étagère des Statistiques, mais datée.

**Écran.** Écran dédié « Calendrier de lecture », pas une section des
Statistiques : un mois aéré occupe à peu près un écran, et une liste de
mois défilante dans une page déjà défilante entrerait en conflit de gestes.
- Ouvert depuis la ligne « Calendrier › » des Statistiques (sur le mois
  affiché) et depuis le calendrier de l'onglet Plus (sur le mois en cours).
- Année dans la barre du haut (`◀ 2026 ▶`) ; les mois de l'année défilent
  verticalement, l'écran s'ouvre centré sur le mois actif.
- Chaque mois en grille du lundi au dimanche, cases d'environ 45 dp de large.
- Sans barre d'onglets : écran de contenu plein format, qu'on quitte par
  Retour. *Écart déclaré* à la décision D8 du lot Navigation basse (« tout ce
  que Plus ouvre garde la barre ») : la barre flottante y cachait la
  dernière semaine du mois. Décidé avec Issa le 2026-11-27.

**Case d'un jour.** Le numéro du jour, sans flamme d'objectif (retirée
après essai sur appareil : présente presque tous les jours, elle ne
distinguait rien, et l'objectif a sa place dans les Statistiques et
l'onglet Plus) ; dessous, un rectangle de couverture (format 2:3) subdivisé en
quatre quarts :
- 1 livre : sa couverture remplit le rectangle ;
- 2 livres : la 2ᵉ dans le quart bas-gauche, par-dessus la 1ʳᵉ ;
- 3 livres : la 3ᵉ dans le quart bas-droit ;
- 4 livres : la 4ᵉ dans le quart haut-droit ;
- au-delà : un badge « +N » dans un coin.

L'ordre suit le temps passé ce jour-là, du plus lu au moins lu. Un livre
apparaît dans un jour s'il y cumule **au moins 5 minutes** (seuil plus bas
que celui de la période : on raisonne sur une journée).

**Panneau du jour.** Un toucher sur **n'importe quel** jour lu ouvre un
panneau inférieur : les couvertures de ce jour, en rangée horizontale
défilable, avec le temps passé sous chacune, comme l'étagère. Un toucher
sur une couverture ouvre la fiche du livre.

**Données.** Une requête groupée (K8) : temps par jour et par livre sur
l'année affichée, seuil appliqué par la base, livres retirés exclus. Titres
et couvertures en une lecture de la bibliothèque. Aucune migration.

**Tâches.**
1. Domaine et données : requête « temps par jour et par livre » bornée,
   cas d'usage de l'année du journal, tests (seuil de 5 min, ordre par
   jour, bornes locales, livre retiré).
   Commit : `Calcule les livres lus chaque jour d'une année`.
2. Écran du journal : route de navigation, année et défilement des mois,
   case mosaïque ; ligne « Calendrier › » des
   Statistiques.
   Commit : `Ajoute le journal de lecture`.
3. Panneau du jour.
   Commit : `Montre les livres d'un jour du journal de lecture`.
4. Onglet Plus : son calendrier ouvre le journal sur le mois en cours.
   Commit : `Ouvre le journal de lecture depuis l'onglet Plus`.

Chaque tâche visible est validée sur appareil, capture à l'appui. Les
couvertures sont chargées en vignettes réduites (jusqu'à environ 120 par
mois) ; le défilement est vérifié sur l'appareil d'Issa.

### Palier E — Date de fin des livres

*Écart déclaré :* « terminé » n'est pas « dernier chapitre atteint » comme
l'écrivait ce plan. Le code fait foi : `Publication.isFinishedAt`, soit
98 % de progression pour un livre reflowable (`FINISHED_PROGRESSION`) et la
dernière page pour un PDF. C'est aussi la règle de `FilterMode.READ`.

1. Champ `finishedAt` (nullable) au modèle, colonne en base,
   `MIGRATION_45_46` avec test `MigrationTestHelper` dans le même commit.
   La migration n'ajoute que la colonne : « terminé » dépend de la
   progression, que SQL ne calcule pas.
2. Posé par le dépôt de l'état de lecture (`RoomReadingStateRepository`),
   la première fois qu'une position enregistrée rend le livre terminé, et
   jamais réécrit. Tous les chemins qui écrivent une position y passent
   (Lecteur, narration, synchronisation, conflit) ; le poser dans
   `UpdateReadingStateUseCase` aurait laissé la synchronisation de côté.
3. Reconstitution pour les livres déjà terminés : `BackfillFinishedDatesUseCase`,
   lancé au démarrage par le worker de rafraîchissement, date chaque livre
   terminé non daté à la fin de sa dernière séance, à défaut à sa dernière
   position. Idempotent. Écart assumé : un livre terminé puis rouvert prend
   la date de sa réouverture.
4. Le résumé affiche « dont X terminés » et l'étagère la coche. Un livre
   terminé dans la période compte toujours parmi les livres lus, même sous
   le seuil de 15 minutes : finir un livre, c'est l'avoir lu.
5. Tests : migration, pose unique, reconstitution, comptage par période.

Commits : `Date la fin de lecture d'un livre`, puis
`Compte les livres terminés dans la période`.

### Palier F — Vérification du lot

1. `./gradlew build` complet vert sur `HEAD` (worktree propre).
2. Sur appareil : mois en cours, mois passé, année en cours, année passée
   vide ; journal de lecture sur un mois chargé ; une capture par vue.
3. Mise à jour de la table des modules (Blueprint §5.2) si le palier A
   déplace du code vers un module qui n'en portait pas de ce type.

## Hors périmètre (à décider plus tard)

- **Objectif annuel de livres** (« 12 livres en 2026 »). Naturel une fois
  les dates de fin connues ; non demandé.
- **Statistiques par livre** (`BookStatisticsScreen`) : non revues dans ce
  lot.
