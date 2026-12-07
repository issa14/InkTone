# Lot Voix siwis — remplacer la voix française `upmc` par `siwis`

Branche : `lot-voix-siwis` (depuis `main`, 3ba41879). Elle reprend les deux
commits du spike : `SPIKE_VOIX_FRANCAISE.md` et l'ADR-031 accepté.

Décisions d'Issa du 2026-12-07 :

- ADR-031, option 4 : `siwis` medium remplace `upmc`. Elle est hébergée dans
  une release GitHub du dépôt InkTone.
- Les installations qui ont encore `upmc` se voient **proposer** `siwis` au
  prochain livre français. Elle n'est pas téléchargée d'office.

## Constat (code au 2026-12-07)

- **Modèle** : `SherpaVoice.FRENCH_UPMC` (`SherpaOnnxModelPaths.kt`) fige le
  dossier, le `.onnx`, les locuteurs `jessica` et `pierre`, `lengthScale` 1,08
  et l'empreinte de l'archive. `archiveUrl` pointe vers la release
  `tts-models` de sherpa-onnx, pour toutes les voix.
- **Installation** : `SherpaVoiceFiles.isReady` compare le marqueur
  `.install-complete` à l'empreinte de l'archive (`InstallMarker.kt`). Avec une
  nouvelle empreinte, une installation d'`upmc` cesse d'être « prête ». Le
  moteur se replie alors sur la voix du système (`FallbackTtsEngine`).
- **Catalogue** : `TtsVoiceCatalog.kt:40` propose `jessica` et `pierre`, avec
  les libellés des lignes 63-64. Les profils enregistrés
  (`VoiceProfileEntity.voice`) portent l'une de ces deux valeurs.
- **Proposition** : `checkVoiceDownloadPrompt` (`ReaderViewModel.kt:2039`) ne
  propose la voix française que si le moteur actif est celui du système et que
  `hasPromptedVoiceDownload` est faux. Chez un utilisateur d'`upmc`, ce
  drapeau est déjà vrai : sans changement, il n'aurait aucune proposition.
- **Textes** : « Jessica et Pierre … 183 Mo » (`ReaderScreen.kt:2111`),
  « Voix naturelle (Jessica et Pierre) · 183 Mo » (`SettingsScreen.kt:714`,
  `SettingsVoiceFocusTest.kt:23`), « Sherpa-ONNX (UPMC) »
  (`AboutViewModel.kt:36`).
- **Licences** : la voix `upmc` figure dans `AboutScreen.kt:234`,
  `THIRD_PARTY_NOTICES.md:97` et `README.md:93`.

## Paliers

### Palier 1 — Archive reproductible et release

1. Écrire `scripts/build-siwis-voice.sh`, sur le modèle de la conversion du
   spike. Le script :
   - télécharge le `.onnx` et le `.onnx.json` de
     `rhasspy/piper-voices/fr/fr_FR/siwis/medium`, à une révision figée, et
     vérifie l'empreinte du `.onnx`
     (`b1d946fd68d0347155fa59bce0a018924abbef3c1561181db45ca463d83963ef`) ;
   - ajoute les métadonnées sherpa et retire les cinq groupes de voyelles de
     `tokens.txt` ;
   - copie `espeak-ng-data` depuis l'archive `upmc` actuelle, que l'app sait
     déjà lire ;
   - produit `vits-piper-fr_FR-siwis-medium.tar.bz2`, plus le `MODEL_CARD`
     et une notice de licence (CC BY 4.0, SIWIS et `hifi_tts_92`).
2. Vérifier que deux exécutions donnent la même archive, octet pour octet
   (`tar --sort=name --mtime`, propriétaire fixe).
3. **Publication, après le feu vert explicite d'Issa à ce moment-là** : créer la
   release `voix-fr-siwis-1` sur `issa14/InkTone`, sans la marquer « Latest »
   (`--latest=false`), pour que 1.1.0 reste la dernière version de l'app.
   Relever l'empreinte et la taille de l'archive publiée.

Commit : `Ajoute la fabrication de l'archive de la voix siwis`.

### Palier 2 — La voix siwis dans l'app

1. `SherpaVoice.FRENCH_SIWIS` remplace `FRENCH_UPMC` :
   - dossier `vits-piper-fr_FR-siwis-medium`, un seul locuteur `siwis` ;
   - `lengthScale` 1,0 : la valeur 1,08 était propre à `upmc`, à confirmer à
     l'écoute ;
   - empreinte et taille relevées au palier 1.
2. Chaque `SherpaVoice` porte son propre `archiveUrl` : la release
   InkTone pour `siwis`, `tts-models` pour `kristin`.
3. Catalogue : `jessica` et `pierre` laissent la place à `siwis`
   (« Siwis (FR) »). `SherpaVoice.of` replie toujours une voix inconnue sur la
   voix française.
