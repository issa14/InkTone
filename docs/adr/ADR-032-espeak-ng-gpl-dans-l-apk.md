# ADR-032 : espeak-ng (GPL-3.0) dans l'APK distribué

**Status :** Accepted
**Date :** 2026-12-07

## Context

Issa envisage de publier InkTone sur le Play Store. En vérifiant qu'aucune
licence non commerciale ne restait dans l'app (ADR-031), un composant non
déclaré est apparu.

- `app/libs/sherpa-onnx-1.13.4.aar` compile espeak-ng dans
  `libsherpa-onnx-jni.so`, via piper-phonemize. Le binaire contient les
  messages d'espeak-ng, vérifié le 2026-12-07.
- Chaque archive de voix (siwis, kristin) livre `espeak-ng-data/`, les
  dictionnaires de phonétisation.
- espeak-ng est sous **GPL-3.0-or-later**.

La GPL ne restreint pas l'usage commercial : vendre ou publier sur le Play
Store est permis. C'est un copyleft. Qui distribue l'APK doit en donner les
sources correspondantes, sous la GPL. Le code d'InkTone est sous MIT
(ADR-026), une licence compatible avec la GPL : la combinaison est
distribuable, à condition d'en respecter les obligations.

Jusqu'ici, espeak-ng ne figurait ni dans `THIRD_PARTY_NOTICES.md`, ni dans
« À propos ». Depuis le Lot Voix siwis, il figure dans les deux.

## Options

1. **Accepter la GPL pour l'APK distribué et en tenir les obligations :**
   - texte de la GPL-3.0 accessible depuis « À propos » ;
   - lien vers les sources correspondantes : ce dépôt à l'étiquette de la
     version publiée, plus la version 1.13.4 de sherpa-onnx et la révision
     d'espeak-ng qu'elle embarque ;
   - instructions de build qui disent d'où vient l'`.aar`, puisqu'il n'est
     pas versionné.

   Le code reste sous MIT. Seul l'APK assemblé suit la GPL.
2. **Retirer espeak-ng.** Les voix Piper sont entraînées sur des phonèmes
   espeak : sans lui, plus de siwis ni de kristin. Il faudrait des voix à
   lexique, ou un autre moteur. Aucune n'a été évaluée.
3. **Ne rien faire.** C'est l'écart actuel : une distribution sans les
   obligations de la GPL.

## Recommandation

**Option 1.** Elle ne coûte que de la documentation et un lien dans l'app,
et garde les voix retenues par les ADR-030 et ADR-031. Elle est à faire
avant la première publication sur le Play Store.

## Decision

Acceptée par Issa le 2026-12-11 : **option 1**, distribuer l'APK avec
espeak-ng et respecter la GPL-3.0-or-later.

- Le texte complet de la GPL est embarqué dans l'application et consultable
  hors ligne depuis À propos → Licences.
- Les sources correspondantes, leurs révisions exactes et les instructions
  de reconstruction de l'AAR sont publiées dans
  [`docs/legal/ESPEAK_NG_GPL_SOURCE.md`](../legal/ESPEAK_NG_GPL_SOURCE.md).
- À propos donne accès au texte et à ce document depuis la version distribuée.
- Le code InkTone reste sous MIT ; l'APK distribué est soumis aux obligations
  applicables à la combinaison avec le composant GPL.
