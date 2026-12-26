# Politique de confidentialité — InkTone

**Dernière mise à jour : 26 décembre 2026**

InkTone est un lecteur d'ebooks avec synthèse vocale, conçu pour fonctionner
sans connexion. Ce document décrit précisément ce que l'application collecte,
ce qu'elle envoie, et à qui.

En résumé : **pas de compte InkTone, pas de publicité ni de mesure
d'audience.** Vos livres et vos données restent sur l'appareil, sauf lorsque
vous utilisez explicitement une fonction en ligne (synchronisation, catalogue,
téléchargement de voix ou service vocal distant).

---

## 1. Ce qu'InkTone ne fait pas

- **Aucun compte à créer.** L'application s'utilise sans inscription.
- **Aucune télémétrie, aucune analytique.** Le code ne contient aucun SDK de
  mesure d'audience, aucun traceur publicitaire, aucun identifiant
  publicitaire.
- **Aucune publicité**, aucun contenu sponsorisé.
- **Aucune revente de données** ni partage à des fins publicitaires.
- **Aucun accès global à votre stockage.** L'application n'a ni la permission
  `MANAGE_EXTERNAL_STORAGE`, ni `READ_EXTERNAL_STORAGE`. Elle n'accède qu'aux
  fichiers que vous désignez vous-même, via le sélecteur du système
  (Storage Access Framework).

## 2. Données traitées sur votre appareil

Tout ce qui suit est stocké **localement**, dans l'espace privé de
l'application, et n'est jamais transmis sans action de votre part :

| Donnée | Ce qu'elle contient |
|---|---|
| Bibliothèque | titres, auteurs, séries, étiquettes, couvertures des livres importés |
| Position de lecture | chapitre et emplacement exact dans le texte, par ouvrage |
| Signets, annotations, surlignages | vos marques et leurs notes |
| Notes libres | les notes que vous rédigez, et les citations qu'elles reprennent |
| Statistiques de lecture | durées de lecture et d'écoute, séries de jours, horaires d'activité |
| Réglages | thème, taille du texte, voix, vitesse, règles de prononciation |

La désinstallation efface les données locales de l'application. Elle ne
supprime pas les instantanés déjà envoyés à Google Drive ou à un serveur
WebDAV, et ne révoque pas l'autorisation Google côté serveur.

Les fichiers complets de vos livres restent là où vous les avez rangés :
InkTone les lit, ne les déplace pas et ne les téléverse jamais. Toutefois,
la synchronisation peut transmettre les courts extraits et contextes décrits
ci-dessous ; Edge-TTS, hors Play Store, transmet le texte lu si vous choisissez cette voix.

## 3. Connexions réseau

InkTone fonctionne intégralement hors ligne. Chaque connexion listée ci-dessous
est désactivée par défaut, configurée par vous ou déclenchée par une action
explicite.

### 3.1 Téléchargement des voix

Les modèles de synthèse vocale ne sont pas embarqués dans l'application. Quand
vous en demandez un, il est téléchargé depuis une publication GitHub :

- Siwis (français) : publication du projet InkTone, sur
  `github.com/issa14/InkTone`.
- Kristin (anglais) et le modèle d'alignement NeMo : publications du projet
  `github.com/k2-fsa/sherpa-onnx`.

Aucune donnée personnelle n'accompagne cette requête. Elle relève de la
politique de confidentialité de GitHub.

### 3.2 Synchronisation (désactivée par défaut)

Si — et seulement si — vous configurez la synchronisation :

- **Google Drive** : l'application demande la portée `drive.appdata`, qui donne
  accès **au seul dossier privé d'InkTone**, invisible depuis votre Drive et
  inaccessible aux autres applications. InkTone ne peut ni lire ni modifier vos
  autres fichiers Drive. Points contactés : `accounts.google.com`,
  `oauth2.googleapis.com`, `www.googleapis.com`.
- **WebDAV** : le serveur HTTPS que vous indiquez, et lui seul. Les URL
  `http://` sont refusées, y compris si une redirection HTTPS pointe vers HTTP.

