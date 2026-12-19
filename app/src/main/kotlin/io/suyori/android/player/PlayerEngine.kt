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
import androidx.media3.exoplayer.ExoPlayer
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.ProgressSample
import io.suyori.android.session.Target
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.PlaybackCoverage
import io.suyori.core.ResolvePlaybackResponse
import io.suyori.core.SyncAction

data class PlayerSnapshot(
    val playWhenReady: Boolean = false,
    val position: Double = 0.0,
    val duration: Double = 0.0,
    val skip: MediaSegment? = null,
    val captions: List<Caption> = emptyList(),
)

data class Caption(val label: String, val group: Tracks.Group, val index: Int, val selected: Boolean)

/** One real decoder, video surface and progress lifetime per ResolvePlayback result. Main thread only. */
@OptIn(UnstableApi::class)
class PlayerEngine(
    context: Context,
    val profile: ProfileSync,
    val target: Target,
    val resolved: ResolvePlaybackResponse,
    private val onFinish: (String?) -> Unit,
) : Player.Listener {
    private val stream = requireNotNull(resolved.primaryStream)
    private val media = PlaybackMedia(stream, resolved.subtitles, profile.client, profile.profileId)
    val player: ExoPlayer
    private val coverage = PlaybackCoverage()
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
        player.prepare()
        player.play()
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
            onFinish(if (rendered) null else "Playback ended before the first video frame.")
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!released) onFinish("Playback stopped (${error.errorCodeName}).")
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
        return PlayerSnapshot(
            playWhenReady = player.playWhenReady,
            position = position,
            duration = player.duration.coerceAtLeast(0) / 1000.0,
            skip = resolved.segments.firstOrNull {
                it.kind != MediaSegmentKind.MEDIA_SEGMENT_KIND_UNSPECIFIED &&
                    it.startSeconds <= position && position < it.endSeconds
            },
            captions = captions(),
        )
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
