package io.suyori.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.suyori.android.bridge.deviceCapabilities
import io.suyori.android.player.PlayerEngine
import io.suyori.android.session.ProfileSync
import io.suyori.android.session.Target
import io.suyori.core.CanonicalMedia
import io.suyori.core.EpisodeRef
import io.suyori.core.GetLayoutRequest
import io.suyori.core.GetMediaRequest
import io.suyori.core.OfflineMutation
import io.suyori.core.RenderedShelf
import io.suyori.core.ResolvePlaybackRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Choice(val media: CanonicalMedia, val episodes: List<EpisodeRef>)

@Composable
fun LibraryRoute(profile: ProfileSync, tv: Boolean, onSignOut: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val client = profile.client
    val status by profile.status.collectAsState()
    var placement by remember { mutableStateOf("home") }
    var refresh by remember { mutableIntStateOf(0) }
    var shelves by remember { mutableStateOf<List<RenderedShelf>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var sheet by remember { mutableStateOf<CanonicalMedia?>(null) }
    var choices by remember { mutableStateOf<Choice?>(null) }
    var player by remember { mutableStateOf<PlayerEngine?>(null) }
    var loading by remember { mutableStateOf(false) }

    fun stop(reason: String? = null) {
        val active = player ?: return
        player = null
        active.release()
        message = reason
        refresh++
    }

    DisposableEffect(Unit) { onDispose { player?.release() } }

    LaunchedEffect(profile) {
        profile.retry()
        while (isActive) {
            delay(10_000)
            if (profile.status.value.pending > 0) profile.retry()
        }
    }

    LaunchedEffect(profile) {
        profile.libraryChanges.collect { refresh++ }
    }

    LaunchedEffect(placement, refresh) {
        try {
            shelves = withContext(Dispatchers.IO) {
                client.views.getLayout(GetLayoutRequest(profile.profileId, placement, 20)).shelves
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Could not load shelves. Refresh to retry or sign in again."
        }
    }

    fun resolve(media: CanonicalMedia, episode: EpisodeRef?) {
        val mediaId = media.ref?.canonicalId ?: return
        val episodeId = episode?.canonicalEpisodeId
        val watched = media.profileEntry?.watchedEpisodeIds?.contains(episodeId) == true
        val target = Target(mediaId, episodeId, watched)
        choices = null
        message = "Opening playback…"
        loading = true
        scope.launch {
            // Even if the user backs out while ResolvePlayback is in flight, release its server session.
            val route = this
            withContext(NonCancellable) {
                var sessionId: String? = null
                try {
                    val result = withContext(Dispatchers.IO) {
                        val request = ResolvePlaybackRequest(
                            profile.profileId, mediaId, episodeId, deviceCapabilities(tv),
                        )
                        client.playback.resolvePlayback(request)
                    }
                    sessionId = requireNotNull(result.primaryStream?.sessionId?.takeIf { it.isNotBlank() })
                    if (!route.isActive || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        message = null
                        return@withContext
                    }
                    player = PlayerEngine(context, profile, target, result, ::stop)
                    sessionId = null // ownership transferred to PlayerEngine
                    message = null
                } catch (_: LinkageError) {
                    message = "The installed app is missing a compatible native library."
                } catch (_: Exception) {
                    message = "No compatible stream could be opened. Retry or choose a different episode."
                } finally {
                    sessionId?.let { profile.stop(it, null, null) }
                    loading = false
                }
            }
        }
    }

    fun choose(media: CanonicalMedia) {
        if (loading) return
        val id = media.ref?.canonicalId ?: return
        loading = true
        sheet = null
        message = "Loading title…"
        scope.launch {
            try {
                val detail = withContext(Dispatchers.IO) {
                    client.media.getMedia(GetMediaRequest(profile.profileId, id))
                }
                val episodes = detail.episodes.mapNotNull { it.episodeRef }
                    .filter { it.canonicalEpisodeId.isNotBlank() && it.canonicalMediaId == id }
                val selected = detail.media ?: media
                loading = false
                message = null
                when {
                    episodes.size > 1 -> choices = Choice(selected, episodes)
                    episodes.isEmpty() && detail.episodes.isNotEmpty() -> message = "No valid episode was available."
                    else -> resolve(selected, episodes.singleOrNull())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                loading = false
                message = "Could not load the title. Try again."
            }
        }
    }

    val active = player
    if (active != null) {
        PlayerScreen(active, status.error) { stop() }
        return
    }

    HomeScreen(
        activePlacement = placement,
        shelves = shelves,
        isAndroidTv = tv,
        pendingOfflineMutations = status.pending,
        status = message ?: status.error,
        onRetry = { profile.retry(); message = null; refresh++ },
        onSignOut = { if (!loading) onSignOut() },
        onSelectPlacement = {
            if (placement != it) shelves = emptyList()
            message = null
            placement = it
        },
        onOpenMediaLibrary = { if (!loading) sheet = it },
        onPlayMedia = ::choose,
    )

    sheet?.let { media ->
        Dialog(onDismissRequest = { sheet = null }) {
            LibrarySheet(
                media = media,
                onPlay = { choose(media) },
                onDismiss = { sheet = null },
                onSave = { watchStatus, count, score ->
                    val id = media.ref?.canonicalId ?: return@LibrarySheet
                    profile.save(
                        OfflineMutation.LibraryUpdate(
                            profile.profileId, id, status = watchStatus,
                            progressCount = count, scoreNormalized = score,
                        ),
                    )
                    sheet = null
                },
            )
        }
    }
    choices?.let { selection ->
        AlertDialog(
            onDismissRequest = { choices = null },
            title = { Text(selection.media.primaryTitle()) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(selection.episodes, key = { it.canonicalEpisodeId }) { episode ->
                        val season = episode.seasonNumber?.let { "Season $it · " }.orEmpty()
                        OutlinedButton(
                            onClick = { resolve(selection.media, episode) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("${season}Episode ${episode.episodeNumber}") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choices = null }) { Text("Cancel") } },
        )
    }
}
