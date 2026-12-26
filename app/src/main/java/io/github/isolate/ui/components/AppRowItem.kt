package io.github.isolate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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

/**
 * Clean, minimal row for adding an app from Personal (or enabling a disabled system app).
 * Hides technical package names unless the user is actively searching.
 */
@Composable
fun PersonalAppRow(
    app: AppEntry,
    showPackageName: Boolean,
    isBusy: Boolean,
    onCloneOrUnfreeze: () -> Unit,
    onOpenInWork: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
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
                dimmed = false,
                size = 42.dp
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
                if (showPackageName) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else if (app.isInstalledInWork) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = if (app.isFrozen) "Paused in Work" else "In Work Space",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (app.isFrozen) StatusPausedDot else TextTertiary,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            when {
                isBusy -> CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                    color = TextPrimary
                )
                app.isSelf -> Text(
                    text = "This app",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                app.isInstalledInWork && !app.isFrozen -> Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(0.5.dp, GlassBorderStrong.copy(alpha = 0.20f)),
                    onClick = onOpenInWork
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
                    onClick = onCloneOrUnfreeze
                ) {
                    Text(
                        text = "Resume",
                        style = MaterialTheme.typography.labelMedium,
                        color = StatusPausedDot,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                    )
                }
                else -> Surface(
                    shape = CircleShape,
                    color = TextPrimary,
                    onClick = onCloneOrUnfreeze
                ) {
                    Text(
                        text = "Add",
                        style = MaterialTheme.typography.labelMedium,
                        color = PureBlack,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

/**
 * Clean row for apps inside Work Space: tap to launch, toggle switch to pause/resume,
 * small remove icon on the right.
 */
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
        shape = RoundedCornerShape(16.dp),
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
                dimmed = app.isFrozen,
                size = 42.dp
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
                if (app.isFrozen) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = "Paused",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusPausedDot,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            when {
                isBusy -> CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                    color = TextPrimary
                )
                app.isSelf -> Text(
                    text = "Owner",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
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
                        contentDescription = if (app.isSystemApp) "Hide app" else "Remove app",
                        onClick = onRequestRemove,
                        size = 34.dp,
                        tint = TextTertiary
                    )
                }
            }
        }
    }
}
