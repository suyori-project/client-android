package io.suyori.core

import kotlin.test.Test
import kotlin.test.assertFailsWith

class PlayerCapabilitiesTest {
    @Test
    fun rejectMissingOrContradictoryHardwareResults() {
        val probe = DecoderProbe(listOf("h264"), listOf("aac"), 720, 8, 2)
        assertFailsWith<IllegalArgumentException> { probe.copy(maxBitDepth = 10) }
        assertFailsWith<IllegalArgumentException> { probe.copy(videoCodecs = emptyList()) }
        assertFailsWith<IllegalArgumentException> { probe.copy(audioCodecs = listOf("unknown")) }
        assertFailsWith<IllegalArgumentException> { probe.copy(maxHeight = 0) }
        assertFailsWith<IllegalArgumentException> { probe.copy(maxAudioChannels = -1) }
    }
}
