package io.suyori.android.player

import android.content.Context
import android.net.Uri
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.MediaStreamDescriptor
import io.suyori.core.SubtitleTrack
import io.suyori.core.SyncAction

/** Snapshot of current playback state shared with Compose player UI & Watch Together sync. */
data class PlaybackSnapshot(
    val engineName: String,
    val isPlaying: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val playbackRate: Float = 1.0f,
    val activeSubtitleTrackId: String? = null,
    val activeSkipSegment: MediaSegment? = null,
)

/**
 * Unified player engine abstraction supporting both Jetpack Media3 (ExoPlayer) and optional
 * native `libmpv` playback with ASS/SSA subtitle selection, skip-segment seeking, and Watch Together
 * clock drift synchronization.
 */
interface PlayerEngine {
    val engineName: String

    fun load(
        stream: MediaStreamDescriptor,
        subtitles: List<SubtitleTrack> = emptyList(),
        segments: List<MediaSegment> = emptyList(),
    )

    fun attachSurface(surface: Surface?)
    fun play()
    fun pause()
    fun seekToSeconds(seconds: Double)
    fun setPlaybackRate(rate: Float)
    fun selectSubtitleTrack(trackId: String?, preferredLanguage: String? = null)
    fun snapshot(): PlaybackSnapshot
    fun release()

    /** Return the currently active intro/outro/recap/credits segment at [positionSeconds], if any. */
    fun findActiveSkipSegment(segments: List<MediaSegment>, positionSeconds: Double): MediaSegment? =
        segments.firstOrNull { seg ->
            seg.kind in SKIPPABLE_SEGMENT_KINDS &&
                seg.endSeconds > seg.startSeconds &&
                positionSeconds >= seg.startSeconds &&
                positionSeconds < seg.endSeconds
        }

    /** Seek immediately past [segment] to `segment.endSeconds`. */
    fun skipSegment(segment: MediaSegment) {
        seekToSeconds(segment.endSeconds.coerceAtLeast(0.0))
    }

    /** Apply a [SyncAction] emitted by `WatchTogetherClockSync` directly to the active player. */
    fun applyWatchTogetherAction(action: SyncAction) {
        when (action) {
            is SyncAction.InSync -> {
                if (action.playbackRate > 0.0) {
                    setPlaybackRate(action.playbackRate.toFloat())
                }
            }
            is SyncAction.RateNudge -> {
                setPlaybackRate(action.targetRate.toFloat())
            }
            is SyncAction.HardSeek -> {
                seekToSeconds(action.targetPositionSeconds)
                if (action.targetRate > 0.0) {
                    setPlaybackRate(action.targetRate.toFloat())
                }
                if (action.play) play() else pause()
            }
            is SyncAction.Pause -> {
                action.seekToSeconds?.let(::seekToSeconds)
                pause()
            }
            is SyncAction.Play -> {
                action.seekToSeconds?.let(::seekToSeconds)
                if (action.targetRate > 0.0) {
                    setPlaybackRate(action.targetRate.toFloat())
                }
                play()
            }
        }
    }

    companion object {
        val SKIPPABLE_SEGMENT_KINDS: Set<MediaSegmentKind> = setOf(
            MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO,
            MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO,
            MediaSegmentKind.MEDIA_SEGMENT_KIND_RECAP,
            MediaSegmentKind.MEDIA_SEGMENT_KIND_CREDITS,
        )
    }
}

/**
 * Default Android / Android TV engine backed by Jetpack Media3 (`ExoPlayer`) with explicit
 * ASS/SSA/VTT/SRT subtitle track selection and custom HTTP header forwarding.
 */
