# ADR-030 : Voix anglaise hors ligne — Piper `kristin` medium via Sherpa-ONNX

**Status :** Accepted
**Date :** 2026-12-07

## Context

Le Lot Lecture anglaise (`docs/execution/LOT_LECTURE_ANGLAISE.md`) doit lire
un livre anglais avec une voix hors ligne et un surlignage mot à mot réel
(§8.9 : un moteur ne fait jamais semblant). La seule voix hors ligne de l'app
est française (`vits-piper-fr_FR-upmc-medium`, `SherpaOnnxModelPaths.kt`).

Trois contraintes :

- **Licence** : InkTone est sous MIT (ADR-026), qui autorise la vente. Toute
  voix dont les données portent une restriction non commerciale est exclue
  (ADR-022).
- **Vitesse** : sur le V2206, la voix doit coûter au plus ce que coûte
  `upmc`, alignement CTC compris.
- **Surlignage** : l'aligneur CTC actuel doit fonctionner en anglais.

Mesures et écoute : `docs/execution/SPIKE_VOIX_ANGLAISE.md`.

## Decision

La voix anglaise hors ligne est **`vits-piper-en_US-kristin-medium`, en fp32**
(67 Mo), téléchargée depuis la release `tts-models` de sherpa-onnx, sur le
même chemin que la voix française (`SherpaOnnxVoiceModelDownloadService`).

- Données : LibriVox, domaine public ; entraînée *from scratch* ; `.onnx`
  inchangé depuis 2024-03-12, donc l'archive sherpa-onnx est bien cette voix.
- V2206 : premier son 5,6 s, RTF synthèse 0,375 (`upmc` : 5,8 s et 0,374).
- Surlignage : l'aligneur actuel aligne 110 mots sur 112 sans modification ;
  les deux mots manqués sont des nombres en chiffres, une limite déjà présente
  en français.

`ljspeech` medium fp32 (domaine public, from scratch) est une seconde voix
possible au même coût. Son ajout se décide au palier 3, sans nouvel ADR.

## Alternatives écartées

| Alternative | Raison |
|---|---|
| Variantes int8 (21 Mo) | ≈ 3 fois plus lentes que fp32 sur le V2206 (RTF synthèse 1,05 contre 0,375) |
| Voix Piper « high » (`ljspeech`, `cori`, `libritts`) | RTF > 1 attendu sur le V2206 (≈ 5,5 fois l'`upmc` sur ordinateur) |
| Kokoro multi-lang v1.0 | Trop lent (ADR-022, confirmé par le tri sur ordinateur) |
| KittenTTS v0.8 | Trop lent ; provenance des données d'entraînement non documentée |
| Matcha `icefall-en_US-ljspeech` | Licence propre et rapide, mais pas retenue à l'écoute ; ajoute un vocodeur et un second type de modèle à maintenir |
| `lessac`, `l2arctic`, `kusal`, `hfc_*`, `ryan`, `semaine` | Données non commerciales, ou chaîne d'affinage depuis `lessac` |
| `alba`, `vctk`, `aru`, `cori` medium, `amy`, `jenny_dioco`, `arctic` | Réaffinées le 2026-11-09 sur des bases propres, mais l'archive sherpa-onnx est l'ancienne version, issue de l'ancienne chaîne |

## Consequences

- Un second modèle de 67 Mo, téléchargé à la demande seulement (palier 3) :
  la voix anglaise n'alourdit pas l'installation d'un lecteur francophone.
- Le palier 4 du lot se réduit à un test de non-régression anglais :
  `wordTimestamps` reste une capacité du moteur, pas une capacité par langue.
- Le runtime sherpa-onnx reste en 1.13.4. La 2.0.3 refuse les voix VITS sans
  lexique ; une montée de version demandera de revalider les deux voix.
- La relicence GPL-3.0 du code Piper (`piper1-gpl`) ne concerne pas ce choix :
  l'app n'embarque que le runtime sherpa-onnx (Apache-2.0) et les poids de la
  voix.
- **Constat hors périmètre** : la voix française `upmc` distribuée par sherpa-onnx
  vient encore de l'ancienne chaîne `lessac`. Sa version réaffinée (Piper,
  2026-11) en serait libérée mais n'est pas publiée par sherpa-onnx. Ce point
  est à instruire dans un ADR distinct.
