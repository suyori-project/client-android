package io.suyori.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.suyori.android.ui.components.FrostedIconButton
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.theme.LocalSuyoriFormFactor
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.tabular
import io.suyori.core.SyncConflict

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncConflictsSheet(
    conflicts: List<SyncConflict>,
    onResolve: (SyncConflict, keepMine: Boolean) -> Unit,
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
                    .widthIn(max = 620.dp)
                    .fillMaxWidth(0.76f)
                    .heightIn(max = 580.dp)
                    .clip(RoundedCornerShape(SuyoriRadii.Xl))
                    .background(SuyoriPalette.SurfaceElevated)
                    .border(1.dp, SuyoriPalette.BorderDefault, RoundedCornerShape(SuyoriRadii.Xl)),
            ) {
                SyncConflictsBody(conflicts = conflicts, onResolve = onResolve, onDismiss = onDismiss)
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
            SyncConflictsBody(conflicts = conflicts, onResolve = onResolve, onDismiss = onDismiss)
        }
    }
}

@Composable
private fun SyncConflictsBody(
    conflicts: List<SyncConflict>,
    onResolve: (SyncConflict, keepMine: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Sync conflicts",
                style = MaterialTheme.typography.headlineSmall,
                color = SuyoriPalette.TextPrimary,
            )
            FrostedIconButton(
                icon = Icons.Outlined.Close,
                contentDescription = "Close",
                onClick = onDismiss,
            )
        }
        if (conflicts.isEmpty()) {
            Text(
                text = "All conflicts are resolved.",
                style = MaterialTheme.typography.bodyMedium,
                color = SuyoriPalette.TextSecondary,
            )
        } else {
            conflicts.forEach { conflict ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(SuyoriRadii.Lg))
                        .background(SuyoriPalette.SurfaceOverlay)
                        .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Lg))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val field = conflict.fieldName.replace('_', ' ').replaceFirstChar { it.uppercase() }
                    val sourceName = conflict.displayName()
                    Text(
                        text = if (sourceName.isNotBlank()) "$sourceName · $field" else field,
                        style = MaterialTheme.typography.titleSmall,
                        color = SuyoriPalette.TextPrimary,
                    )
                    Text(
                        text = "Yours: ${conflict.localValue}   ·   Remote: ${conflict.remoteValue}",
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = SuyoriPalette.TextSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PrimaryActionPill(
                            label = "Keep mine",
                            onClick = { onResolve(conflict, true) },
                        )
                        SecondaryActionPill(
                            label = "Use remote",
                            onClick = { onResolve(conflict, false) },
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
