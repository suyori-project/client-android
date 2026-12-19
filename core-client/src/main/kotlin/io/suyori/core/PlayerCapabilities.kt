package io.suyori.core

/** Decoder limits from MediaCodecList, or an explicit test input to the host capability gate. */
data class DecoderProbe(
    val videoCodecs: List<String>,
    val audioCodecs: List<String>,
    val maxHeight: Int,
    val maxBitDepth: Int,
    val maxAudioChannels: Int,
    val tv: Boolean = false,
) {
    init {
        require(videoCodecs.isNotEmpty() && videoCodecs.all { it in VIDEO_CODECS })
        require(audioCodecs.isNotEmpty() && audioCodecs.all { it in AUDIO_CODECS })
        require(maxHeight > 0 && maxBitDepth in setOf(8, 10) && maxAudioChannels > 0)
        require(maxBitDepth == 8 || "hevc" in videoCodecs) { "Main 10 requires an HEVC decoder" }
    }

    companion object {
        val VIDEO_CODECS = mapOf(
            "h264" to "video/avc", "hevc" to "video/hevc",
            "av1" to "video/av01", "vp9" to "video/x-vnd.on2.vp9",
        )
        val AUDIO_CODECS = mapOf(
            "aac" to "audio/mp4a-latm", "ac3" to "audio/ac3", "eac3" to "audio/eac3",
            "opus" to "audio/opus", "flac" to "audio/flac", "mp3" to "audio/mpeg",
        )
    }
}
