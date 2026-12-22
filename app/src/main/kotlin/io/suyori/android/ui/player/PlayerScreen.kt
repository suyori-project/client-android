package io.suyori.android.ui.player

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.ui.components.SuyoriToastBanner
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriMotion
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.core.EpisodeMetadata
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Full-bleed edge-to-edge Cinema Player with Media3/ExoPlayer (`useController = false`),
 * 2.8s auto-hiding HUD, touch double-tap seek, full Android TV D-pad controls, and
 * Stats for Nerds strictly tucked inside Settings.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    engine: PlayerEngine,
    title: String,
    subtitle: String?,
    nextEpisode: EpisodeMetadata?,
    autoNextEnabled: Boolean,
    autoSkipEnabled: Boolean,
    toastMessage: String?,
    onAutoNextChange: (Boolean) -> Unit,
    onOpenVersions: (Double) -> Unit,
    onPlayNextEpisode: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val formFactor = LocalSuyoriFormFactor.current
    val activity = context as? Activity
    val playButtonFocus = remember { FocusRequester() }
    val stageFocus = remember { FocusRequester() }

    var snapshot by remember(engine) { mutableStateOf(PlayerSnapshot()) }
    var hudVisible by remember(engine) { mutableStateOf(true) }
    var lastInteraction by remember(engine) { mutableLongStateOf(System.currentTimeMillis()) }
    var scrubbing by remember(engine) { mutableStateOf(false) }
    var activeSheet by remember(engine) { mutableStateOf(PlayerSheetKind.NONE) }
    var showStats by remember(engine) { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(VideoAspectMode.FIT) }
    var autoSkip by remember(autoSkipEnabled) { mutableStateOf(autoSkipEnabled) }
    var nextEpisodeDismissed by remember(engine) { mutableStateOf(false) }

    fun touchHud() {
        hudVisible = true
        lastInteraction = System.currentTimeMillis()
    }

    LaunchedEffect(hudVisible, activeSheet, formFactor.isTv) {
        if (!hudVisible && activeSheet == PlayerSheetKind.NONE) {
            runCatching { stageFocus.requestFocus() }
        } else if (hudVisible && activeSheet == PlayerSheetKind.NONE && formFactor.isTv) {
            delay(50)
            runCatching { playButtonFocus.requestFocus() }
        }
    }

    // Lock sensor landscape & hide system bars on Phone/Tablet; restore cleanly on exit.
    DisposableEffect(activity, formFactor.isTv) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (!formFactor.isTv && activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (!formFactor.isTv && activity != null) {
                activity.requestedOrientation = prevOrientation
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler {
        when {
            activeSheet != PlayerSheetKind.NONE -> activeSheet = PlayerSheetKind.NONE
            showStats -> showStats = false
            else -> onBack()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onBack() }

    // Poll real ExoPlayer clock and handle auto-skip + auto-hide.
    LaunchedEffect(engine) {
        engine.start()
        while (isActive) {
            val tick = engine.tick()
            snapshot = tick
            if (autoSkip && engine.together.canControl) {
                val skip = tick.skip
                if (skip != null && tick.position < skip.endSeconds - 1.0) {
                    engine.seek(skip.endSeconds)
                }
            }
            if (hudVisible && tick.playWhenReady && !scrubbing && activeSheet == PlayerSheetKind.NONE) {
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
                when (event.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_SPACE,
                    KeyEvent.KEYCODE_K -> {
                        if (activeSheet == PlayerSheetKind.NONE) {
                            engine.toggle(); touchHud(); true
                        } else false
                    }
                    KeyEvent.KEYCODE_M -> {
                        if (activeSheet == PlayerSheetKind.NONE) {
                            engine.toggleMute(); touchHud(); true
                        } else false
                    }
                    KeyEvent.KEYCODE_C -> {
                        if (activeSheet == PlayerSheetKind.NONE && snapshot.captions.isNotEmpty()) {
                            val curIdx = snapshot.captions.indexOfFirst { it.selected }
                            val next = snapshot.captions.getOrNull(curIdx + 1)
                            engine.selectCaption(next); touchHud(); true
                        } else false
                    }
                    KeyEvent.KEYCODE_S -> {
                        val skip = snapshot.skip
                        if (activeSheet == PlayerSheetKind.NONE && skip != null && engine.together.canControl) {
                            engine.seek(skip.endSeconds); touchHud(); true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (!hudVisible && activeSheet == PlayerSheetKind.NONE) {
                            val skip = snapshot.skip
                            if (skip != null && engine.together.canControl) {
                                engine.seek(skip.endSeconds)
                            } else {
                                engine.toggle()
                                touchHud()
                            }
                            true
                        } else {
                            touchHud(); false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!hudVisible && activeSheet == PlayerSheetKind.NONE && engine.together.canControl) {
                            engine.seek(snapshot.position - 10.0)
                            touchHud()
                            true
                        } else {
                            touchHud(); false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!hudVisible && activeSheet == PlayerSheetKind.NONE && engine.together.canControl) {
                            engine.seek(snapshot.position + 10.0)
                            touchHud()
                            true
                        } else {
                            touchHud(); false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!hudVisible) {
                            touchHud()
                            true
                        } else {
                            touchHud(); false
                        }
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        if (activeSheet == PlayerSheetKind.NONE) {
                            if (hudVisible) hudVisible = false else touchHud()
                        }
                    },
                    onDoubleTap = { offset ->
                        if (!formFactor.isTv && engine.together.canControl) {
                            val delta = if (offset.x < size.width / 2f) -10.0 else 10.0
                            engine.seek(snapshot.position + delta)
                            touchHud()
                        }
                    },
                )
            },
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    isFocusable = false
                    player = engine.player
                }
            },
            update = { view ->
                view.resizeMode = when (aspectMode) {
                    VideoAspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    VideoAspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    VideoAspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            onRelease = {
                it.player = null
                it.keepScreenOn = false
            },
            modifier = Modifier.fillMaxSize(),
        )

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
            onTogglePlay = { engine.toggle(); touchHud() },
            onSeek = { engine.seek(it); touchHud() },
            onScrubbingChange = { scrubbing = it; touchHud() },
            onSkipSegment = { engine.seek(it); touchHud() },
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
        )

        if (showStats) {
            StatsForNerdsOverlay(
                engine = engine,
                snapshot = snapshot,
                onClose = { showStats = false },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = if (formFactor.isTv) 48.dp else 20.dp, top = if (formFactor.isTv) 80.dp else 72.dp),
            )
        }

        if (activeSheet != PlayerSheetKind.NONE) {
            PlayerSideSheet(
                kind = activeSheet,
                engine = engine,
                snapshot = snapshot,
                aspectMode = aspectMode,
                autoNext = autoNextEnabled,
                autoSkip = autoSkip,
                onAspectChange = { aspectMode = it },
                onAutoNextChange = onAutoNextChange,
                onAutoSkipChange = { autoSkip = it },
                onOpenTogether = { activeSheet = PlayerSheetKind.TOGETHER },
                onToggleStatsForNerds = { showStats = !showStats },
                onDismiss = { activeSheet = PlayerSheetKind.NONE; touchHud() },
            )
        }

        SuyoriToastBanner(
            message = toastMessage,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp),
        )
    }
}
