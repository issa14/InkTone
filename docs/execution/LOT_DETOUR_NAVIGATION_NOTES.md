# Lot Détour de navigation depuis les notes

**Base :** `eea2806a` (branche `barre-ecrans-tache`). Branche à créer : `lot-detour-notes`.
**Origine :** bug reproduit sur appareil par Issa (2026-11-28) — ouvrir une note,
un surlignage ou un signet depuis l'onglet Notes ou depuis le panneau du Lecteur
écrase la position de lecture ; la réouverture du livre ramène à la note.
**Diagnostic :** validé par Issa le 2026-11-28 (conversation), résumé ci-dessous.
Toutes les lignes citées valent au commit `eea2806a` ; elles bougeront au fil des
tâches, repérer les fonctions par leur nom.

Abréviations : `VM` = `feature/reader/src/main/kotlin/com/inktone/feature/reader/ReaderViewModel.kt`,
`Screen` = `…/feature/reader/ReaderScreen.kt`, `UiState` = `…/feature/reader/ReaderUiState.kt`,
`Orch` = `…/feature/reader/PlaybackOrchestrator.kt`, `NavHost` = `app/src/main/kotlin/com/inktone/app/InkToneNavHost.kt`.

## Cause racine (diagnostic)

`applyNavigation` (VM:1283) appelle `persistPosition` sans condition : toute
navigation — y compris l'ouverture d'une note — devient la position de reprise.
Les deux points d'entrée y convergent :

- onglet Notes : `LibraryItemsScreen` → `ReaderRoute(target…, flashOnArrival = true)`
  (NavHost:529-539) → `OpenPublication` (NavHost:286-297) → `openPublication` →
  `navigateToLocator` (VM:951) → `applyNavigation` ;
- panneau du Lecteur : `onAnnotationClick` / `onBookmarkClick` (Screen:1799-1800)
  → `NavigateToLocator` (VM:442) → `applyNavigation`.

L'écho de défilement à l'arrivée (Screen:620 / Screen:1315 → débounce VM:505)
et le vidage à la fermeture (`onCleared`, VM:2079) confirment l'écrasement ; la
synchro l'exporte ensuite (`BackupManager.kt:92`).

## Décisions (validées par Issa le 2026-11-28)

1. Deux positions : la **position engagée** (Room, synchro, progression) et la
   **position affichée**. Le mode **Détour** n'écrit jamais en base.
2. `returnAnchor` est un **`Locator`** (la position engagée telle quelle), pas un
   index de phrase : `Locator` est le seul objet de position (CLAUDE.md).
