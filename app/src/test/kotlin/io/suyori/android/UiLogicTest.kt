package io.suyori.android

import io.suyori.android.ui.auth.QrMatrix
import io.suyori.android.ui.streams.StreamFilterLogic
import io.suyori.android.ui.streams.StreamQuickFilter
import io.suyori.core.AvailabilityState
import io.suyori.core.DolbyVisionProfile
import io.suyori.core.HdrProfile
import io.suyori.core.RankedStreamOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLogicTest {
    @Test
    fun streamFilterLogicHidesUnauthorizedUncachedAndDerivesPresentFilters() {
        val options = listOf(
            RankedStreamOption(
                optionId = "1",
                releaseTitle = "Title.S01E01.2160p.DV.HEVC.mkv",
                height = 2160,
                hdrProfile = HdrProfile.HDR_PROFILE_DOLBY_VISION,
                dolbyVisionProfile = DolbyVisionProfile.DOLBY_VISION_PROFILE_DV_HDR10,
                availability = AvailabilityState.AVAILABILITY_STATE_INSTANT_CACHED,
                badges = listOf("ASS"),
                dualAudio = true,
            ),
            RankedStreamOption(
                optionId = "2",
                releaseTitle = "Title.S01E01.1080p.WEB-DL.mkv",
                height = 1080,
                availability = AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED,
                acquisitionAllowed = false,
            ),
            RankedStreamOption(
                optionId = "3",
                releaseTitle = "Title.S01E01.1080p.BluRay.mkv",
                height = 1080,
                availability = AvailabilityState.AVAILABILITY_STATE_UNCACHED_DOWNLOAD_REQUIRED,
                acquisitionAllowed = true,
            ),
        )
        val visible = StreamFilterLogic.visibleOptions(options)
        assertEquals(listOf("1", "3"), visible.map { it.optionId })

        val filters = StreamFilterLogic.availableFilters(visible)
        assertTrue(StreamQuickFilter.UHD_4K in filters)
        assertTrue(StreamQuickFilter.FHD_1080P in filters)
        assertTrue(StreamQuickFilter.CACHED in filters)
        assertTrue(StreamQuickFilter.DV in filters)
        assertTrue(StreamQuickFilter.ASS in filters)
        assertTrue(StreamQuickFilter.DUAL_AUDIO in filters)
        assertFalse(StreamQuickFilter.HDR in filters)

        assertEquals(listOf("1"), StreamFilterLogic.apply(visible, StreamQuickFilter.UHD_4K).map { it.optionId })
        assertEquals("2.0 GB", StreamFilterLogic.formatSize(2L * 1024 * 1024 * 1024))
        assertEquals("22.5 Mbps", StreamFilterLogic.formatBitrate(22500))
        assertEquals("7.1", StreamFilterLogic.formatChannels(8))
    }

    @Test
    fun qrMatrixEncodesValidSquareMatrixAndRejectsOversizedPayload() {
        val matrix = QrMatrix.encode("https://id.example.org/device?user_code=WXYZ-1234")
        assertNotNull(matrix)
        val m = matrix!!
        assertEquals(m.size, m[0].size)
        // Top-left finder corners are dark modules
        assertTrue(m[0][0] && m[0][6] && m[6][0] && m[6][6])
        assertTrue(m[3][3]) // Finder center
        assertNull(QrMatrix.encode("x".repeat(200)))
    }
}
