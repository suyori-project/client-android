package io.suyori.android.ui

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.suyori.android.player.PlaybackSnapshot
import io.suyori.android.player.PlayerEngine
import io.suyori.core.FallbackTrace
import io.suyori.core.MediaSegment
import io.suyori.core.MediaSegmentKind
import io.suyori.core.WatchTogetherRoom

/**
 * Full-screen Android & Android TV player hosting [PlayerEngine] (Media3 or optional `libmpv`),
 * floating skip-intro/outro button, transparent [FallbackTrace] inspection dialog, and Watch
 * Together room status bar.
 */
@Composable
fun PlayerScreen(
    engine: PlayerEngine,
    snapshot: PlaybackSnapshot,
    fallbackTrace: FallbackTrace?,
    watchTogetherRoom: WatchTogetherRoom?,
    watchTogetherDriftSeconds: Double?,
    onTogglePlayPause: () -> Unit,
    onSkipSegment: (MediaSegment) -> Unit,
    onSyncWatchTogether: () -> Unit,
    onLeaveWatchTogether: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showTraceDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Video rendering surface bound cleanly to Media3PlayerEngine or LibmpvPlayerEngine
        AndroidView(
            factory = { context ->
                SurfaceView(context).apply {
                    holder.addCallback(
                        object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                engine.attachSurface(holder.surface)
                            }

                            override fun surfaceChanged(
                                holder: SurfaceHolder,
                                format: Int,
                                width: Int,
                                height: Int,
                            ) = Unit

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                engine.attachSurface(null)
                            }
                        },
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Top Watch Together Room Bar
        if (watchTogetherRoom != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val driftText = watchTogetherDriftSeconds?.let { String.format("%+.2fs", it) } ?: "synced"
                    Text(
                        text = "Watch Together ${watchTogetherRoom.roomId} • ${watchTogetherRoom.participantProfileIds.size} viewers • drift $driftText",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    OutlinedButton(onClick = onSyncWatchTogether) {
                        Text("Sync")
                    }
                    TextButton(onClick = onLeaveWatchTogether) {
                        Text("Leave")
                    }
                }
            }
        }

        // Floating Skip Intro / Outro / Recap button
        val skipSeg = snapshot.activeSkipSegment
        if (skipSeg != null) {
            Button(
                onClick = { onSkipSegment(skipSeg) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 24.dp, bottom = 92.dp),
            ) {
                Text(skipButtonLabel(skipSeg.kind))
            }
        }

        // Bottom OSD Transport & FallbackTrace Info Bar
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(onClick = onBack) {
                    Text("Back")
                }
                Button(onClick = onTogglePlayPause) {
                    Text(if (snapshot.isPlaying) "Pause" else "Play")
                }
                Text(
                    text = "${snapshot.engineName} • ${formatTime(snapshot.positionSeconds)} / ${formatTime(snapshot.durationSeconds)} (${snapshot.playbackRate}x)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(modifier = Modifier.weight(1f))
                if (fallbackTrace != null) {
                    OutlinedButton(onClick = { showTraceDialog = true }) {
                        Text("Playback Trace")
                    }
                }
            }
        }
    }

    if (showTraceDialog && fallbackTrace != null) {
        FallbackTraceDialog(
            trace = fallbackTrace,
            onDismiss = { showTraceDialog = false },
        )
    }
}

@Composable
private fun FallbackTraceDialog(
    trace: FallbackTrace,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback FallbackTrace") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Trace ID: ${trace.traceId}")
                Text("Selected Mode: ${trace.selectedMode}")
                if (trace.selectedSourcePluginId.isNotBlank()) {
                    Text("Source Plugin: ${trace.selectedSourcePluginId}")
                }
                if (trace.transformWorkerPluginId.isNotBlank()) {
                    Text("Transform Worker: ${trace.transformWorkerPluginId}")
                }
                if (trace.decisions.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Decisions:", style = MaterialTheme.typography.labelLarge)
                    trace.decisions.forEach { d ->
                        Text(
                            text = "• [${d.step}] ${d.candidateId}: ${d.outcome} (${d.reason})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

private fun skipButtonLabel(kind: MediaSegmentKind): String =
    when (kind) {
        MediaSegmentKind.MEDIA_SEGMENT_KIND_INTRO -> "Skip Intro"
        MediaSegmentKind.MEDIA_SEGMENT_KIND_OUTRO -> "Skip Outro"
        MediaSegmentKind.MEDIA_SEGMENT_KIND_RECAP -> "Skip Recap"
        MediaSegmentKind.MEDIA_SEGMENT_KIND_CREDITS -> "Skip Credits"
        else -> "Skip Segment"
    }

private fun formatTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0L)
    val mins = total / 60
    val secs = total % 60
    return String.format("%02d:%02d", mins, secs)
}
