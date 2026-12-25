# ADR-037 : Mise à jour depuis les réglages, hors Play Store

**Status :** Accepted
**Date :** 2026-12-25

## Context

Hors du Play Store, InkTone se distribue en APK sur les releases GitHub. Se
mettre à jour demande de surveiller le dépôt, de télécharger le fichier et de
l'ouvrir soi-même.

## Decision

La variante `complete` propose dans les réglages de rechercher, télécharger et
installer la dernière version publiée.

- Le contrat est `domain/service/AppUpdater` ; l'implémentation vit dans
  `infrastructure/app-update`, que seule `complete` inclut, avec la permission
  `REQUEST_INSTALL_PACKAGES`. Sans le module, la section n'apparaît pas
  (multibinding vide, comme pour Edge, ADR-035).
- La recherche est uniquement manuelle (ADR-003, ADR-010).
- Une version est retenue si elle porte une étiquette `vX.Y.Z` plus haute que
  celle installée, n'est ni brouillon ni préversion, et joint un APK
  `-arm64-v8a.apk`.
- Avant d'ouvrir l'installateur, l'app vérifie la taille, l'empreinte SHA-256
  quand GitHub l'annonce, le nom du paquet et un `versionCode` supérieur. La
  signature est contrôlée par Android, qui refuse une autre clé.

## Consequences

- Chaque release doit garder l'étiquette `vX.Y.Z`, le suffixe de l'APK et la
  même clé de signature.
- La fonction sert à partir de la version qui suit celle qui l'apporte.
- La variante `play` n'a ni le code ni la permission : Google Play interdit à
  une app de se mettre à jour hors du Store.

## Alternatives considered

- **Lien vers la page de la release.** Rejeté : le téléchargement et
  l'ouverture restent à la charge du lecteur.
- **Recherche automatique au démarrage.** Rejetée : un appel réseau que
  personne n'a demandé.
- **API `PackageInstaller`.** Rejetée : des sessions et un récepteur pour le
  même dialogue de confirmation que l'installateur du système.
