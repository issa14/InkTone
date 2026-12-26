# Journal des modifications

Format inspiré de [Keep a Changelog](https://keepachangelog.com/fr/1.1.0/).
Ce projet suit le [versionnage sémantique](https://semver.org/lang/fr/).

## [1.1.4] — 2026-12-26

Nouveaux formats de livres, dictionnaires hors ligne et carnet de vocabulaire.
La mise à jour depuis la 1.1.3 garde bibliothèque, positions et notes : chaque
migration de la base a son test.

### Formats

- **Bandes dessinées CBZ** : une page à la fois, en continu ou en double page ;
  titre, série et sens de lecture lus dans `ComicInfo.xml`, sens réglable livre
  par livre. Les archives RAR (CBR) sont refusées à l'import.
- **Documents convertis en EPUB à l'import** : FB2, Word (.docx et .doc), ODT,
  RTF, HTML, Markdown et livres Kindle sans DRM, avec sommaire, images, tableaux
  et notes. Un dossier surveillé n'importe seul que les formats de livres.
- Les catalogues en ligne téléchargent tous ces formats, et choisissent le plus
  agréable à lire quand un livre en propose plusieurs.

### Dictionnaire et vocabulaire

- **« Définir » dans le livre** : la définition s'affiche dans une fenêtre, sans
  réseau. Dictionnaires de définitions français et anglais (tirés du
  Wiktionnaire), traductions FreeDict ou fichiers StarDict ; une application du
  téléphone reste possible, au choix pour chaque langue.
- **Carnet de vocabulaire** : les mots cherchés, leur sens et leur phrase, avec
  des révisions espacées. Il suit la sauvegarde et la synchronisation.

### Lecture

- Une note s'affiche entière dans une fenêtre, même quand le livre la masque
  dans la page.
- Un tableau trop large s'ouvre en plein écran, où il défile dans les deux sens.
- Exposants et indices posés par la feuille de style du livre.
- Un résultat de recherche est mis en valeur dans un PDF.

### Corrigé

- La fin d'un chapitre riche en séparateurs ne manque plus en mode Pages.
- Un livre ouvert pendant son import reste lisible.
- Un EPUB aux balises trop imbriquées ne fait plus planter l'analyse.
- L'écoute reprend le dernier livre à texte, jamais une bande dessinée.
- Une recherche dans la bibliothèque montre ses premiers résultats.
- La barre d'onglets n'est plus trop haute avec la navigation par gestes.
- Deux textes de l'accueil restaient en français dans l'interface anglaise.

## [1.1.3] — 2026-12-25

Mise à jour depuis les réglages et partage des longs passages. La mise à jour
depuis la 1.1.2 garde bibliothèque, positions et notes ; la base ne change pas.

### Ajouté

- **Mise à jour depuis les réglages** (hors Play Store) : recherche à la
  demande, notes de version, téléchargement et installation (ADR-037). Elle
  sert à partir de la version qui suit la 1.1.3.
- **Enregistrer dans la galerie** les images d'un passage partagé, à partir
  d'Android 10.

### Corrigé

- Le partage d'un long passage en image ne le coupe plus : la carte s'allonge,
  puis le passage se répartit sur plusieurs cartes numérotées.

## [1.1.2] — 2026-12-20

Près de quatre-vingt-dix commits depuis la 1.1.1 : rendu fidèle de la mise en
page des livres, lecteur plus réglable, accès à la narration hors de l'app,
fiche du livre complétée. La mise à jour depuis la 1.1.1 garde bibliothèque,
positions et notes : chaque migration de la base a son test.

### Mise en page des livres

- **Polices intégrées** au livre rendues (WOFF et WOFF 2 compris), et
  **polices TTF et OTF** importables pour la lecture.
- Tailles de police, petites capitales, casse et chasse fixe du CSS ;
  sélecteurs composés appliqués selon leur spécificité.
- Espaces verticaux, marges des sections, retraits (de début, de fin,
  suspendus, en pourcentage) et espaces autour des titres et des images.
- Couleurs du livre rendues, lisibles sur chaque thème.
- Puces et numéros des listes, tableaux en grille (cellules fusionnées
  comprises), formules MathML en ligne.
- Sens d'écriture du livre : texte et tour des pages de droite à gauche.
- Un EPUB à mise en page fixe (bande dessinée, livre d'échecs) est signalé à
  l'import : il est affiché recomposé.

### Lecture

- **Double page en paysage** pour les EPUB en mode Pages.
- Espacement des paragraphes, espacement des lettres et graisse du texte ;
  le mode sombre du système peut piloter le thème de lecture.
- **Zones d'appui** au choix : bords, bords larges ou lecture à une main.
- Luminosité réglée par un glissement au bord gauche, en option.
- Orientation verrouillable pour le seul lecteur.
- Ligne de statut : temps d'écoute restant du chapitre, niveau de batterie,
  heure au format 12 ou 24 h du téléphone.
- **Visionneuse d'image** : un appui long sur une illustration l'ouvre en
  plein écran, avec zoom.
- Carte d'une annotation complète au toucher : note lisible sur place,
  couleur et type changés d'un appui, Lire d'ici, Copier, Partager ;
  suppression annulable.
- Menu de sélection réorganisé : Lire d'ici au premier niveau, Rechercher
  dans le livre.
- La bonne page s'affiche au compteur en revenant au chapitre précédent ; la
  ligne en haut de l'écran est retenue à la bascule défilement/pages.

### Notes

- **Partage d'un passage en image** : une carte avec la citation, la
  couverture, le titre et l'auteur.
- **Export des annotations** d'un livre en page HTML ou en Markdown.

### Narration

- Narration reprise depuis la carte média du système ou le bouton du casque,
  même après fermeture de l'app (session Media3).
- Minuterie « fin du chapitre » ; en fin de minuteur, la voix baisse
  progressivement et une secousse du téléphone prolonge la durée.
- **Téléchargement de la voix** : reprise là où il s'était arrêté, pause et
  annulation ; l'installation devient une étape visible et annulable.
- Une voix neuronale installée pendant la lecture sert dès le prochain
  changement de chapitre ou saut, sans redémarrer l'app.

### Hors de l'app

- **Widget Reprendre** sur l'écran d'accueil, avec un bouton de narration.
- Tuile **Narration** dans les réglages rapides.
- Raccourcis **Reprendre** et **Écouter** sur l'icône de l'app.

### Bibliothèque

- **Dossier surveillé** : ses nouveaux livres s'importent seuls, à
  l'ouverture de l'app et toutes les 6 h.
- **Étiquettes** personnelles (« Prêté », « Club de lecture »).
- Genres choisis à la main ; un tome sans genre reprend celui de sa série.
- Couverture choisie dans la galerie photos.
- Fiche du livre complétée depuis **Open Library**, sur réglage coupé par
  défaut : seuls le titre, le premier auteur et la langue partent.
- Fiche du livre hiérarchisée ; l'en-tête des actions d'un livre y mène.
- Même barre de recherche sur tous les écrans.

### Synchronisation et confidentialité

- Sur un nouveau téléphone, les positions, signets et notes d'un livre
  reviennent dès sa réimportation après la synchronisation.
- **Crashlytics retiré** : l'app n'embarque plus aucun SDK de rapport de
  plantage ([ADR-036](docs/adr/ADR-036-retrait-de-crashlytics.md)). Politique de confidentialité réalignée
  sur les permissions et les données actuelles.

### Limites connues de cette version

- **`arm64-v8a` uniquement.**
- **Les tests instrumentés ne s'exécutent pas en intégration continue** : ils
  y sont compilés et restent vérifiés manuellement sur appareil.
- **L'écran de consentement OAuth Google Drive est en état « Test »** : les
  jetons de rafraîchissement expirent au bout de 7 jours.
- **Les voix Edge s'appuient sur une API Microsoft non officielle** et peuvent
  cesser de fonctionner sans préavis.

## [1.1.1] — 2026-12-13

Plus de deux cent cinquante commits depuis la 1.1.0 : lecture et interface en
anglais, notes libres, catalogues web, écran Séries. La mise à jour depuis la
1.1.0 garde bibliothèque, positions et notes : chaque migration de la base a
son test. La voix française hors ligne change (Siwis remplace Jessica et
Pierre) et se télécharge à nouveau.

### Livres en anglais

- **Langue de chaque livre**, lue dans ses métadonnées et corrigeable depuis
  sa fiche : découpage des phrases et césure suivent la langue du livre.
- **Voix anglaises** : Kristin hors ligne, avec surlignage mot à mot, et voix
  Edge en ligne. Une voix se règle pour chaque langue dans les Réglages ; la
  voix anglaise est proposée au premier livre anglais.
- Voix Edge **multilingues** (Ava, Andrew, Emma, William), proposées pour le
  français comme pour l'anglais.

### Interface en anglais

- L'app suit la langue choisie pour elle dans Android : français ou anglais,
  sur tous les écrans, notifications comprises.

### Narration

- **Siwis** remplace Jessica et Pierre comme voix française hors ligne
  ([ADR-031](docs/adr/ADR-031-licence-de-la-voix-francaise-upmc.md)), avec son
  attribution CC-BY-4.0 dans l'écran « À propos ». Les profils existants
  passent à Siwis, vitesse conservée ; l'ancienne voix est effacée une fois
  Siwis installée.
- Licence et sources d'eSpeak-ng accessibles depuis l'app.
- La voix se télécharge en Wi-Fi seulement, sauf accord explicite ; les
  Réglages montrent la voix qui lit réellement.
- La phrase en cours reste visible quand la narration est en pause.

### Lecture

- Sélection libre au caractère, en défilement comme en mode Pages, juste sur
  le texte justifié.
- **Définir** et **Demander à l'IA** dans le menu de sélection : le passage
  part vers le dictionnaire ou l'assistant installé de votre choix, sans
  connexion ouverte par InkTone ; surlignage en un appui.
- Passage d'un chapitre à l'autre sans attente, par un tour de page
  ordinaire ; tour de page plus vif ; figures paginées selon leur taille.
- Les notes sont signalées dans le texte par une icône ; copie et partage du
  passage complet d'une annotation.
- Figurines et symboles placés dans la ligne du texte ; rangées de tableau sur
  une ligne.
- Les livres s'ouvrent en mode Pages par défaut ; illustrations atténuées dans
  les thèmes sombres.
- Les résultats de recherche montrent le texte qui les entoure et le chapitre
  du sommaire.

### Notes

- **Notes libres** : un éditeur de notes rattachées ou non à un livre, avec
  citation de passages, lecture à voix haute, sauvegarde et synchronisation.
- Le passage cité d'une note libre s'ouvre dans le lecteur sans déplacer la
  position de lecture.
- Tri par date en fil chronologique.

### Bibliothèque

- **Écran Séries** en grille, avec progression de chaque série et détail par
  tomes. Une série absente des métadonnées est déduite du titre ; série et
  tome se corrigent à la main.
- **Infos du livre** : titre et auteurs corrigeables, conservés par la
  sauvegarde et la synchronisation.
- **Sélection multiple** dans la bibliothèque et le détail des séries et
  genres, avec « Marquer comme lu ».
- Couvertures affichées à leur format réel, posées en étagère.
- Nombre de livres de chaque filtre ; colonnes adaptées à la taille du texte ;
  recherche par début de mot.
- InkTone apparaît dans « Ouvrir avec » pour les EPUB, PDF et TXT.

### Catalogues

- **Sites web** à côté des catalogues OPDS, ouverts dans une vue intégrée ;
  la nature d'une adresse est détectée à l'ajout.
- Flux **OPDS 2.0** ; Gutenberg parmi les catalogues suggérés ; livres
  gratuits proposés depuis une bibliothèque vide.
- Échecs d'un catalogue distingués et expliqués.

### Synchronisation et confidentialité

- L'écran de synchronisation explique ce qui est synchronisé, et pourquoi une
  synchronisation a échoué.
- WebDAV refusé hors HTTPS.
- Politique de confidentialité mise à jour.

### Limites connues de cette version

- **`arm64-v8a` uniquement.**
- **Les tests instrumentés ne s'exécutent pas en intégration continue** : ils
  y sont compilés et restent vérifiés manuellement sur appareil.
- **L'écran de consentement OAuth Google Drive est en état « Test »** : les
  jetons de rafraîchissement expirent au bout de 7 jours.
- **Les voix Edge s'appuient sur une API Microsoft non officielle** et peuvent
  cesser de fonctionner sans préavis.

## [1.1.0] — 2026-12-03

Près de six cents commits depuis la 1.0.0 : nouvelle navigation, PDF de premier
plan, voix en ligne, statistiques refaites. La mise à jour depuis la 1.0.0
garde bibliothèque, positions et notes : chaque migration de la base a son
test ; l'index de recherche se reconstruit en arrière-plan.

### Navigation et écrans

- **Barre d'onglets** Lecture, Livres, Notes et Plus, en pilule flottante, à la
  place du tiroir de navigation. L'app s'ouvre sur l'onglet **Lecture** : livre
  en cours, objectif du jour, série et livres récemment ouverts.
- Onglet **Notes** : notes et surlignages regroupés par livre, avec le vrai
  titre du chapitre.
- Onglet **Plus** : Statistiques, calendrier et journal de lecture,
  catalogues, synchronisation, Réglages.
- **Onboarding** refait, avec une démonstration de la narration ; nouvelle
  icône du lanceur et nouvel écran de démarrage.
- Identité visuelle revue : palette violette, fond crème et cartes claires,
  typographie hiérarchisée, interface entièrement en français quelle que soit
  la langue du téléphone.

### Lecture

- **Détour** : un renvoi interne, une note ou un signet ouvert depuis le texte
  ou l'onglet Notes s'affiche sans perdre la position de lecture, avec une
  puce pour y revenir. Les liens et appels de note sont colorés et plus faciles
  à toucher.
- Notes de bas de page hors lecture linéaire affichées en fenêtre.
- Sommaire mené jusqu'aux ancres ; ligne de statut au titre de la section en
  cours. Un EPUB au sommaire vide ou inutilisable reçoit un sommaire tiré des
  titres de ses fichiers, parties comprises.
- Mise en forme du livre mieux respectée : italique, gras, centrage, retraits,
  listes, tableaux et citations.
- Page tournée d'un tap sur les bords ou aux touches de volume, en option.
- Sélection de texte avec poignées et loupe, y compris à cheval sur deux pages.
- Positions de lecture ré-ancrées sur le texte : elles survivent à une
  nouvelle analyse du livre ([ADR-027](docs/adr/ADR-027-locator-contexte-textuel-reancrage.md)).
- Recherche dans le texte, dans les notes et dans la bibliothèque insensible
  aux accents.

### PDF

- Défilement continu, double page en paysage, rognage des marges, au choix
  pour chaque livre.
- **Mode Texte** : le texte du PDF reconstitué en paragraphes, lu comme un
  EPUB.
- Sélection, surlignage et narration sur l'image des pages, avec surlignage
  de la phrase et du mot lus.
- Sommaire intégré, liens, annotations contenues dans le PDF, miniatures dans
  « Aller à une page ».
- Pages rendues par région, nettes jusqu'à un zoom ×8, aux couleurs du thème
  de lecture ; fichiers lus sans être chargés en mémoire.

### Narration

- **Voix Edge** en ligne (Denise et Rémy), optionnelles : en cas de perte de
  réseau, la narration bascule sur la voix hors ligne.
- Surlignage du mot prononcé animé, sur fond de la phrase narrée, calé sur le
  texte justifié.
- Notification avec le chapitre et la progression du livre.
- Narration lancée depuis l'onglet Lecture sans ouvrir le livre ; les pages
  sans texte sont traversées.
- Règles de prononciation refaites : mot entier, nom de règle, écoute avant
  enregistrement.

### Bibliothèque

- Écran **Genres**, déduits des étiquettes des livres.
- Filtres en pilule glissante, recherche en tête de l'onglet Livres.
- Couvertures prises sur la première page quand le livre n'en déclare aucune.
- Traducteurs et préfaciers écartés des auteurs d'un EPUB.
- Fiche d'un livre OPDS avec sa description ; PDF acceptés au téléchargement.

### Statistiques

- Statistiques par semaine, mois ou année, avec les livres lus dans la période.
- **Calendrier** des jours de lecture et **journal** des séances.
- Date de fin de lecture d'un livre ; un livre terminé n'est plus proposé comme
  livre en cours.

### Données et performances

- Stockage de l'app divisé par trois : index de recherche allégé, analyse des
  livres limitée à un cache plafonné des livres ouverts.
- Synchronisation des suppressions et des modifications entre appareils.
- Code optimisé (R8) et Baseline Profile en release.

### Limites connues de cette version

- **`arm64-v8a` uniquement.**
- **Les tests instrumentés ne s'exécutent pas en intégration continue** : ils
  y sont compilés et restent vérifiés manuellement sur appareil.
- **L'écran de consentement OAuth Google Drive est en état « Test »** : les
  jetons de rafraîchissement expirent au bout de 7 jours.
- **Les voix Edge s'appuient sur une API Microsoft non officielle** et peuvent
  cesser de fonctionner sans préavis.

## [1.0.0] — 2026-09-12

Première version. Le dépôt a été réécrit intégralement le 26 juillet 2026
([ADR-019](docs/adr/ADR-019-full-rewrite-orphan-branch.md)) ; l'historique
antérieur est archivé en lecture seule et ne fait pas partie de cette version.

### Lecture

- Import et lecture d'ouvrages **EPUB, PDF et texte brut**, depuis n'importe
  quel dossier de l'appareil via le sélecteur du système.
- Défilement continu ou mode paginé.
- Taille de texte, interligne, marges, police et thème de lecture réglables.
- Luminosité propre au lecteur, indépendante du réglage système.
- Signets, annotations et surlignages, recherche plein texte, table des
  matières.
- Rappel de repos oculaire, préréglage d'accessibilité.

### Narration

- Synthèse neuronale **sur l'appareil** (Sherpa-ONNX), avec timestamps par mot
  et surlignage réellement synchronisé — jamais interpolé
  ([ADR-021](docs/adr/ADR-021-tts-word-timing-tiered-architecture.md)).
- Voix système Android en repli ; moteur cloud Edge-TTS optionnel, désactivé
  par défaut ([ADR-024](docs/adr/ADR-024-edge-tts-optional-cloud-engine.md)).
- Lecture enchaînée sans blanc entre les phrases
  ([ADR-025](docs/adr/ADR-025-playback-gapless.md)).
- Vitesse, intonation et gain réglables ; règles de prononciation
  personnalisées.
- La narration survit à la fermeture de l'écran de lecture : elle continue
  écran éteint, pilotable depuis la notification et l'écran verrouillé.
- Minuteur de sommeil, porté par la session et non par l'écran.

### Bibliothèque

- Séries, étiquettes, favoris, épinglage.
- Filtres, tris et trois dispositions d'affichage.
- Catalogues **OPDS** pour découvrir et importer de nouveaux ouvrages
  ([ADR-023](docs/adr/ADR-023-opds-scope-reintegration.md)).

### Statistiques

- Temps de lecture visuelle et temps d'écoute comptés séparément.
- Série de jours consécutifs, objectif quotidien, carte d'activité horaire.
- Vitesse de lecture, mesurée sur la seule lecture visuelle — celle d'une
  session narrée ne mesurerait que le débit du synthétiseur.
- Statistiques par ouvrage, export CSV et JSON.

### Données et confidentialité

- **Hors ligne par défaut** : import, lecture et synthèse sont locaux.
- Accès aux fichiers par le Storage Access Framework exclusivement ; la
  permission `MANAGE_EXTERNAL_STORAGE` est absente et son absence est
  vérifiée en intégration continue.
- Sauvegarde locale **chiffrée de bout en bout** (AES/GCM, clé dérivée par
  PBKDF2 d'un mot de passe utilisateur).
- Synchronisation optionnelle Google Drive (portée `drive.appdata`, dossier
  privé) ou WebDAV ; jetons et identifiants chiffrés au repos par le trousseau
  Android.
- Rapport de plantage sur consentement explicite, inactif par défaut, et sans
  effet si aucune configuration n'est fournie.
- Aucune télémétrie, aucune publicité, aucun compte à créer.

### Sous le capot

- Clean Architecture multi-module, présentation MVI, un état immuable par
  écran. Les règles de dépendance sont vérifiées par `checkArchitectureRules` :
  une violation fait échouer le build.
- Licence **MIT** et ouverture du code
  ([ADR-026](docs/adr/ADR-026-licence-mit-ouverture-du-code.md)).

### Limites connues de cette version

- **`arm64-v8a` uniquement.** Le code natif de synthèse n'est compilé que pour
  cette architecture : les appareils 32 bits et les émulateurs x86 ne sont pas
  pris en charge.
- **R8 n'est pas activé en release.** L'AAB tient largement dans le budget
  (30 Mo pour 60 visés), mais l'activation demande une validation des règles de
  conservation Readium/onnxruntime sur appareil, non faite à ce stade.
- **Les tests instrumentés ne s'exécutent pas en intégration continue** —
  migrations Room, DAO et accessibilité Compose exigent un appareil ou un
  émulateur, et restent vérifiés manuellement. La CI les **compile**
  désormais, ce qui garantit qu'ils resteront exécutables le jour où on
  les lance, mais ne remplace pas leur exécution.
- **La vitesse de lecture peut être surestimée.** Le comptage crédite les
  phrases franchies au défilement et ne distingue pas la lecture du survol :
  feuilleter rapidement gonfle la valeur affichée.
- **Le moteur cloud Edge-TTS s'appuie sur une API non officielle** et peut
  cesser de fonctionner sans préavis.
