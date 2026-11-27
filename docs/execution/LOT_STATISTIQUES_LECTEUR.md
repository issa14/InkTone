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

1. **Est-ce que je lis régulièrement ?** → le calendrier.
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
5. **Calendrier.**
   - *Mois* : grille du lundi au dimanche. Chaque jour est teinté selon le
     temps lu (lecture + écoute), rapporté à l'objectif quotidien : rien,
     moins de la moitié, moins que l'objectif, objectif atteint. La flamme
     marque l'objectif atteint, comme dans l'onglet Plus aujourd'hui.
     Aujourd'hui est entouré, les jours futurs sont vides.
   - *Année* : douze mini-grilles (3 × 4), mêmes teintes. Un toucher sur un
     mois ouvre la vue Mois de ce mois.
6. **Tendance, en vue Année seulement** : douze barres mensuelles du temps
   total. Le mois en cours est mis en évidence, les mois futurs sont vides.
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
6. **Calendrier partagé** : l'onglet Plus et les Statistiques affichent le
   même calendrier. Il quitte `feature:settings`, puisqu'un module de
   fonctionnalité ne dépend pas d'un autre.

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
3. **Calendrier** : vue Mois (grille partagée) et vue Année (douze
   mini-grilles, toucher vers le mois).
   Commit : `Ajoute le calendrier de lecture aux Statistiques`.
4. **Tendance annuelle** : douze barres mensuelles en vue Année ; retrait de
   l'histogramme par jour et de son test de description.
   Commit : `Remplace l'histogramme quotidien par la tendance de l'année`.

Chaque sous-palier est validé sur appareil, capture à l'appui, avant son
commit.

### Palier D — Onglet Plus

1. Le calendrier de l'onglet Plus reste le mois en cours, en aperçu ; un
   toucher ouvre les Statistiques sur ce mois.

Commit : `Ouvre les Statistiques du mois depuis le calendrier de l'onglet Plus`.

### Palier E — Date de fin des livres

1. Champ `finishedAt` (nullable) au modèle, colonne en base,
   `MIGRATION_45_46` avec test `MigrationTestHelper` dans le même commit.
2. Posé la première fois que la position de lecture atteint le dernier
   chapitre (même définition que `FilterMode.READ`), jamais effacé par une
   relecture.
3. Reconstitution pour les livres déjà terminés : date de leur dernière
   séance. Écart assumé, documenté ici : un livre terminé puis rouvert
   prendra la date de sa réouverture.
4. Le résumé affiche « dont X terminés » et l'étagère la coche.
5. Tests : migration, pose unique, reconstitution, comptage par période.

Commit : `Date la fin de lecture d'un livre`.

### Palier F — Vérification du lot

1. `./gradlew build` complet vert sur `HEAD` (worktree propre).
2. Sur appareil : mois en cours, mois passé, année en cours, année passée
   vide ; une capture par vue.
3. Mise à jour de la table des modules (Blueprint §5.2) si le palier A
   déplace du code vers un module qui n'en portait pas de ce type.

## Hors périmètre (à décider plus tard)

- **Toucher un jour du calendrier** pour voir son détail (temps lu, écouté,
  livres ouverts). Utile, mais demande un panneau de plus ; à reprendre
  après usage du calendrier.
- **Objectif annuel de livres** (« 12 livres en 2026 »). Naturel une fois
  les dates de fin connues ; non demandé.
- **Statistiques par livre** (`BookStatisticsScreen`) : non revues dans ce
  lot.
