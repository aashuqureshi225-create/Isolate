package io.github.isolate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.isolate.R
import io.github.isolate.data.ProfileState
import io.github.isolate.data.ProfileStatusInfo
import io.github.isolate.ui.theme.GlassBorderStrong
import io.github.isolate.ui.theme.PureBlack
import io.github.isolate.ui.theme.StatusActiveDot
import io.github.isolate.ui.theme.StatusIdleDot
import io.github.isolate.ui.theme.StatusPausedDot
import io.github.isolate.ui.theme.TextPrimary
import io.github.isolate.ui.theme.TextSecondary

@Composable
fun StatusCard(
    status: ProfileStatusInfo,
    allFrozen: Boolean,
    isBusy: Boolean,
    onCreateWorkProfile: () -> Unit,
    onFreezeToggleAll: (Boolean) -> Unit,
    onOpenOtherProfile: () -> Unit,
    onRetryConnect: () -> Unit,
    onTryResume: () -> Unit,
    onCopyDiagnostic: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val needsBridgeFix = status.state == ProfileState.ACTIVE && !status.bridgeConnected

    val dotColor = when {
        needsBridgeFix -> StatusPausedDot
        status.state == ProfileState.ACTIVE -> StatusActiveDot
        status.state == ProfileState.PAUSED || status.state == ProfileState.OTHER_PROFILE_EXISTS -> StatusPausedDot
        else -> StatusIdleDot
    }

    val title = when {
        needsBridgeFix -> "Connect Work Space"
        status.state == ProfileState.ACTIVE -> "Profile Active"
        else -> status.state.badgeLabel
    }

    val subtitle = when {
        needsBridgeFix -> status.bridgeDiagnostic.ifBlank {
            "Open the Work-badged Isolate app once to activate app cloning."
        }
        status.state == ProfileState.ACTIVE -> when {
            status.totalWorkApps == 0 -> "Ready — add apps from the Add Apps tab."
            status.frozenWorkApps > 0 -> "${status.totalWorkApps} apps isolated · ${status.frozenWorkApps} paused"
            else -> "${status.totalWorkApps} apps running isolated"
        }
        status.state == ProfileState.NOT_SET_UP ->
            "Keep work apps and accounts completely separate from your personal phone."
        status.state == ProfileState.PAUSED ->
            "Unpause Work Space from your phone's Work tab or Quick Settings."
        else -> status.detailMessage
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(18.dp),
        highlighted = status.state == ProfileState.ACTIVE && !needsBridgeFix
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (needsBridgeFix) StatusPausedDot.copy(alpha = 0.9f) else TextSecondary
        )

        when {
            status.state == ProfileState.NOT_SET_UP -> {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onCreateWorkProfile,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TextPrimary,
                        contentColor = PureBlack
                    )
                ) {
                    Text(
                        text = "Create Work Space",
                        style = MaterialTheme.typography.titleMedium,
                        color = PureBlack
                    )
                }
            }

            needsBridgeFix -> {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onOpenOtherProfile,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TextPrimary,
                            contentColor = PureBlack
                        )
                    ) {
                        Text(
                            text = "Open Work",
                            style = MaterialTheme.typography.labelMedium,
                            color = PureBlack
                        )
                    }

                    OutlinedButton(
                        onClick = onRetryConnect,
                        modifier = Modifier.height(40.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        border = BorderStroke(0.75.dp, GlassBorderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Text(text = "Retry", style = MaterialTheme.typography.labelMedium)
                    }

                    if (status.bridgeDiagnostic.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(status.bridgeDiagnostic))
                                onCopyDiagnostic(status.bridgeDiagnostic)
                            },
                            modifier = Modifier.height(40.dp),
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            border = BorderStroke(0.75.dp, GlassBorderStrong),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text(text = "Copy", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            status.state == ProfileState.ACTIVE && status.totalWorkApps > 0 -> {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onFreezeToggleAll(!allFrozen) },
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        border = BorderStroke(0.75.dp, GlassBorderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = TextPrimary
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_snowflake),
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (allFrozen) "Resume All" else "Pause All",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    if (!status.isRunningInWorkProfile) {
                        OutlinedButton(
                            onClick = onOpenOtherProfile,
                            modifier = Modifier.height(40.dp),
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            border = BorderStroke(0.75.dp, GlassBorderStrong),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                        ) {
                            Text(text = "Work App", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            status.state == ProfileState.PAUSED -> {
                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onTryResume,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TextPrimary,
                        contentColor = PureBlack
                    )
                ) {
                    Text(
                        text = "Resume Work Space",
                        style = MaterialTheme.typography.labelMedium,
                        color = PureBlack
                    )
                }
            }

            status.state == ProfileState.CHECKING -> {
                Spacer(modifier = Modifier.height(10.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = TextPrimary
                )
            }

            else -> Unit
        }
    }
}
