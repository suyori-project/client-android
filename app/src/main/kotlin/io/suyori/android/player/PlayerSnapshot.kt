package io.suyori.android.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import io.suyori.core.MediaSegment
import io.suyori.core.MediaStreamDescriptor

data class PlayerSnapshot(
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val position: Double = 0.0,
    val bufferedPosition: Double = 0.0,
    val duration: Double = 0.0,
    val playbackSpeed: Float = 1.0f,
    val skip: MediaSegment? = null,
    val captions: List<Caption> = emptyList(),
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val videoFormatLabel: String = "",
    val audioFormatLabel: String = "",
)

data class Caption(val label: String, val group: Tracks.Group, val index: Int, val selected: Boolean)
data class AudioTrackOption(val label: String, val group: Tracks.Group, val index: Int, val selected: Boolean)

@OptIn(UnstableApi::class)
internal fun extractAudioTracks(tracks: Tracks): List<AudioTrackOption> =
    tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { group ->
        (0 until group.length).filter(group::isTrackSupported).map { index ->
            val format = group.getTrackFormat(index)
            val base = format.label?.takeIf { it.isNotBlank() }
                ?: format.language?.uppercase()
                ?: "Audio ${index + 1}"
            val channels = when (format.channelCount) {
                8 -> "7.1"
                6 -> "5.1"
                2 -> "Stereo"
                1 -> "Mono"
                else -> null
            }
            val codec = format.sampleMimeType?.substringAfter('/')?.uppercase()
            val label = listOfNotNull(base, codec, channels).joinToString(" · ")
            AudioTrackOption(label, group, index, group.isTrackSelected(index))
        }
    }

@OptIn(UnstableApi::class)
internal fun extractCaptions(tracks: Tracks): List<Caption> =
    tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.flatMap { group ->
        (0 until group.length).filter(group::isTrackSupported).map { index ->
            val format = group.getTrackFormat(index)
            val label = format.label?.takeIf { it.isNotBlank() } ?: format.language ?: "Subtitles"
            Caption(label, group, index, group.isTrackSelected(index))
        }
    }

@OptIn(UnstableApi::class)
internal fun formatVideoFormatLabel(format: Format?, stream: MediaStreamDescriptor): String {
    val f = format ?: return ""
    val codec = f.sampleMimeType?.substringAfter('/')?.uppercase() ?: stream.videoCodec.uppercase()
    val dims = if (f.width > 0 && f.height > 0) "${f.width}×${f.height}" else ""
    val hdr = stream.hdrProfile.takeIf { it.name != "HDR_PROFILE_UNSPECIFIED" && it.name != "HDR_PROFILE_SDR" }
        ?.name?.removePrefix("HDR_PROFILE_")?.replace('_', ' ') ?: ""
    return listOf(codec, dims, hdr).filter { it.isNotBlank() }.joinToString(" · ")
}

@OptIn(UnstableApi::class)
internal fun formatAudioFormatLabel(format: Format?, stream: MediaStreamDescriptor): String {
    val f = format ?: return ""
    val codec = f.sampleMimeType?.substringAfter('/')?.uppercase() ?: stream.audioCodec.uppercase()
    val ch = if (f.channelCount > 0) "${f.channelCount}ch" else ""
    val rate = if (f.sampleRate > 0) "${f.sampleRate / 1000} kHz" else ""
    return listOf(codec, ch, rate).filter { it.isNotBlank() }.joinToString(" · ")
}
