package io.suyori.android.bridge

import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaCodecInfo.CodecProfileLevel
import android.media.MediaCodecList
import android.os.Build
import io.suyori.bridge.media3Capabilities
import io.suyori.core.ClientCapabilities
import io.suyori.core.DecoderProbe

/** Only advertise clear decoders actually installed on the device. Call on an IO dispatcher. */
fun deviceCapabilities(tv: Boolean): ClientCapabilities {
    val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filterNot { it.isEncoder }
    fun codecs(mime: String): List<CodecCapabilities> = decoders.mapNotNull { decoder ->
        if (mime !in decoder.supportedTypes) return@mapNotNull null
        runCatching {
            decoder.getCapabilitiesForType(mime).takeUnless {
                it.isFeatureRequired(CodecCapabilities.FEATURE_SecurePlayback) ||
                    it.isFeatureRequired(CodecCapabilities.FEATURE_TunneledPlayback)
            }
        }.getOrNull()
    }

    val video = DecoderProbe.VIDEO_CODECS.mapValues { codecs(it.value) }.filterValues { it.isNotEmpty() }
    val audio = DecoderProbe.AUDIO_CODECS.mapValues { codecs(it.value) }.filterValues { it.isNotEmpty() }
    val main10 = video["hevc"].orEmpty().filter { caps ->
        caps.profileLevels.any {
            it.profile == CodecProfileLevel.HEVCProfileMain10 ||
                it.profile == CodecProfileLevel.HEVCProfileMain10HDR10 ||
                (Build.VERSION.SDK_INT >= 29 && it.profile == CodecProfileLevel.HEVCProfileMain10HDR10Plus)
        }
    }

    // A single limit is sent for the entire codec list. Never take a height from an unrelated codec.
    val sizes = listOf(3840 to 2160, 2560 to 1440, 1920 to 1080, 1280 to 720, 854 to 480, 640 to 360)
    val tested = video.mapValues { (codec, candidates) ->
        val available = if (codec == "hevc" && main10.isNotEmpty()) main10 else candidates
        sizes.firstOrNull { (w, h) -> available.any { it.videoCapabilities?.isSizeSupported(w, h) == true } }?.second
    }.filterValues { it != null }
    val height = tested.values.filterNotNull().minOrNull() ?: error("No usable video decoder")
    check(audio.isNotEmpty()) { "No usable audio decoder" }

    // Media3 decodes to stereo. Passthrough and HDR depend on an active output path we do not probe.
    return media3Capabilities(
        DecoderProbe(
            videoCodecs = tested.keys.toList(),
            audioCodecs = audio.keys.toList(),
            maxHeight = height,
            maxBitDepth = if ("hevc" in tested && main10.isNotEmpty()) 10 else 8,
            maxAudioChannels = 2,
            tv = tv,
        ),
    )
}
