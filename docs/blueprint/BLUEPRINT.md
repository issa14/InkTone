# InkTone — Blueprint d'architecture

Les invariants d'architecture d'InkTone : ce qui doit rester vrai quel que soit
le lot en cours. **Le code fait foi** sur ce que le système est (§17.2) ; ce
document dit seulement ce qu'il ne doit pas cesser d'être. Le pourquoi détaillé
de chaque décision est dans `docs/adr/`.

Les sections gardent leur numéro d'origine : le code y renvoie
(« Blueprint §12.4 »). Les numéros manquants correspondent à des sections
retirées le 2026-12-09 (vision, feuille de route, résumés d'ADR, séquence de
réécriture) ; elles restent lisibles dans l'historique Git.

---

# 1. Produit

## 1.3 Langues

Francophone d'abord : interface, voix de référence et traitement du texte
(phrases, abréviations, ponctuation) sont validés en français en priorité.
Deux langues sont prises en charge, le français et l'anglais :

* **lecture** : le découpage en phrases et la césure suivent la langue du livre
  (`domain/service/SentenceSplitter.kt`) ; la langue d'un livre se corrige dans
  sa fiche. Ajouter une langue de lecture demande son découpage et une voix ;
* **interface** : chaînes dans les ressources de chaque module, anglais dans
  `values/` (langue par défaut), français dans `values-fr/` ; l'app suit la
  langue du téléphone. Un ViewModel renvoie un `UiText` (`core/ui`), jamais un
  texte déjà traduit. Termes fixés par `docs/design/GLOSSAIRE_INTERFACE.md`,
  règles dans `CONTRIBUTING.md`.

## 1.4 Principes

* **Hors ligne par défaut** : toute fonction essentielle marche sans réseau ; un
  téléchargement ponctuel (modèle de voix) est admis (ADR-003).
* **Confidentialité** : aucun envoi réseau sans accord explicite, rapport de
  crash compris (§10.7, ADR-010).
* **Accessibilité dès la v1** : libellés TalkBack, tailles dynamiques,
  contrastes, cibles tactiles de 48 dp.
* **Performance chiffrée** : budgets du §11.2, mesurés sur Snapdragon 680.

---

# 3. Modèle du domaine

## 3.2 Locator — l'adressage unique

Toute position dans une publication — reprise, signet, annotation, résultat de
recherche, synchronisation — est un `Locator` (`domain/valueobject/Locator.kt`).

* `charOffset` est la source de vérité de la position. Le contexte `text`
  (ADR-027) ne sert qu'à le recalculer quand le texte extrait d'un chapitre
  change ; il n'entre ni dans l'égalité, ni dans l'ordre, ni dans la progression.
* Jamais de numéro de page : il varie avec la police, la taille et l'écran.
* `progression` est dérivée, pour l'affichage ; jamais pour la reprise.
* Le Locator du domaine encapsule celui de Readium sans l'exposer (ADR-011).
* Un seul modèle d'adressage pour toutes les fonctions : jamais un second
  système inventé pour une nouvelle fonctionnalité.

## 3.3 Entités : règles qui ne se déduisent pas du code

* **`ReadingState` ≠ `ReadingSession`.** Le premier est l'état de reprise, au
  plus un par publication, source de vérité de la position quel que soit le mode
  (K3). Le second est l'historique statistique, plusieurs par publication.
  « Où reprendre ? » et « combien ai-je lu ? » ne se confondent jamais.
* **Précédence des réglages** : surcharge de la publication
  (`ReadingState.overrides`) > préférences globales (`UserPreferences`). Pas de
  troisième niveau.
* `seriesName`, `seriesIndex`, `isFavorite` et `subjects` font partie du modèle
  depuis la v1 (K11) ; les filtres de la bibliothèque reposent sur eux.
* Pas de `pageCount` générique : un EPUB reflowable n'a pas de pages.
* `AudioSession` est éphémère, jamais persistée.

## 3.5 Règles du domaine

* Signets, annotations et état de reprise adressent le texte exclusivement par
  `Locator`.
