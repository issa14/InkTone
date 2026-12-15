# Glossaire des textes d'interface

Un objet, un mot. Tout texte visible (libellé, titre, description TalkBack,
message) emploie le terme retenu ci-dessous. Origine : audit UI du
2026-11-16, §5.1. Colonne anglaise : Lot Interface anglaise (2026-12-07),
validée par Issa le 2026-12-07.

L'anglais de l'app est l'anglais américain (*color*, *favorite*, *catalog*).

| Objet | Terme retenu (français) | Terme retenu (anglais) | À ne pas employer |
|---|---|---|---|
| Repère posé sur une page | **Signet** (« Ajouter un signet », « Retirer le signet », « Signets et notes ») | **Bookmark** (“Add bookmark”, “Remove bookmark”, “Bookmarks and notes”) | marque-page, page marquée ; *favorite*, *marker* |
| Passage coloré dans le texte | **Surlignage** | **Highlight** | *highlighting*, *mark* |
| Commentaire sur un passage | **Note** | **Note** | *annotation*, *comment* |
| Activité de lecture à voix haute | **Narration** (« Écouter », « Narration en pause ») | **Narration** (“Listen”, “Narration paused”) | TTS, contrôle vocal, haut-parleur ; *text-to-speech*, *read aloud* |
| Réglage de la voix | **Voix** : « Voix naturelle », « Voix du téléphone », « Voix en ligne » ; la ligne s'appelle « Type de voix » | **Voice**: “Natural voice”, “Device voice”, “Online voice”; the row is “Voice type” | moteur, synthèse, neuronale, Sherpa-ONNX, UPMC, Edge ; *engine*, *synthesis*, *neural*, *system voice* |
| Arrêt programmé de la narration | **Minuteur** | **Sleep timer** | *timer* seul |
| Temps passé, en statistiques | **Lecture** / **Écoute** | **Reading** / **Listening** | visuel, TTS |
| Écran de configuration | **Réglages** | **Settings** | paramètres ; *preferences*, *options* |
| Écran des statistiques | **Statistiques** | **Statistics** | statistiques de lecture ; *stats* |
| Historique jour par jour | **Journal d'activité** | **Activity log** | *history*, *journal* |
| Objectif de temps de lecture | **Objectif quotidien** | **Daily goal** | *target* |
| Recherche plein texte | **Rechercher dans les livres** / **Rechercher dans ce livre** | **Search inside books** / **Search this book** | rechercher dans le texte des livres, dans vos livres ; *Search books* (se lit « chercher un livre », que fait déjà « Search for a book »), *full-text search* |
| Table des matières | **Sommaire** | **Contents** | *table of contents*, *TOC*, *index* |
| Catégorie d'un livre, déduite du fichier | **Genre** | **Genre** | étiquette, catégorie ; *category*, *tag* |
| Classement posé par le lecteur | **Étiquette** (« Étiquettes », « Renommer l'étiquette », « Supprimer l'étiquette ») | **Tag** (“Tags”, “Rename tag”, “Delete tag”) | genre, catégorie, collection, libellé ; *label*, *category*, *collection* |
| Filtres d'état | **Non lus**, **En cours**, **Terminés** (pluriel : ce sont des ensembles) | **Unread**, **In progress**, **Finished** | non lu, terminé ; *read*, *completed*, *done* |
| Ouvrage importé | **Livre** | **Book** | publication, ouvrage ; *publication*, *title*, *ebook* |
| Ensemble des livres | **Bibliothèque** | **Library** | *collection*, *bookshelf* |
| Suite de livres | **Série** | **Series** | *saga*, *collection* |
| Livres mis à part | **Favoris** | **Favorites** | *starred*, *liked* |
| Source de livres en ligne | **Catalogue** | **Catalog** | OPDS, *feed*, *store* |
| Prononciation personnalisée | **Règles de prononciation** | **Pronunciation rules** | dictionnaire phonétique ; *phonetic dictionary*, *lexicon* |
| Thème de l'app (clair/sombre) | **Thème de l'interface** | **App theme** | thème (seul : désigne le thème de lecture) ; *theme* alone |
| Couleurs de la page de lecture | **Thème de lecture** | **Reading theme** | *page color* |
| Rappel de faire une pause | **Rappel de pause** | **Break reminder** | *eye rest*, *rest alert* |
| Rapport d'erreur envoyé | **Rapport de plantage** | **Crash report** | rapport de crash ; *bug report*, *error log* |
| Copie chiffrée des données | **Sauvegarde** | **Backup** | export ; *export* (sauf « Export » du fichier lui-même) |
| Synchronisation entre appareils | **Synchronisation** | **Sync** | *synchronization* (trop long dans les libellés) |

## Onglets

| Français | Anglais |
|---|---|
| Lecture | Reading |
| Livres | Books |
| Notes | Notebook |
| Plus | More |

L'onglet Notes réunit signets, surlignages et notes. En anglais, *Notes* n'évoque
que des notes libres, et *Bookmarks* ou *Highlights* nommeraient aussi un de ses
filtres : *Notebook*, nom que Kindle donne à la même vue.

## Verbes de confirmation

| Verbe (français) | Verbe (anglais) | Quand |
|---|---|---|
| **Enregistrer** | **Save** | Crée ou modifie une donnée ou un réglage (règle, thème personnalisé, objectif) |
| **Appliquer** | **Apply** | Applique un réglage visuel sans quitter l'écran |
| **Démarrer** | **Start** | Lance une action dans le temps (minuteur) |
| **OK** | **OK** | Prendre acte d'un message, sans autre effet |
| **Annuler** | **Cancel** | Ferme sans rien changer |

« Sauvegarder » est réservé à la sauvegarde des données (export chiffré) ; en
anglais, *Back up* (verbe) et *Backup* (nom), jamais *Save*.

## Forme

### Français

- Capitale initiale seule dans les titres ; « et » plutôt que « & ».
- Espace fine insécable avant `%`, `:`, `?`, `!` et les unités (« 42 % », « 10 s »).
- Points de suspension en un seul caractère : « … ».
- Guillemets « » avec espaces fines insécables.
- Pluriels écrits en entier, jamais « élément(s) ».

### Anglais

- Capitale initiale seule dans les titres et les boutons (*sentence case*,
  règle de Material 3) : “Reading theme”, jamais “Reading Theme” ; « and »
  plutôt que « & ».
- Aucune espace avant `%`, `:`, `?`, `!` : “42%”. Une espace avant les
  unités : “10 s”, “45 min”, “1.6 GB”.
- Durées : “45 min”, “1 h 05 min”.
- Nombres décimaux avec un point : “1.59”.
- Points de suspension en un seul caractère : “…”. Guillemets “ ”.
- Contractions permises dans les messages (*can't*, *isn't*), pas dans les
  libellés de réglages.
- Pluriels par `plurals`, jamais “item(s)”.

### Commun

- Jamais de nom de bibliothèque, de modèle, d'unité de développeur (`sp`, `dp`) ni de norme (`WCAG`) dans un texte visible. Le diagnostic copiable d'« À propos » est l'exception : il sert au support.
- Les noms propres restent tels quels : InkTone, Siwis, Kristin, Google Drive, WebDAV.