4. `MIGRATION_54_55`, avec son test `MigrationTestHelper` dans le même commit :
   - les profils dont la voix vaut `jessica` ou `pierre` passent à `siwis` ;
   - `hasPromptedVoiceDownload` revient à faux, pour que la proposition de
     palier 3 ait lieu.
5. Une fois `siwis` installée, le service de téléchargement supprime le
   dossier `vits-piper-fr_FR-upmc-medium`, soit environ 80 Mo libérés.
6. Les tests à mettre à jour : `SherpaVoiceTest`, `SelectiveTtsEngineTest`,
   `TtsVoiceCatalog`, `SettingsVoiceFocusTest` et les tests de
   `SherpaOnnxTtsEngine` qui citent `jessica`.

Commit : `Remplace la voix française upmc par siwis`.

### Palier 3 — Proposition au prochain livre français

1. `VoiceModelDownloadService.hasOutdatedVoice(language)` répond vrai si une
   ancienne voix de cette langue est encore sur le disque, mais que la voix
   actuelle n'est pas installée.
2. La fenêtre de proposition du Lecteur prend deux formes :
   - **installation neuve** : « Voix naturelle disponible — Siwis, une voix
     française qui surligne chaque mot prononcé. N Mo, une seule fois. » ;
   - **ancienne voix sur le disque** : « La voix française change — Siwis
     remplace Jessica et Pierre. Elle se télécharge une fois (N Mo) ;
     l'ancienne voix est ensuite supprimée. »
3. Textes des Réglages : « Voix naturelle (Siwis) · N Mo ».
4. Tests : la règle de `voiceDownloadToPropose` et le choix entre les deux
   formes.

Commit : `Propose la voix siwis à la place d'upmc`.

### Palier 4 — Licences et documentation

1. « À propos » (`AboutScreen.kt`, `AboutViewModel.kt`) : `upmc` laisse la
   place à « Voix siwis medium, Piper VITS — CC BY 4.0 (données SIWIS ; base
   hifi_tts_92) ».
2. Mettre à jour `THIRD_PARTY_NOTICES.md`, `README.md`, `README.en.md` et
   `docs/design/GLOSSAIRE_INTERFACE.md`.
3. Blueprint §8 : la ligne de la voix française indique `siwis` (ADR-031).

Commit : `Crédite la voix siwis dans À propos et les notices`.

## Vérification sur appareil (V2206)

Avec la build benchmark installée par-dessus, données d'Issa conservées :

1. Ouvrir ton livre français et lancer la narration. La fenêtre « La voix
   française change » s'affiche, et la voix du système lit en attendant.
2. Télécharger : la progression s'affiche, puis « Voix naturelle installée ».
3. Narration avec siwis : surlignage mot à mot, premier son dans le délai
   habituel. La position de lecture n'a pas bougé.
4. Réglages > Narration > Français : la voix proposée est Siwis, seule.
   L'extrait se lit bien.
5. Passer à Pride and Prejudice puis revenir : kristin, puis siwis.
6. Stockage : l'ancienne voix n'apparaît plus (environ 80 Mo libérés).
7. « À propos » : le crédit siwis s'affiche ; `upmc` a disparu.

## Sortie du lot

- [x] L'archive se reconstruit à l'identique avec le script, et elle est
      publiée avec son empreinte. Script 65457cb2 : deux exécutions, même
      SHA-256 (72f5b597…) ; release `voix-fr-siwis-1`, archive retéléchargée
      avec la même empreinte (2026-12-07).
- [x] Une installation qui avait `upmc` reçoit la proposition et lit en
      `siwis` après le téléchargement, avec le surlignage mot à mot. Validé
      sur le V2206 par Issa (2026-12-07) ; suppression d'upmc vérifiée par
      `SherpaOnnxReplacedVoiceTest` sur l'appareil (b5a642a3).
- [x] Aucune voix de l'app n'a plus de données ou de base d'affinage à usage
      non commercial (ADR-022, ADR-026, ADR-031). Voix : siwis (CC BY 4.0) et
      kristin (domaine public). La version 1.1.0 déjà publiée télécharge
      encore upmc, jusqu'à la prochaine version. espeak-ng (GPL-3.0, sans
      restriction commerciale) relève de l'ADR-032.
- [x] `./gradlew build` vert sur `HEAD` (b087c17d, 2026-12-07, 8 min, aucune
      tâche en échec). Ce commit ne touche que ce document.

## Hors périmètre

- Une voix française masculine. `siwis` n'a qu'un locuteur ; `tom` est sous
  AGPLv3 (`SPIKE_VOIX_FRANCAISE.md`).
- Le passage à une version de sherpa-onnx qui lirait directement les jetons
  de Piper 1.5.
