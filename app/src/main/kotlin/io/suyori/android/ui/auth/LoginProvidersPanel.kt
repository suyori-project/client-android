package io.suyori.android.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.suyoriRingFocus
import io.suyori.core.AuthProviderInfo

@Composable
internal fun LoginProvidersPanel(
    serverAddress: String,
    providers: List<AuthProviderInfo>,
    tv: Boolean,
    busy: Boolean,
    onEditServer: () -> Unit,
    onStartOidc: (AuthProviderInfo) -> Unit,
    onStartDeviceFlow: (AuthProviderInfo) -> Unit,
) {
    val hostLabel = serverAddress.removePrefix("https://").removePrefix("http://").trimEnd('/')
    Row(
        modifier = Modifier
            .suyoriRingFocus(shape = RoundedCornerShape(SuyoriRadii.Full))
            .clip(RoundedCornerShape(SuyoriRadii.Full))
            .background(SuyoriPalette.SecondaryBg)
            .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Full))
            .clickable(onClick = onEditServer)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(hostLabel, style = MaterialTheme.typography.bodySmall, color = SuyoriPalette.TextSecondary)
        Icon(
            Icons.Outlined.Edit,
            contentDescription = "Change server",
            tint = SuyoriPalette.TextTertiary,
            modifier = Modifier.size(14.dp),
        )
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        providers.forEachIndexed { index, provider ->
            if (tv) {
                if (provider.supportsDeviceFlow) {
                    ProviderButton(
                        label = "Sign in with ${provider.displayName}",
                        primary = index == 0,
                        enabled = !busy,
                        onClick = { onStartDeviceFlow(provider) },
                    )
                }
            } else {
                if (provider.supportsOidcPkce) {
                    ProviderButton(
                        label = "Sign in with ${provider.displayName}",
                        primary = index == 0,
                        enabled = !busy,
                        onClick = { onStartOidc(provider) },
                    )
                }
                if (provider.supportsDeviceFlow) {
                    TextButton(
                        enabled = !busy,
                        onClick = { onStartDeviceFlow(provider) },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text("Use a code instead", color = SuyoriPalette.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderButton(
    label: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    if (primary) {
        PrimaryActionPill(label = label, enabled = enabled, onClick = onClick, modifier = Modifier.fillMaxWidth())
    } else {
        SecondaryActionPill(label = label, enabled = enabled, onClick = onClick, modifier = Modifier.fillMaxWidth())
    }
}
