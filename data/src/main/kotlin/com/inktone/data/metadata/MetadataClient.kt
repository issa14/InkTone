package com.inktone.data.metadata

import javax.inject.Qualifier

/** Client HTTP des métadonnées en ligne, distinct de ceux d'OPDS et de la synchronisation. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class MetadataClient
