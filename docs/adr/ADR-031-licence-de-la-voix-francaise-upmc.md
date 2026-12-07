# ADR-031 : Licence de la voix française hors ligne `upmc`

**Status :** Proposed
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

## Recommandation

**Option 1**, conditionnée aux vérifications ci-dessus. Si sherpa-onnx ne
charge pas le modèle réentraîné, la question revient ici avec ce constat,
sans repli silencieux sur l'option 3.

## Decision

À prendre par Issa.

## Consequences

- Option 1 : une tâche technique, conversion et hébergement, et un
  retéléchargement pour les installations existantes. Le Lot 20 devient
  conforme aux ADR-022 et ADR-026.
- Option 3 : l'ADR-022 et l'ADR-026 doivent être amendés, avec la
  justification de l'écart.
