package io.github.isolate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.isolate.R
import io.github.isolate.data.AppEntry
import io.github.isolate.ui.theme.GlassBorderStrong
import io.github.isolate.ui.theme.PureBlack
import io.github.isolate.ui.theme.StatusPausedDot
import io.github.isolate.ui.theme.TextPrimary
import io.github.isolate.ui.theme.TextSecondary
import io.github.isolate.ui.theme.TextTertiary

@Composable
fun PersonalAppRow(
    app: AppEntry,
    canClone: Boolean,
    isBusy: Boolean,
    onCloneOrUnfreeze: () -> Unit,
    onOpenInWork: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(
                packageName = app.packageName,
                label = app.label,
                preferWorkBadge = false,
                dimmed = false
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (app.isSystemApp) MicroTag(label = "SYS")
                    if (app.isInstalledInWork && !app.isFrozen) {
                        MicroTag(
                            label = "CLONED",
                            containerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = TextPrimary
                        )
                    } else if (app.isInstalledInWork && app.isFrozen) {
                        MicroTag(
                            label = "PAUSED",
                            containerColor = StatusPausedDot.copy(alpha = 0.15f),
                            contentColor = StatusPausedDot
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            when {
                isBusy -> CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                    color = TextPrimary
                )
                app.isSelf -> MicroTag(label = "HOST")
                app.isInstalledInWork && !app.isFrozen -> Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(0.75.dp, GlassBorderStrong.copy(alpha = 0.18f)),
                    onClick = onOpenInWork
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                }
                app.isInstalledInWork && app.isFrozen -> Surface(
                    shape = CircleShape,
                    color = StatusPausedDot.copy(alpha = 0.16f),
                    border = BorderStroke(0.75.dp, StatusPausedDot.copy(alpha = 0.45f)),
                    onClick = onCloneOrUnfreeze
                ) {
                    Text(
                        text = "Resume",
                        style = MaterialTheme.typography.labelMedium,
                        color = StatusPausedDot,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
                else -> Surface(
                    shape = CircleShape,
                    color = if (canClone) TextPrimary else Color.White.copy(alpha = 0.08f),
                    onClick = onCloneOrUnfreeze
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_plus),
                            contentDescription = null,
                            tint = if (canClone) PureBlack else TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Clone",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (canClone) PureBlack else TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WorkAppRow(
    app: AppEntry,
    isBusy: Boolean,
    preferWorkBadge: Boolean,
    onLaunch: () -> Unit,
    onToggleFrozen: (Boolean) -> Unit,
    onRequestRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = !app.isFrozen && !app.isSelf, onClick = onLaunch),
        shape = RoundedCornerShape(18.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIconImage(
                packageName = app.packageName,
                label = app.label,
                preferWorkBadge = preferWorkBadge,
                dimmed = app.isFrozen
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (app.isFrozen) TextSecondary else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (app.isSystemApp) MicroTag(label = "SYS")
                    MicroTag(
                        label = if (app.isFrozen) "PAUSED" else "ACTIVE",
                        containerColor = if (app.isFrozen) {
                            StatusPausedDot.copy(alpha = 0.15f)
                        } else {
                            Color.White.copy(alpha = 0.10f)
                        },
                        contentColor = if (app.isFrozen) StatusPausedDot else TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            when {
                isBusy -> CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 10.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                    color = TextPrimary
                )
                app.isSelf -> MicroTag(label = "OWNER")
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    // Checked = Active (unfrozen), Unchecked = Paused/Frozen via setApplicationHidden.
                    Switch(
                        checked = !app.isFrozen,
                        onCheckedChange = { active -> onToggleFrozen(!active) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = PureBlack,
                            checkedTrackColor = TextPrimary,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = Color.White.copy(alpha = 0.08f),
                            uncheckedBorderColor = GlassBorderStrong.copy(alpha = 0.25f)
                        )
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    GlassIconButton(
                        iconRes = R.drawable.ic_trash,
                        contentDescription = if (app.isSystemApp) "Hide system app" else "Uninstall app",
                        onClick = onRequestRemove,
                        size = 34.dp,
                        tint = TextSecondary
                    )
                }
            }
        }
    }
}
