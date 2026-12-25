package io.suyori.android.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.suyori.android.player.RoomController
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.tabular

@Composable
internal fun RoomSheetContent(together: RoomController) {
    var input by remember { mutableStateOf("") }
    val room = together.room
    if (room == null) {
        Text(
            text = "Watch the same title and episode in sync with another viewer.",
            style = MaterialTheme.typography.bodySmall,
            color = SuyoriPalette.TextSecondary,
        )
        PrimaryActionPill(
            label = "Create room",
            enabled = !together.busy,
            onClick = { together.enter() },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Room ID") },
            singleLine = true,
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
        SecondaryActionPill(
            label = "Join room",
            enabled = !together.busy && input.isNotBlank(),
            onClick = { together.enter(input.trim()) },
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        Text(
            text = if (together.canControl) "You are hosting." else "The host controls playback.",
            style = MaterialTheme.typography.bodyMedium,
            color = SuyoriPalette.TextPrimary,
        )
        SelectionContainer {
            Text(room.roomId, style = MaterialTheme.typography.titleSmall.tabular(), color = SuyoriPalette.AccentHover)
        }
        val count = room.participantProfileIds.size
        Text(
            text = if (count == 1) "1 viewer" else "$count viewers",
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = SuyoriPalette.TextSecondary,
        )
        together.drift?.let {
            Text(
                text = "Offset %+.2fs".format(it),
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = SuyoriPalette.TextTertiary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryActionPill(label = "Sync", onClick = together::sync)
            SecondaryActionPill(label = "Leave room", onClick = together::leave)
        }
    }
    together.message?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = SuyoriPalette.Warning)
    }
}