* Supprimer une publication supprime son état de reprise, ses sessions, ses
  signets et ses annotations (`ON DELETE CASCADE`).
* Invariants des entités par `require()` dans le constructeur.

---

# 4. Architecture

## 4.4 Présentation — MVI

* Chaque écran expose un **état unique et immuable** (`UiState`) par `StateFlow`.
* Les interactions sont des **intents** explicites traités par le ViewModel.
* Les effets ponctuels (navigation, snackbar) passent par un canal dédié, jamais
  par l'état.
* Aucun état dupliqué entre ViewModel et composables. Pas de MVVM libre à états
  multiples (ADR-012).

## 4.6 Domaine

Entités, value objects, interfaces (Repository, Engine, Service), règles métier.
Aucune dépendance Android, Room, Compose ni module du projet. Testable en JVM pure.

## 4.7 Frontière data / infrastructure

| Couche | Contenu |
|---|---|
| `data/` | Implémentations des Repository du domaine, mappers, politique de cache |
| `infrastructure/` | Adaptateurs de plateforme : Room, SAF, parseurs, moteurs TTS, MediaSession, WorkManager, réseau |

Room vit entièrement dans `infrastructure/database` (entités et DAO compris) ;
`data/` les consomme par ses mappers. `data/` dépend d'`infrastructure/`,
jamais l'inverse. Aucun `feature/` n'importe `infrastructure/`.

## 4.8 Règle de dépendance

```text
Presentation ──► Application ──► Domain ◄── Data ◄── Infrastructure
```

---

# 5. Modules

## 5.2 Liste des modules

**Liste de référence** : `settings.gradle.kts` doit lui correspondre ; ajouter un
module met à jour cette table dans le même commit.

| Module | Responsabilité |
|---|---|
| `app` | Point d'entrée : Application, navigation, DI, splash |
| `feature/library` | Bibliothèque, onglet Lecture, genres, étiquettes, filtres |
| `feature/reader` | Lecteur : affichage, navigation, sélection, signets, notes, réglages de lecture |
| `feature/player` | Contrôle de la narration ; raccourcis de l'icône, tuile des réglages rapides, widget |
| `feature/search` | Recherche plein texte |
| `feature/import` | Import SAF, retours d'import |
| `feature/settings` | Réglages, onglet Plus, thèmes |
| `feature/statistics` | Statistiques locales, journal de lecture |
| `feature/onboarding` | Premier lancement : consentement, voix initiale |
| `feature/sync` | Écran de synchronisation |
| `feature/opds` | Catalogues en ligne (ADR-023) |
| `domain` | Entités, value objects, interfaces, règles |
| `data` | Repositories, mappers, cache |
| `infrastructure/database` | Room : base, DAO, entités, migrations |
| `infrastructure/storage` | SAF, fichiers, couvertures |
| `infrastructure/parser` | EPUB (Readium), TXT, PDF → modèle de document |
| `infrastructure/tts` | Moteurs TTS, alignement CTC, modèles de voix |
| `infrastructure/tts-edge` | Edge TTS, moteur cloud facultatif (ADR-024), absent de la variante `play` (ADR-035) |
| `infrastructure/media` | MediaSession, service audio, notifications |
| `infrastructure/worker` | WorkManager : import, tâches de fond |
| `infrastructure/sync` | Fournisseurs de synchronisation |
| `infrastructure/opds` | Client OPDS |
| `infrastructure/app-update` | Mise à jour de l'app depuis les releases GitHub (ADR-037), absent de la variante `play` |
| `core/designsystem` | Thème, typographie, `AppIcons`, composants de base |
| `core/ui` | Composants et utilitaires Compose partagés (`UiText`) |
| `core/common` | Utilitaires |
| `core/testing` | Fakes, fixtures |
| `benchmark` | Macrobenchmarks, profil de référence |

## 5.3 Règles des modules

* Un `feature/` n'importe jamais un autre `feature/` ; le partage passe par le
  domaine.
* `core/*` ne dépend d'aucune fonctionnalité métier.

---

# 6. Données

## 6.4 Migrations — non négociable (K4)

