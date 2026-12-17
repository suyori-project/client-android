package io.suyori.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlayerCapabilitiesTest {
    @Test
    fun presetsExposeExpectedMedia3LibmpvAndAndroidTvProfiles() {
        val media3 = PlayerCapabilities.androidMedia3Capabilities("pixel-9")
        assertEquals("android", media3.platform)
        assertEquals("media3_exoplayer", media3.playerEngine)
        assertTrue("mkv" in media3.directContainers)
        assertTrue(PlayerCapabilities.supportsAssSubtitles(media3))
        assertTrue(media3.supportsEmbeddedFonts)
        assertEquals(6, media3.maxAudioChannels)

        val mpv = PlayerCapabilities.androidLibmpvCapabilities("pixel-9-mpv")
        assertEquals("android", mpv.platform)
        assertEquals("libmpv", mpv.playerEngine)
        assertTrue("dts" in mpv.audioCodecs)
        assertTrue("pgs" in mpv.subtitleFormats)
        assertTrue(PlayerCapabilities.supportsAssSubtitles(mpv))
        assertEquals(8, mpv.maxAudioChannels)

        val tvMedia3 = PlayerCapabilities.androidTvCapabilities("shield-tv", useLibmpv = false)
        assertEquals("android_tv", tvMedia3.platform)
        assertEquals("media3_exoplayer", tvMedia3.playerEngine)
        assertEquals(2160, tvMedia3.maxHeight)
        assertEquals(8, tvMedia3.maxAudioChannels)
        assertTrue(HdrProfile.HDR_PROFILE_DOLBY_VISION in tvMedia3.hdrProfiles)

        val tvMpv = PlayerCapabilities.androidTvCapabilities("shield-tv-mpv", useLibmpv = true)
        assertEquals("android_tv", tvMpv.platform)
        assertEquals("libmpv", tvMpv.playerEngine)
    }
}
