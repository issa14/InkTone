# Spike — voix anglaise hors ligne et surlignage anglais (Lot Lecture anglaise, palier 0)

Date : 2026-12-07. Branche : `lot-lecture-anglaise`.
Outillage : sherpa-onnx Python **1.13.4**, la version vendorée par l'app
(`infrastructure/tts/build.gradle.kts`). La 2.0.3 refuse les voix VITS sans
lexique (« no frontend available »).
L'alignement est mesuré avec un portage Python ligne à ligne de
`CtcForcedAligner.kt` et `CtcForcedAlignment.kt` (mêmes options fbank que
`fbank_jni.cpp`, même modèle NeMo int8). Le rééchantillonnage passe par
`scipy.resample_poly`, pas par `AudioResampler` ; c'est le seul écart avec l'app.

Texte de test : 6 phrases du domaine public (Austen, Dickens), choisies
pour contenir des contractions (`don’t`, `can’t`, `I’m`, `it’s`), des
abréviations (`Mr.`, `Dr.`), des guillemets typographiques et des nombres
écrits en chiffres.

## 1. Licences

Le catalogue Piper (`rhasspy/piper-voices`) a été **réentraîné le 2026-11-09**
à partir de deux bases propres : `hifi_tts_92` (CC BY 4.0) et `rdh` (CC0).
Mais les archives que publie sherpa-onnx (release `tts-models`), et que l'app
télécharge, datent de 2025 : ce sont les **anciennes** versions. Seules les
voix entraînées *from scratch*, dont le `.onnx` n'a pas changé depuis, sont
donc sûres sous la forme publiée par sherpa-onnx.

| Voix | Données | Entraînement | `.onnx` modifié depuis 2025 | Verdict |
|---|---|---|---|---|
| en_US `ljspeech` medium / high | LJ Speech, domaine public | from scratch | non (2024-03-12) | **propre** |
| en_US `kristin` medium | LibriVox, domaine public | from scratch | non (2024-03-12) | **propre** |
| en_US `norman` medium | LibriVox, domaine public | from scratch | non (2024-05-30) | **propre** |
| en_US `john` medium | LibriVox, domaine public | affiné depuis `kristin` | non | **propre** |
| en_GB `cori` high | LibriVox, domaine public | from scratch | non (2024-03-12) | **propre** |
| en_US `libritts` high | LibriTTS, CC BY 4.0 | from scratch | non (2023-06-26) | **propre** (attribution) |
| `matcha-icefall-en_US-ljspeech` | LJ Speech, domaine public | icefall (Apache-2.0) | — | **propre** |
| Kokoro multi-lang v1.0 | — | Apache-2.0 | — | propre, mais trop lent |
| KittenTTS v0.8 | données non documentées | Apache-2.0 | — | provenance incertaine, trop lent |
| `lessac`, `l2arctic`, `kusal` | Blizzard/CSTR (non commercial) ou chaîne `lessac` | — | — | écartées |
| `hfc_female`, `hfc_male`, `ryan`, `semaine` | CC BY-NC(-SA) | — | — | écartées (non commercial) |
| `alba`, `vctk`, `aru`, `cori` medium, `amy`, `jenny_dioco`, `arctic` | CC BY 4.0 ou divers | réaffinées le 2026-11-09 | **oui** | archive sherpa = ancienne chaîne, écartées en l'état |

**Constat collatéral, voix française.** L'app télécharge
`vits-piper-fr_FR-upmc-medium`, une archive sherpa du 2025-12-05 issue de
l'ancienne chaîne `lessac` (ADR-022 : restriction non commerciale). La fiche
actuelle d'`upmc` indique qu'elle a été réaffinée depuis `hifi_tts_92`
(CC BY 4.0), avec les données UPMC (CC BY-SA 4.0), et qu'elle demande
« Piper 1.5 or higher ». Une conversion vers sherpa-onnx (métadonnées
`add_meta_data.py`) et un hébergement par nos soins régleraient la licence
française. C'est à traiter à part, et ce n'est pas vérifié ici.

## 2. Vitesse

### 2.1 Tri sur ordinateur (4 threads)