3. Les **signets** ouverts depuis les mêmes panneaux entrent aussi en détour.
4. Les **mots lus en détour** ne sont pas crédités aux statistiques ; le temps,
   lui, compte (le `sessionTracker` n'est pas touché).
5. Le **retour de lien** (`linkReturn`, audit UX D15) est fusionné dans le détour :
   suivre un renvoi interne ouvre un détour, la puce remplace le message
   « Lien suivi · Retour ».
6. L'autorisation d'écrire est décidée par un **réducteur pur** : chaque
   déplacement produit un événement, le réducteur rend le nouveau mode et la
   position à écrire (ou rien). `persistPosition` n'est appelée que depuis le
   point unique qui applique ce résultat — jamais depuis une navigation.
7. Ouvrir une annotation ou un signet **pendant la narration** l'arrête, sans la
   relancer (sinon le démarrage du TTS adopterait aussitôt la note).
8. Les « 3 pages » sont mesurées par la pagination réelle, qui vit dans la
   composition (`ChapterPaginationState.kt:40-46`) : l'écran transmet les index
   de page dans l'intention de défilement. Changer de chapitre **vers l'avant**
   pendant un détour vaut adoption.
9. Après une mort du processus, la cible de la route n'est pas réappliquée
   (drapeau dans le `SavedStateHandle` du Lecteur) : réouverture sur la position
   engagée.

### Décisions dérivées (appliquent les règles ci-dessus — à contester si besoin)

- **Navigations explicites pendant un détour** (sommaire, recherche, chapitre
  précédent, phrase précédente/suivante, autre note) : le détour continue, le
  `returnAnchor` est conservé, la cible devient la nouvelle position (référence
  des 3 pages). **Chapitre suivant** : adoption (décision 8).
- **Ouverture sans cible** (restauration de la position engagée, VM:951) et
  **retour à l'ancre** : aucune écriture — la position est déjà engagée. Écrire
  de nouveau mettrait à jour `lastReadAt` et fausserait l'arbitrage de synchro
  (`SyncNowManager.kt:217`).
- **PDF** (page = chapitre) : l'adoption se fait à 3 pages au-delà de la cible
  (`chapterIndex ≥ cible + 3`), pas au premier changement de page.
- **Entrée en détour depuis le mode Normal dans le Lecteur** : la position
  affichée est d'abord engagée (vidage du débounce en attente), puis sert
  d'ancre. Ainsi l'ancre est exactement ce qui est en base.

### Proposition à valider : bouton Retour système

**PROPOSITION (non validée)** : en détour, un premier Retour système ramène à
l'ancre (comme la puce) ; le second quitte le Lecteur. La flèche de la barre du
haut quitte toujours directement. Tâche 7, à n'exécuter qu'après accord d'Issa.

## Interdictions

- Pas de contournement aval : ne jamais restaurer ou réécrire la position après
  coup (pas de « sauvegarder l'ancre puis la réécrire à la fermeture »). La
  cause — l'écriture inconditionnelle — est supprimée.
- Pas de puce ni de contrôle câblé à moitié : la puce n'apparaît que dans le
  commit qui câble aussi toutes ses sorties (tâche 4).
- Pas d'estimateur de pages : uniquement `ChapterPaginationState.pageIndexAt`
  (pagination mesurée par `TextMeasurer`).
- Pas de changement de schéma Room : le mode détour est éphémère (état du
  ViewModel + un booléen dans le `SavedStateHandle`).
- Aucun appel direct à `persistPosition` hors de `dispatchNavigation` à la fin
  du lot (vérifié par `grep`, tâche 2).
- Ne pas supprimer ni affaiblir les garde-fous K3 existants
  (`ReaderViewModelScrollPositionTest`, `ReaderViewModelNavigateToLocatorTest`).

## Tâches — une par commit

Avant chaque commit : `./gradlew :feature:reader:testDebugUnitTest
:feature:reader:checkArchitectureRules` (plus `:app:testDebugUnitTest
:app:checkArchitectureRules` pour les tâches 5 et 7, `:feature:library:…` si
touché), `bash scripts/check-no-emoji.sh`. Avant le push : `./gradlew build`.

### Tâche 1 — Ajoute le réducteur du mode de navigation

**Fichiers :** nouveau `feature/reader/src/main/kotlin/com/inktone/feature/reader/navigation/ReadingNavigation.kt`,
nouveau test `feature/reader/src/test/kotlin/com/inktone/feature/reader/navigation/ReadingNavigationReducerTest.kt`.

**Changement :** Kotlin pur (aucune dépendance Android ni Compose) :

```kotlin
data class ViewportPosition(val chapterIndex: Int, val sentenceIndex: Int)

sealed interface NavigationMode {
    data object Normal : NavigationMode
    data class Detour(val returnAnchor: Locator, val target: ViewportPosition) : NavigationMode
}

enum class ExplicitNavigationKind {
    RESTORE, RETURN_TO_ANCHOR, NEXT_CHAPTER, PREVIOUS_CHAPTER, TOC, SEARCH, SKIP_SENTENCE,
}

sealed interface NavigationEvent {
    /** Note, surlignage, signet ou renvoi interne. [current] = position affichée en mode Normal, null à l'ouverture. */
    data class OpenDetour(val target: ViewportPosition, val current: ViewportPosition?, val committed: Locator) : NavigationEvent
    /** Défilement ou page tournée. Index de page issus de ChapterPaginationState.pageIndexAt, null si non mesurés. */
    data class ViewportMoved(
        val position: ViewportPosition, val pageIndex: Int?, val detourTargetPageIndex: Int?, val isFixedPage: Boolean,
    ) : NavigationEvent
    data class ExplicitNavigation(val position: ViewportPosition, val kind: ExplicitNavigationKind) : NavigationEvent
    data object ReturnToAnchor : NavigationEvent
    data class TtsStarted(val position: ViewportPosition) : NavigationEvent
}

data class NavigationTransition(
    val mode: NavigationMode,
    val persist: ViewportPosition? = null,
    val persistImmediately: Boolean = true,
    val creditVisualProgress: Boolean = false,
    val navigateTo: Locator? = null,
)

object ReadingNavigationReducer {
    fun reduce(mode: NavigationMode, event: NavigationEvent): NavigationTransition
}
```

Table de transition, à implémenter telle quelle (`ADOPTION_PAGES = 3`) :

| Mode | Événement | Nouveau mode | `persist` | Immédiat | Crédit | `navigateTo` |
|---|---|---|---|---|---|---|
| Normal | `OpenDetour` | `Detour(committed, target)` | `current` (peut être null) | oui | non | — |
| Normal | `ViewportMoved` | Normal | `position` | **non** (débounce) | **oui** | — |
| Normal | `ExplicitNavigation(RESTORE / RETURN_TO_ANCHOR)` | Normal | null | — | non | — |
| Normal | `ExplicitNavigation(autre)` | Normal | `position` | oui | non | — |
| Normal | `ReturnToAnchor` | Normal | null | — | non | — |
| Normal | `TtsStarted` | Normal | null (l'ordonnanceur écrit, Orch:1016) | — | non | — |
| Détour | `OpenDetour` | `Detour(returnAnchor conservé, nouvelle target)` | null | — | non | — |
| Détour | `ViewportMoved` adoptant¹ | Normal | `position` | oui | non | — |
| Détour | `ViewportMoved` non adoptant | Détour inchangé | null | — | non | — |
| Détour | `ExplicitNavigation(NEXT_CHAPTER)` | Normal | `position` | oui | non | — |
| Détour | `ExplicitNavigation(PREVIOUS_CHAPTER / TOC / SEARCH / SKIP_SENTENCE)` | `Detour(returnAnchor conservé, target = position)` | null | — | non | — |
| Détour | `ExplicitNavigation(RESTORE / RETURN_TO_ANCHOR)` | Détour inchangé | null | — | non | — |
| Détour | `ReturnToAnchor` | Normal | null | — | non | `returnAnchor` |
| Détour | `TtsStarted` | Normal | `position` | oui | non | — |

¹ Adoptant si : `isFixedPage && position.chapterIndex >= target.chapterIndex + 3` ;
ou `!isFixedPage && position.chapterIndex > target.chapterIndex` ;
ou `!isFixedPage && position.chapterIndex == target.chapterIndex && pageIndex != null
&& detourTargetPageIndex != null && pageIndex - detourTargetPageIndex >= 3`.

**Tests (un `@Test` par ligne) :** chaque ligne de la table ; plus :
ancre conservée après deux `OpenDetour` successifs ; 2 pages au-delà = pas
d'adoption, 3 pages = adoption ; reculer de 5 pages = pas d'adoption ; index de
page null = pas d'adoption ; chapitre précédent en détour = pas d'adoption ;
PDF : +1 et +2 pages = pas d'adoption, +3 = adoption ; aucune transition depuis
Détour ne produit `persist` hors adoption (`TtsStarted`, `NEXT_CHAPTER`,
`ViewportMoved` adoptant) — test paramétré sur tous les événements.

**Avant :** aucun réducteur ; l'écriture est décidée par chaque fonction de navigation.
**Après :** `./gradlew :feature:reader:testDebugUnitTest --tests '*ReadingNavigationReducerTest'`
vert ; le fichier n'importe rien d'Android ni de Compose (`grep -n "^import android\|^import androidx" ReadingNavigation.kt` vide). Aucun changement de comportement de l'app.

### Tâche 2 — Fait décider toute écriture de position du Lecteur par le réducteur

**Fichiers :** `VM`, `UiState`, tests existants du Lecteur si leur construction change.

**Changement :**
- `UiState` : ajoute `val navigationMode: NavigationMode = NavigationMode.Normal` à `ReaderUiState`.
- `VM` : ajoute `private fun dispatchNavigation(event: NavigationEvent)` qui
  appelle `ReadingNavigationReducer.reduce(_state.value.navigationMode, event)`,
  écrit `navigationMode` dans l'état, puis applique `persist` :
  immédiat → annule `scrollPersistJob`, met `pendingPosition = null`, appelle
  `persistPosition` ; non immédiat → `schedulePositionPersist` (inchangé).
  Si `creditVisualProgress`, appelle `creditVisuallyReadSentences` ; sinon,
  après une adoption, appelle `resetVisualProgress` sur la position adoptée.
  `navigateTo` est traité à la tâche 4 (ignorer ici, jamais non nul en mode Normal).
- Remplace chaque appel direct de `persistPosition` par un événement :
  `applyNavigation` (VM:1283) reçoit un paramètre `event: (ViewportPosition) -> NavigationEvent`
  et appelle `dispatchNavigation(event(ViewportPosition(targetIndex, sentenceIndex)))` ;
  `navigateToLocator` le transmet. Appelants : restauration à l'ouverture
  (VM:951) → `RESTORE` ; `NavigateToLocator` (VM:442) → `TOC` provisoirement (devient `OpenDetour` en tâche 4) ;
  `GoToSearchResult` (VM:443) → `SEARCH` ; `ReturnFromLink` (VM:378) → `RETURN_TO_ANCHOR` (supprimé en tâche 8) ;
  `openTocEntry` → `TOC` ; `navigateToChapter` (VM:1399) reçoit un `kind`
  (`NEXT_CHAPTER` pour `NextChapter`, `PREVIOUS_CHAPTER` pour `PreviousChapter`,
  `TOC` pour `JumpToChapter` et le sommaire) ; `skipSentence` (VM:1837) → `SKIP_SENTENCE` ;
  `updateScrollPosition` (VM:532) → `ViewportMoved(pageIndex = null, detourTargetPageIndex = null, isFixedPage = false)`
  et ne crédite plus lui-même (le crédit vient du réducteur) ;
  `updatePageOffset` (VM:604) → `ViewportMoved(isFixedPage = true)`.
- `onCleared` (VM:2079) : inchangé — il ne vide que `pendingPosition`, qui
  n'existe que si le réducteur a demandé une écriture différée.
- L'auto-avance de chapitre pendant la narration (`syncDisplayToNarratedChapter`) n'écrit toujours pas (K3).

**Avant :** `grep -n "persistPosition(" VM` liste 7 appels (VM:505, 1283, 1399, 1837, 2079, + définition, + débounce).
**Après :** `grep -n "persistPosition(" VM` ne liste que la définition, `dispatchNavigation` et
`schedulePositionPersist`/`onCleared` (vidage du débounce). Toute la suite
`:feature:reader:testDebugUnitTest` reste verte **sans modifier une assertion**,
sauf une : la restauration à l'ouverture n'écrit plus (ajuster le test qui le
vérifierait, en le citant dans le message de commit). Ajouter
`ReaderViewModelNavigationModeTest` : en mode Normal, chapitre suivant, sommaire,
recherche, phrase suivante et défilement écrivent toujours (régression).

### Tâche 3 — Transmet les index de page réels avec le défilement

**Fichiers :** `UiState` (`ReaderIntent.UpdateScrollPosition`), `Screen` (Screen:620, Screen:1315), `VM` (`updateScrollPosition`).

**Changement :** `UpdateScrollPosition(sentenceIndex: Int, pageIndex: Int? = null, detourTargetPageIndex: Int? = null)`.
Aux deux émissions, l'écran calcule avec la pagination déjà disponible
(`pagination`, Screen:760, existante dans les deux modes) :
`pageIndex = pagination.pageIndexAt(chapterIndex, sentenceIndex)` ;
`detourTargetPageIndex = (mode as? Detour)?.target?.takeIf { it.chapterIndex == chapterIndex }?.let { pagination.pageIndexAt(it.chapterIndex, it.sentenceIndex) }`.
Si la pagination du chapitre n'est pas encore mesurée, passer `null` (jamais de valeur estimée).
`updateScrollPosition` transmet ces valeurs à `ViewportMoved`.

**Avant :** l'intention ne porte que l'index de phrase.
**Après :** test VM : `UpdateScrollPosition(i, pageIndex = 4, detourTargetPageIndex = 1)` en
mode Normal écrit comme avant (régression). Comportement de l'app inchangé
(aucun détour n'existe encore).

### Tâche 4 — Ouvre les notes et signets du Lecteur en détour, avec la puce de retour

**Fichiers :** `UiState`, `VM`, `Screen`, nouveau `feature/reader/src/main/kotlin/com/inktone/feature/reader/DetourReturnChip.kt`, tests VM.

**Changement :**
- `ReaderIntent` : ajoute `data class OpenInDetour(val locator: Locator) : ReaderIntent`
  et `data object ReturnToDetourAnchor : ReaderIntent`.
- Screen:1799-1800 : `onBookmarkClick` et `onAnnotationClick` envoient `OpenInDetour`.
- `VM`, `OpenInDetour` : arrête la narration de ce livre si elle tourne
  (`pausePlayback`) **sans la relancer** ; ancre = `currentLocatorOrNull()` ;
  navigue avec `event = { NavigationEvent.OpenDetour(target = it, current = ViewportPosition(chapitre, phrase affichés), committed = ancre) }`
  et le flash d'arrivée (`flashOnArrival = true`, même rendu que l'onglet Notes).
  Dans `applyNavigation`, la relance `if (wasPlaying) playCurrentSentence()` ne s'applique pas à ce chemin.
- `VM`, `ReturnToDetourAnchor` → `dispatchNavigation(ReturnToAnchor)` ; `dispatchNavigation`
  traite `navigateTo` : `navigateToLocator(locator, event = { ExplicitNavigation(it, RETURN_TO_ANCHOR) })`
  (aucune écriture : mode déjà Normal, `RETURN_TO_ANCHOR` n'écrit pas).
- `VM`, `playCurrentSentence` (VM:1638) : en tête, si le mode est Détour,
  `dispatchNavigation(TtsStarted(position affichée))` avant de démarrer.
- `VM`, crédit visuel : aucun crédit en détour (déjà garanti par le réducteur).
- `DetourReturnChip.kt` : pilule (`Surface`, forme pleine arrondie, couleur
  `ThemeColors.barSurface(resolvedTheme)`), icône `AppSymbol.ReadingNow`, texte
  sur une ligne avec ellipse : `"Revenir à votre lecture · $repère"`, où
  `repère` = titre du chapitre de l'ancre (`chapters[ancre.chapterIndex].title`, si non vide),
  sinon le pourcentage de l'ancre calculé par la **même** fonction que
  `bookProgression` (`UiState:233-255`, extraire `progressionAt(chapterIndex, charOffset)`
  et la faire utiliser par `bookProgression` — pas de second calcul).
  Cible tactile ≥ 48 dp, `Role.Button`, la description lue = le texte affiché.
  Tap → `ReturnToDetourAnchor`.
- `Screen` : la puce est affichée tant que `navigationMode is Detour`, en bas au
  centre, au-dessus de la ligne de statut (`StatusLineBar`, Screen:1598) et de la
  pilule TTS, avec les marges `navigationBars` ; visible que le HUD soit affiché ou masqué.

**Proposer avant d'implanter la puce** (mémoire « Proposer avant d'implanter ») :
capture de la maquette à Issa, accord, puis code.

**Tests (`ReaderViewModelDetourTest`) :** ouvrir une note → mode Détour, ancre =
position d'avant, **aucune écriture** (dépôt factice inchangé) ; défilement en
détour (2 pages) → aucune écriture, aucun mot crédité ; 3 pages → adoption,
position écrite = position affichée ; chapitre suivant → adoption ; seconde note
en détour → ancre d'origine conservée ; puce (`ReturnToDetourAnchor`) → position
affichée = ancre, mode Normal, aucune écriture ; `PlayCurrentSentence` en détour
→ mode Normal, position écrite ; note ouverte pendant la narration → narration
arrêtée et non relancée, aucune écriture ; `onCleared` en détour après défilement
→ aucune écriture.

**Avant :** ouvrir une note du panneau du Lecteur écrit sa position (VM:1283).
**Après :** tests verts ; sur appareil, scénarios 1 à 6 de la checklist.

### Tâche 5 — Ouvre en détour depuis l'onglet Notes, sans réappliquer la cible après une mort du processus

**Fichiers :** `app/.../Routes.kt` (`ReaderRoute`), `NavHost` (286-297, 529-539), `UiState` (`OpenPublication`), `VM`, tests VM.

**Changement :**
- `ReaderRoute` et `ReaderIntent.OpenPublication` : ajoute `val asDetour: Boolean = false`.
  `NavHost` `BookmarksRoute` (529-539) passe `asDetour = true` ; la recherche
  globale (NavHost:351-357) reste `false` (hors périmètre).
- `VM` : ajoute au constructeur `private val savedStateHandle: SavedStateHandle = SavedStateHandle()`
  (Hilt l'injecte ; le défaut garde les tests existants inchangés).
  Clé `KEY_ROUTE_TARGET_APPLIED = "reader.routeTargetApplied"`.
  Dans `OpenPublication` : si `savedStateHandle[KEY] == true`, ignorer la cible et `asDetour`
  (ouverture sur la position engagée). Sinon, après application de la cible, écrire `true`.
- `openPublication` avec `asDetour` : ancre = `restored?.locator` (position
  engagée lue VM:796) ; si ce livre est en narration, l'arrêter sans relancer
  (ne pas rejoindre, VM:944) ; naviguer avec `OpenDetour(target, current = null, committed = ancre)`.
  Si `restored == null` (livre jamais ouvert), ouvrir normalement sur la cible
  sans détour (aucune position à protéger) — ce cas ne fait pas de puce.

**Tests :** `OpenPublication(asDetour = true, cible)` → Détour, position en base
inchangée ; même intention avec `SavedStateHandle(mapOf(KEY to true))` → mode
Normal, position affichée = position engagée, aucune écriture ; `asDetour = false`
(recherche) → comportement actuel (écrit).

**Avant :** l'onglet Notes écrase la position, et la pile restaurée après une mort
du processus réapplique la cible (NavHost:286).
**Après :** tests verts ; scénarios 7 à 9 de la checklist.

### Tâche 6 — Ne compte plus un changement de réglage comme une lecture

**Fichiers :** `VM` (`setOverrides`, VM:660), test `ReaderViewModelOverrideTest`.

**Changement :** `baseState.copy(overrides = overrides)` sans toucher `lastReadAt`
(la création d'un état absent garde son `lastReadAt` initial). Sinon un réglage
modifié pendant un détour ferait croire à la synchro que le local a bougé
(`SyncNowManager.kt:217`) et déclencherait un faux conflit.

**Avant :** `setOverrides` met `lastReadAt` à l'instant présent.
**Après :** test : `lastReadAt` inchangé après `SetOverrides` sur un état existant ;
`:feature:reader:testDebugUnitTest` et `:data:testDebugUnitTest` verts.

### Tâche 7 — PROPOSITION : le Retour système ramène d'abord à l'ancre

**À n'exécuter qu'après accord explicite d'Issa sur la proposition.**

**Fichiers :** `Screen`.
**Changement :** `BackHandler(enabled = state.navigationMode is NavigationMode.Detour) { viewModel.onIntent(ReaderIntent.ReturnToDetourAnchor) }`.
En mode Normal, le Retour système garde le comportement par défaut (NavHost:95-106).
La flèche de la barre du haut (`onBack`) reste inchangée.
**Avant :** Retour en détour quitte le Lecteur.
**Après :** scénario 10 de la checklist ; test Compose si le module en a l'outillage, sinon vérification appareil seule (le dire dans le commit).

### Tâche 8 — Fusionne le retour de lien dans le détour

**Fichiers :** `UiState` (`linkReturn`, `ReturnFromLink`, `DismissLinkReturn`), `VM` (370-380), `Screen` (290-305), `ReaderViewModelNavigateToLocatorTest`.

**Changement :** `OpenLink` ouvre la cible avec `OpenDetour` (ancre = position
affichée, comme la tâche 4) au lieu de poser `linkReturn`. Supprime `linkReturn`,
`ReturnFromLink`, `DismissLinkReturn` et le message « Lien suivi » : la puce
assure le retour. Le cas « ancre introuvable dans le chapitre courant, on ne
bouge pas » (`stayIfAnchorMissingInCurrentChapter`) reste inchangé et
n'ouvre pas de détour. Les notes de bas de page (fenêtre, `OpenFootnote`) ne
sont pas concernées.

**Avant :** suivre un lien écrit sa cible comme position ; « Retour » réécrit l'origine.
**Après :** `grep -rn "linkReturn\|ReturnFromLink" feature/reader/src` vide ; les
tests de lien de `ReaderViewModelNavigateToLocatorTest` vérifient désormais :
lien → Détour, aucune écriture, puce → origine ; scénario 11 de la checklist.

## Vérification sur appareil (Vivo V2206, Funtouch OS)

Utiliser un **livre de test**, pas un livre en cours d'Issa (jusqu'à la tâche 4,
ouvrir une note écrase encore la position). Relever la position engagée par la
carte « Reprendre » et le pourcentage de la Bibliothèque.

1. Livre à X %. Panneau du Lecteur → ouvrir une note plus loin : la page de la
   note s'affiche avec le flash et la puce « Revenir à votre lecture · <chapitre> ».
   Quitter le Lecteur : la Bibliothèque affiche toujours X %.
2. Même départ, appuyer sur la puce : retour exact à la phrase d'avant, puce disparue.
3. Ouvrir une note, tourner 2 pages : la puce reste. 3e page : la puce disparaît ;
   quitter et rouvrir : reprise sur la page atteinte. Refaire en mode défilement.
4. Ouvrir une note, démarrer la lecture à voix haute : la puce disparaît ;
   quitter, rouvrir : reprise là où la narration est arrivée.
5. Ouvrir une note, puis une seconde note : la puce ramène à la position d'avant
   la **première** note.
6. Narration en cours, ouvrir une note : la narration s'arrête et ne repart pas ;
   la puce ramène à la position engagée.
7. Onglet Notes → ouvrir un surlignage, puis un signet : mêmes résultats que 1, 2 et 3.
8. Onglet Notes → ouvrir une note, fermer l'app depuis les apps récentes,
   relancer, rouvrir le livre : reprise à X %.
9. Mort réelle du processus : onglet Notes → ouvrir une note, mettre l'app en
   arrière-plan, `adb shell am kill com.inktone.app`, revenir à l'app : le Lecteur
   se rouvre sur la position engagée (X %), sans puce. *(Funtouch OS supprime en
   général la tâche au balayage des apps récentes : seul `am kill` simule la mort
   avec restauration de la pile — à confirmer à ce scénario.)*
10. *(Si la tâche 7 est validée)* En détour, Retour système : retour à l'ancre ;
    second Retour : sortie du Lecteur.
11. Suivre un renvoi interne (lien vers une note de fin) : puce, retour exact à l'origine.
12. Synchro entre deux appareils (V2206 et une seconde installation sur le même
    compte Drive) : sur A, ouvrir une note et y rester, lancer « Synchroniser
    maintenant » ; sur B, synchroniser : la position de B ne bouge pas et aucune
    feuille de conflit n'apparaît sur aucun des deux. Puis sur A, adopter
    (3 pages), synchroniser A puis B : B adopte la nouvelle position sans conflit.
13. Statistiques : 5 min passées en détour apparaissent dans le temps de lecture
    du jour ; les mots lus et la progression du livre ne bougent pas.
14. Régression : défilement normal, chapitre suivant, sommaire, recherche dans le
    livre écrivent toujours la position (rouvrir le livre après chacun).

## Hors périmètre (constaté au diagnostic)

- Sommaire et recherche écrivent toujours la position en mode Normal : c'est le
  comportement voulu ici ; à rediscuter dans un lot dédié s'ils doivent aussi
  devenir des détours.
- `ReaderViewModel` (2 331 lignes) n'a pas de réducteur pur global ; ce lot n'en
  extrait que la navigation.