1. Chaque incrément de version a sa migration explicite **et son test**
   `MigrationTestHelper`, dans le même commit (§14.5).
2. `fallbackToDestructiveMigration` global est **interdit**. Une migration
   manquante fait planter l'app plutôt que d'effacer les données.
3. Une version de schéma ne se consomme jamais sans migration.

## 6.5 Journal

**WAL** obligatoire, TRUNCATE interdit (K1, ADR-016) : son coût de commit croît
avec la taille de la base.

## 6.7 Requêtes

* Progression de la bibliothèque et tout compte par livre : **une requête
  groupée**, jamais de N+1 (K8).
* Écritures d'import regroupées en transactions.

## 6.9 Plein texte

Recherche plein texte en SQLite FTS4 via Room. Pas de `LIKE '%…%'` sur le
contenu, seulement sur des champs courts (titre, auteur).

---

# 7. Moteur de lecture

## 7.3 Chaîne de lecture

L'interface ne dépend jamais du format du fichier. Readium est le parseur EPUB,
confiné à `infrastructure/parser` (ADR-011). La résolution des ressources
normalise les hrefs percent-encodés (K6).

## 7.5 Modèle de document

Tout parseur produit le même modèle (`domain/model/DocumentModel.kt`) :
chapitres, phrases avec leurs offsets, table des matières. Lecteur, narration et
recherche travaillent dessus (ADR-005).

## 7.7 Position de lecture — source de vérité unique (K3)

La position est `ReadingState.locator`, et rien d'autre.

* Elle est persistée dans les deux modes : narration (à chaque phrase) et lecture
  visuelle (défilement manuel, avec délai).
* Les chemins d'écriture narration et manuel sont distincts et jamais
  simultanés : un défilement provoqué par la narration ne repasse pas par le
  chemin manuel.
* La narration démarre **toujours** de la position restaurée, jamais d'un index
  implicite à zéro.
* Chaque règle a son garde-fou de régression (§14.6).

## 7.11 Erreurs

Fichier corrompu, format non pris en charge, ressource manquante : message
clair, jamais de crash. EPUB protégés par DRM **détectés à l'import** et
signalés (K7), jamais un échec silencieux à l'ouverture.

---

# 8. Narration (TTS)

## 8.3 Contrat des moteurs

Tout moteur passe par l'interface `TtsEngine` du domaine (ADR-004) ; un moteur
s'ajoute ou se remplace sans toucher au lecteur.

## 8.4 Capacités — un moteur ne fait jamais semblant

Chaque moteur déclare ses `TtsCapabilities`. Le surlignage mot à mot n'est actif
que si `wordTimestamps` est vrai pour le moteur utilisé ; sinon il se limite
honnêtement à la phrase, **jamais simulé** par interpolation proportionnelle aux
caractères. `wordTimestamps` garantit un résultat, pas un mécanisme : callback
natif ou alignement forcé orchestré par l'adaptateur, invisible du lecteur
(ADR-021).

## 8.5 Moteurs

| Moteur | Hors ligne | Mots | Source du timing |
|---|---|---|---|
| Sherpa-ONNX, voix `siwis` (fr, ADR-031) et `kristin` (en, ADR-030) | Oui | Oui | Alignement forcé CTC sur l'audio généré |
| Android TextToSpeech | Selon les voix installées | Selon le moteur | `onRangeStart` ; double interprétation obligatoire (ADR-021, addendum) |
| Edge (en ligne, optionnel, API non officielle) | Non | Oui | Frontières de mots du service (ADR-024) |

Piper est écarté (GPL-3.0). Une voix n'est embarquée ou proposée qu'avec une
licence compatible MIT (ADR-026, ADR-031, ADR-032).

## 8.6 Texte

Découpage en phrases **avec conservation des offsets** : chaque phrase connaît
son Locator de début, c'est ce qui rend la synchronisation possible. Les règles
de prononciation de l'utilisateur s'appliquent à cette étape.

## 8.9 Synchronisation mot à mot

1. Les timestamps viennent du moteur ou d'un alignement sur l'audio réel, jamais
   d'une estimation.
