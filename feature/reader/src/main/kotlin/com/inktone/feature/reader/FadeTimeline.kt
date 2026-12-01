package com.inktone.feature.reader

/** Valeur visée par un fondu de [FadeTimeline] et sa durée. */
internal data class FadeTarget(val value: Float, val durationMs: Int)

/**
 * Fondus simultanés, un par plage de texte. Aucune dépendance à Compose : l'heure est
 * fournie par l'appelant, donc testable sans appareil.
 */
internal class FadeTimeline {

    private class Track(val from: Float, val to: Float, val startNanos: Long, val durationNanos: Long) {
        fun valueAt(nanos: Long): Float {
            if (durationNanos <= 0L) return to
            val x = ((nanos - startNanos).toFloat() / durationNanos).coerceIn(0f, 1f)
            // Montée douce aux deux bouts ; descente rapide puis traînante.
            val eased = if (to > from) x * x * (3f - 2f * x) else 1f - (1f - x) * (1f - x)
            return from + (to - from) * eased
        }

        fun isRunningAt(nanos: Long): Boolean = from != to && nanos - startNanos < durationNanos
    }

    private val tracks = LinkedHashMap<IntRange, Track>()

    val isEmpty: Boolean get() = tracks.isEmpty()

    /**
     * Vise [targets] à partir de l'instant [nanos] ; toute plage absente s'éteint en
     * [fadeOutMs]. Une plage visée reprend la valeur des plages qu'elle recouvre, qui
     * disparaissent : deux plages vivantes ne se chevauchent jamais, et un mot annoncé
     * avec sa ponctuation ne retombe pas à zéro quand il devient le mot prononcé.
     */
    fun retarget(targets: Map<IntRange, FadeTarget>, fadeOutMs: Int, nanos: Long) {
        val previous = LinkedHashMap(tracks)
        tracks.clear()
        for ((range, track) in previous) {
            if (targets.keys.any { it.overlaps(range) }) continue
            val value = track.valueAt(nanos)
            // Une extinction en cours garde son allure, elle n'est pas relancée à chaque mot.
            val next = if (track.to == 0f) track else Track(value, 0f, nanos, fadeOutMs * NANOS_PER_MS)
            if (next.valueAt(nanos) > 0f) tracks[range] = next
        }
        for ((range, target) in targets) {
            val same = previous[range]
            tracks[range] = if (same != null && same.to == target.value) {
                same
            } else {
                val inherited = previous.filterKeys { it.overlaps(range) }.values.maxOfOrNull { it.valueAt(nanos) } ?: 0f
                Track(inherited, target.value, nanos, target.durationMs * NANOS_PER_MS)
            }
        }
    }

    fun isRunningAt(nanos: Long): Boolean = tracks.values.any { it.isRunningAt(nanos) }

    fun forEach(nanos: Long, action: (range: IntRange, value: Float) -> Unit) {
        for ((range, track) in tracks) {
            val value = track.valueAt(nanos)
            if (value > 0f) action(range, value)
        }
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}

internal fun IntRange.overlaps(other: IntRange): Boolean = first <= other.last && other.first <= last
