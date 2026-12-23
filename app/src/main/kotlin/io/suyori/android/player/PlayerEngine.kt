package io.suyori.android.player

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProgressSample
import io.suyori.android.session.Target
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.PlaybackContinuation
import io.suyori.core.PlaybackCoverage
import io.suyori.core.PlaybackFailureReason
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SyncAction
import io.suyori.core.resolvePlaybackMediaUrls

data class PlayerSnapshot(
    val playWhenReady: Boolean = false,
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

/** One real decoder, video surface and progress lifetime per ResolvePlayback result. Main thread only. */
@OptIn(UnstableApi::class)
class PlayerEngine(
    context: Context,
    val profile: ProfileSync,
    val target: Target,
    resolved: ResolvePlaybackResponse,
    val initialSeekSeconds: Double = 0.0,
    initialContinuation: PlaybackContinuation? = null,
    private val onFailover: ((PlaybackFailureReason) -> Boolean)? = null,
    private val onEnded: (() -> Boolean)? = null,
    private val onFinish: (String?) -> Unit,
) : Player.Listener {
    val resolved: ResolvePlaybackResponse = resolvePlaybackMediaUrls(profile.client.endpoint, resolved)
    private val stream = requireNotNull(resolved.primaryStream)
    private val media = PlaybackMedia(stream, resolved.subtitles, profile.client, profile.profileId)
    val player: ExoPlayer
    private val coverage = PlaybackCoverage()
    private val effectiveInitialSeek = initialContinuation?.positionSeconds?.takeIf { it > 0.0 } ?: initialSeekSeconds
    private var pendingContinuation: PlaybackContinuation? = initialContinuation?.normalized()?.takeIf {
        it.audioLanguage != null || it.subtitleLanguage != null || it.subtitleTrackId != null
    }
    private var lastPosition: Long? = null
    private var lastReport = SystemClock.elapsedRealtime()
    private var rendered = false
    private var released = false
    private var started = false

    init {
        require(stream.sessionId.isNotBlank())
        // Media3's internal load exceptions may include a signed URL. Surface redacted error codes only.
        Log.setLogLevel(Log.LOG_LEVEL_OFF)
        player = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(media.sourceFactory)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    val together = RoomController(profile, target, player, ::applySync)

    fun start() {
        if (started || released) return
        started = true
        player.addListener(this)
        player.setMediaItem(media.item)
        if (effectiveInitialSeek > 1.0) {
            player.seekTo((effectiveInitialSeek * 1000).toLong())
        }
        player.prepare()
        player.play()
    }

    override fun onTracksChanged(tracks: Tracks) {
        if (released) return
        val pending = pendingContinuation ?: return
        pendingContinuation = applyContinuationTracks(tracks, pending)
    }

    private fun applyContinuationTracks(tracks: Tracks, continuation: PlaybackContinuation): PlaybackContinuation? {
        var remainingAudio = continuation.audioLanguage
        var remainingSubId = continuation.subtitleTrackId
        var remainingSubLang = continuation.subtitleLanguage
        if (remainingAudio != null) {
            val match = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.firstNotNullOfOrNull { group ->
                (0 until group.length).firstOrNull { idx ->
                    group.isTrackSupported(idx) &&
                        group.getTrackFormat(idx).language.equals(remainingAudio, ignoreCase = true)
                }?.let { idx -> group to idx }
            }
            if (match != null) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .setOverrideForType(TrackSelectionOverride(match.first.mediaTrackGroup, match.second))
                    .build()
                remainingAudio = null
            }
        }
        if (remainingSubId != null || remainingSubLang != null) {
            val textGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            val match = remainingSubId?.let { id ->
                textGroups.firstNotNullOfOrNull { group ->
                    (0 until group.length).firstOrNull { idx ->
                        group.isTrackSupported(idx) && group.getTrackFormat(idx).id == id
                    }?.let { idx -> group to idx }
                }
            } ?: remainingSubLang?.let { lang ->
                textGroups.firstNotNullOfOrNull { group ->
                    (0 until group.length).firstOrNull { idx ->
                        group.isTrackSupported(idx) &&
                            group.getTrackFormat(idx).language.equals(lang, ignoreCase = true)
                    }?.let { idx -> group to idx }
                }
            }
            if (match != null) {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(match.first.mediaTrackGroup, match.second))
                    .build()
                remainingSubId = null
                remainingSubLang = null
            }
        }
        return if (remainingAudio == null && remainingSubId == null && remainingSubLang == null) {
            null
        } else {
            continuation.copy(
                audioLanguage = remainingAudio,
                subtitleTrackId = remainingSubId,
                subtitleLanguage = remainingSubLang,
            )
        }
    }

    /** Capture current playback position and selected tracks for failover or stream switching. */
    fun currentContinuation(): PlaybackContinuation {
        if (released) return PlaybackContinuation()
        val selectedAudio = player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_AUDIO }
            .firstNotNullOfOrNull { group ->
                (0 until group.length).firstOrNull { group.isTrackSelected(it) }
                    ?.let { group.getTrackFormat(it).language }
            }
        val selectedText = player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_TEXT }
            .firstNotNullOfOrNull { group ->
                (0 until group.length).firstOrNull { group.isTrackSelected(it) }
                    ?.let { group.getTrackFormat(it) }
            }
        return PlaybackContinuation(
            positionSeconds = player.currentPosition.coerceAtLeast(0L) / 1000.0,
            audioLanguage = selectedAudio,
            subtitleLanguage = selectedText?.language,
            subtitleTrackId = selectedText?.id,
        ).normalized()
    }

    override fun onRenderedFirstFrame() {
        rendered = true
        lastPosition = player.currentPosition
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (released || !rendered) return
        if (!isPlaying && player.playbackState == Player.STATE_READY) report()
        lastPosition = if (isPlaying) player.currentPosition else null
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (released || !rendered) return
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            lastPosition?.let { coverage.record(it, oldPosition.positionMs) }
            lastPosition = newPosition.positionMs
            report()
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (!released && playbackState == Player.STATE_ENDED) {
            recordCoverage()
            if (rendered && onEnded?.invoke() == true) {
                return
            }
            onFinish(if (rendered) null else "Playback ended before the first video frame.")
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (released) return
        val statusCode = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        val revoked = statusCode == 401 || statusCode == 403
        val reason = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_TIMEOUT -> PlaybackFailureReason.PLAYBACK_FAILURE_REASON_TIMEOUT
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> PlaybackFailureReason.PLAYBACK_FAILURE_REASON_DECODE
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> PlaybackFailureReason.PLAYBACK_FAILURE_REASON_UNSUPPORTED
            else -> PlaybackFailureReason.PLAYBACK_FAILURE_REASON_TRANSPORT
        }
        if (onFailover?.invoke(reason) == true) return
        val message = if (revoked) "Playback access expired. Try playing again." else "Playback stopped (${error.errorCodeName})."
        onFinish(message)
    }

    private fun recordCoverage() {
        if (!rendered) return
        val position = player.currentPosition
        lastPosition?.let { coverage.record(it, position) }
        lastPosition = if (player.isPlaying) position else null
    }

    /** The UI polls the decoder clock. No synthetic clock advances while buffering. */
    fun tick(): PlayerSnapshot {
        if (released) return PlayerSnapshot()
        recordCoverage()
        if (player.isPlaying && SystemClock.elapsedRealtime() - lastReport >= 5_000) report()
        val position = player.currentPosition.coerceAtLeast(0) / 1000.0
        val buffered = player.bufferedPosition.coerceAtLeast(0) / 1000.0
        return PlayerSnapshot(
            playWhenReady = player.playWhenReady,
            position = position,
            bufferedPosition = buffered,
            duration = player.duration.coerceAtLeast(0) / 1000.0,
            playbackSpeed = player.playbackParameters.speed,
            skip = resolved.segments.firstOrNull {
                it.kind != MediaSegmentKind.MEDIA_SEGMENT_KIND_UNSPECIFIED &&
                    it.startSeconds <= position && position < it.endSeconds
            },
            captions = captions(),
            audioTracks = audioTracks(),
            videoFormatLabel = videoFormatLabel(),
            audioFormatLabel = audioFormatLabel(),
        )
    }

    private fun audioTracks(): List<AudioTrackOption> =
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { group ->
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

    fun selectAudioTrack(track: AudioTrackOption) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(TrackSelectionOverride(track.group.mediaTrackGroup, track.index))
        player.trackSelectionParameters = builder.build()
    }

    fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed.coerceIn(0.5f, 2.0f))
        together.publish()
    }

    fun toggleMute(): Boolean {
        val muted = player.volume == 0f
        player.volume = if (muted) 1f else 0f
        return !muted
    }

    private fun videoFormatLabel(): String {
        val f = player.videoFormat ?: return ""
        val codec = f.sampleMimeType?.substringAfter('/')?.uppercase() ?: stream.videoCodec.uppercase()
        val dims = if (f.width > 0 && f.height > 0) "${f.width}×${f.height}" else ""
        val hdr = stream.hdrProfile.takeIf { it.name != "HDR_PROFILE_UNSPECIFIED" && it.name != "HDR_PROFILE_SDR" }
            ?.name?.removePrefix("HDR_PROFILE_")?.replace('_', ' ') ?: ""
        return listOf(codec, dims, hdr).filter { it.isNotBlank() }.joinToString(" · ")
    }

    private fun audioFormatLabel(): String {
        val f = player.audioFormat ?: return ""
        val codec = f.sampleMimeType?.substringAfter('/')?.uppercase() ?: stream.audioCodec.uppercase()
        val ch = if (f.channelCount > 0) "${f.channelCount}ch" else ""
        val rate = if (f.sampleRate > 0) "${f.sampleRate / 1000} kHz" else ""
        return listOf(codec, ch, rate).filter { it.isNotBlank() }.joinToString(" · ")
    }

    private fun sample(paused: Boolean): ProgressSample? {
        if (!rendered) return null
        val duration = player.duration.coerceAtLeast(0)
        val position = player.currentPosition.coerceAtLeast(0)
        val watched = target.alreadyWatched || coverage.completed(duration)
        // Standalone movies have no episode flag to preserve. Suppress early seeks into the
        // completion zone until the decoder has actually covered enough of the title.
        if (target.episodeId == null && !watched && duration > 0 && position >= duration * 0.85) return null
        return ProgressSample(target, stream.sessionId, position / 1000.0, duration / 1000.0, paused, watched)
    }

    private fun report() {
        lastReport = SystemClock.elapsedRealtime()
        sample(!player.playWhenReady)?.let(profile::progress)
    }

    private fun captions(): List<Caption> =
        player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.flatMap { group ->
            (0 until group.length).filter(group::isTrackSupported).map { index ->
                val format = group.getTrackFormat(index)
                val label = format.label?.takeIf { it.isNotBlank() } ?: format.language ?: "Subtitles"
                Caption(label, group, index, group.isTrackSelected(index))
            }
        }

    fun selectCaption(caption: Caption?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, caption == null)
        if (caption != null) {
            builder.setOverrideForType(TrackSelectionOverride(caption.group.mediaTrackGroup, caption.index))
        }
        player.trackSelectionParameters = builder.build()
    }

    fun toggle() {
        if (player.playWhenReady) player.pause() else player.play()
        together.publish()
    }

    fun seek(seconds: Double) {
        if (!seconds.isFinite()) return
        val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        player.seekTo((seconds * 1000).toLong().coerceIn(0, end))
        together.publish()
    }

    private fun applySync(action: SyncAction) {
        if (released) return
        when (action) {
            is SyncAction.InSync -> if (action.playbackRate > 0) player.setPlaybackSpeed(action.playbackRate.toFloat())
            is SyncAction.RateNudge -> player.setPlaybackSpeed(action.targetRate.toFloat())
            is SyncAction.HardSeek -> {
                player.seekTo((action.targetPositionSeconds * 1000).toLong())
                player.setPlaybackSpeed(action.targetRate.toFloat())
                player.playWhenReady = action.play
            }
            is SyncAction.Play -> {
                action.seekToSeconds?.let { player.seekTo((it * 1000).toLong()) }
                player.setPlaybackSpeed(action.targetRate.toFloat())
                player.play()
            }
            is SyncAction.Pause -> {
                player.pause()
                action.seekToSeconds?.let { player.seekTo((it * 1000).toLong()) }
            }
        }
    }

    fun release() {
        if (released) return
        released = true
        recordCoverage()
        val final = sample(paused = true)
        val room = together.detach()
        player.removeListener(this)
        try {
            player.release()
        } finally {
            profile.stop(stream.sessionId, final, room)
        }
    }
}
