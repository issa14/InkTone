# Spike — Voix française hors ligne (2026-12-07)

Pourquoi ce spike : la voix française `upmc` est restreinte à un usage non
commercial (ADR-031). Sa version réentraînée règle la licence, mais Issa n'y
entend presque aucune différence. Kristin, la voix anglaise (ADR-030), est
nettement meilleure. Le but est donc de trouver une voix française meilleure,
à licence propre.

## 1. Licences, vérifiées sur les fiches `rhasspy/piper-voices`

| Voix | Données | Base d'affinage | Verdict |
|---|---|---|---|
| `siwis` medium | SIWIS, CC BY 4.0 | `hifi_tts_92` (CC BY 4.0) | candidate |
| `mls` medium | MLS, CC BY 4.0, 125 locuteurs | aucune, entraînée de zéro | candidate |
| `tom` medium | AGPLv3 | — | à instruire : copyleft fort, app sous MIT |
| `gilles` low, `mls_1840` low, `siwis` low | CC0 ou CC BY 4.0 | `ryan` (non commercial) | écartées ; en 16 kHz |
| `upmc` medium, archive sherpa actuelle | UPMC, CC BY-SA 4.0 | `lessac` (non commercial) | ADR-031 |

`siwis` medium porte « Requires Piper 1.5 », comme `upmc` réentraînée. Elle
passe dans sherpa-onnx 1.13.4 avec la même conversion :

- on ajoute les métadonnées sherpa ;
- on retire de `tokens.txt` les cinq groupes de voyelles venus de la base
  anglaise (`aɪ`, `aʊ`, `eɪ`, `oʊ`, `ɔɪ`), que sherpa refuse.

## 2. Tri sur ordinateur

Quatre phrases françaises, 4 threads. L'intelligibilité est la similarité
entre le texte et sa transcription libre par le modèle CTC de l'app.

| Voix | RTF | Intelligibilité |
|---|---|---|
| upmc Jessica (actuelle) | 0,080 | 0,855 |
| upmc Pierre (actuelle) | 0,083 | 0,862 |
| **siwis** | **0,076** | **0,878** |
| tom | 0,142 (44,1 kHz) | 0,880 |
| mls (5 meilleurs locuteurs) | 0,081 à 0,095 | 0,71 à 0,82 |

Le tri des 125 locuteurs `mls` n'est pas stable : la synthèse VITS est
aléatoire, et deux passes ont donné des classements différents.

## 3. Écoute

D'après Issa, `siwis` est « la meilleure d'entre toutes et la plus supportable
pour une longue lecture ». Elle a été comparée aux deux voix `upmc`, à `tom` et
aux locuteurs `mls`.

## 4. Sur le V2206

`EnglishVoiceSpikeTest`, une voix par processus, deux tours :

| Voix | Premier son | RTF synthèse | RTF alignement | Mots alignés |
|---|---|---|---|---|
| upmc | 5,8 s | 0,352 à 0,357 | 0,48 à 0,49 | 70/74 |
| siwis | 5,9 s | 0,326 à 0,344 | 0,49 à 0,51 | 70/74 |

`siwis` coûte autant qu'`upmc`. Les 4 mots manqués sont les nombres en
chiffres, pour les deux voix (limite déjà connue).

## 5. Conséquences pour l'app

- `siwis` n'a qu'un locuteur, féminin. La voix d'homme (Pierre) disparaît.
- La voix convertie doit être hébergée par nous, par exemple dans une release
  du dépôt InkTone, avec son empreinte. Aucune archive sherpa ne correspond à
  cette version.
- Changer de modèle change l'empreinte : les installations existantes
  retéléchargent la voix française.
