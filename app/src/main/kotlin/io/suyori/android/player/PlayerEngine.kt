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
import io.suyori.core.MediaSegmentKind
import io.suyori.core.PlaybackContinuation
import io.suyori.core.PlaybackCoverage
import io.suyori.core.PlaybackFailureReason
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SyncAction
import io.suyori.core.languageTagsMatch
import io.suyori.core.normalizeLanguageTag
import io.suyori.core.primaryLanguageCode
import io.suyori.core.resolvePlaybackMediaUrls

/** One real decoder, video surface and progress lifetime per ResolvePlayback result. Main thread only. */
@OptIn(UnstableApi::class)
class PlayerEngine(
    context: Context,
    val profile: ProfileSync,
    val target: Target,
    resolved: ResolvePlaybackResponse,
    val initialSeekSeconds: Double = 0.0,
    initialContinuation: PlaybackContinuation? = null,
    preferredAudioLanguages: List<String> = emptyList(),
    private val onFailover: ((PlaybackFailureReason) -> Boolean)? = null,
    private val onEnded: (() -> Boolean)? = null,
    private val onPlaybackError: ((String) -> Unit)? = null,
    private val onFinish: (String?) -> Unit,
) : Player.Listener {
    val resolved: ResolvePlaybackResponse = resolvePlaybackMediaUrls(profile.client.endpoint, resolved)
    private val stream = requireNotNull(resolved.primaryStream)
    private val media = PlaybackMedia(stream, resolved.subtitles, profile.client, profile.profileId)
    val player: ExoPlayer
    private val coverage = PlaybackCoverage()
    private val preferredAudioLanguages: List<String> = preferredAudioLanguages
        .mapNotNull(::normalizeLanguageTag)
        .distinct()
    private val effectiveInitialSeek = initialContinuation?.positionSeconds?.takeIf { it > 0.0 } ?: initialSeekSeconds
    private var pendingContinuation: PlaybackContinuation? = initialContinuation?.normalized()?.takeIf {
        it.audioLanguage != null || it.subtitleLanguage != null || it.subtitleTrackId != null
    }
    private var lastPosition: Long? = null
    private var lastReport = SystemClock.elapsedRealtime()
    private var rendered = false
    private var released = false
    private var started = false

    val isReleased: Boolean get() = released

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
        if (preferredAudioLanguages.isNotEmpty()) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setPreferredAudioLanguages(*preferredAudioLanguages.toTypedArray())
                .build()
        }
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

    private fun findTrackByLanguage(
        tracks: Tracks,
        trackType: Int,
        targetLanguage: String,
    ): Pair<Tracks.Group, Int>? {
        val groups = tracks.groups.filter { it.type == trackType }
        groups.firstNotNullOfOrNull { group ->
            (0 until group.length).firstOrNull { idx ->
                group.isTrackSupported(idx) &&
                    languageTagsMatch(group.getTrackFormat(idx).language, targetLanguage)
            }?.let { idx -> group to idx }
        }?.let { return it }

        val targetPrimary = primaryLanguageCode(targetLanguage) ?: return null
        return groups.firstNotNullOfOrNull { group ->
            (0 until group.length).firstOrNull { idx ->
                group.isTrackSupported(idx) &&
                    primaryLanguageCode(group.getTrackFormat(idx).language) == targetPrimary
            }?.let { idx -> group to idx }
        }
    }

    private fun applyContinuationTracks(tracks: Tracks, continuation: PlaybackContinuation): PlaybackContinuation? {
        var remainingAudio = continuation.audioLanguage
        var remainingSubId = continuation.subtitleTrackId
        var remainingSubLang = continuation.subtitleLanguage
        if (remainingAudio != null) {
            val match = findTrackByLanguage(tracks, C.TRACK_TYPE_AUDIO, remainingAudio)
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
                findTrackByLanguage(tracks, C.TRACK_TYPE_TEXT, lang)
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
            if (rendered) {
                onFinish(null)
            } else {
                deliverError("Playback ended before the first video frame.")
            }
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
        val message = if (revoked) {
            "Playback access expired. Try playing again."
        } else {
            "The stream stopped unexpectedly. Retry or choose another version."
        }
        deliverError(message)
    }

    private fun deliverError(message: String) {
        if (onPlaybackError != null) onPlaybackError.invoke(message) else onFinish(message)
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
        val tracks = player.currentTracks
        return PlayerSnapshot(
            playWhenReady = player.playWhenReady,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            position = position,
            bufferedPosition = buffered,
            duration = player.duration.coerceAtLeast(0) / 1000.0,
            playbackSpeed = player.playbackParameters.speed,
            skip = resolved.segments.firstOrNull {
                it.kind != MediaSegmentKind.MEDIA_SEGMENT_KIND_UNSPECIFIED &&
                    it.startSeconds <= position && position < it.endSeconds
            },
            captions = extractCaptions(tracks),
            audioTracks = extractAudioTracks(tracks),
            videoFormatLabel = formatVideoFormatLabel(player.videoFormat, stream),
            audioFormatLabel = formatAudioFormatLabel(player.audioFormat, stream),
        )
    }

    fun selectAudioTrack(track: AudioTrackOption) {
        if (released) return
        pendingContinuation = pendingContinuation?.copy(audioLanguage = null)?.takeIf {
            it.subtitleLanguage != null || it.subtitleTrackId != null
        }
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setOverrideForType(TrackSelectionOverride(track.group.mediaTrackGroup, track.index))
        player.trackSelectionParameters = builder.build()
    }

    fun setSpeed(speed: Float) {
        if (released) return
        player.setPlaybackSpeed(speed.coerceIn(0.5f, 2.0f))
        together.publish()
    }

    fun toggleMute(): Boolean {
        if (released) return false
        val muted = player.volume == 0f
        player.volume = if (muted) 1f else 0f
        return !muted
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

    private fun report(forcePaused: Boolean = false) {
        lastReport = SystemClock.elapsedRealtime()
        sample(forcePaused || !player.playWhenReady)?.let(profile::progress)
    }

    fun selectCaption(caption: Caption?) {
        if (released) return
        pendingContinuation = pendingContinuation?.copy(subtitleLanguage = null, subtitleTrackId = null)?.takeIf {
            it.audioLanguage != null
        }
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, caption == null)
        if (caption != null) {
            builder.setOverrideForType(TrackSelectionOverride(caption.group.mediaTrackGroup, caption.index))
        }
        player.trackSelectionParameters = builder.build()
    }

    fun play() {
        if (released) return
        player.play()
        together.publish()
    }

    fun pause() {
        if (released) return
        player.pause()
        together.publish()
    }

    /** Pause playback and flush progress without releasing the decoder or exiting the player. */
    fun pauseAndFlush() {
        if (released) return
        recordCoverage()
        player.pause()
        report(forcePaused = true)
        together.publish()
    }

    fun toggle() {
        if (released) return
        if (player.playWhenReady) player.pause() else player.play()
        together.publish()
    }

    fun seek(seconds: Double) {
        if (released || !seconds.isFinite()) return
        val end = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        player.seekTo((seconds * 1000).toLong().coerceIn(0, end))
        together.publish()
    }

    fun seekBy(deltaSeconds: Double) {
        if (released || !deltaSeconds.isFinite()) return
        val currentSeconds = player.currentPosition.coerceAtLeast(0L) / 1000.0
        seek(currentSeconds + deltaSeconds)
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
