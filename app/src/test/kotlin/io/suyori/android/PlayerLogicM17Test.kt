package io.suyori.android

import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import io.suyori.android.player.PlaybackMedia
import io.suyori.android.player.streamMimeType
import io.suyori.android.ui.player.AutoSkipPolicy
import io.suyori.android.ui.player.AutoSkipTracker
import io.suyori.android.ui.player.PlayerKeyAction
import io.suyori.android.ui.player.SeekComboAccumulator
import io.suyori.android.ui.player.TapSeekZone
import io.suyori.android.ui.player.classifyTapSeekZone
import io.suyori.android.ui.player.formatPlayerClock
import io.suyori.android.ui.player.formatPlayerDuration
import io.suyori.android.ui.player.remainingWallSeconds
import io.suyori.android.ui.player.resolvePlayerKeyAction
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.MediaStreamDescriptor
import io.suyori.core.SessionTokens
import io.suyori.core.SuyoriConnectClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerLogicM17Test {
    @Test
    fun hlsContainerAndM3u8UrlSetApplicationM3u8MimeTypeOnMediaItem() {
        val client = SuyoriConnectClient("https://media.example.org").withSession(SessionTokens("tok"), "u1")

        assertEquals(MimeTypes.APPLICATION_M3U8, streamMimeType("hls", "/media/streams/ticket-abc"))
        assertEquals(MimeTypes.APPLICATION_M3U8, streamMimeType("HLS", "/media/streams/ticket-abc"))
        val hlsExtensionless = PlaybackMedia(
            stream = MediaStreamDescriptor(sessionId = "s-hls-1", streamUrl = "/media/streams/ticket-abc", container = "hls"),
            subtitles = emptyList(),
            client = client,
            profileId = "p-1",
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, hlsExtensionless.item.localConfiguration?.mimeType)

        assertEquals(MimeTypes.APPLICATION_M3U8, streamMimeType("", "/media/streams/ticket-abc/index.m3u8?exp=99"))
        val hlsPlaylist = PlaybackMedia(
            stream = MediaStreamDescriptor(sessionId = "s-hls-2", streamUrl = "/media/streams/ticket-abc/index.m3u8", container = ""),
            subtitles = emptyList(),
            client = client,
            profileId = "p-1",
        )
        assertEquals(MimeTypes.APPLICATION_M3U8, hlsPlaylist.item.localConfiguration?.mimeType)

        assertNull(streamMimeType("mp4", "/media/streams/ticket-mp4"))
        val progressive = PlaybackMedia(
            stream = MediaStreamDescriptor(sessionId = "s-mp4", streamUrl = "/media/streams/ticket-mp4", container = "mp4"),
            subtitles = emptyList(),
            client = client,
            profileId = "p-1",
        )
        assertNull(progressive.item.localConfiguration?.mimeType)
    }

    @Test
    fun touchZonesFollow33_34_33SplitAndComboStacksWithWindowExpiry() {
        assertEquals(TapSeekZone.REWIND, classifyTapSeekZone(0f, 1000f))
        assertEquals(TapSeekZone.REWIND, classifyTapSeekZone(329f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(330f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(500f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(670f, 1000f))
        assertEquals(TapSeekZone.FORWARD, classifyTapSeekZone(671f, 1000f))
        assertEquals(TapSeekZone.FORWARD, classifyTapSeekZone(1000f, 1000f))
        assertEquals(TapSeekZone.CENTER, classifyTapSeekZone(100f, 0f))

        assertNull(SeekComboAccumulator.onDoubleTap(null, TapSeekZone.CENTER, 1_000L))

        val c1 = SeekComboAccumulator.onDoubleTap(null, TapSeekZone.FORWARD, 1_000L)!!
        assertEquals("+10s", c1.badgeText)
        val c2 = SeekComboAccumulator.onFollowUpTap(c1, TapSeekZone.FORWARD, 1_400L)!!
        assertEquals("+20s", c2.badgeText)
        val c3 = SeekComboAccumulator.onDoubleTap(c2, TapSeekZone.FORWARD, 1_900L)!!
        assertEquals("+30s", c3.badgeText)

        val c4 = SeekComboAccumulator.onDoubleTap(c3, TapSeekZone.REWIND, 2_100L)!!
        assertEquals("-10s", c4.badgeText)
        val c5 = SeekComboAccumulator.onFollowUpTap(c4, TapSeekZone.REWIND, 2_500L)!!
        assertEquals("-20s", c5.badgeText)

        assertNull(SeekComboAccumulator.onFollowUpTap(c5, TapSeekZone.REWIND, 2_500L + SeekComboAccumulator.COMBO_WINDOW_MS + 1))
        val c6 = SeekComboAccumulator.onDoubleTap(c5, TapSeekZone.REWIND, 2_500L + SeekComboAccumulator.COMBO_WINDOW_MS + 1)!!
        assertEquals("-10s", c6.badgeText)
    }

    @Test
    fun unknownDurationFormatsAsDashesAndEndsAtScalesWithPlaybackSpeed() {
        assertEquals("--:--", formatPlayerDuration(0.0))
        assertEquals("--:--", formatPlayerDuration(-5.0))
        assertEquals("--:--", formatPlayerDuration(Double.NaN))
        assertEquals("--:--", formatPlayerDuration(Double.POSITIVE_INFINITY))
        assertEquals("24:00", formatPlayerDuration(1440.0))
        assertEquals("1:01:01", formatPlayerDuration(3661.0))
        assertEquals("00:00", formatPlayerClock(0.0))
        assertEquals("02:12", formatPlayerClock(132.0))

        assertNull(remainingWallSeconds(0.0, 0.0, 1.0f))
        assertEquals(600L, remainingWallSeconds(1200.0, 600.0, 1.0f))
        assertEquals(300L, remainingWallSeconds(1200.0, 600.0, 2.0f))
        assertEquals(1200L, remainingWallSeconds(1200.0, 600.0, 0.5f))
    }

    @Test
    fun autoSkipSeparatesIntroAndOutroGuardsRewindLoopsAndResetsOnEpisodeChange() {
        val tracker = AutoSkipTracker()
        val intro = MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO, 90.0, 180.0)
        val outro = MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO, 1320.0, 1410.0)
        val recap = MediaSegment(MediaSegmentKind.MEDIA_SEGMENT_KIND_RECAP, 0.0, 60.0)

        tracker.resetForEpisode("m-1:ep-1")

        val introOnly = AutoSkipPolicy(skipIntro = true, skipOutro = false)
        assertNull(tracker.consumeAutoSkipTarget(outro, 1325.0, introOnly))
        assertNull(tracker.consumeAutoSkipTarget(recap, 10.0, introOnly))
        assertEquals(180.0, tracker.consumeAutoSkipTarget(intro, 95.0, introOnly))
        assertNull(tracker.consumeAutoSkipTarget(intro, 95.0, introOnly))

        tracker.resetForEpisode("m-1:ep-1")
        assertNull(tracker.consumeAutoSkipTarget(intro, 95.0, introOnly))

        val outroOnly = AutoSkipPolicy(skipIntro = false, skipOutro = true)
        assertEquals(1410.0, tracker.consumeAutoSkipTarget(outro, 1325.0, outroOnly))
        assertNull(tracker.consumeAutoSkipTarget(outro, 1325.0, outroOnly))

        tracker.resetForEpisode("m-1:ep-2")
        val both = AutoSkipPolicy(skipIntro = true, skipOutro = true)
        assertEquals(180.0, tracker.consumeAutoSkipTarget(intro, 95.0, both))
        assertEquals(1410.0, tracker.consumeAutoSkipTarget(outro, 1325.0, both))
    }

    @Test
    fun tvRemoteMediaAndDpadKeycodesMapToExpectedActions() {
        fun resolve(code: Int, hud: Boolean = false, sheet: Boolean = false) =
            resolvePlayerKeyAction(code, hudVisible = hud, sheetOpen = sheet, canControl = true, hasActiveSkip = false, hasCaptions = false)

        assertEquals(PlayerKeyAction.Play, resolve(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(PlayerKeyAction.Pause, resolve(KeyEvent.KEYCODE_MEDIA_PAUSE, hud = true))
        assertEquals(PlayerKeyAction.TogglePlayPause, resolve(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(PlayerKeyAction.SeekDelta(10.0), resolve(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, hud = true))
        assertEquals(PlayerKeyAction.SeekDelta(-10.0), resolve(KeyEvent.KEYCODE_MEDIA_REWIND))
        assertEquals(PlayerKeyAction.KeepHudPassThrough, resolve(KeyEvent.KEYCODE_DPAD_RIGHT, hud = true))
        assertEquals(PlayerKeyAction.SeekDelta(10.0, revealHud = false), resolve(KeyEvent.KEYCODE_DPAD_RIGHT, hud = false))
        assertEquals(PlayerKeyAction.SeekDelta(-10.0, revealHud = false), resolve(KeyEvent.KEYCODE_DPAD_LEFT, hud = false))
        assertEquals(PlayerKeyAction.Ignore, resolve(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, hud = true, sheet = true))
    }
}