2. Un changement de vitesse remet les timestamps à l'échelle exactement.
3. La reprise après pause se repositionne sur le mot exact.

## 8.11 Modèles de voix

Jamais dans l'APK : téléchargés à la demande, vérifiés par empreinte, puis
utilisés hors ligne (ADR-018).

## 8.12 Erreurs

Voix indisponible, modèle absent, réseau coupé : signalé clairement, repli
proposé, sans interrompre brutalement la lecture.

---

# 10. Sécurité et confidentialité

## 10.3 Fichiers — SAF exclusivement (K5)

L'accès aux fichiers passe **exclusivement** par le Storage Access Framework.
`MANAGE_EXTERNAL_STORAGE` est interdit, vérifié en CI. Les livres importés sont
copiés dans le stockage privé (ADR-028).

## 10.7 Rapport de crash (K10)

Aucun SDK de rapport de plantage : les plantages et blocages des utilisateurs
Play arrivent par Android vitals (Play Console), sans rien embarquer ni
demander (ADR-036). Jamais de données de lecture dans un log. Aucun secret
committé.

---

# 11. Performance

## 11.2 Budgets

Baseline : Snapdragon 680, 4–6 Go de RAM. Mesures sur la variante `benchmark`,
jamais sur `debug`. Un budget se révise par ADR après mesure, jamais en silence.

| Domaine | Métrique | Budget |
|---|---|---|
| Démarrage | Démarrage à froid → bibliothèque | ≤ 1 500 ms |
| Démarrage | Reprise de la dernière lecture | ≤ 800 ms |
| Lecteur | EPUB de 5 Mo → premier rendu | ≤ 800 ms |
| Lecteur | Défilement | 60 fps, aucune frame > 32 ms |
| Lecteur | Chapitre préchargé | ≤ 150 ms |
| Narration | Appui → premier son (voix locale) | ≤ 1 500 ms |
| Narration | Silence entre phrases | ≤ 150 ms |
| Narration | Précision du surlignage | ± 120 ms |
| Import | 500 EPUB de 2 Mo | ≤ 5 min, UI non bloquée |
| Bibliothèque | 1 000+ livres | 60 fps |
| Mémoire | Pic en lecture, narration active | ≤ 250 Mo |
| APK | Hors modèles de voix | ≤ 60 Mo |
| Batterie | Narration continue, écran éteint | ≤ 8 %/h |

## 11.7 Import

1. WAL d'abord (K1) : paralléliser avant n'a pas de sens.
2. Une seule ouverture ZIP par EPUB pendant tout son import (K2).
3. Import par lot en WorkManager : survit à l'arrière-plan, reprend après
   interruption.

## 11.8 Concurrence

* Concurrence structurée uniquement ; `GlobalScope` interdit.
* `Main` pour l'UI, `Default` pour le CPU, `IO` pour disque et réseau ;
  **exécuteur mono-thread dédié aux appels JNI de synthèse**.
* Toute coroutine longue est annulable et libère ses ressources natives dans un
  `finally`. Un handle natif appartient à un seul wrapper Kotlin et ne traverse
  pas les couches.
* Jamais d'analyse, d'E/S ni de synthèse sur le thread principal.

---

# 12. Structure

## 12.3 Règles

* `app/` : navigation, DI, initialisation ; aucune logique métier.
* `feature/*` dépend de `domain` et `core/*`, jamais d'un autre `feature/*` ni
  d'`infrastructure/*`.

## 12.4 Dépendances vérifiées par le build

```text
app ──► feature/* ──► domain ◄── data ◄── infrastructure/*
              └────► core/*
```

Le domaine ne dépend jamais d'Android, de Room, de Compose ni d'un autre module.
Chaque module applique un convention plugin `inktone.*` (`build-logic/`) qui
câble `checkArchitectureRules` : une dépendance interdite fait échouer
`./gradlew build`.

## 12.5 Conventions

* Nommage par concepts métier (`PublicationRepository`, pas
  `PublicationDataSourceImplV2`).
