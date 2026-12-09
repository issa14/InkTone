# ADR-033 : Catalogues sites web, en vue web intégrée

**Status :** Accepted
**Date :** 2026-12-09

## Context

ADR-023 a borné les catalogues en ligne à OPDS 1.2. Or plusieurs
bibliothèques francophones de livres libres n'ont pas de flux OPDS : la
Bibliothèque électronique du Québec (`beq.ebooksgratuits.com`) ou
`bouquineux.com` ne servent que des pages HTML, vérifié le 2026-12-09 (aucune
balise `<link … opds-catalog>`). D'autres refusent les clients HTTP
(Gallica, Gutenberg : 403) mais s'ouvrent dans un navigateur.

Le lot Catalogues web (plan `docs/execution/PLAN_CATALOGUES_WEB_V1_V2.md`)
veut pouvoir ajouter ces sites à « Catalogues en ligne » et importer les
livres qu'on y télécharge.

## Decision

Un catalogue a une nature, `CatalogKind` : `OPDS` (flux parcouru nativement,
ADR-023 inchangé) ou `WEB` (site parcouru dans une `WebView`).

- **Détection à l'ajout** : l'adresse est sondée (`DetectCatalogUseCase`). Un
  flux OPDS, ou une page qui en annonce un par `<link>`, donne un catalogue
  OPDS ; toute autre page, ou un refus d'accès 403 au client HTTP, un site web.
  La nature se corrige ensuite à la main.
- **Vue web** (`WebCatalogScreen`, `feature:opds`) : le site tel quel sous une
  barre sobre (titre, domaine, actualiser, ouvrir dans le navigateur). L'accès
  aux fichiers et aux contenus de l'appareil est fermé ; seules les adresses
  `http(s)` s'ouvrent dans la vue. JavaScript reste actif : les sites en ont
  besoin.
- **Téléchargements** : ceux que la page déclenche sont interceptés. Un EPUB,
  PDF ou TXT passe par le même worker que les livres OPDS
  (`OpdsDownloadWorker`), donc par le même pipeline d'import (K7, K6) ; tout
  autre format est refusé avec un message qui nomme les formats lus.
- **Aucun contournement** : ni CAPTCHA, ni protection anti-robot, ni paywall
  ne sont contournés par un client HTTP. Dans la vue web, c'est l'utilisateur
  qui agit sur la page.

## Rationale

La vue web est le seul repli universel : elle ouvre n'importe quel site, y
compris ceux qui exigent JavaScript ou une connexion, sans écrire un
connecteur par site. Réutiliser le worker OPDS garde un seul chemin
d'import. Les connecteurs HTML natifs (V2 du plan) viendront par-dessus pour
les sites à structure stable, la vue web restant le repli.

## Consequences

- `opds_catalogs` porte une colonne `kind` (MIGRATION_58_59).
- `feature:opds` contient une `WebView` : sa configuration de sécurité est
  celle décrite ci-dessus, à revoir à toute évolution de l'écran.
- Les sites qui lient le téléchargement à une session (cookie, `Referer`)
  demandent que le worker reprenne le contexte de la page : tâche 1.6 du plan.
- OPDS 2.0 (JSON) reste hors périmètre au sens d'ADR-023 jusqu'à la V2 du
  plan, qui devra amender cet ADR-là.

## Alternatives Considered

- **Ouvrir le site dans le navigateur du téléphone** : rejeté. Le fichier
  atterrirait dans Téléchargements, à importer à la main ; l'intérêt est
  justement de verser le livre dans la bibliothèque d'un geste.
- **Un connecteur HTML par site, sans vue web** : rejeté comme seule voie,
  chaque site demandant un analyseur à maintenir ; retenu en complément (V2).
- **Onglets personnalisés (Custom Tabs)** : rejeté, ils ne permettent pas
  d'intercepter les téléchargements.
