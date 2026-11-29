# Lot Résilience Edge — survivre aux changements du service sans republier

Branche proposée : `lot-edge-resilience` (depuis `main`).
Contexte : ADR-024 (Edge, moteur cloud optionnel, API non officielle).

## Constat

- Les réglages du protocole sont figés dans `EdgeTtsClient.kt:81-85` (jeton client,
  `Sec-MS-GEC-Version`, URL) et `:243-249` (User-Agent, Origin). Ils sont identiques
  à la référence `edge-tts` au 2026-11-29 (`constants.py` : `2-143.0.3650.75`,
  même jeton, même URL).
- La seule panne connue (`d4e7333e`, 403) venait d'un changement d'**algorithme**
  du jeton `Sec-MS-GEC` (v1 → v2). Aucune configuration à distance ne l'aurait
  évitée ; télécharger du code de calcul est écarté (politique Play, surface
  d'attaque).
- Le jeton dépend de l'heure du téléphone (fenêtre de 5 min). `edge-tts` corrige un
  décalage d'horloge : sur un 403 au handshake, il lit l'en-tête `Date` de la
  réponse, ajoute l'écart à une correction globale au processus, et retente **une**
  fois (`drm.py`, `handle_client_response_error` ; `communicate.py`, `drm_retried`).
  Notre client traite tout 403 comme permanent, sans retry
  (`EdgeTtsClientTest.erreur_permanente_ne_declenche_pas_de_retry`) : un téléphone
  à l'heure fausse de plus de quelques minutes n'a jamais Edge.
- Quand le service casse, rien ne le dit à l'utilisateur : chaque phrase tente Edge
  puis se replie hors ligne.

## Paliers

### Palier 1 — Correction du décalage d'horloge

1. `EdgeTtsClient` : sur un échec de handshake **403** portant un en-tête `Date`
   lisible, ajouter `date serveur − date client corrigée` à une correction
   d'horloge partagée (singleton, en mémoire), puis retenter **une seule fois**,
   hors du compteur des erreurs transitoires et dans le même budget de 20 s.
   Sans `Date`, ou au second 403 : erreur permanente, comme aujourd'hui.
2. `generateSecMsGec()` utilise l'heure corrigée.
3. Tests MockWebServer : 403 avec `Date` décalée d'une heure, puis 101 → succès, et
   le second handshake porte le jeton de l'heure serveur ; 403 sans `Date` → un seul
   essai (le test existant reste vrai) ; deux 403 → deux essais, pas trois.

Commit : `Corrige le décalage d'horloge du jeton Edge sur un refus 403`.

Vérification sur appareil : régler l'heure du téléphone à +1 h (heure manuelle),
lire avec Vivienne : Edge parle, sans repli hors ligne.

### Palier 2 — État du service publié à distance

Un petit fichier JSON public, lu au plus une fois par jour quand Edge est la voix
choisie, mis en cache ; les valeurs du code restent le repli permanent.

```json
{
  "schema": 1,
  "edge": {
    "enabled": true,
    "message": null,
    "secMsGecVersion": "2-143.0.3650.75",
    "chromiumVersion": "143.0.3650.75"
  }
}
```

1. `enabled = false` : l'app n'essaie plus Edge (repli hors ligne direct, sans les
   tentatives réseau phrase par phrase) et affiche `message` une fois dans le Lecteur
   (« Voix en ligne momentanément indisponible, une mise à jour arrive »).
2. `secMsGecVersion`, `chromiumVersion` (User-Agent) : seules valeurs surchargeables,
   validées par motif (`^2-\d+(\.\d+){3}$`, `^\d+(\.\d+){3}$`) ; toute valeur
   invalide est ignorée. Le jeton client et l'URL **ne sont pas** surchargeables :
   une URL modifiable enverrait le texte des livres ailleurs.
3. Contrat dans le domaine (`EdgeServiceStatus`), lecture et cache dans
   `infrastructure/tts` (OkHttp `@EdgeTts` déjà là, cache DataStore ou fichier),
   aucun appel réseau si la voix choisie n'est pas Edge (ADR-003, offline-first).
4. ADR-024 : ajouter la décision (fichier d'état distant, champs bornés, pas de code
   téléchargé) et l'alternative écartée (script de calcul du jeton, serveur relais).

Commit : `Lit l'état du service Edge publié à distance`.

**Décision d'Issa avant ce palier :** où héberger le fichier. Le dépôt est public :
`raw.githubusercontent.com/issa14/InkTone/main/remote/edge-status.json` ne coûte
rien, mais chaque changement passe par un commit sur `main`. Un gist public se
modifie depuis le navigateur, hors historique du projet.

### Hors code — surveillance

- Sur GitHub, `rany2/edge-tts` → Watch → Custom → Releases : chaque changement du
  jeton y est publié, souvent avant que les utilisateurs ne le voient.

## Vérification

Avant chaque commit : `:infrastructure:tts:testDebugUnitTest
:infrastructure:tts:checkArchitectureRules` (plus `:domain:test` et le module qui
affiche le message au palier 2). Avant push : `./gradlew build`.
