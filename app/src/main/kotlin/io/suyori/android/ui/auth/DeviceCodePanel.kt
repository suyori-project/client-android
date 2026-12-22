package io.suyori.android.ui.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.suyori.android.ui.components.PrimaryActionPill
import io.suyori.android.ui.components.SecondaryActionPill
import io.suyori.android.ui.theme.SuyoriFontFamilies
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriRadii
import io.suyori.android.ui.theme.tabular
import io.suyori.core.BeginDeviceLoginResponse

/**
 * Two-column TV / secondary-device pairing card with scannable QR code,
 * large monospace code, and automatic polling status.
 */
@Composable
fun DeviceCodePanel(
    login: BeginDeviceLoginResponse,
    expired: Boolean,
    secondsRemaining: Int,
    onRequestNewCode: () -> Unit,
    onCancel: () -> Unit,
    onChangeServer: () -> Unit,
    primaryFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val qrTarget = login.verificationUriComplete.ifBlank { login.verificationUri }
    val matrix = remember(qrTarget) { QrMatrix.encode(qrTarget) }
    val cleanUrl = login.verificationUri
        .removePrefix("https://")
        .removePrefix("http://")
        .trimEnd('/')

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(SuyoriRadii.Xl))
            .background(SuyoriPalette.SurfaceElevated)
            .border(1.dp, SuyoriPalette.BorderSubtle, RoundedCornerShape(SuyoriRadii.Xl))
            .padding(28.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (matrix != null) {
            Box(
                modifier = Modifier
                    .size(184.dp)
                    .clip(RoundedCornerShape(SuyoriRadii.Md))
                    .background(Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(164.dp)) {
                    val count = matrix.size
                    val cell = size.width / count
                    for (r in 0 until count) {
                        for (c in 0 until count) {
                            if (matrix[r][c]) {
                                drawRect(
                                    color = SuyoriPalette.QrDark,
                                    topLeft = Offset(c * cell, r * cell),
                                    size = Size(cell + 0.5f, cell + 0.5f),
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Scan with your phone or visit",
                style = MaterialTheme.typography.bodyMedium,
                color = SuyoriPalette.TextSecondary,
            )
            Text(
                text = cleanUrl,
                style = MaterialTheme.typography.titleMedium,
                color = SuyoriPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = login.userCode,
                fontFamily = SuyoriFontFamilies.Mono,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                letterSpacing = 4.sp,
                color = if (expired) SuyoriPalette.TextDisabled else SuyoriPalette.TextPrimary,
                style = MaterialTheme.typography.displayLarge.tabular(),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (expired) {
                    Text(
                        text = "Code expired",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SuyoriPalette.Error,
                    )
                } else {
                    CircularProgressIndicator(
                        progress = { 0.72f },
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = SuyoriPalette.Accent,
                        trackColor = SuyoriPalette.BorderDefault,
                    )
                    val mins = (secondsRemaining / 60).coerceAtLeast(0)
                    val secs = (secondsRemaining % 60).coerceAtLeast(0)
                    Text(
                        text = "Waiting for confirmation · %d:%02d".format(mins, secs),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = SuyoriPalette.TextSecondary,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (expired) {
                    PrimaryActionPill(
                        label = "Get new code",
                        onClick = onRequestNewCode,
                        modifier = if (primaryFocusRequester != null) Modifier.focusRequester(primaryFocusRequester) else Modifier,
                    )
                }
                SecondaryActionPill(
                    label = "Cancel",
                    onClick = onCancel,
                    modifier = if (!expired && primaryFocusRequester != null) Modifier.focusRequester(primaryFocusRequester) else Modifier,
                )
                SecondaryActionPill(label = "Change server", onClick = onChangeServer)
            }
        }
    }
}
