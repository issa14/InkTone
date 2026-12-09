# Plan d'exécution — Catalogues Web & Connecteurs HTML (V1 + V2)

> **Contexte :** Permettre d'ajouter et de parcourir des sites sans flux OPDS natif (ex. `bouquineux.com`, Bibliothèque électronique du Québec `beq.ebooksgratuits.com`, Gallica, etc.) depuis l'écran **Catalogues en ligne** (`feature/opds`), tout en préservant les invariants d'architecture d'InkTone (`CLAUDE.md`).

---

## Règles non négociables à respecter

- **Architecture :** `Presentation -> Application -> Domain <- Data <- Infrastructure`. Aucune dépendance Android/Room/Compose dans `domain/`.
- **MVI strict :** état immuable unique, intents explicites, effets ponctuels (`Channel`).
- **Base de données :** toute modification de schéma Room (`InkToneDatabase`) incrémente la version et inclut sa `Migration` + un test `MigrationTestHelper` dans `DatabaseMigrationTest.kt` dans le même commit. Aucun `fallbackToDestructiveMigration`.
- **UI & Design System :**
  - Icônes via `AppIcon(AppSymbol.*)` uniquement (`scripts/check-icon-family.sh`).
  - Espacements via `InkToneSpacing.*` (`scripts/check-no-spacing-literal.sh`).
  - Typographie via `MaterialTheme.typography.*`, sans `FontWeight` littéral (`scripts/check-no-font-weight.sh`).
  - Aucun texte UI en dur : toutes les chaînes dans `values/strings.xml` et `values-fr/strings.xml` (`scripts/check-no-hardcoded-ui-text.sh`).
  - Aucun emoji (`scripts/check-no-emoji.sh`).
- **Sécurité / Anti-bot :** ne jamais tenter de contourner un CAPTCHA, Cloudflare Turnstile ou paywall dans un client HTTP/parseur ; en WebView, l'utilisateur interagit directement si le site le demande.

---

## V1 — Sites Web en WebView avec interception de téléchargements + Autodécouverte OPDS

### Objectif V1
Permettre à l'utilisateur d'ajouter n'importe quel site web de livres (ex. `bouquineux.com`, `beq.ebooksgratuits.com`) dans **Catalogues en ligne**, de le parcourir dans une WebView intégrée épurée (« silent chrome »), et d'importer automatiquement tout fichier `.epub`, `.pdf` ou `.txt` cliqué dans la bibliothèque InkTone.

### Tâche 1.1 — Modèle de domaine : type de catalogue (`OPDS` vs `WEB`)
- **Fichier :** `domain/src/main/kotlin/com/inktone/domain/model/OpdsCatalog.kt`
- Ajouter `enum class CatalogKind { OPDS, WEB }` (ou `CatalogSourceType`).
- Ajouter `val kind: CatalogKind = CatalogKind.OPDS` à `OpdsCatalog`.
- Vérifier `AddCatalogUseCase` / `UpdateCatalogUseCase` pour propager `kind`.

### Tâche 1.2 — Base de données Room : colonne `kind` sur `opds_catalogs`
- **Fichiers :**
  - `infrastructure/database/src/main/kotlin/com/inktone/infrastructure/database/entity/CatalogEntity.kt` : ajouter `val kind: String = "OPDS"`.
  - `infrastructure/database/src/main/kotlin/com/inktone/infrastructure/database/InkToneDatabase.kt` : incrémenter `version` (N -> N+1).
  - `infrastructure/database/src/main/kotlin/com/inktone/infrastructure/database/Migrations.kt` : ajouter `MIGRATION_N_N1` (`ALTER TABLE opds_catalogs ADD COLUMN kind TEXT NOT NULL DEFAULT 'OPDS'`).
  - `infrastructure/database/src/main/kotlin/com/inktone/infrastructure/database/di/DatabaseModule.kt` : enregistrer la migration.
  - `infrastructure/database/src/androidTest/.../DatabaseMigrationTest.kt` : ajouter le test `MigrationTestHelper` vérifiant que les catalogues existants reçoivent `kind = 'OPDS'`.
  - Mapper dans `data/` : mapper `kind` entre `CatalogEntity` et `OpdsCatalog` (fallback défensif vers `CatalogKind.OPDS` si valeur inconnue).

