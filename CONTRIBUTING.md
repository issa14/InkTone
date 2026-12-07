# Contribuer à InkTone

## Le code fait foi

Aucun document de statut (CHANGELOG, notes d'avancement) ne doit affirmer
qu'une fonctionnalité est terminée sans citer le commit, le fichier ou le
test qui le prouve. Tout audit d'avancement se fait sur le code source,
jamais sur la documentation déclarative. Voir Blueprint §17.2.

## Toute décision d'architecture passe par un ADR

Nouveau fichier dans `docs/adr/`, format du Blueprint §15.2 — jamais de
suppression, un ADR remplacé passe en statut `Superseded`.

## Règles de dépendance entre modules

Encodées dans `build-logic/` (voir Blueprint §12.4). Une dépendance
interdite fait échouer le build, pas la revue de code.

## Conventions de code

Voir Blueprint §12.5 : nommage par concepts métier, Use Cases en verbe à
l'infinitif, aucun emoji dans le code de production, messages de commit
en français à l'impératif ("Corrige…", "Ajoute…", "Initialise…").

Tout texte visible suit `docs/design/GLOSSAIRE_INTERFACE.md` : un objet,
un mot (« Signet », « Réglages », « Narration »…), sans jargon technique.

## Textes de l'interface : anglais et français

Lot Interface anglaise (`docs/execution/LOT_INTERFACE_ANGLAISE.md`).

- **Aucun texte écrit dans le code.** Chaque module porte ses chaînes :
  `src/main/res/values/strings.xml` en anglais (langue par défaut, affichée
  sur tout téléphone ni francophone ni anglophone) et `values-fr/strings.xml`
  en français. Une chaîne qui manque dans l'une des deux fait échouer lint,
  donc le build. Les chaînes communes à plusieurs écrans vont dans `core/ui`.
- **Clés** nommées `<écran>_<élément>` : `reader_bookmark_add`,
  `settings_voice_type`.
- **Phrases entières.** Jamais une phrase assemblée par morceaux (l'ordre des
  mots change d'une langue à l'autre) : une chaîne avec des arguments
  numérotés (`%1$s`). Les nombres passent par `plurals` (« 0 livre » mais
  “0 books”).
- **La typographie appartient à la chaîne** : espace fine insécable et « » en
  français, rien et “ ” en anglais (règles du glossaire).
- **Un ViewModel ne renvoie pas de `String` à afficher**, mais un `UiText`
  (`core/ui`), résolu par l'écran. Le ViewModel survit au changement de
  langue ; un texte déjà traduit y resterait dans l'ancienne langue.
- **Le domaine et l'infrastructure ne produisent pas de texte affiché** : ils
  renvoient des valeurs typées (énumération, erreur) que la présentation
  traduit. Exception : ce qui s'affiche hors de l'app (notifications), lu dans
  les ressources du module qui l'émet.
- **Contrôles** : `scripts/check-no-hardcoded-ui-text.sh` (CI) refuse les cas
  évidents. La pseudo-langue `en-XA`, présente dans les builds debug et
  benchmark, montre tout le reste : un texte extrait y apparaît accentué et
  entre crochets, un texte en dur tel quel
  (`adb shell cmd locale set-app-locales com.inktone.app --locales en-XA`).
- **Ajouter une langue** : ses fichiers `values-xx/strings.xml`, rien d'autre.
  La liste des langues proposées par Android est générée à partir d'eux.

## Sauvegarde locale (`BackupManager`) : chiffrée de bout en bout

Le fichier exporté (signets, règles de prononciation, progression de
lecture, sessions) est chiffré **AES/GCM**, avec une clé dérivée par
PBKDF2 d'un mot de passe saisi par l'utilisateur (`BackupCrypto`,
`BackupPasswordDialog`). Le mot de passe n'est stocké nulle part : le
perdre rend la sauvegarde définitivement illisible, y compris pour son
propriétaire.

`importFrom` accepte encore les exports antérieurs en JSON clair, que
`BackupCrypto.isEncryptedEnvelope` reconnaît à l'absence de son en-tête —
compatibilité ascendante volontaire. **L'export, lui, ne produit plus
jamais de fichier en clair.**

Cette section a longtemps affirmé l'inverse, après que le chiffrement eut
été ajouté sans qu'elle soit mise à jour. Elle a induit en erreur une
rédaction du README, qui a publié l'affirmation périmée. C'est exactement
ce que la règle « le code fait foi » cherche à éviter : **vérifier dans
`BackupManager.exportTo` avant de citer cette section.**