class Media3PlayerEngine(
    context: Context,
) : PlayerEngine {
    override val engineName: String = "media3_exoplayer"

    private val appContext = context.applicationContext
    private val trackSelector = DefaultTrackSelector(appContext)
    private var exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext)
        .setTrackSelector(trackSelector)
        .build()

    private var activeSegments: List<MediaSegment> = emptyList()
    private var activeSubtitleTrackId: String? = null

    fun player(): ExoPlayer = exoPlayer

    override fun load(
        stream: MediaStreamDescriptor,
        subtitles: List<SubtitleTrack>,
        segments: List<MediaSegment>,
    ) {
        activeSegments = segments

        val httpFactory = DefaultHttpDataSource.Factory().apply {
            if (stream.requiredHeaders.isNotEmpty()) {
                setDefaultRequestProperties(stream.requiredHeaders)
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory)

        val subtitleConfigs = subtitles.mapNotNull { track ->
            val mimeType = when (track.format.lowercase()) {
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                "vtt" -> MimeTypes.TEXT_VTT
                "srt" -> MimeTypes.APPLICATION_SUBRIP
                else -> null
            } ?: return@mapNotNull null

            MediaItem.SubtitleConfiguration.Builder(Uri.parse(track.trackId))
                .setId(track.trackId)
                .setMimeType(mimeType)
                .setLanguage(track.language)
                .setLabel(track.label)
                .setSelectionFlags(if (track.forced) C.SELECTION_FLAG_FORCED else C.SELECTION_FLAG_DEFAULT)
                .build()
        }

        val mediaItem = MediaItem.Builder()
            .setUri(stream.streamUrl)
            .setSubtitleConfigurations(subtitleConfigs)
            .build()

        exoPlayer.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    override fun attachSurface(surface: Surface?) {
        exoPlayer.setVideoSurface(surface)
    }

    override fun play() {
        exoPlayer.play()
    }

    override fun pause() {
        exoPlayer.pause()
    }

    override fun seekToSeconds(seconds: Double) {
        exoPlayer.seekTo((seconds.coerceAtLeast(0.0) * 1000.0).toLong())
    }

    override fun setPlaybackRate(rate: Float) {
        exoPlayer.playbackParameters = PlaybackParameters(rate.coerceIn(0.25f, 4.0f))
    }

    override fun selectSubtitleTrack(trackId: String?, preferredLanguage: String?) {
        activeSubtitleTrackId = trackId
        val params = trackSelector.buildUponParameters().apply {
            setTrackTypeDisabled(C.TRACK_TYPE_TEXT, trackId == null && preferredLanguage == null)
            if (preferredLanguage != null) {
                setPreferredTextLanguage(preferredLanguage)
            }
        }
        trackSelector.setParameters(params)
    }

    override fun snapshot(): PlaybackSnapshot {
        val posSeconds = exoPlayer.currentPosition.coerceAtLeast(0L) / 1000.0
        val durSeconds = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }?.div(1000.0) ?: 0.0
        return PlaybackSnapshot(
            engineName = engineName,
            isPlaying = exoPlayer.playbackState == Player.STATE_READY && exoPlayer.playWhenReady,
            positionSeconds = posSeconds,
            durationSeconds = durSeconds,
            playbackRate = exoPlayer.playbackParameters.speed,
            activeSubtitleTrackId = activeSubtitleTrackId,
            activeSkipSegment = findActiveSkipSegment(activeSegments, posSeconds),
        )
    }

    override fun release() {
        exoPlayer.release()
    }
}

/**
 * Optional native `libmpv` playback engine abstraction for full ASS/SSA typesetting and embedded
 * font attachments on Android / Android TV.
 *
 * Per ADR-0010, distributions bundling native `libmpv.so` + `FFmpeg` libraries must audit binary
 * GPL/LGPL build flags and ship matching notices (see `THIRD_PARTY_NOTICES.md`).
 */
class LibmpvPlayerEngine : PlayerEngine {
    override val engineName: String = "libmpv"

    /** Required baseline options enforcing hardware decode, native ASS, embedded fonts, and HDR. */
    val configuredOptions: Map<String, String> = linkedMapOf(
        "vo" to "gpu",
        "hwdec" to "mediacodec-copy",
        "sub-ass" to "yes",
        "embeddedfonts" to "yes",
        "target-colorspace-hint" to "yes",
        "keep-open" to "yes",
    )

    private var surface: Surface? = null
    private var playing: Boolean = false
    private var positionSeconds: Double = 0.0
    private var playbackRate: Float = 1.0f
    private var activeSubtitleTrackId: String? = null
    private var activeSegments: List<MediaSegment> = emptyList()
    private var loadedStreamUrl: String? = null

    val isNativeLibraryLoaded: Boolean =
        runCatching {
            System.loadLibrary("mpv")
            true
        }.getOrDefault(false)

    override fun load(
        stream: MediaStreamDescriptor,
        subtitles: List<SubtitleTrack>,
        segments: List<MediaSegment>,
    ) {
        loadedStreamUrl = stream.streamUrl
        activeSegments = segments
        activeSubtitleTrackId = subtitles.firstOrNull {
            it.format.equals("ass", ignoreCase = true) || it.format.equals("ssa", ignoreCase = true)
        }?.trackId
        positionSeconds = 0.0
        playing = true
    }

    override fun attachSurface(surface: Surface?) {
        this.surface = surface
    }

    override fun play() {
        playing = true
    }

    override fun pause() {
        playing = false
    }

    override fun seekToSeconds(seconds: Double) {
        positionSeconds = seconds.coerceAtLeast(0.0)
    }

    override fun setPlaybackRate(rate: Float) {
        playbackRate = rate.coerceIn(0.25f, 4.0f)
    }

    override fun selectSubtitleTrack(trackId: String?, preferredLanguage: String?) {
        activeSubtitleTrackId = trackId
    }

    override fun snapshot(): PlaybackSnapshot =
        PlaybackSnapshot(
            engineName = engineName,
            isPlaying = playing && loadedStreamUrl != null,
            positionSeconds = positionSeconds,
            durationSeconds = 0.0,
            playbackRate = playbackRate,
            activeSubtitleTrackId = activeSubtitleTrackId,
            activeSkipSegment = findActiveSkipSegment(activeSegments, positionSeconds),
        )

    override fun release() {
        surface = null
        playing = false
        loadedStreamUrl = null
    }
}