### Tâche 1.3 — Autodécouverte OPDS à l'ajout d'une URL
- **Fichier :** `infrastructure/opds/` (nouveau service ou méthode dans `OpdsHttpClient` / `OpdsDiscoveryService`) + `domain/src/main/kotlin/com/inktone/domain/service/`.
- Lorsqu'un utilisateur ajoute une URL :
  1. Si l'URL répond en XML OPDS (`application/atom+xml`, `<feed` ou OPDS 2.0 JSON) → enregistrer en `CatalogKind.OPDS`.
  2. Si l'URL répond en `text/html`, inspecter le `<head>` (via Jsoup ou regex légère) à la recherche d'une balise `<link rel="related" ... type="application/atom+xml;profile=opds-catalog">` (ou `type="application/opds+json"`). Si trouvée, résoudre l'URL relative et proposer/utiliser le flux OPDS découvert.
  3. Sinon → proposer ou basculer automatiquement en `CatalogKind.WEB` (ou laisser le choix explicite dans la feuille d'ajout : *Catalogue OPDS* / *Site web*).

### Tâche 1.4 — UI d'ajout / édition de catalogue
- **Fichiers :** `feature/opds/src/main/kotlin/com/inktone/feature/opds/CatalogDashboardScreen.kt`, `OpdsUiState.kt`, `OpdsViewModel.kt`.
- Dans la feuille modale d'ajout/édition :
  - Sélecteur discret de type : **Catalogue OPDS** / **Site web** (ou détection auto avec option manuelle).
  - Sur la liste des catalogues, badge discret pour distinguer un site web d'un flux OPDS.
  - Pré-remplissage ou suggestions optionnelles (ex. lien rapide d'exemple dans l'état vide ou aide contextuelle, sans imposer de catalogues tiers codés en dur si contraire à la politique produit).

### Tâche 1.5 — Écran `WebCatalogScreen` (WebView intégrée + interception)
- **Fichiers :** `feature/opds/src/main/kotlin/com/inktone/feature/opds/WebCatalogScreen.kt` (et navigation dans `app/Routes.kt` + `InkToneNavHost.kt`, ou état intégré dans `OpdsViewModel`).
- **Fonctionnalités de la WebView :**
  - `TopAppBar` sobre (`inkToneTopAppBarColors`) : bouton Retour, titre de la page courante + domaine, bouton Rafraîchir, bouton Ouvrir dans le navigateur externe (`Intent.ACTION_VIEW`).
  - `BackHandler` : recule dans l'historique de la WebView (`webView.canGoBack()`) avant de fermer l'écran.
  - Barre de progression fine en haut pendant le chargement (`LinearProgressIndicator`).
  - **Sécurité WebView :** désactiver `allowFileAccess`, `allowContentAccess`, limiter la navigation aux schémas `http://` et `https://`.
  - **Interception des téléchargements :**
    - `webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ -> ... }` :
      - Vérifier si le fichier est un format supporté par InkTone : extension `.epub`, `.pdf`, `.txt` (via URL ou `contentDisposition`) ou MIME `application/epub+zip`, `application/pdf`, `text/plain`.
      - Déclencher `OpdsDownloadScheduler.enqueue(acquisitionHref = url, catalogId = catalogId, bookTitle = inferredTitle)` (ou si l'URL nécessite des cookies de session de la WebView, transmettre le header `Cookie` via `CookieManager.getInstance().getCookie(url)` au worker de téléchargement !).
      - Afficher un Snackbar InkTone : *« Téléchargement lancé… »* puis réutiliser `OpdsDownloadObserver` pour afficher *« Ajouté à la bibliothèque — Lire »*.
    - Pour les autres formats non supportés (ex. `.mobi`, `.azw3`), afficher un message clair expliquant les formats pris en charge (`EPUB, PDF, TXT`).

### Tâche 1.6 — Support des cookies / User-Agent dans le worker de téléchargement (si nécessaire)
- **Fichiers :** `domain/src/main/kotlin/com/inktone/domain/service/OpdsDownloadScheduler.kt` / `infrastructure/worker/`.
- Certaines bibliothèques web (ex. téléchargement après redirection ou session) vérifient le `Cookie` ou le `Referer`.
- Permettre de passer optionnellement `refererUrl: String?` et `cookies: String?` (ou lire `CookieManager` côté Android dans le worker si `catalogKind == WEB`).

### Tâche 1.7 — Tests & vérifications V1
- Tests unitaires `OpdsViewModelTest` (ouverture d'un `CatalogKind.WEB`, interception d'URL `.epub`/`.pdf`/`.txt`, rejet d'extension non supportée).
- Tests unitaires autodétection `<link>` OPDS dans `infrastructure/opds`.
- Test de migration Room dans `DatabaseMigrationTest.kt`.
- Exécution des scripts `scripts/check-*.sh`.

---

## V2 — Connecteurs HTML natifs (ex. Bibliothèque électronique du Québec) + OPDS 2.0

### Objectif V2
Offrir une expérience **100 % native** (UI InkTone uniforme, recherche intégrée, couvertures, zéro rendu web) pour les bibliothèques HTML publiques à structure stable (en premier lieu la **BEQ**), tout en gardant la WebView V1 comme repli universel.

### Tâche 2.1 — Parseur composite & registre de connecteurs HTML
- **Fichiers :** `infrastructure/opds/src/main/kotlin/com/inktone/infrastructure/opds/`
- Renommer ou encapsuler `XmlOpdsFeedParser` derrière un `CompositeFeedParser : OpdsFeedParser` :
  - Si `xml` commence par `<` (Atom/OPDS) → `XmlOpdsFeedParser`.
  - Si JSON OPDS 2.0 (`application/opds+json`) → `Opds2JsonFeedParser` (tâche 2.3).
  - Si HTML d'un domaine supporté (`beq.ebooksgratuits.com`, etc.) → `HtmlCatalogAdapter` correspondant.
- Interface interne propre dans `infrastructure/opds` :
  ```kotlin
  interface HtmlCatalogAdapter {
      fun supports(url: String): Boolean
      fun parse(html: String, baseUrl: String): OpdsParseResult
  }
  ```

### Tâche 2.2 — Connecteur natif Bibliothèque électronique du Québec (BEQ)
- **Fichier :** `infrastructure/opds/src/main/kotlin/com/inktone/infrastructure/opds/BeqHtmlAdapter.kt`
- Utiliser **Jsoup** (déjà disponible dans le projet) pour parser les pages statiques de `beq.ebooksgratuits.com` :
  - Page d'accueil / index alphabétique → `OpdsItem.Navigation` (lettres / collections).
  - Page d'auteur ou de liste → `OpdsItem.Book` (titre, auteur, lien `.epub` prioritaire sinon `.pdf`).
  - Recherche : filtrage ou requête sur l'index BEQ.
- **Fallback gracieux :** si le parsing HTML échoue ou retourne 0 items sur une structure inattendue, `OpdsViewModel` propose un bouton *« Ouvrir en mode site web »* qui bascule sur la WebView V1 sur la même URL.

### Tâche 2.3 — Support OPDS 2.0 (JSON)
- **Fichier :** `infrastructure/opds/src/main/kotlin/com/inktone/infrastructure/opds/Opds2JsonFeedParser.kt`
- Parser les flux OPDS 2.0 (`publications`, `navigation`, `links` avec `rel: "http://opds-spec.org/acquisition"`, `next`, `search`) avec `kotlinx.serialization` (déjà présent dans le projet).
- Ouvre l'accès aux catalogues modernes (Standard Ebooks, etc.).

### Tâche 2.4 — Tests V2
- Fixtures HTML réelles (anonymisées/minimales) dans `infrastructure/opds/src/test/resources/` pour `BeqHtmlAdapterTest`.
- Fixtures JSON dans `infrastructure/opds/src/test/resources/` pour `Opds2JsonFeedParserTest`.
- Vérification complète : `./gradlew testDebugUnitTest` + `scripts/check-*.sh`.
