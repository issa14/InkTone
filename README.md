***Français** · [English](README.en.md)*

# InkTone

**Lecteur d'ebooks Android à narration vocale neuronale, synchronisée mot à mot — et entièrement hors ligne.**

[![CI](https://github.com/issa14/InkTone/actions/workflows/ci.yml/badge.svg)](https://github.com/issa14/InkTone/actions/workflows/ci.yml)
[![Licence MIT](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-brightgreen.svg)](#prérequis)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF.svg)](https://kotlinlang.org)

<p align="center">
  <img src="docs/assets/narration.gif" alt="La phrase lue est surlignée, et chaque mot à mesure qu'il est prononcé" width="560">
  <br>
  <em>Le surlignage suit la voix, mot par mot.</em>
</p>

| Lecture | Livres | Narration | Calendrier de lecture |
|:---:|:---:|:---:|:---:|
| ![Onglet Lecture : livre en cours, objectif du jour, livres récents](docs/assets/reading-home.png) | ![Onglet Livres](docs/assets/library.png) | ![Narration avec surlignage mot à mot](docs/assets/narration.png) | ![Calendrier des jours de lecture](docs/assets/calendar.png) |

---

## Ce que c'est

InkTone lit vos livres numériques — EPUB, PDF, Kindle sans DRM, documents — et les lit **à voix haute**, avec une voix neuronale qui tourne sur l'appareil et un surlignage synchronisé mot par mot.

Tout fonctionne sans connexion : l'import, la lecture, la synthèse vocale. Les services en ligne existent, mais ils sont optionnels et désactivés par défaut.

Le projet est pensé francophone d'abord — voix, interface, découpage des phrases — et lit aussi les livres en anglais, avec une interface disponible en anglais.

## Fonctionnalités

**Lire**
- EPUB, PDF, texte brut et bandes dessinées CBZ ; FB2, Kindle sans DRM, Word, ODT, RTF, HTML et Markdown convertis en EPUB à l'import
- Import depuis n'importe quel dossier de l'appareil
- Défilement continu ou mode paginé, double page en paysage
- Mise en page du livre respectée : polices intégrées, retraits, listes, tableaux, sens d'écriture ; polices TTF et OTF importables
- Taille de texte, interligne, marges, police et thème de lecture réglables
- Luminosité propre au lecteur, indépendante du réglage système
- Signets, annotations et surlignages, recherche plein texte, table des matières
- Zones d'appui, orientation et luminosité au bord de la page réglables
- Sélection libre au caractère ; « Définir » dans une fenêtre, avec des dictionnaires hors ligne à télécharger, ou dans l'application de votre choix ; « Demander à l'IA » vers l'assistant installé
- Carnet de vocabulaire : les mots cherchés, leur phrase et des révisions espacées
- Notes de bas de page ouvertes en fenêtre, sans quitter la page
- PDF : défilement continu ou double page en paysage, au choix pour chaque livre ; mode Texte qui remet le contenu en forme ; sommaire intégré, miniatures pour aller à une page ; sélection et surlignage du texte ; annotations du fichier affichées

**Écouter**
- Synthèse neuronale locale (Sherpa-ONNX), avec **timestamps par mot** pour un surlignage réellement synchronisé — jamais interpolé
- Livres en français ou en anglais : la langue de chaque livre choisit sa voix, son découpage des phrases et sa césure
- Voix système Android en repli ; voix en ligne Edge optionnelles (France, Belgique, Suisse, anglaises et multilingues) pour qui les active
- Vitesse réglable, hauteur de voix pour les voix système et Edge
- Règles de prononciation personnalisées, au mot entier si besoin
- La narration continue écran éteint, pilotable depuis la notification et l'écran verrouillé
- Minuteur de sommeil, ou fin du chapitre
- Widget, tuile des réglages rapides et raccourcis de l'icône pour reprendre sans ouvrir l'app

**Organiser**
- Quatre onglets : **Lecture** (livre en cours, objectif du jour, livres récents), **Livres**, **Notes**, **Plus**
- Écran Séries avec progression et détail par tomes ; genres, favoris, épinglage
- Titre, auteurs, série et tome corrigeables ; sélection multiple
- Notes libres, rattachées ou non à un livre, avec citations de passages ; annotations exportées en HTML ou Markdown, passages partagés en image
- Étiquettes personnelles ; dossier surveillé dont les nouveaux livres s'importent seuls
- Filtres, tris et trois dispositions d'affichage
- Catalogues OPDS (1 et 2) et sites web pour découvrir et importer de nouveaux ouvrages

**Suivre**
- Temps de lecture visuelle et d'écoute comptés séparément
- Série de jours consécutifs, objectif quotidien
- Calendrier des jours de lecture et journal des séances
- Vitesse de lecture, statistiques par ouvrage, export CSV et JSON

**Confort**
- Rappel de pause
- Préréglage d'accessibilité qui pilote taille, disposition et contrastes d'un seul geste
- Sauvegarde locale et restauration ; synchronisation Google Drive optionnelle

## Installation

**La version 1.1.4 est disponible : [1.1.4](https://github.com/issa14/InkTone/releases/tag/v1.1.4)** — APK signé, qui s'installe par-dessus les versions précédentes sans perdre la bibliothèque. Pas encore de fiche Play Store.

Deux points valables pour cette version : la synchronisation Google Drive se délie d'elle-même au bout de 7 jours (l'écran de consentement OAuth est encore en état « Test » côté Google, ce sera levé avant la publication), et l'APK ne fonctionne que sur `arm64-v8a`.

Sinon, voir [Compiler depuis les sources](#compiler-depuis-les-sources).

### Prérequis

| | |
|---|---|
| Android | 8.0 (API 26) minimum |
| Processeur | **`arm64-v8a` uniquement** — le code natif de synthèse n'est compilé que pour cette architecture. Les appareils 32 bits et les émulateurs x86 ne sont pas pris en charge. |
| Espace disque | ~65 Mo pour l'application, plus les voix neuronales téléchargées séparément |
| Connexion | requise uniquement pour télécharger une voix ou un dictionnaire, parcourir un catalogue OPDS ou synchroniser |

## Voix et modèles

Les modèles de synthèse **ne sont pas embarqués dans l'application** : ils se téléchargent à la demande depuis les réglages ([ADR-018](docs/adr/ADR-018-voice-model-distribution.md)). L'application reste utilisable sans eux, avec la voix système Android.

Leurs licences sont distinctes de celle du code et **s'imposent à toute redistribution** :

| Modèle | Rôle | Licence |
|---|---|---|
| `fr_FR-siwis-medium` (Piper VITS) | synthèse vocale française | **CC-BY-4.0**, attribution obligatoire |
| NeMo FastConformer CTC (NVIDIA) | alignement forcé pour le timing par mot | **CC-BY-4.0**, attribution obligatoire |

Si vous distribuez une version d'InkTone, ces obligations vous incombent. Le choix de ces modèles et le rejet documenté des alternatives à licence disqualifiante sont détaillés dans [ADR-022](docs/adr/ADR-022-kokoro-tts-engine-piper-alternatives-rejected.md) et [ADR-031](docs/adr/ADR-031-licence-de-la-voix-francaise-upmc.md).

## Vie privée

- **Rien ne sort de l'appareil par défaut.** Synthèse vocale, lecture et import sont locaux.
- **Aucun accès de masse au stockage.** Les fichiers passent exclusivement par le Storage Access Framework ; la permission `MANAGE_EXTERNAL_STORAGE` est absente, et la CI le vérifie à chaque commit.
- **Aucun rapport de plantage envoyé par l'app** : aucun SDK d'analyse ni de suivi n'est embarqué.
- **Services en ligne optionnels et désactivés** : synchronisation, catalogues OPDS, voix cloud.

La **sauvegarde locale est chiffrée de bout en bout** : AES/GCM, clé dérivée par PBKDF2 d'un mot de passe que vous seul connaissez. Il n'est stocké nulle part — **un mot de passe perdu rend la sauvegarde définitivement illisible**, y compris pour vous.

Le détail complet de ce qui est collecté, envoyé et stocké est dans la [politique de confidentialité](PRIVACY.md).

## État du projet

Version `1.1.4` publiée le 26 décembre 2026 ([release v1.1.4](https://github.com/issa14/InkTone/releases/tag/v1.1.4)), après la `1.1.3` du 25 décembre, la `1.1.2` du 20 décembre, la `1.1.1` du 13 décembre, la `1.1.0` du 3 décembre et la `1.0.0` du 12 septembre 2026. Le détail des changements est dans le [journal des modifications](CHANGELOG.md).

Points ouverts, connus et assumés :

- **Les tests instrumentés ne s'exécutent pas en CI.** Migrations Room, DAO et accessibilité Compose exigent un émulateur ou un appareil ; ils sont exécutés et vérifiés manuellement avant chaque fusion sensible. La CI les **compile** (étape `assembleDebugAndroidTest`), ce qui garantit qu'ils restent exécutables, et couvre le build, les tests JVM, les règles d'architecture et les garde-fous de régression.
- **L'écran de consentement OAuth de la synchronisation Google Drive est en état « Test »** côté Google : les jetons de rafraîchissement y expirent au bout de 7 jours. Le passage en Production est prévu avant la publication Play.
- **Les voix Edge s'appuient sur une API Microsoft non officielle** ([ADR-024](docs/adr/ADR-024-edge-tts-optional-cloud-engine.md)). Jamais choisies par défaut, elles peuvent cesser de fonctionner sans préavis ; certaines voix du catalogue ne sont déjà plus rendues par le service. Elles sont absentes de la variante `play`, publiée sur le Play Store ([ADR-035](docs/adr/ADR-035-variante-play-sans-edge.md)).

Ce dépôt applique une règle stricte : aucun document ne déclare une fonctionnalité terminée sans le commit, le fichier ou le test qui le prouve. Pour connaître l'avancement réel, lire le code et `git log`, jamais un résumé.

## Compiler depuis les sources

> **À faire en premier.** `app/libs/sherpa-onnx-1.13.4.aar` est requis pour compiler mais **n'est pas versionné**. Reconstruisez-le depuis l'archive Android de [sherpa-onnx v1.13.4](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.13.4) en suivant [`docs/legal/ESPEAK_NG_GPL_SOURCE.md`](docs/legal/ESPEAK_NG_GPL_SOURCE.md), puis déposez-le à ce chemin.

```bash
git clone https://github.com/issa14/InkTone.git
cd InkTone
# déposer app/libs/sherpa-onnx-1.13.4.aar (voir les instructions ci-dessus)
./gradlew build          # compile, tests unitaires, règles d'architecture
./gradlew :app:installCompleteDebug
```

JDK 17 requis.

`local.properties` (OAuth de synchronisation) est facultatif : sans lui, le build reste vert et la synchronisation Google Drive se désactive proprement.

Commandes utiles :

```bash
./gradlew :domain:test                            # tests du domaine seuls
./gradlew :<module>:checkArchitectureRules        # règles d'un module
bash scripts/check-no-emoji.sh                    # garde-fou iconographie
bash scripts/check-no-manage-external-storage.sh  # garde-fou permissions
```

## Architecture

Clean Architecture multi-module, présentation en MVI, un état immuable par écran.

```
Presentation → Application → Domain ← Data ← Infrastructure
```

Le module `domain` ne dépend ni d'Android, ni de Room, ni de Compose, ni d'aucun autre module du projet. **Ce n'est pas une convention de revue : chaque module applique un plugin qui câble `checkArchitectureRules`, et une dépendance interdite fait échouer `./gradlew build`.**

Pile technique : Kotlin, Jetpack Compose (Material 3), Readium, Sherpa-ONNX / ONNX Runtime via JNI, Room, Hilt, Media3.

Le détail — découpage des modules, modèle de domaine, chaîne TTS — est dans le Blueprint, qui fait autorité. Il n'est volontairement pas résumé ici : deux sources finiraient par diverger.

## Documentation

| Pour | Aller voir |
|---|---|
| Les invariants d'architecture | [`docs/blueprint/BLUEPRINT.md`](docs/blueprint/BLUEPRINT.md) |
| Les décisions d'architecture et les alternatives écartées | [`docs/adr/`](docs/adr/) |
| Les conventions de contribution | [CONTRIBUTING.md](CONTRIBUTING.md) |
| Ce que chaque version apporte | [CHANGELOG.md](CHANGELOG.md) |
| Le traitement des données | [PRIVACY.md](PRIVACY.md) |

## Contribuer

Lire [CONTRIBUTING.md](CONTRIBUTING.md) avant d'ouvrir une pull request. L'essentiel :

- Messages de commit **en français, à l'impératif** (`Corrige…`, `Ajoute…`).
- Toute décision d'architecture passe par un **ADR** dans `docs/adr/` — jamais de suppression, un ADR remplacé passe en `Superseded`.
- Toute migration Room est accompagnée de son test **dans le même commit**.
- `./gradlew build` doit rester vert : il inclut les règles d'architecture.

## Licences

Le code d'InkTone est distribué sous **licence MIT** (voir [LICENSE](LICENSE) et [ADR-026](docs/adr/ADR-026-licence-mit-ouverture-du-code.md)).

Ne sont **pas** couverts par cette licence : les liaisons Kotlin de sherpa-onnx (Apache-2.0), les jeux d'icônes (Material Symbols en Apache-2.0, Lucide en ISC), et les modèles de synthèse téléchargés à l'exécution, dont les obligations d'attribution et de partage à l'identique s'imposent à toute distribution.

Le détail complet est dans [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) — **à lire avant toute redistribution**.
