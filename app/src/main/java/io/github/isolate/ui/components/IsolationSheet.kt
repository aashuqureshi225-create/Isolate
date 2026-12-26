package io.github.isolate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.isolate.R
import io.github.isolate.data.IsolationPolicyState
import io.github.isolate.ipc.WorkProfileControllerImpl
import io.github.isolate.ui.theme.DangerBorder
import io.github.isolate.ui.theme.DangerContainer
import io.github.isolate.ui.theme.DangerRed
import io.github.isolate.ui.theme.GlassBorderStrong
import io.github.isolate.ui.theme.GlassBorderSubtle
import io.github.isolate.ui.theme.ObsidianSurface
import io.github.isolate.ui.theme.PureBlack
import io.github.isolate.ui.theme.TextPrimary
import io.github.isolate.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IsolationSheet(
    policy: IsolationPolicyState,
    bridgeDiagnostic: String,
    controlsEnabled: Boolean,
    onTogglePolicy: (key: String, value: Boolean) -> Unit,
    onRequestDeleteProfile: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shield),
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = "Isolation Controls",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "100% offline · zero INTERNET permission · zero analytics · zero file-sharing intent filters.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            GlassCard(
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
            ) {
                PolicyToggleRow(
                    title = "Block Cross-Profile Contacts",
                    subtitle = "setCrossProfileContactsSearchDisabled",
                    checked = policy.contactsSearchDisabled,
                    enabled = controlsEnabled,
                    onCheckedChange = {
                        onTogglePolicy(WorkProfileControllerImpl.KEY_CONTACTS_SEARCH, it)
                    }
                )
                SheetDivider()
                PolicyToggleRow(
                    title = "Block Cross-Profile Caller ID",
                    subtitle = "setCrossProfileCallerIdDisabled",
                    checked = policy.callerIdDisabled,
                    enabled = controlsEnabled,
                    onCheckedChange = {
                        onTogglePolicy(WorkProfileControllerImpl.KEY_CALLER_ID, it)
                    }
                )
                SheetDivider()
                PolicyToggleRow(
                    title = "Block Bluetooth Contact Sharing",
                    subtitle = "setBluetoothContactSharingDisabled",
                    checked = policy.bluetoothContactSharingDisabled,
                    enabled = controlsEnabled,
                    onCheckedChange = {
                        onTogglePolicy(WorkProfileControllerImpl.KEY_BT_CONTACTS, it)
                    }
                )
                SheetDivider()
                PolicyToggleRow(
                    title = "Block Share Into Work Space",
                    subtitle = "Toggle OFF to share photos/links from Personal into Work",
                    checked = policy.shareIntoWorkBlocked,
                    enabled = controlsEnabled,
                    onCheckedChange = {
                        onTogglePolicy(WorkProfileControllerImpl.KEY_SHARE_INTO_WORK, it)
                    }
                )
                SheetDivider()
                PolicyToggleRow(
                    title = "Isolate Clipboard",
                    subtitle = "Toggle OFF to allow copy/paste between Personal and Work",
                    checked = policy.crossProfileCopyPasteBlocked,
                    enabled = controlsEnabled,
                    onCheckedChange = {
                        onTogglePolicy(WorkProfileControllerImpl.KEY_COPY_PASTE, it)
                    }
                )
                SheetDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Cross-Profile Calendar",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Locked to empty set (API 29+)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    MicroTag(
                        label = if (policy.crossProfileCalendarDisabled) "LOCKED" else "OPEN"
                    )
                }
            }

            if (bridgeDiagnostic.isNotBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                GlassCard(
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Bridge Diagnostics",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        OutlinedButton(
                            onClick = { clipboard.setText(AnnotatedString(bridgeDiagnostic)) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            border = BorderStroke(0.75.dp, GlassBorderStrong),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(text = "Copy", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = bridgeDiagnostic,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            GlassCard(
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(16.dp)
            ) {
                Text(
                    text = "Destroy Work Space",
                    style = MaterialTheme.typography.titleMedium,
                    color = DangerRed
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Calls DevicePolicyManager.wipeData(0) as Profile Owner. Erases only the Work Profile, its apps, files, and work Google account — personal data stays untouched.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onRequestDeleteProfile,
                    enabled = controlsEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = CircleShape,
                    border = BorderStroke(0.75.dp, DangerBorder),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = DangerContainer,
                        contentColor = DangerRed,
                        disabledContentColor = TextSecondary
                    )
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_trash),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Delete Work Profile",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (controlsEnabled) DangerRed else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun PolicyToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PureBlack,
                checkedTrackColor = TextPrimary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color.White.copy(alpha = 0.08f),
                uncheckedBorderColor = GlassBorderStrong.copy(alpha = 0.25f)
            )
        )
    }
}

@Composable
private fun SheetDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 2.dp),
        thickness = 0.5.dp,
        color = GlassBorderSubtle
    )
}
