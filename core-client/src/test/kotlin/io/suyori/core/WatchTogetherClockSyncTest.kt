package io.suyori.core

import java.time.Instant
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WatchTogetherClockSyncTest {
    private val anchor: Instant = Instant.ofEpochSecond(1_800_000_000L)

    private fun makeRoom(
        playing: Boolean,
        positionSeconds: Double,
        playbackRate: Double = 1.0,
        revision: Long = 1,
    ): WatchTogetherRoom =
        WatchTogetherRoom(
            roomId = "room-tv-1",
            hostProfileId = "prof-host",
            playing = playing,
            positionSeconds = positionSeconds,
            playbackRate = playbackRate,
            revision = revision,
            stateTimestamp = anchor.toString(),
        )

    @Test
    fun projectsPlayingPositionWithClockOffsetAndPlaybackRate() {
        val sync = WatchTogetherClockSync()
        val room = makeRoom(playing = true, positionSeconds = 100.0, playbackRate = 1.5, revision = 4)

        val localSend = anchor.plusSeconds(10)
        val localRecv = localSend.plusMillis(200)
        val serverTime = localSend.plusMillis(600) // midpoint + 500ms -> +0.5s offset
        val offset = sync.recordClockSample(localSend, serverTime, localRecv)
        assertTrue(abs(offset - 0.5) < 1e-6)

        val projected = sync.projectPosition(room, anchor.plusSeconds(10))
        assertTrue(abs(projected - (100.0 + 10.5 * 1.5)) < 1e-6)
    }

    @Test
    fun emitsInSyncRateNudgeAndHardSeekActions() {
        val sync = WatchTogetherClockSync()
        val now = anchor.plusSeconds(10)
        // Projected authoritative position = 200 + 10 = 210s.
        val room = makeRoom(playing = true, positionSeconds = 200.0, playbackRate = 1.0, revision = 7)

        // Within deadband (0.1s <= 0.15s) -> InSync
        val inSync = sync.evaluate(room, localPlaying = true, localPositionSeconds = 209.9, localNow = now)
        assertEquals(SyncAction.InSync(1.0), inSync.action)

        // Behind by 0.8s -> RateNudge speeding up (clamped to 1.06)
        val behind = sync.evaluate(room, localPlaying = true, localPositionSeconds = 209.2, localNow = now)
        val behindAction = assertIs<SyncAction.RateNudge>(behind.action)
        assertTrue(abs(behindAction.driftSeconds - 0.8) < 1e-6)
        assertTrue(abs(behindAction.targetRate - 1.06) < 1e-6)

        // Ahead by 0.4s -> RateNudge slowing down (0.96)
        val ahead = sync.evaluate(room, localPlaying = true, localPositionSeconds = 210.4, localNow = now)
        val aheadAction = assertIs<SyncAction.RateNudge>(ahead.action)
        assertTrue(abs(aheadAction.driftSeconds + 0.4) < 1e-6)
        assertTrue(abs(aheadAction.targetRate - 0.96) < 1e-6)

        // Behind by 3.5s (>= 2.0s) -> HardSeek
        val far = sync.evaluate(room, localPlaying = true, localPositionSeconds = 206.5, localNow = now)
        assertEquals(
            SyncAction.HardSeek(targetPositionSeconds = 210.0, targetRate = 1.0, play = true),
            far.action,
        )
    }

    @Test
    fun handlesPausedRoomsPlayTransitionsAndStaleRevisions() {
        val sync = WatchTogetherClockSync()
        val pausedRoom = makeRoom(playing = false, positionSeconds = 42.5, revision = 12)
        val pauseDecision = sync.evaluate(
            pausedRoom,
            localPlaying = true,
            localPositionSeconds = 45.0,
            localNow = anchor.plusSeconds(60),
        )
        assertEquals(SyncAction.Pause(seekToSeconds = 42.5), pauseDecision.action)
        assertEquals(12L, sync.lastRevision())
        assertTrue(sync.isStaleRevision(11))
        assertFalse(sync.isStaleRevision(12))
        assertFalse(sync.isStaleRevision(13))

        val playingRoom = makeRoom(playing = true, positionSeconds = 42.5, revision = 13)
        val playDecision = sync.evaluate(
            playingRoom,
            localPlaying = false,
            localPositionSeconds = 42.6,
            localNow = anchor,
        )
        assertEquals(SyncAction.Play(seekToSeconds = null, targetRate = 1.0), playDecision.action)
    }
}
