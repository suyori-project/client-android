package io.suyori.android.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.core.Profile

/** Shown only when an account owns more than one profile. */
@Composable
fun ProfilePickerScreen(
    profiles: List<Profile>,
    onSelect: (Profile) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SuyoriPalette.CanvasBase),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = "Who's watching?",
                style = MaterialTheme.typography.headlineSmall,
                color = SuyoriPalette.TextPrimary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                profiles.forEachIndexed { index, profile ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .then(if (index == 0) Modifier.focusRequester(firstFocus) else Modifier)
                            .suyoriRingFocus(shape = CircleShape, scaleOnFocus = 1.06f)
                            .clip(CircleShape)
                            .clickable { onSelect(profile) }
                            .padding(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(84.dp)
                                .clip(CircleShape)
                                .background(SuyoriPalette.SurfaceOverlay)
                                .border(1.dp, SuyoriPalette.BorderSubtle, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = SuyoriPalette.TextPrimary,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = profile.name.ifBlank { "Profile" },
                            style = MaterialTheme.typography.titleSmall,
                            color = SuyoriPalette.TextPrimary,
                        )
                    }
                }
            }
        }
    }
}
