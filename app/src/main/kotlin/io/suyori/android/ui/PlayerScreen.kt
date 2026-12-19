package io.suyori.android.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import io.suyori.android.player.PlayerEngine
import io.suyori.android.player.PlayerSnapshot
import io.suyori.android.player.RoomController
import io.suyori.core.MediaSegmentKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private enum class Panel(val title: String) {
    CAPTIONS("Subtitles"), CHAPTERS("Chapters"), TOGETHER("Watch Together"), TRACE("Delivery details"),
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(engine: PlayerEngine, syncError: String?, onBack: () -> Unit) {
    var snapshot by remember(engine) { mutableStateOf(PlayerSnapshot()) }
    var panel by remember(engine) { mutableStateOf<Panel?>(null) }
    val controls = remember { FocusRequester() }
    val together = engine.together
    val canControl = together.canControl

    BackHandler { onBack() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onBack() }
    LaunchedEffect(engine) {
        controls.requestFocus()
        engine.start()
        while (isActive) {
            snapshot = engine.tick()
            delay(250)
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        // PlayerView binds both the decoder surface and its SubtitleView to the same player.
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    keepScreenOn = true
                    isFocusable = false
                    player = engine.player
                }
            },
            modifier = Modifier.fillMaxWidth().weight(1f),
            onRelease = {
                it.player = null
                it.keepScreenOn = false
            },
        )
        (syncError ?: together.message)?.let { Text(it, modifier = Modifier.padding(horizontal = 12.dp)) }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onBack) { Text("Back") }
            Button(onClick = engine::toggle, enabled = canControl, modifier = Modifier.focusRequester(controls)) {
                Text(if (snapshot.playWhenReady) "Pause" else "Play")
            }
            Text("${time(snapshot.position)} / ${time(snapshot.duration)}")
            OutlinedButton(onClick = { engine.seek(snapshot.position - 10) }, enabled = canControl) { Text("−10s") }
            OutlinedButton(onClick = { engine.seek(snapshot.position + 10) }, enabled = canControl) { Text("+10s") }
            snapshot.skip?.let { skip ->
                Button(onClick = { engine.seek(skip.endSeconds) }, enabled = canControl) {
                    Text(skipLabel(skip.kind))
                }
            }
            if (snapshot.captions.isNotEmpty()) {
                OutlinedButton(onClick = { panel = Panel.CAPTIONS }) { Text(Panel.CAPTIONS.title) }
            }
            if (engine.resolved.chapters.isNotEmpty()) {
                OutlinedButton(onClick = { panel = Panel.CHAPTERS }, enabled = canControl) { Text(Panel.CHAPTERS.title) }
            }
            OutlinedButton(onClick = { panel = Panel.TOGETHER }) {
                Text(if (together.room == null) "Watch Together" else "Room · ${together.room?.participantProfileIds?.size}")
            }
            if (engine.resolved.trace != null) {
                TextButton(onClick = { panel = Panel.TRACE }) { Text(Panel.TRACE.title) }
            }
        }
    }

    panel?.let { selected ->
        AlertDialog(
            onDismissRequest = { panel = null },
            title = { Text(selected.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (selected) {
                        Panel.TOGETHER -> RoomPanel(together)
                        Panel.CAPTIONS -> {
                            OutlinedButton(onClick = { engine.selectCaption(null); panel = null }) { Text("Off") }
                            snapshot.captions.forEach { track ->
                                OutlinedButton(onClick = { engine.selectCaption(track); panel = null }) {
                                    Text(if (track.selected) "✓ ${track.label}" else track.label)
                                }
                            }
                        }
                        Panel.CHAPTERS -> engine.resolved.chapters.forEach { chapter ->
                            OutlinedButton(
                                enabled = canControl,
                                onClick = { engine.seek(chapter.startSeconds); panel = null },
                            ) { Text("${time(chapter.startSeconds)} · ${chapter.title}") }
                        }
                        Panel.TRACE -> engine.resolved.trace?.let { trace ->
                            Text(trace.selectedMode.name.removePrefix("DELIVERY_MODE_").lowercase().replace('_', ' '))
                            if (trace.selectedSourcePluginId.isNotBlank()) Text("Source · ${trace.selectedSourcePluginId}")
                            if (trace.transformWorkerPluginId.isNotBlank()) Text("Worker · ${trace.transformWorkerPluginId}")
                            trace.decisions.forEach { Text("${it.step} · ${it.outcome}") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { panel = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun RoomPanel(together: RoomController) {
    var input by remember { mutableStateOf("") }
    val room = together.room
    if (room == null) {
        Text("Watch the same title and episode with another viewer.")
        Button(enabled = !together.busy, onClick = { together.enter() }) { Text("Create room") }
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Room ID") },
            singleLine = true,
        )
        OutlinedButton(enabled = !together.busy && input.isNotBlank(), onClick = { together.enter(input.trim()) }) {
            Text("Join room")
        }
    } else {
        Text(if (together.canControl) "You are hosting." else "The host controls playback.")
        SelectionContainer { Text(room.roomId) }
        Text("${room.participantProfileIds.size} viewers")
        together.drift?.let { Text("Playback offset %+.2fs".format(it)) }
        OutlinedButton(onClick = together::sync) { Text("Sync") }
        OutlinedButton(onClick = together::leave) { Text("Leave room") }
    }
    together.message?.let { Text(it, color = MaterialTheme.colorScheme.secondary) }
}

private fun skipLabel(kind: MediaSegmentKind): String = when (kind) {
    MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO -> "Skip intro"
    MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO -> "Skip outro"
    MediaSegmentKind.MEDIA_SEGMENT_KIND_RECAP -> "Skip recap"
    MediaSegmentKind.MEDIA_SEGMENT_KIND_CREDITS -> "Skip credits"
    else -> "Skip segment"
}

private fun time(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}
