package io.suyori.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackCoverageTest {
    @Test
    fun countsOnlyUniqueWatchedTime() {
        val coverage = PlaybackCoverage()
        coverage.record(0, 10_000)
        coverage.record(95_000, 100_000)
        repeat(10) { coverage.record(0, 10_000) }
        assertFalse(coverage.completed(100_000))
        coverage.record(20_000, 90_000)
        assertTrue(coverage.completed(100_000))
        assertFalse(coverage.completed(0))
    }
}
