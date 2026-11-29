# Lot Prononciation — refonte de l'écran des règles

Branche : `lot-prononciation` (depuis `main` 2cc42097).
Maquette validée par Issa le 2026-11-29 : https://claude.ai/artifact/NrMk1nR9sJbZtXrrYBdGnx
(interrupteurs réduits, version 2).

## Constat

- La ligne d'une règle (`SettingsScreen.kt`, `PronunciationRuleRow`) place motif,
  flèche, remplacement et badge dans une seule `Row` sans poids : dès que le motif
  est long, le remplacement et le badge s'écrasent lettre par lettre ou passent sous
  l'interrupteur. Un remplacement vide s'affiche « * → » ou sans flèche.
- L'écran parle le langage du moteur (« regex », « Expression régulière », `\bGu\b`).
- Le besoin courant, « mot entier seulement », n'existe pas : une règle littérale
  `Gu → Gou` transforme aussi « Guerre » (`applyLiteralRule` ignore les limites de mot).
  Seule échappatoire aujourd'hui : une expression régulière `\bGu\b`.
- Le titre est répété (barre + en-tête de section), chaque ligne porte une corbeille.

## Paliers

### Palier 1 — Mot entier et nom de règle (domaine, données)

1. `PronunciationRule` : `wholeWord: Boolean = false`, `label: String? = null`.
   `wholeWord` n'a de sens que pour une règle littérale (un motif gère lui-même ses
   limites) ; il est ignoré pour une règle avancée.
2. `PronunciationRuleApplier.applyLiteralRule` : avec `wholeWord`, une occurrence
   n'est remplacée que si le caractère qui la précède et celui qui la suit ne sont
   pas des lettres ou chiffres (Unicode : « Guè » compte comme un mot), pour chaque
   bord du motif qui est lui-même une lettre ou un chiffre.
3. Room : colonnes `wholeWord INTEGER NOT NULL DEFAULT 0` et `label TEXT`,
   `MIGRATION_46_47`. La migration reconvertit les règles avancées de la forme
   `\b<texte sans métacaractère>\b` en règles littérales `wholeWord = 1` : même
   effet, lisibles à l'écran. Test `MigrationTestHelper` dans le même commit (K4).
4. Sauvegarde et synchronisation (`PronunciationRuleBackup`) : les deux champs, avec
   valeurs par défaut pour relire les sauvegardes existantes.

Commit : `Ajoute l'option mot entier et le nom des règles de prononciation`.

### Palier 2 — Écran et fiche (présentation)

1. Liste : titre unique dans la barre (« Prononciation »), phrase d'introduction,
   ligne sur deux niveaux (mot ou nom de la règle ; « se lit « … » · mot entier »,
   « avancé », « n'est pas lu », « désactivée »), interrupteur réduit
   (`Modifier.scale`, zone tactile conservée), plus de corbeille sur la ligne.
2. Bouton flottant étendu « Ajouter une règle », au-dessus de la barre d'onglets.
3. Fiche (ajout/modification) : « Mot ou expression », « Se prononce »,
   « Mot entier seulement » (activé par défaut à l'ajout), « Mode avancé » replié
   (nom de la règle, motif en chasse fixe, aide). Suppression dans la fiche, à gauche.
4. Aucun terme « regex » visible.

Commit : `Refond l'écran des règles de prononciation`.

### Palier 3 — Écouter

1. Bouton lecture dans le champ « Se prononce » : synthétise le texte de
   remplacement avec la voix active, via le même chemin que l'extrait des Réglages
   (`togglePreview`). Désactivé quand le champ est vide.

Commit : `Fait écouter la prononciation d'une règle avant de l'enregistrer`.

### Hors code — données d'Issa

- Supprimer la règle `Yue → you` (garder `yué`), décidé le 2026-11-29.
- Donner un nom à la règle des rires (« Rires « Ha ha ha » »).

## Vérification

Avant chaque commit : `:domain:test`, `testDebugUnitTest` et `checkArchitectureRules`
des modules touchés ; `DatabaseMigrationTest` lancé par `am instrument` (jamais
`:app:connected*`). Avant push : `./gradlew build`.
