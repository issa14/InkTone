package com.inktone.domain.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Secousse du téléphone : prolonge le minuteur de sommeil sans rallumer l'écran. */
interface ShakeGesture {
    /** Émet à chaque secousse franche ; le capteur n'est écouté que pendant la collecte. */
    fun shakes(): Flow<Unit>

    /** Confirme d'une courte vibration qu'une secousse a été prise en compte. */
    fun confirm()

    companion object {
        /** Aucun capteur : jamais de secousse. */
        val None: ShakeGesture = object : ShakeGesture {
            override fun shakes(): Flow<Unit> = emptyFlow()
            override fun confirm() = Unit
        }
    }
}
