package io.suyori.android.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SuyoriPalette.SurfaceElevated,
        contentColor = SuyoriPalette.TextPrimary,
        shape = RoundedCornerShape(topStart = SuyoriRadii.SheetTop, topEnd = SuyoriRadii.SheetTop),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Sync conflicts",
                style = MaterialTheme.typography.headlineSmall,
                color = SuyoriPalette.TextPrimary,
            )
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
                        Text(
                            text = field,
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
            Spacer(Modifier.height(16.dp))
        }
    }
}