* **Aucun emoji en production** ; icônes par `AppIcons` (Material Symbols) (K12).
* Jamais de compensation aval d'un problème amont : corriger la source.
* Commits en français, à l'impératif.

---

# 13. Acquis du legacy

## 13.4 K1–K12

Chacun a été payé par un bug réel, un crash ou un blocage de publication dans
l'implémentation précédente.

| # | Acquis | Où |
|---|---|---|
| K1 | Journal WAL, jamais TRUNCATE | §6.5, ADR-016 |
| K2 | Une seule ouverture ZIP par import EPUB | §11.7 |
| K3 | Position : source unique, chemins narration et manuel distincts, jamais de départ implicite à zéro | §7.7, §14.6 |
| K4 | Aucun fallback destructif global ; migrations testées | §6.4, §14.5 |
| K5 | SAF exclusivement, `MANAGE_EXTERNAL_STORAGE` interdit | §10.3, ADR-015 |
| K6 | Hrefs EPUB percent-encodés normalisés | §7.3 |
| K7 | DRM détecté à l'import, message clair | §7.11 |
| K8 | Une requête groupée, jamais de N+1 | §6.7 |
| K9 | Aucun moteur neuronal hors ligne ne donne de timestamps mot natifs : alignement forcé | §8.4, ADR-021 |
| K10 | Aucun SDK de rapport de crash, aucun secret committé | §10.7 |
| K11 | `subjects`, série, favori dans le modèle dès la v1 | §3.3 |
| K12 | Aucun emoji, icônes centralisées, jamais de compensation aval | §12.5 |

## 13.5 Legacy

`legacy/monolith` est une référence de comportement, pas une bibliothèque de
code : jamais fusionné dans `main`, jamais copié-collé sans réécriture et test.

---

# 14. Tests

Le volume de tests est en JVM (`domain`, `data`, ViewModels MVI : intent →
état) ; les tests instrumentés restent ciblés (migrations, parseurs, parcours
critiques).

## 14.5 Tests de migration

Chaque migration a, **dans le même commit**, un test `MigrationTestHelper` :
base en version N, données représentatives, migration vers N+1, vérification
des données et des contraintes.

## 14.6 Garde-fous de régression

À ne jamais supprimer ni contourner :

* la narration démarre à la position restaurée (K3) ;
* la lecture visuelle persiste la position (K3) ;
* les chemins d'écriture narration et manuel ne s'exécutent jamais ensemble (K3) ;
* un EPUB aux hrefs percent-encodés résout toutes ses ressources (K6) ;
* un EPUB protégé par DRM est détecté à l'import (K7) ;
* la progression de la bibliothèque se charge en une requête (K8).

## 14.8 CI

`.github/workflows/ci.yml` fait foi : build complet (tests JVM et règles
d'architecture), compilation des tests instrumentés, scripts de garde
(`scripts/check-*.sh` : emoji, `MANAGE_EXTERNAL_STORAGE`, texte d'interface en
dur, graisse et espacements hors échelle, famille d'icônes), couverture minimale
(Kover). Les tests instrumentés tournent sur appareil, hors CI.

---

# 15. ADR

## 15.2 Format

Un fichier par décision dans `docs/adr/`, numéroté, jamais supprimé (statut
`Superseded` avec renvoi au remplaçant). Rubriques obligatoires : Statut, Date,
Contexte, Décision, Justification, Conséquences, Alternatives écartées.

---

# 17. Gouvernance

## 17.2 Le code fait foi

* Ce qu'est le système se lit dans le code, les tests et `git log` ; jamais dans
  un document de statut.
* Aucun document n'affirme qu'une fonctionnalité est terminée sans citer le
  commit, le fichier ou le test qui le prouve.
* Un écart entre ce Blueprint et le code est soit un bug du code, soit une
  évolution à acter ici (et par ADR si c'est une décision d'architecture) —
  jamais un écart silencieux.
* Un plan de lot vit le temps du lot, dans `docs/execution/` ; il est supprimé à
  la clôture : le code, les commits et les ADR en gardent ce qui compte.