| Voix | RTF ordinateur | Verdict |
|---|---|---|
| Matcha ljspeech (+ vocos) | 0,068 | finaliste |
| Piper ljspeech / kristin / john / norman medium | 0,074–0,080 | finalistes |
| Piper ljspeech / cori / libritts high | 0,41–0,44 | trop lent |
| Kitten nano int8 / mini | 0,62–1,05 | trop lent |
| Kokoro int8 | 1,74–2,36 | trop lent (cohérent avec les 4,7× d'ADR-022 sur le téléphone) |
| *étalon : upmc medium (français)* | *0,115* | — |

Le rapport ordinateur → V2206 n'est pas constant : ≈ 3,3 pour `upmc`, ≈ 5 pour
les voix anglaises. Le tri sur ordinateur ne vaut que pour éliminer.

### 2.2 Mesure sur le V2206 (les deux voix choisies à l'écoute par Issa)

`EnglishVoiceSpikeTest` (androidTest de `:infrastructure:tts`, un processus
par voix, lancé par `am instrument -e voice …`). Pipeline de l'app :
`OfflineTts` avec la même prosodie, 4 threads, puis `CtcForcedAligner` préchauffé.
Chaque voix lit 2 fois les 6 phrases ; seul le second passage est mesuré.
« Premier son » = première phrase, moteur juste chargé, synthèse + alignement.

| Voix | Chargement | Premier son | RTF synthèse | RTF alignement | Mots |
|---|---|---|---|---|---|
| upmc medium fp32 (français, étalon) | 2,4 s | 5,8 s | 0,374 | 0,491 | 70/74 |
| **kristin medium fp32** | 4,4 s | **5,6 s** | **0,375** | 0,498 | 110/112 |
| ljspeech medium fp32 | 4,3 s | 6,8 s | 0,370 | 0,625 | 110/112 |
| kristin medium int8 | 8,7 s | 12,0 s | 1,051 | 0,626 | 110/112 |
| ljspeech medium int8 | 9,1 s | 12,5 s | 1,006 | 0,608 | 110/112 |

- **int8 est près de 3 fois plus lent que fp32** sur ce SoC : écarté malgré
  ses 21 Mo.
- La synthèse fp32 anglaise coûte **exactement** ce que coûte la voix
  française actuelle.
- L'alignement ne dépend pas de la voix : il a varié de 0,49 à 0,63 d'un
  lancement à l'autre (chauffe du téléphone) et reste le poste le plus lourd,
  comme en français.
- Si plusieurs moteurs sherpa-onnx sont chargés puis libérés dans un même
  processus, le chargement du 3e plante sans trace. L'app n'en charge qu'un
  à la fois, mais il faudra s'en souvenir au palier 3 si l'on bascule entre
  voix française et voix anglaise dans une même session.

## 3. Surlignage mot à mot en anglais

Avec l'aligneur actuel, **sans aucune modification**, toutes les voix
obtiennent 110 mots surlignés sur 112. Les temps sont croissants et
plausibles (exemple : `don’t[0.24-0.64] know[0.64-0.80]`).

- Contractions et apostrophes typographiques : bien alignées. Le vocabulaire
  CTC contient `'` et `’`.
- **Nombres en chiffres** (`1859`, `17`) : jamais surlignés. Le vocabulaire
  CTC ne contient aucun chiffre, et `textToTokenIds` les ignore. **La limite
  est la même en français** (`1815` dans le texte de référence `upmc`) : elle
  existe déjà dans l'app et n'est pas propre à l'anglais. Le mot est sauté
  sans être inventé, ce qui est conforme à §8.9.
- Mots composés à trait d'union (`Montreuil-sur-Mer`, `dit-elle`) : surlignés
  en un seul bloc, comme aujourd'hui en français.

Conséquence pour le plan : le **palier 4 se réduit** à un test de non-régression
anglais. `wordTimestamps` n'a pas besoin de devenir une capacité par langue.

## 4. Conclusion

Voix retenue : **`vits-piper-en_US-kristin-medium` fp32** (67 Mo, domaine
public, entraînée from scratch). `ljspeech` medium fp32 reste une seconde voix
possible, au même coût. Décision : ADR-030.
