package io.suyori.android.ui.player

import android.app.Activity
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.util.UnstableApi
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.components.SuyoriToastBanner
import io.suyori.android.ui.components.rememberDelayedLoading
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.core.EpisodeMetadata
import io.suyori.core.MediaDomain
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val BACKGROUND_RELEASE_TIMEOUT_MS = 5L * 60L * 1000L

/**
 * Full-bleed edge-to-edge Cinema Player with Media3/ExoPlayer (`useController = false`),
 * 2.8s auto-hiding HUD, 33/34/33 touch double-tap seek with combo ripple, TV remote & D-pad
 * controls, buffering/error recovery, and Stats for Nerds tucked inside Settings.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    engine: PlayerEngine,
    title: String,
    subtitle: String?,
    nextEpisode: EpisodeMetadata?,
    autoNextEnabled: Boolean,
    autoSkipIntroEnabled: Boolean,
    autoSkipOutroEnabled: Boolean,
    toastMessage: String?,
    onAutoNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
    onOpenVersions: (Double) -> Unit,
    onPlayNextEpisode: () -> Unit,
    onBack: () -> Unit,
    playbackError: String? = null,
    retryingPlayback: Boolean = false,
    onRetryPlayback: () -> Unit = {},
    mediaDomain: MediaDomain = MediaDomain.MEDIA_DOMAIN_UNSPECIFIED,
    backgroundReleaseTimeoutMs: Long = BACKGROUND_RELEASE_TIMEOUT_MS,
    initialHudVisible: Boolean = true,
) {
    val context = LocalContext.current
    val formFactor = LocalSuyoriFormFactor.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val playButtonFocus = remember { FocusRequester() }
    val stageFocus = remember { FocusRequester() }
    val autoSkipTracker = remember { AutoSkipTracker() }
    val episodeKey = "${engine.target.mediaId}:${engine.target.episodeId.orEmpty()}"

    var snapshot by remember(engine) { mutableStateOf(PlayerSnapshot()) }
    var hudVisible by remember(engine) { mutableStateOf(initialHudVisible) }
    var lastInteraction by remember(engine) { mutableLongStateOf(System.currentTimeMillis()) }
    var scrubbing by remember(engine) { mutableStateOf(false) }
    var activeSheet by remember(engine) { mutableStateOf(PlayerSheetKind.NONE) }
    var showStats by remember(engine) { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(VideoAspectMode.FIT) }
    var nextEpisodeDismissed by remember(engine) { mutableStateOf(false) }
    var seekCombo by remember(engine) { mutableStateOf<SeekComboState?>(null) }
    var backgroundReleaseJob by remember(engine) { mutableStateOf<Job?>(null) }
    var stoppedInBackground by remember(engine) { mutableStateOf(false) }

    val latestAutoSkipIntro by rememberUpdatedState(autoSkipIntroEnabled)
    val latestAutoSkipOutro by rememberUpdatedState(autoSkipOutroEnabled)
    val latestOnBack by rememberUpdatedState(onBack)
    val latestPlaybackError by rememberUpdatedState(playbackError)

    val showBufferingSpinner = rememberDelayedLoading(
        loading = snapshot.isBuffering && snapshot.playWhenReady && playbackError == null,
        delayMs = 200L,
    )

    fun touchHud() {
        hudVisible = true
        lastInteraction = System.currentTimeMillis()
    }

    fun applyStageSeekDelta(zone: TapSeekZone, deltaSeconds: Double, showRipple: Boolean) {
        engine.seekBy(deltaSeconds)
        snapshot = engine.tick()
        if (showRipple) {
            val now = System.currentTimeMillis()
            seekCombo = SeekComboAccumulator.onDoubleTap(seekCombo, zone, now)
        }
    }

    LaunchedEffect(episodeKey) {
        autoSkipTracker.resetForEpisode(episodeKey)
    }

    LaunchedEffect(seekCombo?.pulseId) {
        val current = seekCombo ?: return@LaunchedEffect
        delay(SeekComboAccumulator.COMBO_WINDOW_MS)
        if (seekCombo?.pulseId == current.pulseId) {
            seekCombo = null
        }
    }

    LaunchedEffect(hudVisible, activeSheet, playbackError, formFactor.isTv) {
        if (playbackError != null) return@LaunchedEffect
        if (!hudVisible && activeSheet == PlayerSheetKind.NONE) {
            runCatching { stageFocus.requestFocus() }
        } else if (hudVisible && activeSheet == PlayerSheetKind.NONE && formFactor.isTv) {
            delay(50)
            runCatching { playButtonFocus.requestFocus() }
        }
    }

    PlayerImmersiveSystemBarsEffect(activity = activity, isTv = formFactor.isTv)

    BackHandler {
        when {
            activeSheet != PlayerSheetKind.NONE -> activeSheet = PlayerSheetKind.NONE
            showStats -> showStats = false
            else -> onBack()
        }
    }

    // Backgrounding or screen lock pauses and flushes progress without closing the player.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        stoppedInBackground = true
        engine.pauseAndFlush()
        snapshot = engine.tick()
        backgroundReleaseJob?.cancel()
        backgroundReleaseJob = scope.launch {
            delay(backgroundReleaseTimeoutMs)
            latestOnBack()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        backgroundReleaseJob?.cancel()
        backgroundReleaseJob = null
        if (stoppedInBackground) {
            stoppedInBackground = false
            snapshot = engine.tick()
            if (latestPlaybackError == null) touchHud()
        }
    }
    DisposableEffect(engine) {
        onDispose {
            backgroundReleaseJob?.cancel()
            backgroundReleaseJob = null
        }
    }

    // Poll real ExoPlayer clock and handle guarded auto-skip + auto-hide.
    LaunchedEffect(engine) {
        engine.start()
        while (isActive) {
            val tick = engine.tick()
            snapshot = tick
            if (latestPlaybackError == null && engine.together.canControl) {
                val skip = tick.skip
                val policy = AutoSkipPolicy(
                    skipIntro = latestAutoSkipIntro,
                    skipOutro = latestAutoSkipOutro,
                )
                if (skip != null) {
                    val targetSeconds = autoSkipTracker.consumeAutoSkipTarget(skip, tick.position, policy)
                    if (targetSeconds != null) {
                        engine.seek(targetSeconds)
                    }
                }
            }
            if (hudVisible && tick.playWhenReady && !scrubbing && activeSheet == PlayerSheetKind.NONE && latestPlaybackError == null) {
                if (System.currentTimeMillis() - lastInteraction >= SuyoriMotion.PlayerHudAutoHideMs) {
                    hudVisible = false
                }
            }
            delay(250)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SuyoriPalette.CanvasBase)
            .focusRequester(stageFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                if (playbackError != null) return@onPreviewKeyEvent false
                when (
                    val action = resolvePlayerKeyAction(
                        keyCode = event.nativeKeyEvent.keyCode,
                        hudVisible = hudVisible,
                        sheetOpen = activeSheet != PlayerSheetKind.NONE,
                        canControl = engine.together.canControl,
                        hasActiveSkip = snapshot.skip != null,
                        hasCaptions = snapshot.captions.isNotEmpty(),
                    )
                ) {
                    PlayerKeyAction.TogglePlayPause -> { engine.toggle(); snapshot = engine.tick(); touchHud(); true }
                    PlayerKeyAction.Play -> { engine.play(); snapshot = engine.tick(); touchHud(); true }
                    PlayerKeyAction.Pause -> { engine.pause(); snapshot = engine.tick(); touchHud(); true }
                    is PlayerKeyAction.SeekDelta -> {
                        val zone = if (action.deltaSeconds < 0) TapSeekZone.REWIND else TapSeekZone.FORWARD
                        applyStageSeekDelta(zone, action.deltaSeconds, showRipple = !hudVisible || !action.revealHud)
                        if (action.revealHud) touchHud()
                        true
                    }
                    PlayerKeyAction.ToggleMute -> { engine.toggleMute(); touchHud(); true }
                    PlayerKeyAction.CycleCaptions -> {
                        val curIdx = snapshot.captions.indexOfFirst { it.selected }
                        engine.selectCaption(snapshot.captions.getOrNull(curIdx + 1))
                        touchHud()
                        true
                    }
                    PlayerKeyAction.SkipActiveSegment -> {
                        val skip = snapshot.skip
                        if (skip != null) {
                            autoSkipTracker.markSkipped(skip)
                            engine.seek(skip.endSeconds)
                            touchHud()
                            true
                        } else false
                    }
                    PlayerKeyAction.ShowHud -> { touchHud(); true }
                    PlayerKeyAction.KeepHudPassThrough -> { touchHud(); false }
                    PlayerKeyAction.Ignore -> false
                }
            }
            .pointerInput(engine, formFactor.isTv) {
                detectTapGestures(
                    onTap = { offset ->
                        if (activeSheet != PlayerSheetKind.NONE || latestPlaybackError != null) return@detectTapGestures
                        val zone = classifyTapSeekZone(offset.x, size.width.toFloat())
                        val now = System.currentTimeMillis()
                        if (!formFactor.isTv && engine.together.canControl) {
                            val stacked = SeekComboAccumulator.onFollowUpTap(seekCombo, zone, now)
                            if (stacked != null) {
                                val step = if (zone == TapSeekZone.REWIND) -SeekComboAccumulator.STEP_SECONDS else SeekComboAccumulator.STEP_SECONDS
                                seekCombo = stacked
                                engine.seekBy(step.toDouble())
                                snapshot = engine.tick()
                                return@detectTapGestures
                            }
                        }
                        if (hudVisible) hudVisible = false else touchHud()
                    },
                    onDoubleTap = { offset ->
                        if (formFactor.isTv || activeSheet != PlayerSheetKind.NONE || latestPlaybackError != null) return@detectTapGestures
                        if (!engine.together.canControl) return@detectTapGestures
                        val zone = classifyTapSeekZone(offset.x, size.width.toFloat())
                        val next = SeekComboAccumulator.onDoubleTap(seekCombo, zone, System.currentTimeMillis()) ?: return@detectTapGestures
                        val step = if (zone == TapSeekZone.REWIND) -SeekComboAccumulator.STEP_SECONDS else SeekComboAccumulator.STEP_SECONDS
                        seekCombo = next
                        engine.seekBy(step.toDouble())
                        snapshot = engine.tick()
                    },
                )
            },
    ) {
        PlayerVideoSurface(
            engine = engine,
            aspectMode = aspectMode,
            modifier = Modifier.fillMaxSize(),
        )

        SeekRippleFeedbackOverlay(combo = seekCombo)

        PlayerBufferingOverlay(
            visible = showBufferingSpinner && (formFactor.isTv || !hudVisible || activeSheet != PlayerSheetKind.NONE),
            modifier = Modifier.align(Alignment.Center),
        )

        if (playbackError == null) {
            CinemaHudOverlay(
                hudVisible = hudVisible && activeSheet == PlayerSheetKind.NONE,
                title = title,
                subtitle = subtitle,
                snapshot = snapshot,
                chapters = engine.resolved.chapters,
                segments = engine.resolved.segments,
                trickplay = engine.resolved.trickplay,
                roomParticipantCount = engine.together.room?.participantProfileIds?.size,
                canControl = engine.together.canControl,
                nextEpisode = nextEpisode,
                nextEpisodeDismissed = nextEpisodeDismissed,
                onBack = onBack,
                onTogglePlay = { engine.toggle(); snapshot = engine.tick(); touchHud() },
                onSeek = { engine.seek(it); snapshot = engine.tick(); touchHud() },
                onScrubbingChange = { scrubbing = it; touchHud() },
                onSkipSegment = { endSeconds ->
                    snapshot.skip?.let(autoSkipTracker::markSkipped)
                    engine.seek(endSeconds)
                    snapshot = engine.tick()
                    touchHud()
                },
                onPlayNextEpisode = onPlayNextEpisode,
                onDismissNextEpisode = { nextEpisodeDismissed = true },
                onOpenSheet = { kind ->
                    if (kind == PlayerSheetKind.VERSIONS) {
                        onOpenVersions(snapshot.position)
                    } else {
                        activeSheet = kind
                        hudVisible = true
                    }
                },
                playButtonFocus = playButtonFocus,
                onHudInteraction = { touchHud() },
                showBufferingSpinner = showBufferingSpinner,
                onSeekBy = { delta -> engine.seekBy(delta); snapshot = engine.tick(); touchHud() },
                mediaDomain = mediaDomain,
                showFloatingPrompts = activeSheet == PlayerSheetKind.NONE,
            )
        } else {
            PlayerErrorRecoveryOverlay(
                message = playbackError,
                onRetry = onRetryPlayback,
                onChooseVersion = {
                    val pos = snapshot.position.takeIf { it > 0.0 } ?: engine.initialSeekSeconds
                    onOpenVersions(pos)
                },
                onBack = onBack,
                retrying = retryingPlayback,
            )
        }

        if (showStats && playbackError == null && activeSheet == PlayerSheetKind.NONE) {
            StatsForNerdsOverlay(
                engine = engine,
                snapshot = snapshot,
                onClose = { showStats = false },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = if (formFactor.isTv) 48.dp else 20.dp, top = if (formFactor.isTv) 80.dp else 72.dp),
            )
        }

        if (activeSheet != PlayerSheetKind.NONE && playbackError == null) {
            PlayerSideSheet(
                kind = activeSheet,
                engine = engine,
                snapshot = snapshot,
                aspectMode = aspectMode,
                autoNext = autoNextEnabled,
                autoSkipIntro = autoSkipIntroEnabled,
                autoSkipOutro = autoSkipOutroEnabled,
                showStats = showStats,
                onAspectChange = { aspectMode = it },
                onAutoNextChange = onAutoNextChange,
                onAutoSkipIntroChange = onAutoSkipIntroChange,
                onAutoSkipOutroChange = onAutoSkipOutroChange,
                onOpenTogether = { activeSheet = PlayerSheetKind.TOGETHER },
                onToggleStatsForNerds = { showStats = !showStats },
                onDismiss = { activeSheet = PlayerSheetKind.NONE; touchHud() },
            )
        }

        SuyoriToastBanner(
            message = toastMessage,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .padding(top = 24.dp),
        )
    }
}
