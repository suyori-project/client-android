package io.suyori.core

import kotlin.math.min

/** Union of source-time ranges traversed by a running decoder. Seeks and replayed ranges do not add coverage. */
class PlaybackCoverage {
    private val ranges = mutableListOf<LongRange>()

    fun record(startMillis: Long, endMillis: Long) {
        if (startMillis < 0 || endMillis <= startMillis) return
        var start = startMillis
        var end = endMillis
        val iterator = ranges.iterator()
        while (iterator.hasNext()) {
            val range = iterator.next()
            if (range.first <= end && range.last >= start) {
                start = minOf(start, range.first)
                end = maxOf(end, range.last)
                iterator.remove()
            }
        }
        ranges.add(start..end)
    }

    /** Match Core's completion threshold without treating a jump into the credits as a full watch. */
    fun completed(durationMillis: Long): Boolean {
        if (durationMillis <= 0) return false
        val watched = ranges.sumOf { (min(durationMillis, it.last) - it.first).coerceAtLeast(0) }
        return watched.toDouble() / durationMillis >= 0.85
    }
}
