# ADR-031 : Licence de la voix française hors ligne `upmc`

**Status :** Accepted
**Date :** 2026-12-07

## Context

L'ADR-022 a écarté `vits-piper-fr_FR-upmc-medium` pour sa licence. La voix
était affinée depuis `lessac`, dont les données (Blizzard Challenge 2013,
CSTR) sont réservées à un usage non commercial. L'ADR-026 a confirmé ce
rejet après le passage sous MIT, qui autorise la vente de copies.

Le Lot 20 a pourtant remplacé Kokoro par cette voix, pour sa vitesse
(RTF ≈ 0,8 contre ≈ 4,7 sur le V2206), sans ADR. Aujourd'hui, l'app la
télécharge depuis la release `tts-models` de sherpa-onnx
(`SherpaVoice.FRENCH_UPMC`, archive du 2025-12-05). C'est un écart entre le
code et deux ADR acceptés. Il a été relevé par le spike du Lot Lecture
anglaise (`docs/execution/SPIKE_VOIX_ANGLAISE.md`, §1).

Fait nouveau, vérifié le 2026-12-07 sur la fiche de la voix
(`rhasspy/piper-voices`, `fr/fr_FR/upmc/medium/MODEL_CARD`) :

- depuis le commit du 2026-11-30, « Retrain fr_FR upmc (medium) from the
  hifi_tts_92 base », la voix est affinée depuis `hifi_tts_92`
  (Hi-Fi TTS, lecteur 92, CC BY 4.0), et non plus depuis `lessac` ;
- les données propres restent celles d'UPMC (CC BY-SA 4.0) ;
- la fiche demande « Piper 1.5 or higher ».

L'archive sherpa que télécharge l'app est antérieure à ce réentraînement :
elle porte encore la restriction non commerciale.

## Options

1. **Convertir la voix réentraînée et l'héberger nous-mêmes.** On prend le
   `.onnx` réentraîné, on lui ajoute les métadonnées sherpa
   (`add_meta_data.py`), puis on le publie dans une release du dépôt InkTone,
   avec son empreinte. Il remplace l'archive actuelle dans `SherpaVoice`.
   - Licence conforme : CC BY 4.0 et CC BY-SA 4.0, attribution dans « À propos ».
   - À vérifier d'abord : que sherpa-onnx 1.13.4 charge ce modèle (la mention
     « Piper 1.5 » peut cacher un format qu'il ne lit pas). Puis vitesse et
     alignement sur le V2206 (même protocole que le spike), et écoute.
   - Changer le modèle change l'empreinte : une installation existante doit
     retélécharger la voix (78 Mo environ).
2. **Revenir à Kokoro.** Licence Apache-2.0, mais trop lent sur la cible
   matérielle (RTF ≈ 4,7). Rejetée par le Lot 20 pour cette raison.
3. **Garder l'archive actuelle et accepter l'écart.** InkTone est gratuite,
   mais l'ADR-022 a établi qu'un don volontaire suffit à rendre l'usage
   commercial, et MIT autorise la vente. Cette option contredit deux ADR
   acceptés.

## Vérifications préliminaires (2026-12-07, ordinateur)

Elles portent sur la condition de l'option 1.

- **Chargement** : sherpa-onnx 1.13.4 charge le `.onnx` réentraîné, une fois
  ajoutées les métadonnées de l'archive actuelle (`model_type=vits`,
  `comment=piper`, `voice=fr`, `has_espeak=1`, `n_speakers=2`,
  `sample_rate=22050`). Les entrées du réseau sont les mêmes.
- **Vocabulaire** : Piper 1.5 ajoute cinq groupes de voyelles de la base
  anglaise (`aɪ`, `aʊ`, `eɪ`, `oʊ`, `ɔɪ`). sherpa-onnx 1.13.4 refuse un jeton
  de plusieurs caractères : il faut les retirer de `tokens.txt`. sherpa émet
  alors les deux voyelles séparément ; ces groupes sont rares en français.
- **Intelligibilité** : les deux phrases étalon, avec Jessica et Pierre, ont
  été transcrites librement par le modèle CTC de l'app. La nouvelle voix est
  aussi bien comprise que l'ancienne, à un accroc près de chaque côté.
- **Vitesse** : la synthèse est environ 15 % plus lente sur l'ordinateur
  (RTF 0,13 à 0,16 contre 0,115 à 0,13).

- **Écoute** (Issa, 2026-12-07, quatre paires d'extraits) : on remarque à
  peine une différence avec l'ancienne voix. Le changement règle la licence,
  pas la qualité.

Reste à faire : la mesure sur le V2206.

## Option 4 : remplacer `upmc` par `siwis` (spike du 2026-12-07)

L'écoute montre que l'option 1 règle la licence, mais pas la qualité. Un spike
des voix Piper françaises a donc suivi (`docs/execution/SPIKE_VOIX_FRANCAISE.md`).

- **Licence** : `siwis` medium (données SIWIS, CC BY 4.0, affinée depuis
  `hifi_tts_92`, CC BY 4.0).
- **Écoute** : Issa la juge « la meilleure d'entre toutes et la plus
  supportable pour une longue lecture ».
- **Sur le V2206** : elle coûte autant qu'`upmc` (premier son 5,9 s, RTF de
  synthèse 0,33 à 0,34, 70/74 mots alignés).
- **Conversion** : la même que pour l'option 1.
- **Coût** : un seul locuteur, féminin ; la voix d'homme disparaît.

## Recommandation

**Option 4.** Elle règle la licence et améliore la qualité au même coût, ce
que l'option 1 ne fait pas. Elle demande le même travail technique :
conversion, hébergement par nous, retéléchargement pour les installations
existantes.

## Decision

Acceptée par Issa le 2026-12-07 : **option 4**.

- La voix française hors ligne devient `siwis` medium. Elle remplace `upmc`
  dans `SherpaVoice`.
- Elle est convertie pour sherpa-onnx comme décrit plus haut : métadonnées
  ajoutées, cinq groupes de voyelles retirés de `tokens.txt`.
- Elle est **hébergée dans une release GitHub du dépôt InkTone**, avec son
  empreinte SHA-256. Ni la release `tts-models` de sherpa-onnx, ni Hugging
  Face ne sont des sources de téléchargement de l'app.

## Consequences

- Le Lot 20 devient conforme aux ADR-022 et ADR-026 : aucune voix de l'app
  n'a plus de données ou de base d'affinage à usage non commercial.
- La voix d'homme (Pierre) disparaît : `siwis` n'a qu'un locuteur.
- L'empreinte change : les installations existantes retéléchargent la voix
  française, puis l'ancienne archive est supprimée du disque.
- Attribution dans « À propos » : données SIWIS (CC BY 4.0) et base
  `hifi_tts_92` (CC BY 4.0).
- La conversion doit être reproductible : le script vit dans le dépôt, et
  l'archive publiée est reconstruite à partir de la fiche `rhasspy/piper-voices`
  citée.
- L'intégration dans l'app fait l'objet d'un lot dédié, proposé avant
  implantation.
