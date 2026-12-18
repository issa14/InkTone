# ADR-034 : Session média de la narration sur Media3

**Status :** Accepted
**Date :** 2026-12-18

## Context

La narration est commandée hors de l'app par une `MediaSession` de la
plateforme (`android.media.session`) et une notification `MediaStyle` écrite à
la main (`AudioPlaybackService`). Le lecteur réel reste `GaplessAudioPlayer`
sur `AudioTrack` (ADR-025) : ExoPlayer n'y a pas sa place.

Ce montage ne déclare aucun navigateur de médias. Une fois l'app fermée, le
système ne peut donc pas relancer la narration : ni la carte média des
réglages rapides, ni un casque Bluetooth ne la reprennent.

## Decision

Le service devient un `MediaLibraryService` de Media3.

- **Adaptateur, pas lecteur** : `NarrationPlayer` (`SimpleBasePlayer`) traduit
  le contrat domaine `PlaybackSession` en `Player` Media3 : état, métadonnées
  et commandes (lecture/pause, phrase précédente/suivante, arrêt). Il ne joue
  aucun son ; `PlaybackOrchestrator` et `GaplessAudioPlayer` sont inchangés,
  et l'écran Lecteur reste maître de la lecture (K3).
- **Notification** : celle de Media3, sur la session. Le minuteur de sommeil
  passe par le texte de la notification et un bouton d'annulation en commande
  personnalisée, comme avant.
- **Reprise** : la racine « récents » du navigateur et
  `onPlaybackResumption` désignent le livre de reprise
  (`ObserveResumePublicationUseCase`) ; le relancer passe par
  `PlaybackSession.startNarration`, le chemin déjà suivi par « Écouter » sur
  l'écran Lecture.
- **Accès** : seuls les contrôleurs de confiance (l'app, l'interface système,
  les apps titulaires de la permission de contrôle média) se connectent au
  service exporté.

Android Auto et les montres restent hors périmètre : le même service les
permettrait, avec un catalogue à parcourir.

## Consequences

- Le livre relancé par le système est le livre de reprise, pas forcément le
  dernier narré : celui-ci n'est connu qu'en mémoire et ne survit pas à la
  mort du processus. Les deux coïncident dans l'usage courant.
- La narration n'a pas de durée connue : le lecteur Media3 n'en annonce pas,
  et le système masque la barre de progression (audit UX 15).
- La narration relancée met quelques secondes à partir (ouverture du livre,
  voix) : le lecteur s'annonce « en chargement » entre-temps, sans quoi Media3
  retire la notification et laisse le service s'arrêter.
- `PlaybackServiceLauncher` n'arrête le service qu'après une narration : dans
  un processus neuf lancé pour une reprise, la session est encore inactive.
- Certains constructeurs tuent tout le processus quand l'app est fermée depuis
  les apps récentes. La notification reste alors sans session, ses boutons
  inertes : le service relancé la retire, et la reprise passe par la carte
  média du système ou le bouton du casque.
- Media3 reste en 1.4.1 ; `SimpleBasePlayer` y est marqué `@UnstableApi`.

## Alternatives considered

- **`MediaBrowserService` de la plateforme ajouté au service actuel.** Rejeté :
  moins de changement immédiat, mais c'est l'API que Google remplace par
  Media3, et la reprise par la carte système y demande de réécrire à la main
  ce que `MediaLibraryService` fournit.
- **ExoPlayer comme lecteur de la session.** Rejeté pour les raisons
  d'ADR-025 : pas de contrôle du flux PCM, indispensable au surlignage mot à
  mot.
