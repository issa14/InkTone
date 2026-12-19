# Formulaire « Sécurité des données » (Play Console) — vérifié contre le code

**Vérifié le 11 décembre 2026** — contre le code réel, pas rempli de mémoire.
Toute case cochée ci-dessous doit rester traçable à un fichier précis
(`CLAUDE.md` §« le code fait foi »).

> Les transmissions vers Google Drive, WebDAV et les catalogues choisis par
> l'utilisateur sont des transferts vers ces services, même si leur activation
> est volontaire et que l'espace de synchronisation appartient à l'utilisateur.

**Ce formulaire décrit la variante `play`**, la seule publiée sur le Play Store
(ADR-035) : elle ne compile pas `infrastructure/tts-edge`, donc aucune voix
Edge et aucun transfert vers Microsoft. La variante `complete`, distribuée hors
Play Store, ajoute la voix cloud Edge-TTS : voir la section « Variante
`complete` » en fin de document.

Le texte destiné à l'utilisateur final est [`PRIVACY.md`](../../PRIVACY.md)
(racine du dépôt, lié depuis l'écran À propos —
`core/ui/.../AboutScreen.kt:244`). Les deux doivent dire la même chose.

## Principe

La synchronisation, les catalogues et Crashlytics sont désactivés
par défaut ou nécessitent une configuration explicite. Le téléchargement d'une
voix est déclenché par l'utilisateur.

## Types de données

| Donnée | Collectée ? | Partagée avec un tiers ? | Justification (code) |
|---|---|---|---|
| Fichiers complets des livres (EPUB/PDF/TXT) | Non | Non | L'accès est local via SAF et la charge utile de synchronisation n'inclut pas les fichiers (`BackupManager.buildPayload`). |
| Positions, signets, annotations, extraits et notes | **Oui si la synchronisation est activée** | **Oui — Google Drive ou le serveur WebDAV choisi** | `BackupPayload` inclut les positions et leurs Locators, notes, annotations et extraits. Un Locator peut contenir jusqu'à 32 caractères avant et après la position ; les extraits de signet/annotation sont plafonnés à 280 caractères. Les notes libres et contenus saisis sont transmis tels quels (`BackupModels.kt`, `LocatorText.kt`). |
| Progression et statistiques de lecture | **Oui si la synchronisation est activée** | **Oui — Google Drive ou le serveur WebDAV choisi** | `readingStates` et `readingSessions` (`BackupManager.buildPayload`). Hors synchronisation, ces données restent locales. |
| Identifiants de publications et suppressions | **Oui si la synchronisation est activée** | **Oui — Google Drive ou le serveur WebDAV choisi** | Identifiants locaux, empreintes SHA-256 des fichiers et marqueurs de suppression (`publications`, `deletions` dans `BackupPayload`). Aucun fichier complet n'est transmis. |
| Réglages (thèmes personnalisés, règles de prononciation) | **Oui si la synchronisation est activée** | **Oui — Google Drive ou le serveur WebDAV choisi** | `customThemes`, `pronunciationRules` (`BackupManager.buildPayload`). Les textes des règles sont inclus. |
| Texte du livre en cours de narration | Non | Non | Les moteurs de la variante `play`, Sherpa-ONNX et voix système, sont locaux. |
| Jetons OAuth et identifiants WebDAV/OPDS | Transmis pour authentifier les requêtes | **Oui — au service auquel ils donnent accès** | Chiffrés au repos sur l'appareil. WebDAV utilise HTTPS uniquement ; un catalogue OPDS personnalisé peut être en HTTP et l'UI affiche un avertissement non désactivable. |
| Rapports de plantage | Optionnel, **opt-in** | Oui — Google (Firebase Crashlytics), si activé | `UserPreferences.crashReportingEnabled = false` par défaut. Sans activation, l'implémentation est un no-op (`CrashReporterModule`). |
| Identifiants personnels (nom, e-mail de compte InkTone) | Non | Non | Aucun système de compte propre au projet. |
| Position, identifiant publicitaire, contacts, photos | Non | Non | Aucune permission ni SDK correspondant (`AndroidManifest.xml`, `libs.versions.toml`). |

