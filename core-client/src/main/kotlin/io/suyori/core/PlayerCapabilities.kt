package io.suyori.core

/**
 * Declarative [ClientCapabilities] presets for Android phones/tablets and Android TV.
 *
 * Reports exact container, codec, subtitle, HDR, and redirect support to
 * `PlaybackService.ResolvePlayback` so Suyori Core chooses direct playback whenever feasible.
 */
object PlayerCapabilities {
    /** Default Android mobile/tablet preset backed by Jetpack Media3 (ExoPlayer). */
    fun androidMedia3Capabilities(clientId: String): ClientCapabilities =
        ClientCapabilities(
            clientId = clientId,
            platform = "android",
            playerEngine = "media3_exoplayer",
            directContainers = listOf("mkv", "mp4", "webm", "ts"),
            videoCodecs = listOf("av1", "hevc", "h264", "vp9"),
            audioCodecs = listOf("aac", "opus", "ac3", "eac3", "flac", "mp3"),
            subtitleFormats = listOf("ass", "ssa", "srt", "vtt", "pgs"),
            hdrProfiles = listOf(
                HdrProfile.HDR_PROFILE_SDR,
                HdrProfile.HDR_PROFILE_HDR10,
                HdrProfile.HDR_PROFILE_HDR10_PLUS,
                HdrProfile.HDR_PROFILE_DOLBY_VISION,
                HdrProfile.HDR_PROFILE_HLG,
            ),
            maxHeight = 2160,
            maxAudioChannels = 6,
            supportsEmbeddedFonts = true,
            supportsChapters = true,
            supportsDirectRedirect = true,
        )

    /** Optional Android preset backed by `libmpv` for full native `libass` / font-attachment fidelity. */
    fun androidLibmpvCapabilities(clientId: String): ClientCapabilities =
        ClientCapabilities(
            clientId = clientId,
            platform = "android",
            playerEngine = "libmpv",
            directContainers = listOf("mkv", "mp4", "webm", "ts", "m2ts", "avi", "mov"),
            videoCodecs = listOf("av1", "hevc", "h264", "vp9", "mpeg2"),
            audioCodecs = listOf("flac", "opus", "aac", "ac3", "eac3", "dts", "truehd", "pcm", "vorbis", "mp3"),
            subtitleFormats = listOf("ass", "ssa", "srt", "vtt", "pgs", "vobsub"),
            hdrProfiles = listOf(
                HdrProfile.HDR_PROFILE_SDR,
                HdrProfile.HDR_PROFILE_HDR10,
                HdrProfile.HDR_PROFILE_HDR10_PLUS,
                HdrProfile.HDR_PROFILE_DOLBY_VISION,
                HdrProfile.HDR_PROFILE_HLG,
            ),
            maxHeight = 2160,
            maxAudioChannels = 8,
            supportsEmbeddedFonts = true,
            supportsChapters = true,
            supportsDirectRedirect = true,
        )

    /** Android TV (Leanback) 4K HDR surround capability preset supporting Media3 or optional `libmpv`. */
    fun androidTvCapabilities(
        clientId: String,
        useLibmpv: Boolean = false,
    ): ClientCapabilities {
        val base = if (useLibmpv) androidLibmpvCapabilities(clientId) else androidMedia3Capabilities(clientId)
        return base.copy(
            platform = "android_tv",
            maxHeight = 2160,
            maxAudioChannels = 8,
            hdrProfiles = listOf(
                HdrProfile.HDR_PROFILE_SDR,
                HdrProfile.HDR_PROFILE_HDR10,
                HdrProfile.HDR_PROFILE_HDR10_PLUS,
                HdrProfile.HDR_PROFILE_DOLBY_VISION,
                HdrProfile.HDR_PROFILE_HLG,
            ),
        )
    }

    /** Return `true` when the capability profile declares native ASS/SSA subtitle support. */
    fun supportsAssSubtitles(capabilities: ClientCapabilities): Boolean =
        capabilities.subtitleFormats.any { it.equals("ass", ignoreCase = true) || it.equals("ssa", ignoreCase = true) }
}
