# Mentions de tiers

Le code source écrit pour InkTone est distribué sous licence MIT (voir
[`LICENSE`](LICENSE) et [ADR-026](docs/adr/ADR-026-licence-mit-ouverture-du-code.md)). Ce fichier recense ce qui n'est **pas** couvert par
cette licence : le code tiers présent dans le dépôt, les bibliothèques
liées à la compilation, et les modèles téléchargés à l'exécution.

## Code tiers inclus dans le dépôt

| Fichier | Origine | Licence |
|---|---|---|
| [`infrastructure/tts/src/main/kotlin/com/k2fsa/sherpa/onnx/Tts.kt`](infrastructure/tts/src/main/kotlin/com/k2fsa/sherpa/onnx/Tts.kt) | Liaisons Kotlin de [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — Copyright (c) 2023 Xiaomi Corporation | Apache-2.0 |

Ce fichier conserve son en-tête de copyright d'origine et **reste sous sa
licence amont** : la licence MIT d'InkTone ne s'y applique pas.

## Polices embarquées

Polices de `core/designsystem/src/main/res/font/`, distribuées sous licence
SIL Open Font License 1.1 — la licence MIT d'InkTone ne s'y applique pas.

| Police | Fichier | Origine | Licence |
|---|---|---|---|
| Literata (variable) | `core/designsystem/src/main/res/font/literata_variable.ttf` | [googlefonts/literata](https://github.com/googlefonts/literata) | SIL OFL 1.1 |
| Work Sans (variable) | `core/designsystem/src/main/res/font/work_sans_variable.ttf` | [weiweihuanghuang/Work-Sans](https://github.com/weiweihuanghuang/Work-Sans) | SIL OFL 1.1 |
| OpenDyslexic | `core/designsystem/src/main/res/font/opendyslexic_regular.otf` | [opendyslexic.org](https://opendyslexic.org/) | SIL OFL 1.1 |
| Source Serif 4 (variable, Lot 21) | `core/designsystem/src/main/res/font/source_serif4_variable.ttf` | [adobe-fonts/source-serif](https://github.com/adobe-fonts/source-serif) | SIL OFL 1.1 |

Les polices d'essai de `feature/reader/src/test/resources/woff2/`, réduites de
[DejaVu Serif](https://dejavu-fonts.github.io/) (licence Bitstream Vera, libre),
ne servent qu'aux tests et ne sont pas livrées dans l'application.

## Icônes

Les glyphes de `core/designsystem/src/main/res/drawable/ic_symbol_*.xml` ne
sont pas dessinés pour InkTone : ce sont des tracés amont repris tels quels,
chacun portant sa provenance en en-tête de fichier.

| Jeu | Fichiers | Origine | Licence |
|---|---|---|---|
| Material Symbols Rounded | `ic_symbol_*.xml`, sauf ceux listés ci-dessous | [google/material-design-icons](https://github.com/google/material-design-icons) — Copyright Google | Apache-2.0 |
| Lucide | [`ic_symbol_library_big.xml`](core/designsystem/src/main/res/drawable/ic_symbol_library_big.xml) | [lucide-icons/lucide](https://github.com/lucide-icons/lucide) — portions Copyright (c) 2013-2022 Cole Bemis (Feather, MIT) | ISC |

L'illustration de marque (`ic_brand_inktone`) et les tracés dessinés
directement en Compose sont, eux, du travail original couvert par la
licence MIT du dépôt.

## Binaires non versionnés

`app/libs/sherpa-onnx-1.13.4.aar` est requis pour builder mais n'est pas
versionné (voir `.gitignore`). Il est construit depuis sherpa-onnx
[`v1.13.4`](https://github.com/k2-fsa/sherpa-onnx/tree/v1.13.4) (Apache-2.0),
avec les bibliothèques JNI de son
[archive Android officielle](https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.4/sherpa-onnx-v1.13.4-android.tar.bz2).
La reconstruction est documentée dans
[`docs/legal/ESPEAK_NG_GPL_SOURCE.md`](docs/legal/ESPEAK_NG_GPL_SOURCE.md).

**Il contient espeak-ng, sous GPL-3.0-or-later.** `libsherpa-onnx-jni.so`
compile [espeak-ng](https://github.com/espeak-ng/espeak-ng) (via
piper-phonemize, MIT) pour la phonétisation des voix Piper, et chaque archive
de voix livre son dossier `espeak-ng-data/`, sous la même licence. Les sources
correspondantes et leurs révisions exactes sont publiées dans le document
ci-dessus. Le texte GPL-3.0 est aussi inclus dans l'application et accessible
depuis À propos → Licences.

## Bibliothèques liées

Versions exactes dans [`gradle/libs.versions.toml`](gradle/libs.versions.toml).
Liste des dépendances **réellement embarquées dans l'application distribuée**
(les dépendances de test — JUnit, Espresso, Robolectric, MockWebServer,
`androidx.benchmark`, `room-testing`, `work-testing` — ne sont pas
distribuées et ne figurent donc pas ici). Licences telles qu'annoncées en
amont, **à revérifier à la source avant toute distribution** :

| Composant | Rôle | Licence annoncée |
|---|---|---|
| Readium Kotlin Toolkit (`org.readium.kotlin-toolkit`) | lecture EPUB | BSD-3-Clause |
| ONNX Runtime (Microsoft) | inférence des modèles TTS et d'alignement | MIT |
| PdfiumAndroid (`io.legere`) | rendu PDF (enveloppe de Pdfium, BSD-3-Clause) | Apache-2.0 |
| AndroidX, Jetpack Compose, Room, Media3, WorkManager, Navigation, Lifecycle, `core-splashscreen`, `security-crypto` (Google) | socle applicatif | Apache-2.0 |
| Hilt / Dagger (Google) | injection de dépendances | Apache-2.0 |
| kotlinx-coroutines, kotlinx-serialization (JetBrains) | concurrence, sérialisation JSON | Apache-2.0 |
| OkHttp (Square) | client HTTP et WebSocket | Apache-2.0 |
| AppAuth (OpenID Foundation) | flux OAuth de la synchronisation Drive | Apache-2.0 |
| Coil (`io.coil-kt`) | chargement des couvertures | Apache-2.0 |
| jsoup (`org.jsoup`) | analyse du HTML des chapitres EPUB | MIT |
| Brotli (`org.brotli:dec`, Google) | décompression des polices WOFF 2 des livres | MIT |
| Apache Commons Compress | extraction des archives `.tar.bz2` des modèles de voix | Apache-2.0 |
| commonmark-java | documents Markdown convertis à l'import | BSD-2-Clause |
| XZ for Java (`org.tukaani:xz`) | extraction des archives `.tar.xz` des dictionnaires | 0BSD |
| `desugar_jdk_libs` (Google) | rétroportage des API Java 8+ sur minSdk 26 | **GPL-2.0 avec exception Classpath** (dérivé d'OpenJDK) — l'exception couvre la liaison, aucune contamination du code applicatif |

Deux points à surveiller avant publication :

- `androidx.security:security-crypto` est en **1.1.0-alpha06** — une
  version alpha embarquée dans une release, sur le chemin du chiffrement
  des jetons de synchronisation et des identifiants OPDS/WebDAV. Choix
  assumé (c'est la seule branche compatible avec les API récentes), à
  réévaluer dès qu'une stable existe.
- La licence de `desugar_jdk_libs` est la seule non permissive de la
  liste ; c'est l'exception Classpath qui la rend utilisable ici, pas sa
  nature.

## Modèles téléchargés à l'exécution

Les modèles de synthèse vocale ne sont pas embarqués dans l'APK : ils sont
téléchargés à la demande depuis l'application
(voir [ADR-018](docs/adr/ADR-018-voice-model-distribution.md)). Leurs
licences sont distinctes de celle du code et **s'imposent à toute
distribution de l'application** :

| Modèle | Rôle | Licence |
|---|---|---|
| Voix `fr_FR-siwis-medium` (Piper VITS ; données SIWIS French Speech Synthesis Database, affinée depuis la base Hi-Fi TTS lecteur 92) | synthèse vocale neuronale française | **CC-BY-4.0 — attribution obligatoire** (données et base) — voir [MODEL_CARD](https://huggingface.co/rhasspy/piper-voices/blob/main/fr/fr_FR/siwis/medium/MODEL_CARD). Convertie pour sherpa-onnx par `scripts/build-siwis-voice.sh`, publiée dans la release `voix-fr-siwis-1` (ADR-031) |
| NeMo FastConformer CTC multilingue (NVIDIA) | alignement forcé pour le timing mot | **CC-BY-4.0 — attribution obligatoire** |

L'obligation d'attribution CC-BY-4.0 de la voix siwis et du modèle
d'alignement doit être honorée dans l'application distribuée (écran
« À propos »), pas seulement dans ce dépôt.

Le choix de ces modèles et le rejet documenté des alternatives à licence
disqualifiante sont détaillés dans
[ADR-022](docs/adr/ADR-022-kokoro-tts-engine-piper-alternatives-rejected.md).

## Service cloud optionnel

Le moteur Edge-TTS s'appuie sur une API Microsoft non officielle
([ADR-024](docs/adr/ADR-024-edge-tts-optional-cloud-engine.md)). Il est
désactivé par défaut et relève des conditions d'utilisation de Microsoft,
qu'aucune licence de ce dépôt ne couvre.
