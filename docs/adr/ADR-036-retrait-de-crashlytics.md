# ADR-036 : Retrait de Crashlytics

**Status :** Accepted
**Date :** 2026-12-19
**Remplace :** ADR-014

## Context

ADR-014 embarquait Firebase Crashlytics, coupé par défaut et activable dans les
réglages. Cet interrupteur était le recueil du consentement : Crashlytics
enregistre un identifiant d'installation et envoie des données à Google, ce
qu'une simple mention dans la politique de confidentialité ne couvre pas.

La publication sur le Play Store (ADR-035) change la donne. Android vitals, dans
la Play Console, remonte déjà les plantages et les blocages des utilisateurs
Play, traces comprises, sans SDK dans l'app ni réglage à exposer. La variante
`complete` ne tourne que chez le développeur, où logcat suffit.

## Decision

InkTone n'embarque plus aucun SDK de rapport de plantage :

- le module `infrastructure/crashreporting`, le contrat `CrashReporter`, les
  plugins Gradle `google-services` et Crashlytics, et la méta-donnée du
  manifeste disparaissent ;
- la ligne « Rapports de plantage », et avec elle la section Confidentialité
  des réglages qu'elle occupait seule, disparaissent ;
- la colonne `crashReportingEnabled` de `user_preferences` reste en base sans
  être lue : SQLite ne supprime une colonne qu'à partir d'Android 14, et
  reconstruire la table pour elle ne vaut pas le risque.

K10 devient : aucun SDK de rapport de plantage, aucun secret committé.

## Consequences

- Le formulaire « Sécurité des données » ne déclare plus de diagnostics :
  hors synchronisation, l'app ne collecte rien.
- Les plantages hors Play Store (APK `complete` installé ailleurs) ne remontent
  plus. Ils ne remontaient de toute façon que pour qui avait activé le réglage.
- Android vitals ne donne que les traces : pas de journaux personnalisés ni de
  clés. Les traces d'une version minifiée se lisent avec le fichier de
  correspondance R8, à téléverser avec chaque version.
- `google-services.json` ne sert plus. Il reste ignoré par git.

## Alternatives considered

- **Garder l'interrupteur (ADR-014).** Rejeté : un réglage et un SDK tiers pour
  un service qu'Android vitals rend déjà, avec une déclaration de collecte de
  plus au Play Store.
- **Crashlytics sans interrupteur, déclaré dans la politique de
  confidentialité.** Rejeté : sans accord recueilli, l'identifiant posé sur
  l'appareil n'est pas couvert (directive ePrivacy), et le Play Store
  exigerait de déclarer la collecte obligatoire.
- **Crashlytics dans `complete` seulement.** Rejeté : `complete` n'a qu'un
  utilisateur, qui lit logcat.