## Accès réseau réels

Recensés dans le code, pas de mémoire :

1. **Téléchargement des modèles de voix et d'alignement** —
   `VoiceModelDownloader` (`infrastructure/tts`) télécharge Siwis depuis une
   release `github.com/issa14/InkTone`, Kristin et le modèle NeMo depuis
   `github.com/k2-fsa/sherpa-onnx`. Intégrité vérifiée par SHA-256 ; aucune
   donnée utilisateur n'accompagne ces requêtes.
2. **Synchronisation Google Drive** (opt-in) — `accounts.google.com`,
   `oauth2.googleapis.com`, `www.googleapis.com`
   (`AppAuthGoogleAuthRepository`, `GoogleDriveSyncProvider`), portée
   `drive.appdata` uniquement.
3. **Synchronisation WebDAV** (opt-in) — le seul hôte HTTPS saisi par
   l'utilisateur (`infrastructure/sync/webdav`). Les URL HTTP sont refusées
   et les redirections HTTPS vers HTTP ne sont pas suivies.
4. **Catalogues OPDS** (aucun par défaut) — les seules adresses ajoutées
   par l'utilisateur (`feature/opds`, `OpdsDownloadWorker`).
5. **Rapports de plantage** (opt-in) — Firebase Crashlytics.

## Chiffrement

- **En transit** : les points fixes sont configurés en HTTPS/WSS. WebDAV
  refuse HTTP et les redirections HTTPS vers HTTP. Exception : l'utilisateur
  peut saisir un catalogue OPDS `http://` ; l'app affiche alors un
  avertissement explicite, mais ce trafic n'est pas chiffré. La configuration
  réseau Android autorise le HTTP pour conserver cette compatibilité OPDS.
- **Au repos, sur l'appareil** : jetons et identifiants chiffrés
  (`EncryptedSharedPreferences`). La base de données de lecture, elle,
  n'est pas chiffrée — c'est le stockage privé de l'application.
- **Sauvegarde exportée** : chiffrée de bout en bout par mot de passe
  choisi par l'utilisateur (AES/GCM, clé dérivée PBKDF2 —
  `BackupCrypto`), le mot de passe n'étant stocké nulle part.
- **Instantané de synchronisation** : téléversé en **JSON non chiffré de bout
  en bout** (`SyncNowManager.kt`) sur Google Drive ou le serveur WebDAV choisi.
  TLS protège le transport, mais le fournisseur peut lire le contenu.

## Suppression des données

Aucun compte à supprimer côté InkTone. La déconnexion efface les jetons ou
identifiants stockés localement, mais ne supprime pas les instantanés distants
et ne révoque pas l'autorisation OAuth côté Google. L'utilisateur doit gérer
ces copies sur le service choisi et révoquer l'accès Google depuis les
paramètres de son compte s'il le souhaite. La désinstallation efface les
données locales, pas les données distantes.

## Permission `INTERNET`

Déclarée (Tâche 9.2.2) et nécessaire aux accès réseau listés ci-dessus.
Aucune permission de stockage large : `MANAGE_EXTERNAL_STORAGE` est
interdite et vérifiée en CI (K5, `scripts/check-no-manage-external-storage.sh`).

## Variante `complete` (hors Play Store)

Elle ajoute la voix cloud Edge-TTS (opt-in, ADR-024) :

- **Texte du livre en cours de narration** : collecté et partagé avec Microsoft
  quand Edge est sélectionné. `EdgeTtsClient` ouvre
  `wss://speech.platform.bing.com/...` et envoie le texte à synthétiser.
- **État du service** : l'app consulte aussi un Gist public hébergé sur
  `gist.githubusercontent.com`, au plus une fois par jour. Cette requête ne
  transmet pas le texte du livre.
