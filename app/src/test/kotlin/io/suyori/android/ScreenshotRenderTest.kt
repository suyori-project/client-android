package io.suyori.android

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.auth.DeviceCodePanel
import io.suyori.android.ui.auth.LoginProvidersPanel
import io.suyori.android.ui.components.SuyoriBrandMark
import io.suyori.android.ui.details.TitleDetailsContent
import io.suyori.android.ui.home.HomeScreen
import io.suyori.android.ui.library.LibraryScreenContent
import io.suyori.android.ui.navigation.AdaptiveShell
import io.suyori.android.ui.navigation.TopDestination
import io.suyori.android.ui.player.CinemaHudOverlay
import io.suyori.android.ui.player.PlayerErrorRecoveryOverlay
import io.suyori.android.ui.player.PlayerSettingsSheetPanel
import io.suyori.android.ui.player.StatsForNerdsContent
import io.suyori.android.ui.player.VideoAspectMode
import io.suyori.android.ui.schedule.LocalAiringItem
import io.suyori.android.ui.schedule.ScheduleScreenContent
import io.suyori.android.ui.streams.StreamSelectorContent
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.AiringScheduleEntry
import io.suyori.core.AuthProviderInfo
import io.suyori.core.DeliveryMode
import io.suyori.core.FallbackDecision
import io.suyori.core.FallbackTrace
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

