package io.github.isolate.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusCard(
    status: ProfileStatusInfo,
    allFrozen: Boolean,
    isBusy: Boolean,
    onCreateWorkProfile: () -> Unit,
    onOpenIsolationSheet: () -> Unit,
    onFreezeToggleAll: (Boolean) -> Unit,
    onOpenOtherProfile: () -> Unit,
    onTryResume: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dotColor = when (status.state) {
        ProfileState.ACTIVE -> StatusActiveDot
        ProfileState.PAUSED, ProfileState.OTHER_PROFILE_EXISTS -> StatusPausedDot
        else -> StatusIdleDot
    }

    val pulseAlpha = if (status.state == ProfileState.ACTIVE) {
        val transition = rememberInfiniteTransition(label = "statusPulse")
        val value by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
        value
    } else {
        1f
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        contentPadding = PaddingValues(18.dp),
        highlighted = status.state == ProfileState.ACTIVE
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .alpha(pulseAlpha)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = status.state.badgeLabel,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }

            MicroTag(
                label = if (status.isRunningInWorkProfile) "WORK OWNER" else "OFFLINE",
                containerColor = Color.White.copy(alpha = 0.08f),
                contentColor = TextSecondary
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = status.detailMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )

        if (status.state == ProfileState.ACTIVE) {
            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MicroTag(
                    label = if (status.isolationPolicy.contactsSearchDisabled) {
                        "CONTACTS ISOLATED"
                    } else {
                        "CONTACTS SHARED"
                    }
                )
                MicroTag(
                    label = if (status.isolationPolicy.callerIdDisabled) {
                        "CALLER ID BLOCKED"
                    } else {
                        "CALLER ID ON"
                    }
                )
                MicroTag(label = "${status.totalWorkApps} WORK APPS")
                if (status.frozenWorkApps > 0) {
                    MicroTag(
                        label = "${status.frozenWorkApps} PAUSED",
                        containerColor = StatusPausedDot.copy(alpha = 0.14f),
                        contentColor = StatusPausedDot
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        when (status.state) {
            ProfileState.NOT_SET_UP -> {
                Button(
                    onClick = onCreateWorkProfile,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TextPrimary,
                        contentColor = PureBlack
                    )
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_shield),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Create Work Profile",
                        style = MaterialTheme.typography.titleMedium,
                        color = PureBlack
                    )
                }
            }

            ProfileState.ACTIVE -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onFreezeToggleAll(!allFrozen) },
                        enabled = !isBusy && status.bridgeConnected && status.totalWorkApps > 0,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TextPrimary,
                            contentColor = PureBlack,
                            disabledContainerColor = Color.White.copy(alpha = 0.12f),
                            disabledContentColor = TextSecondary
                        )
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = PureBlack
                            )
                        } else {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_snowflake),
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (allFrozen) "Resume All" else "Freeze All",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenIsolationSheet,
                        modifier = Modifier.height(42.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        border = BorderStroke(0.75.dp, GlassBorderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_lock),
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Isolation", style = MaterialTheme.typography.labelMedium)
                    }

                    if (!status.bridgeConnected || !status.isRunningInWorkProfile) {
                        GlassIconButton(
                            iconRes = R.drawable.ic_open,
                            contentDescription = if (status.isRunningInWorkProfile) {
                                "Open Personal Isolate"
                            } else {
                                "Open Work Isolate"
                            },
                            size = 42.dp,
                            onClick = onOpenOtherProfile
                        )
                    }
                }
            }

            ProfileState.PAUSED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onTryResume,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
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
                    OutlinedButton(
                        onClick = onOpenOtherProfile,
                        modifier = Modifier.height(44.dp),
                        shape = CircleShape,
                        border = BorderStroke(0.75.dp, GlassBorderStrong),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                    ) {
                        Text(text = "Open Work", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            ProfileState.OTHER_PROFILE_EXISTS, ProfileState.UNSUPPORTED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_warning),
                        contentDescription = null,
                        tint = StatusPausedDot,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (status.state == ProfileState.OTHER_PROFILE_EXISTS) {
                            "Remove the existing Work Profile in Settings → Accounts to use Isolate."
                        } else {
                            "Managed Work Profiles require a compatible primary user on Android 8+."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            ProfileState.CHECKING -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Reading DevicePolicyManager status…",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}
