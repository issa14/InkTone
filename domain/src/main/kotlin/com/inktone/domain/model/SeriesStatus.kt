package com.inktone.domain.model

/**
 * Statut d'appartenance d'un nom à une vraie série.
 *
 * [IGNORED] : catégorie générique (« Littérature », « Romans »), retirée de l'écran Séries.
 * [SUSPICIOUS] : forme de nom de personne ou nom d'auteur, montrée à part (« À vérifier »).
 * [VALID] : série retenue. Une entrée [SUSPICIOUS] qui porte plusieurs tomes distincts est
 * requalifiée en [VALID] au regroupement ([SeriesGrouping]).
 *
 * Aucun statut ne supprime la donnée : le nom brut reste dans `Publication.seriesName`.
 */
enum class SeriesStatus { VALID, SUSPICIOUS, IGNORED }