/** Renders authentic production Compose composables across Phone, Tablet, and Android TV (1920x1080). */
@OptIn(DelicateCoilApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenshotRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File(System.getProperty("suyori.screenshotDir") ?: "build/reports/screenshots")

    @Before
    fun setUp() {
        outDir.mkdirs()
        SingletonImageLoader.setUnsafe(ScreenshotFixtures.imageLoader(RuntimeEnvironment.getApplication()))
    }

    private fun capture(
        name: String,
        isTv: Boolean = false,
        initialFocus: FocusRequester? = null,
        content: @Composable () -> Unit,
    ) {
        var inputModeManager: androidx.compose.ui.input.InputModeManager? = null
        rule.setContent {
            inputModeManager = LocalInputModeManager.current
            SuyoriTheme(isTv = isTv) {
                Box(Modifier.fillMaxSize().background(SuyoriPalette.CanvasBase)) {
                    content()
                }
            }
            if (isTv && initialFocus != null) {
                LaunchedEffect(Unit) {
                    inputModeManager?.requestInputMode(InputMode.Keyboard)
                    runCatching { initialFocus.requestFocus() }
                }
            }
        }
        rule.waitForIdle()
        if (isTv) {
            rule.runOnUiThread {
                val root = rule.activity.window.decorView.rootView
                root.isFocusableInTouchMode = true
                root.requestFocus()
                inputModeManager?.requestInputMode(InputMode.Keyboard)
                if (initialFocus != null) {
                    runCatching { initialFocus.requestFocus() }
                }
            }
            rule.waitForIdle()
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(450L)
        rule.waitForIdle()
        Thread.sleep(260)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(260L)
        rule.waitForIdle()
        rule.runOnUiThread {
            val view = rule.activity.window.decorView.rootView
            val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun hudSnapshot() = PlayerSnapshot(
        playWhenReady = true,
        position = 132.0,
        bufferedPosition = 420.0,
        duration = 1440.0,
        skip = ScreenshotFixtures.sampleSegments.first(),
        videoFormatLabel = "HEVC · 3840×2160 · HDR10",
        audioFormatLabel = "EAC3 · 6ch · 48 kHz",
    )

    private fun watchingTitles() = ScreenshotFixtures.watchingLibraryTitles.filter {
        it.profileEntry?.status == WatchStatus.WATCH_STATUS_WATCHING
    }

    private fun sampleTrace() = FallbackTrace(
        traceId = "trace-1",
        selectedMode = DeliveryMode.DELIVERY_MODE_DIRECT_STREAM,
        selectedSourcePluginId = "source_test_a",
        decisions = listOf(
            FallbackDecision("capability_match", "opt-1", "selected", "Direct play HEVC 10-bit"),
            FallbackDecision("codec_check", "opt-2", "ranked_lower", "Lower bitrate"),
        ),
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
        AdaptiveShell(TopDestination.HOME, hideMobileBottomBar = false, onSelect = {}) {
            HomeScreen("home", ScreenshotFixtures.homeShelves, false, null, {}, {}, {}, {}, {}, onOpenVersions = {})
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun detailsMobile() = capture("details-always-choose-mobile") {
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
            onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
            onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
        )
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun detailsAutoPlayMobile() = capture("details-auto-play-mobile") {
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
            onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
            onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
        )
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun calendarMobile() = capture("calendar-mobile") {
        val days = ScreenshotFixtures.weekDays()
        val today = LocalDate.now(ZoneId.systemDefault())
        val items = ScreenshotFixtures.sampleTitles.take(4).mapIndexed { i, m ->
            LocalAiringItem(AiringScheduleEntry(m, ScreenshotFixtures.detailEpisodes[i]), today, "%02d:00".format(15 + i * 2), i == 0)
        }
        AdaptiveShell(TopDestination.CALENDAR, false, {}) {
            ScheduleScreenContent(
                weekStart = days.first(), weekDays = days, today = today,
                selectedDomain = null, inLibraryOnly = false,
                selectedDayIndex = days.indexOf(today).coerceAtLeast(0),
                itemsByDay = mapOf(today to items), loading = false, error = null,
                onPrevWeek = {}, onToday = {}, onNextWeek = {},
                onSelectDomain = {}, onToggleInLibrary = {}, onSelectDay = {},
                onRetry = {}, onOpenDetails = {},
            )
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun libraryMobile() = capture("library-mobile") {
        AdaptiveShell(TopDestination.LIBRARY, false, {}) {
            LibraryScreenContent(
                selectedStatus = WatchStatus.WATCH_STATUS_WATCHING,
                selectedDomain = null,
                items = watchingTitles().take(3),
                conflictCount = 2,
                pendingOfflineMutations = 0,
                loading = false, syncing = false, error = null,
                onSelectStatus = {}, onSelectDomain = {}, onOpenConflicts = {},
                onRetryPending = {}, onSync = {}, onRetry = {},
                onOpenDetails = {}, onEditMedia = {}, onOpenSearch = {},
            )
        }
    }

    @Test @Config(qualifiers = "w390dp-h844dp-xhdpi") fun streamsMobile() = capture("streams-mobile") {
        Box(Modifier.fillMaxSize()) {
            TitleDetailsContent(
                media = ScreenshotFixtures.detailMedia,
                episodes = ScreenshotFixtures.detailEpisodes,
                relations = ScreenshotFixtures.detailRelations,
                loading = false, error = null, expandSynopsis = false,
                primaryFocusRequester = null, alwaysChooseStream = true,
                onBack = {}, onRetry = {}, onToggleSynopsis = {},
                onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
                onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
            )
            Box(Modifier.fillMaxSize().background(SuyoriPalette.ModalBackdrop), Alignment.BottomCenter) {
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 680.dp)
                        .clip(RoundedCornerShape(topStart = SuyoriRadii.SheetTop, topEnd = SuyoriRadii.SheetTop))
                        .background(SuyoriPalette.SurfaceFrostedModal),
                ) {
                    StreamSelectorContent(
                        title = "Beyond the Northern Ridge", subtitle = "S01E03",
                        options = ScreenshotFixtures.streamOptions, loading = false,
                        activeOptionId = "opt-1", savedPositionSeconds = 312.0,
                        acquiringOptionId = null, acquiringProgress = null,
                        onSelectOption = { _, _ -> }, onCancelAcquire = {}, onRefresh = {}, onDismiss = {},
                    )
                }
            }
        }
    }

    // ---- Tablet (1280x800 px) ----
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun detailsTablet() = capture("details-auto-play-tablet") {
        AdaptiveShell(TopDestination.HOME, false, {}) {
            TitleDetailsContent(
                media = ScreenshotFixtures.detailMedia,
                episodes = ScreenshotFixtures.detailEpisodes,
                relations = ScreenshotFixtures.detailRelations,
                loading = false, error = null, expandSynopsis = false,
                primaryFocusRequester = null, alwaysChooseStream = false,
                onBack = {}, onRetry = {}, onToggleSynopsis = {},
                onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
                onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
            )
        }
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun streamsTablet() = capture("streams-tablet") {
        Box(Modifier.fillMaxSize()) {
            AdaptiveShell(TopDestination.HOME, false, {}) {
                TitleDetailsContent(
                    media = ScreenshotFixtures.detailMedia,
                    episodes = ScreenshotFixtures.detailEpisodes,
                    relations = ScreenshotFixtures.detailRelations,
                    loading = false, error = null, expandSynopsis = false,
                    primaryFocusRequester = null, alwaysChooseStream = true,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
            Box(Modifier.fillMaxSize().background(SuyoriPalette.ModalBackdrop), Alignment.Center) {
                Box(
                    Modifier.width(720.dp).fillMaxHeight(0.84f)
                        .clip(RoundedCornerShape(SuyoriRadii.Xl))
                        .background(SuyoriPalette.SurfaceFrostedModal)
                        .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl)),
                ) {
                    StreamSelectorContent(
                        title = "Beyond the Northern Ridge", subtitle = "S01E03",
                        options = ScreenshotFixtures.streamOptions, loading = false,
                        activeOptionId = "opt-1", savedPositionSeconds = 312.0,
                        acquiringOptionId = null, acquiringProgress = null,
                        onSelectOption = { _, _ -> }, onCancelAcquire = {}, onRefresh = {}, onDismiss = {},
                    )
                }
            }
        }
    }
    @Test @Config(qualifiers = "w1280dp-h800dp-mdpi") fun libraryTablet() = capture("library-tablet") {
        AdaptiveShell(TopDestination.LIBRARY, false, {}) {
            LibraryScreenContent(
                selectedStatus = WatchStatus.WATCH_STATUS_WATCHING,
                selectedDomain = null,
                items = watchingTitles(),
                conflictCount = 0,
                pendingOfflineMutations = 0,
                loading = false, syncing = false, error = null,
                onSelectStatus = {}, onSelectDomain = {}, onOpenConflicts = {},
                onRetryPending = {}, onSync = {}, onRetry = {},
                onOpenDetails = {}, onEditMedia = {}, onOpenSearch = {},
            )
        }
    }

    // ---- Android TV (1280x720 dp @ 1.5x -> 1920x1080 px) with REAL focus rings ----
    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun signinTv() {
        val focus = FocusRequester()
        capture("signin-tv-device-code", isTv = true, initialFocus = focus) {
            Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(SuyoriPalette.ArtworkFallback, SuyoriPalette.CanvasBase), radius = 900f)), Alignment.Center) {
                Column(Modifier.widthIn(max = 680.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SuyoriBrandMark(size = 38.dp)
                        Text("Suyori", style = MaterialTheme.typography.headlineSmall, color = SuyoriPalette.TextPrimary)
                    }
                    DeviceCodePanel(ScreenshotFixtures.deviceLoginSample, false, 584, {}, {}, {}, primaryFocusRequester = focus)
                }
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun homeTv() {
        val focus = FocusRequester()
        capture("home-tv", isTv = true, initialFocus = focus) {
            AdaptiveShell(TopDestination.HOME, true, {}) {
                HomeScreen("home", ScreenshotFixtures.homeShelves, false, null, {}, {}, {}, {}, {}, primaryFocusRequester = focus, onOpenVersions = {})
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun detailsTv() {
        val focus = FocusRequester()
        capture("details-always-choose-tv", isTv = true, initialFocus = focus) {
            AdaptiveShell(TopDestination.HOME, true, {}) {
                TitleDetailsContent(
                    media = ScreenshotFixtures.detailMedia,
                    episodes = ScreenshotFixtures.detailEpisodes,
                    relations = ScreenshotFixtures.detailRelations,
                    loading = false, error = null, expandSynopsis = false,
                    primaryFocusRequester = focus,
                    alwaysChooseStream = true,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun detailsAutoPlayTv() {
        val focus = FocusRequester()
        capture("details-auto-play-tv", isTv = true, initialFocus = focus) {
            AdaptiveShell(TopDestination.HOME, true, {}) {
                TitleDetailsContent(
                    media = ScreenshotFixtures.detailMedia,
                    episodes = ScreenshotFixtures.detailEpisodes,
                    relations = ScreenshotFixtures.detailRelations,
                    loading = false, error = null, expandSynopsis = false,
                    primaryFocusRequester = focus,
                    alwaysChooseStream = false,
                    onBack = {}, onRetry = {}, onToggleSynopsis = {},
                    onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
                    onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                )
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun calendarTv() {
        val focus = FocusRequester()
        capture("calendar-tv", isTv = true, initialFocus = focus) {
            val days = ScreenshotFixtures.weekDays()
            val today = LocalDate.now(ZoneId.systemDefault())
            val map = days.associateWith { d ->
                ScreenshotFixtures.sampleTitles.take(if (d == today) 3 else 2).mapIndexed { i, m ->
                    LocalAiringItem(AiringScheduleEntry(m, ScreenshotFixtures.detailEpisodes[i]), d, "%02d:00".format(16 + i * 2), d.isBefore(today))
                }
            }
            AdaptiveShell(TopDestination.CALENDAR, true, {}) {
                ScheduleScreenContent(
                    weekStart = days.first(), weekDays = days, today = today,
                    selectedDomain = null, inLibraryOnly = false,
                    selectedDayIndex = days.indexOf(today).coerceAtLeast(0),
                    itemsByDay = map, loading = false, error = null,
                    onPrevWeek = {}, onToday = {}, onNextWeek = {},
                    onSelectDomain = {}, onToggleInLibrary = {}, onSelectDay = {},
                    onRetry = {}, onOpenDetails = {}, initialFocusRequester = focus,
                )
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun streamsTv() {
        val focus = FocusRequester()
        capture("streams-tv", isTv = true, initialFocus = focus) {
            Box(Modifier.fillMaxSize()) {
                AdaptiveShell(TopDestination.HOME, true, {}) {
                    TitleDetailsContent(
                        media = ScreenshotFixtures.detailMedia,
                        episodes = ScreenshotFixtures.detailEpisodes,
                        relations = ScreenshotFixtures.detailRelations,
                        loading = false, error = null, expandSynopsis = false,
                        primaryFocusRequester = null, alwaysChooseStream = true,
                        onBack = {}, onRetry = {}, onToggleSynopsis = {},
                        onPlay = { _, _ -> }, onOpenVersions = { _, _ -> },
                        onEditLibrary = {}, onOpenRelated = {}, onToggleEpisodeWatched = { _, _, _ -> },
                    )
                }
                Box(Modifier.fillMaxSize().background(SuyoriPalette.ModalBackdrop), Alignment.Center) {
                    Box(
                        Modifier.width(920.dp).fillMaxHeight(0.84f)
                            .clip(RoundedCornerShape(SuyoriRadii.Xl))
                            .background(SuyoriPalette.SurfaceFrostedModal)
                            .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl)),
                    ) {
                        StreamSelectorContent(
                            title = "Beyond the Northern Ridge", subtitle = "S01E03",
                            options = ScreenshotFixtures.streamOptions, loading = false,
                            activeOptionId = "opt-1", savedPositionSeconds = 540.0,
                            acquiringOptionId = null, acquiringProgress = null,
                            onSelectOption = { _, _ -> }, onCancelAcquire = {}, onRefresh = {}, onDismiss = {},
                            initialFocusRequester = focus,
                        )
                    }
                }
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun playerHudVisibleTv() {
        val playFocus = FocusRequester()
        capture("player-hud-visible-tv", isTv = true, initialFocus = playFocus) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), SuyoriPalette.CanvasBase)))) {
                CinemaHudOverlay(
                    true, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot(),
                    ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, 3, true,
                    ScreenshotFixtures.detailEpisodes.last(), true,
                    {}, {}, {}, {}, {}, {}, {}, {}, playFocus,
                )
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun playerHudHiddenTv() = capture("player-hud-hidden-tv", isTv = true) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), SuyoriPalette.CanvasBase)))) {
            CinemaHudOverlay(
                false, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot().copy(skip = null),
                ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, null, true,
                null, true, {}, {}, {}, {}, {}, {}, {}, {}, remember { FocusRequester() },
            )
        }
    }

    @Test @Config(qualifiers = "w844dp-h390dp-xhdpi") fun playerHudVisibleMobile() = capture("player-hud-visible-mobile") {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), SuyoriPalette.CanvasBase)))) {
            CinemaHudOverlay(
                true, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot(),
                ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, null, true,
                ScreenshotFixtures.detailEpisodes.last(), true,
                {}, {}, {}, {}, {}, {}, {}, {}, remember { FocusRequester() },
            )
        }
    }

    @Test @Config(qualifiers = "w844dp-h390dp-xhdpi") fun playerErrorRecoveryMobile() = capture("player-error-recovery-mobile") {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), SuyoriPalette.CanvasBase)))) {
            PlayerErrorRecoveryOverlay(
                message = "No alternate stream available. Retry or choose another version.",
                onRetry = {},
                onChooseVersion = {},
                onBack = {},
            )
        }
    }

    @Test @Config(qualifiers = "w844dp-h390dp-xhdpi") fun playerStatsMobile() = capture("player-stats-for-nerds-mobile") {
        val richTrace = FallbackTrace(
            traceId = "trace-2",
            selectedMode = DeliveryMode.DELIVERY_MODE_DIRECT_STREAM,
            selectedSourcePluginId = "source_test_a",
            decisions = listOf(
                FallbackDecision("capability_match", "opt-1", "selected", "Direct play HEVC 10-bit"),
                FallbackDecision("codec_check", "opt-2", "ranked_lower", "Lower bitrate"),
                FallbackDecision("container_check", "opt-3", "compatible", "HLS remux available"),
                FallbackDecision("audio_check", "opt-4", "compatible", "EAC3 stereo downmix"),
                FallbackDecision("subtitle_check", "opt-5", "attached", "External ASS track"),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), SuyoriPalette.CanvasBase)))) {
            CinemaHudOverlay(
                true, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot(),
                ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, null, true,
                ScreenshotFixtures.detailEpisodes.last(), true,
                {}, {}, {}, {}, {}, {}, {}, {}, remember { FocusRequester() },
            )
            StatsForNerdsContent(
                deliveryLabel = "Direct stream",
                videoFormatLabel = "HEVC · 3840×2160 · HDR10",
                audioFormatLabel = "EAC3 · 6ch · 48 kHz",
                sessionId = "sess-9a4f8b2c",
                trace = richTrace,
                onClose = {},
                modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 72.dp),
            )
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun playerSettingsTv() {
        val toggleFocus = FocusRequester()
        capture("player-settings-tv", isTv = true, initialFocus = toggleFocus) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), SuyoriPalette.CanvasBase)))) {
                CinemaHudOverlay(
                    false, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot(),
                    ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, 3, true,
                    ScreenshotFixtures.detailEpisodes.last(), true,
                    {}, {}, {}, {}, {}, {}, {}, {}, remember { FocusRequester() },
                    showFloatingPrompts = false,
                )
                PlayerSettingsSheetPanel(
                    playbackSpeed = 1.0f,
                    aspectMode = VideoAspectMode.FIT,
                    autoNext = true,
                    autoSkipIntro = true,
                    autoSkipOutro = false,
                    showStats = true,
                    roomParticipantCount = 3,
                    onSpeedChange = {}, onAspectChange = {}, onAutoNextChange = {},
                    onAutoSkipIntroChange = {}, onAutoSkipOutroChange = {},
                    onOpenTogether = {}, onToggleStatsForNerds = {}, onDismiss = {},
                    autoSkipIntroFocus = toggleFocus,
                )
            }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h720dp-hdpi") fun playerStatsTv() = capture("player-stats-for-nerds-tv", isTv = true) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF102A43), Color(0xFF243B53), SuyoriPalette.CanvasBase)))) {
            CinemaHudOverlay(
                true, "Beyond the Northern Ridge", "Episode 3 · Frostline", hudSnapshot(),
                ScreenshotFixtures.sampleChapters, ScreenshotFixtures.sampleSegments, null, 3, true,
                null, true, {}, {}, {}, {}, {}, {}, {}, {}, remember { FocusRequester() },
            )
            StatsForNerdsContent(
                deliveryLabel = "Direct Stream",
                videoFormatLabel = "HEVC · 3840×2160 · HDR10",
                audioFormatLabel = "EAC3 · 6ch · 48 kHz",
                sessionId = "sess-9a4f8b2c",
                trace = sampleTrace(),
                onClose = {},
                modifier = Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 80.dp),
            )
        }
    }
}
