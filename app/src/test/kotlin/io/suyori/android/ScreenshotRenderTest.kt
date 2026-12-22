package io.suyori.android

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.auth.DeviceCodePanel
import io.suyori.android.ui.auth.LoginProvidersPanel
import io.suyori.android.ui.components.FilterPillRow
import io.suyori.android.ui.components.PosterCard
import io.suyori.android.ui.components.SuyoriBrandMark
import io.suyori.android.ui.details.EpisodeSection
import io.suyori.android.ui.details.RelationsRail
import io.suyori.android.ui.details.TitleHeroHeader
import io.suyori.android.ui.home.HomeScreen
import io.suyori.android.ui.navigation.AdaptiveShell
import io.suyori.android.ui.navigation.TopDestination
import io.suyori.android.ui.player.CinemaHudOverlay
import io.suyori.android.ui.schedule.LocalAiringItem
import io.suyori.android.ui.schedule.ScheduleMobileAgenda
import io.suyori.android.ui.schedule.ScheduleWeekGrid
import io.suyori.android.ui.streams.StreamFilterLogic
import io.suyori.android.ui.streams.StreamOptionRow
import io.suyori.android.ui.streams.StreamQuickFilter
import io.suyori.android.ui.theme.SuyoriMonoTextStyle
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.android.ui.theme.tabular
import io.suyori.core.AiringScheduleEntry
import io.suyori.core.AuthProviderInfo
import io.suyori.core.MediaDomain
import io.suyori.core.WatchStatus
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Renders real Compose UI pixels across Phone (390x844), Tablet (1280x800), and TV (1920x1080). */
@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenshotRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File(
        System.getProperty("suyori.screenshotDir") ?: "build/reports/screenshots",
    )

    @Before
    fun setUp() {
        outDir.mkdirs()
        SingletonImageLoader.setUnsafe(ScreenshotFixtures.imageLoader(RuntimeEnvironment.getApplication()))
    }

    private fun capture(name: String, isTv: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent {
            SuyoriTheme(isTv = isTv) {
                Box(Modifier.fillMaxSize().background(SuyoriPalette.CanvasBase)) {
                    content()
                }
            }
        }
        rule.waitForIdle()
        // Wait briefly for async Coil memory fetcher to commit bitmaps.
        Thread.sleep(60)
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView.rootView
            val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Composable
    private fun StreamPickerCard(modifier: Modifier = Modifier) {
        Column(
            modifier = modifier
                .clip(RoundedCornerShape(SuyoriRadii.Xl))
                .background(SuyoriPalette.SurfaceElevated)
                .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text("Beyond the Northern Ridge", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                Text("Episode 3 · 3 versions", style = MaterialTheme.typography.bodySmall.tabular(), color = SuyoriPalette.TextSecondary)
            }
            FilterPillRow(
                items = StreamFilterLogic.availableFilters(ScreenshotFixtures.streamOptions),
                selected = StreamQuickFilter.ALL,
                labelOf = { it.label },
                onSelect = {},
                contentPadding = PaddingValues(0.dp),
            )
            ScreenshotFixtures.streamOptions.forEachIndexed { idx, opt ->
                StreamOptionRow(opt, isActive = idx == 0, acquiringProgress = null, onSelect = {}, onCancelAcquire = null)
            }
        }
    }

    private fun hudSnapshot() = PlayerSnapshot(
        playWhenReady = true, position = 132.0, bufferedPosition = 420.0, duration = 1440.0,
        skip = ScreenshotFixtures.sampleSegments.first(),
    )

    // ---- Mobile (390x844 dp @ 2x -> 780x1688 px) ----
    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun signinMobile() = capture("signin-mobile") {
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(SuyoriPalette.ArtworkFallback, SuyoriPalette.CanvasBase), radius = 700f)), Alignment.Center) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SuyoriBrandMark(size = 36.dp)
                    Text("Suyori", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                }
                LoginProvidersPanel("https://media.example.org", listOf(AuthProviderInfo("oidc", "Pocket ID", supportsOidcPkce = true, supportsDeviceFlow = true)), false, false, {}, {}, {})
            }
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun homeMobile() = capture("home-mobile") {
        AdaptiveShell(TopDestination.HOME, false, {}) { HomeScreen("home", ScreenshotFixtures.homeShelves, false, null, {}, {}, {}, {}, {}) }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun detailsMobile() = capture("details-mobile") {
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            item { TitleHeroHeader(ScreenshotFixtures.detailMedia, MediaDomain.MEDIA_DOMAIN_ANIME, "Resume Ep 13", false, {}, {}, {}, {}, null) }
            item { EpisodeSection(ScreenshotFixtures.detailEpisodes, MediaDomain.MEDIA_DOMAIN_ANIME, ScreenshotFixtures.detailMedia.backdropUrl(), setOf("frieren-ep-1", "frieren-ep-2"), "frieren-ep-3", {}, {}, { _, _ -> }, Modifier.padding(horizontal = 16.dp)) }
            item { RelationsRail(ScreenshotFixtures.detailRelations, {}, 16.dp) }
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun calendarMobile() = capture("calendar-mobile") {
        val days = ScreenshotFixtures.weekDays()
        val today = LocalDate.now(ZoneId.systemDefault())
        val items = ScreenshotFixtures.sampleTitles.take(4).mapIndexed { i, m ->
            LocalAiringItem(AiringScheduleEntry(m, ScreenshotFixtures.detailEpisodes[i]), today, "%02d:00".format(15 + i * 2), i == 0)
        }
        AdaptiveShell(TopDestination.CALENDAR, false, {}) {
            Column(Modifier.fillMaxSize().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Schedule", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary, modifier = Modifier.padding(horizontal = 16.dp))
                ScheduleMobileAgenda(days, today, days.indexOf(today).coerceAtLeast(0), {}, items, {})
            }
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun libraryMobile() = capture("library-mobile") {
        AdaptiveShell(TopDestination.LIBRARY, false, {}) {
            Column(Modifier.fillMaxSize().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Library", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary, modifier = Modifier.padding(horizontal = 16.dp))
                FilterPillRow(WatchStatus.NATIVE_STATUSES, WatchStatus.WATCH_STATUS_WATCHING, { it.displayLabel }, {})
                LazyVerticalGrid(GridCells.Fixed(3), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(ScreenshotFixtures.sampleTitles) { m -> PosterCard(m, {}, showProgressBar = true, showScoreBadge = true) }
                }
            }
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun streamsMobile() = capture("streams-mobile") {
        Box(Modifier.fillMaxSize().background(SuyoriPalette.ModalBackdrop), Alignment.BottomCenter) {
            StreamPickerCard(Modifier.fillMaxWidth())
        }
    }

    // ---- Tablet (1280x800 px) ----
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun libraryTablet() = capture("library-tablet") {
        AdaptiveShell(TopDestination.LIBRARY, false, {}) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Library", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                FilterPillRow(WatchStatus.NATIVE_STATUSES, WatchStatus.WATCH_STATUS_WATCHING, { it.displayLabel }, {}, contentPadding = PaddingValues(0.dp))
                LazyVerticalGrid(GridCells.Fixed(6), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    items(ScreenshotFixtures.sampleTitles) { m -> PosterCard(m, {}, showProgressBar = true, showScoreBadge = true) }
                }
            }
        }
    }

    // ---- Android TV (1280x720 dp @ 1.5x -> 1920x1080 px) ----
    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun signinTv() = capture("signin-tv-device-code", isTv = true) {
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(SuyoriPalette.ArtworkFallback, SuyoriPalette.CanvasBase), radius = 900f)), Alignment.Center) {
            Column(Modifier.widthIn(max = 680.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SuyoriBrandMark(size = 38.dp)
                    Text("Suyori", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                }
                DeviceCodePanel(ScreenshotFixtures.deviceLoginSample, false, 584, {}, {}, {})
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun homeTv() = capture("home-tv", isTv = true) {
        AdaptiveShell(TopDestination.HOME, true, {}) { HomeScreen("home", ScreenshotFixtures.homeShelves, false, null, {}, {}, {}, {}, {}) }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun detailsTv() = capture("details-tv", isTv = true) {
        AdaptiveShell(TopDestination.HOME, true, {}) {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(24.dp), contentPadding = PaddingValues(bottom = 36.dp)) {
                item { TitleHeroHeader(ScreenshotFixtures.detailMedia, MediaDomain.MEDIA_DOMAIN_ANIME, "Resume Ep 13", false, {}, {}, {}, {}, null) }
                item { EpisodeSection(ScreenshotFixtures.detailEpisodes, MediaDomain.MEDIA_DOMAIN_ANIME, ScreenshotFixtures.detailMedia.backdropUrl(), setOf("frieren-ep-1", "frieren-ep-2"), "frieren-ep-3", {}, {}, { _, _ -> }, Modifier.padding(horizontal = 32.dp)) }
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun calendarTv() = capture("calendar-tv", isTv = true) {
        val days = ScreenshotFixtures.weekDays()
        val today = LocalDate.now(ZoneId.systemDefault())
        val map = days.associateWith { d ->
            ScreenshotFixtures.sampleTitles.take(if (d == today) 3 else 2).mapIndexed { i, m ->
                LocalAiringItem(AiringScheduleEntry(m, ScreenshotFixtures.detailEpisodes[i]), d, "%02d:00".format(16 + i * 2), d.isBefore(today))
            }
        }
        AdaptiveShell(TopDestination.CALENDAR, true, {}) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Schedule", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                ScheduleWeekGrid(days, today, map, {})
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun streamsTv() = capture("streams-tv", isTv = true) {
        Box(Modifier.fillMaxSize().background(SuyoriPalette.ModalBackdrop), Alignment.Center) {
            StreamPickerCard(Modifier.width(920.dp))
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun playerHudVisibleTv() = capture("player-hud-visible-tv", isTv = true) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), Color(0xFF09090B))))) {
            CinemaHudOverlay(true, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot(), ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, 3, true, ScreenshotFixtures.detailEpisodes.last(), true, {}, {}, {}, {}, {}, {}, {}, {}, FocusRequester())
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun playerHudHiddenTv() = capture("player-hud-hidden-tv", isTv = true) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), Color(0xFF09090B))))) {
            CinemaHudOverlay(false, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot().copy(skip = null), ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, null, true, null, true, {}, {}, {}, {}, {}, {}, {}, {}, FocusRequester())
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun playerStatsTv() = capture("player-stats-for-nerds-tv", isTv = true) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), Color(0xFF09090B))))) {
            CinemaHudOverlay(true, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot(), ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, 3, true, null, true, {}, {}, {}, {}, {}, {}, {}, {}, FocusRequester())
            Column(
                Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 80.dp)
                    .clip(RoundedCornerShape(SuyoriRadii.Lg)).background(Color(0xD909090B))
                    .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Lg)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Stats for Nerds", style = MaterialTheme.typography.titleSmall, color = SuyoriPalette.TextPrimary)
                Text("Delivery: Direct Stream", style = SuyoriMonoTextStyle, color = SuyoriPalette.TextPrimary)
                Text("Video: HEVC · 3840×2160 · HDR10", style = SuyoriMonoTextStyle, color = SuyoriPalette.TextPrimary)
                Text("Audio: EAC3 · 6ch · 48 kHz", style = SuyoriMonoTextStyle, color = SuyoriPalette.TextPrimary)
                Text("Player: Media3 ExoPlayer", style = SuyoriMonoTextStyle, color = SuyoriPalette.TextPrimary)
            }
        }
    }
}