La synchronisation transmet les positions et statistiques de lecture, les
signets, annotations, notes libres, thèmes personnalisés, règles de
prononciation et le carnet de vocabulaire (mots cherchés, définitions, phrases
d'où ils viennent, titres des livres et révisions). Elle transmet aussi des identifiants de publications, leurs
empreintes de fichiers, les marqueurs de suppression et des données de
réconciliation.

Les positions peuvent inclure le chemin de ressource et jusqu'à 32 caractères
de contexte avant et après chaque emplacement. Les extraits d'annotations et
de signets sont limités à 280 caractères ; le texte de vos notes et règles de
prononciation est transmis tel quel. **Les fichiers complets des livres ne
sont jamais envoyés.**

L'instantané est envoyé en JSON sans chiffrement de bout en bout : HTTPS
chiffre le transport vers Google ou le serveur WebDAV, mais le fournisseur
choisi peut lire les données qu'il héberge.

Les jetons d'authentification et les identifiants WebDAV sont chiffrés au repos
par le trousseau Android (`EncryptedSharedPreferences`, AES-256-GCM). La
déconnexion efface ces secrets locaux, mais ne supprime pas l'instantané
distant. Elle ne révoque pas non plus l'autorisation OAuth chez Google :
révoquez-la dans les réglages de votre compte Google si vous le souhaitez.
Les fichiers WebDAV restants doivent être supprimés sur le serveur.

### 3.3 Catalogues OPDS (aucun par défaut)

Si vous ajoutez un catalogue, InkTone contacte **l'adresse que vous avez
saisie**, avec les identifiants que vous lui confiez (chiffrés au repos). Ces
serveurs sont tiers : leurs pratiques de confidentialité leur appartiennent et
InkTone n'en répond pas. Une adresse `http://` est acceptée avec un
avertissement non désactivable, mais le trafic vers ce catalogue n'est pas
chiffré : n'utilisez ce mode que pour un serveur de confiance sur votre réseau
local. Préférez HTTPS, surtout si vous fournissez des identifiants.

### 3.4 Voix cloud Edge-TTS (désactivée par défaut, hors Play Store)

La version publiée sur le Play Store ne contient pas ce moteur. Seule la
version distribuée en dehors du Play Store le propose.

Ce moteur optionnel s'appuie sur un service Microsoft
(`speech.platform.bing.com`). **Si vous l'activez, le texte à lire est envoyé à
Microsoft pour être synthétisé** — c'est la contrepartie inévitable d'une voix
distante. Les moteurs locaux (Sherpa-ONNX, voix système Android) n'envoient
rien.

Quand Edge est sélectionné, InkTone peut aussi consulter un petit fichier
d'état public hébergé sur GitHub Gist, au plus une fois par jour. Cette
vérification ne transmet ni texte de livre ni identifiant de compte. Le service
de synthèse s'appuie sur une API Microsoft non officielle et peut cesser de
fonctionner sans préavis. Il relève des conditions d'utilisation de Microsoft,
qu'InkTone ne couvre pas.

### 3.5 Mises à jour de l'application (hors Play Store)

La version distribuée en dehors du Play Store peut se mettre à jour depuis les
réglages. Quand vous touchez « Rechercher une mise à jour », et seulement alors,
InkTone lit la liste des publications du projet sur `api.github.com` ; si vous
demandez l'installation, il télécharge l'APK depuis GitHub. Aucune donnée
personnelle n'accompagne ces requêtes. La version du Play Store ne contient pas
cette fonction.

### 3.6 Dictionnaires à télécharger

Quand vous ouvrez la liste des dictionnaires à télécharger, InkTone lit celle des
traductions sur `freedict.org`. Il télécharge ceux que vous choisissez depuis
`github.com` pour les définitions, depuis `download.freedict.org` pour les
traductions. Aucune donnée personnelle n'accompagne ces requêtes. Les mots que
vous cherchez ensuite ne quittent pas le téléphone.

### 3.7 Rapports de plantage

InkTone n'envoie aucun rapport de plantage et n'embarque aucun outil d'analyse.
Si vous avez installé l'application depuis le Play Store et autorisé Android à
partager ses diagnostics, Google Play peut transmettre au développeur des
rapports de plantage anonymisés ; ce partage relève de vos réglages Android et
de la politique de Google, pas d'InkTone.

## 4. Sauvegarde locale

L'export de sauvegarde produit un fichier **chiffré de bout en bout** :
AES/GCM, clé dérivée par PBKDF2 d'un mot de passe que vous choisissez. Ce mot
de passe n'est stocké nulle part, ni sur l'appareil ni ailleurs.

**Le perdre rend la sauvegarde définitivement illisible**, y compris pour vous.
C'est le prix d'un chiffrement dont personne d'autre ne détient la clé.

Le fichier est écrit à l'emplacement que vous désignez ; InkTone ne l'envoie
nulle part.

## 5. Permissions demandées

| Permission | Pourquoi |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | télécharger une voix ou un dictionnaire, synchroniser, consulter un catalogue OPDS ou, hors Play Store, utiliser Edge-TTS |
| `REQUEST_INSTALL_PACKAGES` (hors Play Store) | installer une mise à jour que vous avez demandée |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | poursuivre la narration écran éteint |
| `FOREGROUND_SERVICE_DATA_SYNC` | poursuivre le téléchargement et l'installation d'une voix hors de l'application |
| `POST_NOTIFICATIONS` | afficher les contrôles de lecture et la progression d'un import |
| `WAKE_LOCK` | empêcher la mise en veille pendant la narration |
| `VIBRATE` | confirmer d'une courte vibration la secousse qui prolonge le minuteur de sommeil |
| `RECEIVE_BOOT_COMPLETED` | replanifier les tâches différées après un redémarrage |

InkTone ne demande **aucune** permission d'accès aux contacts, à la
localisation, au micro, à la caméra, ni au stockage global.

## 6. Enfants

InkTone ne s'adresse pas spécifiquement aux enfants et ne leur demande pas de
données. Les fonctions en ligne transmettent les données décrites dans cette
politique aux fournisseurs choisis ou activés par l'utilisateur.

## 7. Vos droits

Pour les données locales et les copies envoyées à un service :

- **Y accéder** : elles sont dans l'application, et l'export de sauvegarde
  vous en donne une copie complète.
- **Les effacer** : désinstaller l'application supprime les données locales.
  Cela ne supprime pas les instantanés distants. La déconnexion WebDAV efface
  les identifiants locaux, pas les fichiers du serveur ; la déconnexion Google
  efface les jetons locaux, mais l'autorisation doit être révoquée dans le
  compte Google.
- **Les emporter** : l'export de sauvegarde (chiffré) et l'export de
  statistiques (CSV, JSON) sont à votre disposition.

Pour les données transmises à un service tiers que vous avez activé (Google
Drive, Microsoft, un catalogue OPDS ou un serveur WebDAV), adressez-vous à ce
service pour connaître ses durées de conservation et supprimer les copies qui
y sont hébergées.

## 8. Modifications

Toute évolution de cette politique sera publiée dans ce fichier, dont
l'historique complet est consultable publiquement dans le dépôt Git. La date en
tête indique la dernière révision.

## 9. Contact

Pour toute question sur cette politique : **issadotnet@gmail.com**

Le code source complet est public et vérifiable :
[github.com/issa14/InkTone](https://github.com/issa14/InkTone). Chaque
affirmation de ce document peut être contrôlée dans le code.
