# ADR-035 : Variante `play` sans Edge TTS

**Status :** Accepted
**Date :** 2026-12-19

## Context

Edge TTS (ADR-024) passe par une API Microsoft non officielle : un jeton de
client extrait du navigateur Edge, sans contrat ni conditions qui en couvrent
l'usage par une app tierce. C'est le seul point qui bloque la publication sur
le Play Store. Les voix Edge restent utiles à Issa et à qui installe l'APK
hors du Play Store.

## Decision

L'app a deux variantes de distribution (dimension `distribution`, déclarée
dans `InkToneApplicationConventionPlugin`) :

- **`complete`** (par défaut) : tout, Edge compris ;
- **`play`** : la variante publiée sur le Play Store, qui ne compile pas Edge.

Edge vit dans son module, `infrastructure/tts-edge`, que seule `complete`
inclut (`completeImplementation`). `infrastructure/tts` ne le connaît pas :
il reçoit le moteur et l'état du service par des multibindings Hilt vides sans
lui (`TtsModule.provideEdgeEngine`, `provideEdgeServiceStatusSource`). Sans
module, l'état dit Edge indisponible.

- **Choix du moteur** : les réglages ne proposent que les moteurs dont le
  catalogue de capacités répond (`InstalledTtsCapabilityCatalog`), donc ni
  Piper ni, dans `play`, Edge.
- **Profil Edge hérité** (sauvegarde restaurée, synchronisation) : il se lit
  hors ligne, et le lecteur l'annonce comme lorsqu'Edge est coupée à distance.
- **Mesures et profil de référence** : produits sur `complete` seule
  (`missingDimensionStrategy` du module `benchmark`). Le profil vit dans
  `src/main` (`mergeIntoMain`), qui vaut pour les deux variantes. `play` ne
  garde que `debug` et `release`.

La preuve qu'Edge est absente se lit dans l'APK : ni classe du paquet
`infrastructure.tts.edge`, ni `speech.platform.bing.com`, ni le jeton.

## Consequences

- Les noms de tâches prennent la variante : `installCompleteBenchmark`,
  `bundlePlayRelease`, `assembleCompleteDebug`.
- `docs/legal/DATA_SAFETY.md` décrit la variante `play`, sans transfert vers
  Microsoft. `PRIVACY.md` vaut pour les deux et dit qu'Edge n'existe que hors
  du Play Store.
- Les deux variantes partagent l'identifiant d'application : une seule à la
  fois sur un appareil, et passer de l'une à l'autre se fait par mise à jour,
  données gardées, si la signature est la même.

## Alternatives considered

- **Branche dédiée au Play Store.** Rejeté : deux historiques à tenir à jour,
  chaque correctif à reporter à la main.
- **Edge dans la même APK, désactivée à distance pour le Play Store.** Rejeté :
  le code et le jeton resteraient dans l'APK publiée, ce que l'examen du Play
  Store peut relever.
- **Retirer Edge de l'app.** Rejeté : elle sert, hors Play Store, à qui veut
  les voix belges, suisses et multilingues.
