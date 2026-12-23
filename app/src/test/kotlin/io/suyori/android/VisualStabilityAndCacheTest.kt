package io.suyori.android

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import io.suyori.android.session.ProfileViewCacheStore
import io.suyori.android.session.ScrollPosition
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.details.TitleDetailsContent
import io.suyori.android.ui.streams.StreamSelectorContent
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.EpisodeRef
import io.suyori.core.MediaDomain
import io.suyori.core.WatchStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class VisualStabilityAndCacheTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        ProfileViewCacheStore.clearAll()
        SingletonImageLoader.setUnsafe(ScreenshotFixtures.imageLoader(RuntimeEnvironment.getApplication()))
    }

    @After
    fun tearDown() {
        ProfileViewCacheStore.clearAll()
    }

    @Test
    fun profileViewCacheIsolatesProfilesAndRestoresScrollPosition() {
        val cacheA = ProfileViewCacheStore.forProfile("profile-a")
        val cacheB = ProfileViewCacheStore.forProfile("profile-b")
        cacheA.putHomeShelves("home", ScreenshotFixtures.homeShelves)
        cacheA.putScrollPosition("home:home", ScrollPosition(firstVisibleItemIndex = 2, firstVisibleItemScrollOffset = 48))
        cacheA.putLibraryPage(WatchStatus.WATCH_STATUS_WATCHING, MediaDomain.MEDIA_DOMAIN_ANIME, ScreenshotFixtures.sampleTitles)

        assertNotNull(cacheA.getHomeShelves("home"))
        assertNull(cacheB.getHomeShelves("home"))
        assertEquals(ScrollPosition(2, 48), cacheA.getScrollPosition("home:home"))
        assertEquals(ScrollPosition(0, 0), cacheB.getScrollPosition("home:home"))

        ProfileViewCacheStore.clearProfile("profile-a")
        assertNull(ProfileViewCacheStore.forProfile("profile-a").getHomeShelves("home"))
        assertEquals(ScrollPosition(0, 0), ProfileViewCacheStore.forProfile("profile-a").getScrollPosition("home:home"))
    }

    @Test
    fun skeletonIsSuppressedBelow150msAndShownAfterDelay() {
        var loading by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val showSkeleton = rememberDelayedLoading(loading, delayMs = 150L)
            Text(if (showSkeleton) "SKELETON" else "QUIET")
        }
        // Start LaunchedEffect on the initial frame, then stay quiet below 150ms.
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(100L)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("QUIET").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("SKELETON").fetchSemanticsNodes().isEmpty())

        // After 150ms elapses, skeleton becomes visible.
        rule.mainClock.advanceTimeBy(100L)
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("SKELETON").fetchSemanticsNodes().isNotEmpty())

        // Completing load hides skeleton immediately.
        rule.runOnUiThread { loading = false }
        rule.mainClock.advanceTimeBy(32L)
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("QUIET").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun alwaysChooseModeHidesStandaloneVersionsAndOpensSelectorDirectly() {
        val played = mutableListOf<EpisodeRef?>()
        val openedVersions = mutableListOf<EpisodeRef?>()
        rule.setContent {
            SuyoriTheme(isTv = true) {
                TitleDetailsContent(
                    media = ScreenshotFixtures.detailMedia,
                    episodes = ScreenshotFixtures.detailEpisodes,
                    relations = ScreenshotFixtures.detailRelations,
                    loading = false,
                    error = null,
                    expandSynopsis = false,
                    primaryFocusRequester = null,
                    alwaysChooseStream = true,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, ep -> played += ep },
                    onOpenVersions = { _, ep -> openedVersions += ep },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
        rule.waitForIdle()
        // No standalone Versions button or split chevron should exist in ALWAYS_CHOOSE mode.
        assertTrue(rule.onAllNodesWithContentDescription("Versions").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithContentDescription("Choose version").fetchSemanticsNodes().isEmpty())

        // Clicking hero Play opens Versions directly.
        rule.onNodeWithText("Resume S01E03").performClick()
        assertTrue(played.isEmpty())
        assertEquals(1, openedVersions.size)

        // Opening episode overflow menu must NOT duplicate Choose version in ALWAYS_CHOOSE mode.
        rule.onAllNodesWithContentDescription("Episode options")[0].performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Choose version").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("Mark unwatched").fetchSemanticsNodes().isNotEmpty() ||
            rule.onAllNodesWithText("Mark watched").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun autoPlayModeShowsSplitChevronAndEpisodeMenuChooseVersion() {
        val played = mutableListOf<EpisodeRef?>()
        val openedVersions = mutableListOf<EpisodeRef?>()
        rule.setContent {
            SuyoriTheme(isTv = true) {
                TitleDetailsContent(
                    media = ScreenshotFixtures.detailMedia,
                    episodes = ScreenshotFixtures.detailEpisodes,
                    relations = ScreenshotFixtures.detailRelations,
                    loading = false,
                    error = null,
                    expandSynopsis = false,
                    primaryFocusRequester = null,
                    alwaysChooseStream = false,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, ep -> played += ep },
                    onOpenVersions = { _, ep -> openedVersions += ep },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
        rule.waitForIdle()
        // Hero shows compact split chevron, no standalone Versions icon button.
        assertTrue(rule.onAllNodesWithContentDescription("Versions").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithContentDescription("Choose version").performClick()
        assertEquals(1, openedVersions.size)
        assertTrue(played.isEmpty())

        // Primary hero Play click starts 1-click playback.
        rule.onNodeWithText("Resume S01E03").performClick()
        assertEquals(1, played.size)

        // Episode overflow menu exposes Choose version.
        rule.onAllNodesWithContentDescription("Episode options")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Choose version").performClick()
        assertEquals(2, openedVersions.size)
    }

    private fun assertVersionsHeaderNonOverlapping(isTv: Boolean, isPhone: Boolean) {
        val longTitle = "Beyond the Northern Ridge: Extended Director's Edition Chronicle"
        rule.setContent {
            SuyoriTheme(isTv = isTv) {
                Box(Modifier.fillMaxSize().background(SuyoriPalette.ModalBackdrop), Alignment.Center) {
                    val modalMod = if (isPhone) {
                        Modifier.fillMaxWidth().heightIn(max = 680.dp)
                            .clip(RoundedCornerShape(topStart = SuyoriRadii.SheetTop, topEnd = SuyoriRadii.SheetTop))
                            .background(SuyoriPalette.SurfaceFrostedModal)
                    } else {
                        Modifier.width(if (isTv) 920.dp else 720.dp).fillMaxHeight(0.84f)
                            .clip(RoundedCornerShape(SuyoriRadii.Xl))
                            .background(SuyoriPalette.SurfaceFrostedModal)
                            .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl))
                    }
                    Box(modalMod) {
                        StreamSelectorContent(
                            title = longTitle,
                            subtitle = "S01E03",
                            options = ScreenshotFixtures.streamOptions,
                            loading = false,
                            activeOptionId = "opt-1",
                            savedPositionSeconds = 540.0,
                            acquiringOptionId = null,
                            acquiringProgress = null,
                            onSelectOption = { _, _ -> },
                            onCancelAcquire = {},
                            onRefresh = {},
                            onDismiss = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        val titleBounds = rule.onNodeWithTag("versions-title").getUnclippedBoundsInRoot()
        val refreshBounds = rule.onNodeWithTag("versions-refresh").getUnclippedBoundsInRoot()
        val closeBounds = rule.onNodeWithTag("versions-close").getUnclippedBoundsInRoot()

        assertFalse("Title overlaps Refresh ($titleBounds vs $refreshBounds)", titleBounds.right > refreshBounds.left)
        assertFalse("Refresh overlaps Close ($refreshBounds vs $closeBounds)", refreshBounds.right > closeBounds.left)
        assertTrue("Refresh button missing width", (refreshBounds.right - refreshBounds.left) >= 44.dp)
        assertTrue("Close button missing width", (closeBounds.right - closeBounds.left) >= 44.dp)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun versionsHeaderCleanOnPhone() =
        assertVersionsHeaderNonOverlapping(isTv = false, isPhone = true)

    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun versionsHeaderCleanOnTablet() =
        assertVersionsHeaderNonOverlapping(isTv = false, isPhone = false)

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun versionsHeaderCleanOnTv() =
        assertVersionsHeaderNonOverlapping(isTv = true, isPhone = false)
}
