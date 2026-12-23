package io.suyori.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.components.SuyoriFilterChip
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.tabular
import io.suyori.core.CanonicalMedia
import io.suyori.core.WatchStatus
import kotlinx.coroutines.delay

/**
 * Adaptive library entry editor:
 * - Phone/Tablet: dark modal bottom sheet
 * - Android TV: right-docked 440dp translucent panel preserving artwork visibility and D-pad ergonomics
 * Preserves all 6 native watch statuses (`Watching`, `Rewatching`, `Paused`, `Completed`, `Plan to Watch`, `Dropped`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryEditorSheet(
    media: CanonicalMedia,
    onSave: (
        status: WatchStatus,
        progressCount: Int,
        scoreNormalized: Int?,
        rewatchCount: Int,
        notes: String?,
        isPrivate: Boolean,
    ) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val formFactor = LocalSuyoriFormFactor.current
    if (formFactor.isTv) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SuyoriPalette.ModalBackdrop)
                    .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(440.dp)
                        .fillMaxHeight()
                        .background(SuyoriPalette.SurfaceElevated)
                        .border(1.dp, SuyoriPalette.BorderSubtle)
                        .pointerInput(Unit) { detectTapGestures {} },
                ) {
                    LibraryEditorContent(media = media, onSave = onSave, onRemove = onRemove, onDismiss = onDismiss)
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SuyoriPalette.SurfaceElevated,
            contentColor = SuyoriPalette.TextPrimary,
            shape = RoundedCornerShape(topStart = SuyoriRadii.SheetTop, topEnd = SuyoriRadii.SheetTop),
        ) {
            LibraryEditorContent(media = media, onSave = onSave, onRemove = onRemove, onDismiss = onDismiss)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryEditorContent(
    media: CanonicalMedia,
    onSave: (WatchStatus, Int, Int?, Int, String?, Boolean) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val existing = media.profileEntry
    var status by remember(media) {
        mutableStateOf(
            existing?.status?.takeIf { it != WatchStatus.WATCH_STATUS_UNSPECIFIED }
                ?: WatchStatus.WATCH_STATUS_WATCHING,
        )
    }
    var progress by remember(media) { mutableIntStateOf(existing?.progressCount ?: 0) }
    var score by remember(media) { mutableStateOf(existing?.scoreNormalized?.takeIf { it > 0 }) }
    var rewatchCount by remember(media) { mutableIntStateOf(existing?.rewatchCount ?: 0) }
    var notes by remember(media) { mutableStateOf(existing?.notes.orEmpty()) }
    var isPrivate by remember(media) { mutableStateOf(existing?.isPrivate ?: false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val total = media.metadata?.totalEpisodes
    val formFactor = LocalSuyoriFormFactor.current
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(formFactor.isTv) {
        if (formFactor.isTv) {
            delay(50)
            runCatching { initialFocus.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = media.primaryTitle(),
                style = MaterialTheme.typography.titleMedium,
                color = SuyoriPalette.TextPrimary,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
            FrostedIconButton(
                icon = Icons.Outlined.Close,
                contentDescription = "Close",
                onClick = onDismiss,
                modifier = Modifier.focusRequester(initialFocus),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Status", style = MaterialTheme.typography.labelMedium, color = SuyoriPalette.TextSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WatchStatus.NATIVE_STATUSES.forEach { candidate ->
                    SuyoriFilterChip(
                        label = candidate.displayLabel,
                        selected = status == candidate,
                        onClick = { status = candidate },
                    )
                }
            }
        }

        // Progress stepper
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Progress", style = MaterialTheme.typography.labelMedium, color = SuyoriPalette.TextSecondary)
                val suffix = total?.takeIf { it > 0 }?.let { " / $it" }.orEmpty()
                Text(
                    text = "$progress$suffix",
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = SuyoriPalette.TextPrimary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrostedIconButton(
                    icon = Icons.Outlined.Remove,
                    contentDescription = "Decrease progress",
                    onClick = { progress = (progress - 1).coerceAtLeast(0) },
                )
                FrostedIconButton(
                    icon = Icons.Outlined.Add,
                    contentDescription = "Increase progress",
                    onClick = {
                        val next = progress + 1
                        progress = if (total != null && total > 0) next.coerceAtMost(total) else next
                    },
                )
            }
        }

        // D-pad friendly score picker (10-step increments + Clear)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = score?.let { "Score · $it / 100" } ?: "Score",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = SuyoriPalette.TextSecondary,
                )
                if (score != null) {
                    TextButton(onClick = { score = null }) {
                        Text("Clear", color = SuyoriPalette.TextTertiary)
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (10..100 step 10).forEach { value ->
                    SuyoriFilterChip(
                        label = value.toString(),
                        selected = score == value,
                        accentActive = true,
                        onClick = { score = value },
                    )
                }
            }
        }

        if (status == WatchStatus.WATCH_STATUS_COMPLETED || status == WatchStatus.WATCH_STATUS_REWATCHING) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Rewatches", style = MaterialTheme.typography.labelMedium, color = SuyoriPalette.TextSecondary)
                    Text(
                        text = rewatchCount.toString(),
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = SuyoriPalette.TextPrimary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrostedIconButton(
                        icon = Icons.Outlined.Remove,
                        contentDescription = "Decrease rewatches",
                        onClick = { rewatchCount = (rewatchCount - 1).coerceAtLeast(0) },
                    )
                    FrostedIconButton(
                        icon = Icons.Outlined.Add,
                        contentDescription = "Increase rewatches",
                        onClick = { rewatchCount++ },
                    )
                }
            }
        }

        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it },
            label = { Text("Notes") },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(SuyoriRadii.Lg),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = SuyoriPalette.SurfaceOverlay,
                unfocusedContainerColor = SuyoriPalette.SurfaceOverlay,
                focusedBorderColor = SuyoriPalette.TextPrimary,
                unfocusedBorderColor = SuyoriPalette.BorderDefault,
                focusedTextColor = SuyoriPalette.TextPrimary,
                unfocusedTextColor = SuyoriPalette.TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Keep private", style = MaterialTheme.typography.bodyMedium, color = SuyoriPalette.TextPrimary)
            Switch(
                checked = isPrivate,
                onCheckedChange = { isPrivate = it },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = SuyoriPalette.PrimaryFg,
                    checkedTrackColor = SuyoriPalette.Accent,
                ),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onRemove != null && existing != null) {
                if (confirmRemove) {
                    TextButton(onClick = onRemove) {
                        Text("Confirm remove", color = SuyoriPalette.Error)
                    }
                } else {
                    TextButton(onClick = { confirmRemove = true }) {
                        Text("Remove", color = SuyoriPalette.Error)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            SecondaryActionPill(label = "Cancel", onClick = onDismiss)
            PrimaryActionPill(
                label = "Save",
                onClick = {
                    val notesParam = notes.takeIf { it != existing?.notes.orEmpty() }
                    val rewatchParam = if (status == WatchStatus.WATCH_STATUS_COMPLETED || status == WatchStatus.WATCH_STATUS_REWATCHING) rewatchCount else (existing?.rewatchCount ?: 0)
                    onSave(status, progress, score, rewatchParam, notesParam, isPrivate)
                },
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}
