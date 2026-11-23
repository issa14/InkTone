package com.inktone.domain.service

/**
 * Planifie en tâche de fond la construction de la pré-analyse d'un livre
 * (`PreAnalyzePublicationUseCase`), quand son ouverture constate qu'elle est
 * absente ou périmée : le chapitre affiché est analysé directement, le reste
 * du livre le sera pour les ouvertures suivantes.
 *
 * Idempotent par livre : une demande pendant que la même construction est
 * planifiée ou en cours n'en lance pas une seconde.
 */
fun interface PreAnalysisScheduler {
    fun schedulePreAnalysis(publicationId: String)
}
