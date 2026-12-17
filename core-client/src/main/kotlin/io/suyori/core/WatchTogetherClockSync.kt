package io.suyori.core

import java.time.Duration
import java.time.Instant
import kotlin.math.abs

/** Drift-correction thresholds and gains for Watch Together synchronization. */
data class ClockSyncPolicy(
    val deadbandSeconds: Double = 0.15,
    val hardSeekThresholdSeconds: Double = 2.0,
    val maxRateNudge: Double = 0.06,
    val proportionalGain: Double = 0.10,
)

/** Corrective action recommended for the local Android Media3 or `libmpv` player. */
sealed interface SyncAction {
    data class InSync(val playbackRate: Double) : SyncAction
    data class RateNudge(val targetRate: Double, val driftSeconds: Double) : SyncAction
    data class HardSeek(
        val targetPositionSeconds: Double,
        val targetRate: Double,
        val play: Boolean,
    ) : SyncAction

    data class Pause(val seekToSeconds: Double?) : SyncAction
    data class Play(val seekToSeconds: Double?, val targetRate: Double) : SyncAction
}

/** Result of evaluating local playback against an authoritative [WatchTogetherRoom] snapshot. */
data class SyncDecision(
    val roomRevision: Long,
    val projectedPositionSeconds: Double,
    val localPositionSeconds: Double,
    val driftSeconds: Double,
    val action: SyncAction,
)

/**
 * Authoritative Watch Together clock synchronization controller matching `suyori-client-core`.
 *
 * Projects the room's playback timeline forward from `stateTimestamp`, estimates client-to-server
 * clock offset using NTP-style RTT midpoint samples, tracks monotonic room revisions, and emits
 * [SyncAction.InSync], [SyncAction.RateNudge], [SyncAction.HardSeek], [SyncAction.Pause], or
 * [SyncAction.Play] decisions.
 */
