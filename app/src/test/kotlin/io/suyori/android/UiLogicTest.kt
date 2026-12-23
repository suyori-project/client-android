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

    @Test
    fun qrMatrixCopy2FormatBitsMatchCopy1AndVersion6InterleavesTwoBlocks() {
        val m = QrMatrix.encode("https://id.example.org/device?user_code=WXYZ-1234")!!
        val n = m.size
        // ISO/IEC 18004: Copy 1 horizontal (8, 0..5) holds bits 14..9; Copy 2 vertical (n-1..n-6, 8) holds bits 14..9.
        for (i in 0..5) {
            assertEquals("Format bit $i mismatch", m[8][i], m[n - 1 - i][8])
        }
        assertEquals("Format bit 8 mismatch", m[8][7], m[n - 7][8])
        // Dark module fixed at (n - 8, 8).
        assertTrue(m[n - 8][8])

        // Version 6-L payload (120 bytes -> 2 interleaved (68, 18) blocks = 172 codewords).
        val v6 = QrMatrix.encode("https://id.example.org/device/" + "a".repeat(90))
        assertNotNull(v6)
        assertEquals(41, v6!!.size)

        val blockData = IntArray(136) { it }
        val interleaved = QrMatrix.interleaveBlocks(blockData, blockCount = 2, ecPerBlock = 18)
        assertEquals(172, interleaved.size)
        // First two bytes come from block 0 index 0 and block 1 index 0.
        assertEquals(0, interleaved[0])
        assertEquals(68, interleaved[1])
        assertEquals(1, interleaved[2])
        assertEquals(69, interleaved[3])
    }
}