class WatchTogetherClockSync(
    val policy: ClockSyncPolicy = ClockSyncPolicy(),
) {
    private var clockOffsetSeconds: Double = 0.0
    private var hasClockSample: Boolean = false
    private var lastObservedRevision: Long? = null

    fun clockOffsetSeconds(): Double = clockOffsetSeconds

    fun lastRevision(): Long? = lastObservedRevision

    fun setClockOffsetSeconds(offsetSeconds: Double) {
        require(offsetSeconds.isFinite()) { "clockOffsetSeconds must be finite" }
        clockOffsetSeconds = offsetSeconds
        hasClockSample = true
    }

    /** Incorporate an NTP-style RTT clock sample (`serverTime - localMidpoint`) smoothed via EMA. */
    fun recordClockSample(
        localSend: Instant,
        serverTime: Instant,
        localRecv: Instant,
    ): Double {
        val rttSeconds = durationSeconds(localSend, localRecv)
        require(rttSeconds.isFinite() && rttSeconds >= 0.0) {
            "localRecv must not precede localSend"
        }
        val halfRttNanos = (rttSeconds * 0.5 * 1_000_000_000.0).toLong()
        val localMidpoint = localSend.plusNanos(halfRttNanos)
        val sampleOffset = durationSeconds(localMidpoint, serverTime)

        clockOffsetSeconds = if (hasClockSample) {
            CLOCK_OFFSET_EMA_ALPHA * sampleOffset + (1.0 - CLOCK_OFFSET_EMA_ALPHA) * clockOffsetSeconds
        } else {
            hasClockSample = true
            sampleOffset
        }
        return clockOffsetSeconds
    }

    fun isStaleRevision(revision: Long): Boolean =
        lastObservedRevision?.let { seen -> revision < seen } ?: false

    fun observeRevision(revision: Long) {
        lastObservedRevision = lastObservedRevision?.coerceAtLeast(revision) ?: revision
    }

    /** Project the authoritative room playback position at [localNow]. */
    fun projectPosition(room: WatchTogetherRoom, localNow: Instant): Double {
        require(room.positionSeconds.isFinite() && room.positionSeconds >= 0.0) {
            "room positionSeconds must be finite and non-negative"
        }
        require(room.playbackRate.isFinite() && room.playbackRate >= 0.0) {
            "room playbackRate must be finite and non-negative"
        }
        if (!room.playing) {
            return room.positionSeconds
        }

        val anchorText = requireNotNull(room.stateTimestamp?.takeIf { it.isNotBlank() }) {
            "WatchTogetherRoom missing stateTimestamp"
        }
        val anchorServerTime = Instant.parse(anchorText)
        val offsetNanos = (clockOffsetSeconds * 1_000_000_000.0).toLong()
        val estimatedServerNow = localNow.plusNanos(offsetNanos)
        val elapsedSeconds = durationSeconds(anchorServerTime, estimatedServerNow).coerceAtLeast(0.0)
        val rate = effectivePlaybackRate(room.playbackRate)
        return (room.positionSeconds + elapsedSeconds * rate).coerceAtLeast(0.0)
    }

    /** Evaluate local player state against [room] at [localNow]. */
    fun evaluate(
        room: WatchTogetherRoom,
        localPlaying: Boolean,
        localPositionSeconds: Double,
        localNow: Instant,
    ): SyncDecision {
        require(localPositionSeconds.isFinite() && localPositionSeconds >= 0.0) {
            "localPositionSeconds must be finite and non-negative"
        }

        observeRevision(room.revision)
        val projected = projectPosition(room, localNow)
        val drift = projected - localPositionSeconds
        val absDrift = abs(drift)

        val action: SyncAction = if (!room.playing) {
            if (!localPlaying && absDrift <= policy.deadbandSeconds) {
                SyncAction.InSync(playbackRate = 0.0)
            } else {
                SyncAction.Pause(
                    seekToSeconds = if (absDrift > policy.deadbandSeconds) projected else null,
                )
            }
        } else {
            val baseRate = effectivePlaybackRate(room.playbackRate)
            when {
                !localPlaying && absDrift >= policy.hardSeekThresholdSeconds -> {
                    SyncAction.HardSeek(
                        targetPositionSeconds = projected,
                        targetRate = baseRate,
                        play = true,
                    )
                }
                !localPlaying -> {
                    SyncAction.Play(
                        seekToSeconds = if (absDrift > policy.deadbandSeconds) projected else null,
                        targetRate = baseRate,
                    )
                }
                absDrift <= policy.deadbandSeconds -> {
                    SyncAction.InSync(playbackRate = baseRate)
                }
                absDrift >= policy.hardSeekThresholdSeconds -> {
                    SyncAction.HardSeek(
                        targetPositionSeconds = projected,
                        targetRate = baseRate,
                        play = true,
                    )
                }
                else -> {
                    val rawNudge = drift * policy.proportionalGain
                    val clampedNudge = rawNudge.coerceIn(-policy.maxRateNudge, policy.maxRateNudge)
                    val targetRate = (baseRate * (1.0 + clampedNudge)).coerceAtLeast(MIN_ADJUSTED_PLAYBACK_RATE)
                    SyncAction.RateNudge(targetRate = targetRate, driftSeconds = drift)
                }
            }
        }

        return SyncDecision(
            roomRevision = room.revision,
            projectedPositionSeconds = projected,
            localPositionSeconds = localPositionSeconds,
            driftSeconds = drift,
            action = action,
        )
    }

    companion object {
        private const val MIN_ADJUSTED_PLAYBACK_RATE = 0.25
        private const val CLOCK_OFFSET_EMA_ALPHA = 0.25

        private fun effectivePlaybackRate(rate: Double): Double = if (rate == 0.0) 1.0 else rate

        private fun durationSeconds(start: Instant, end: Instant): Double {
            val d = Duration.between(start, end)
            return d.seconds.toDouble() + d.nano.toDouble() / 1_000_000_000.0
        }
    }
}
