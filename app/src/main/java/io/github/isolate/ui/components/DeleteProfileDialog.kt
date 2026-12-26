package io.github.isolate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.isolate.data.AppEntry
import io.github.isolate.data.IsolateRules
import io.github.isolate.ui.theme.DangerBorder
import io.github.isolate.ui.theme.DangerRed
import io.github.isolate.ui.theme.GlassBorderStrong
import io.github.isolate.ui.theme.ObsidianSurface
import io.github.isolate.ui.theme.PureBlack
import io.github.isolate.ui.theme.TextPrimary
import io.github.isolate.ui.theme.TextSecondary

@Composable
fun DeleteProfileDialog(
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    var confirmationText by remember { mutableStateOf("") }
    val confirmed = IsolateRules.isWipeConfirmed(confirmationText)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        titleContentColor = DangerRed,
        textContentColor = TextSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Delete Work Profile?",
                style = MaterialTheme.typography.titleLarge,
                color = DangerRed
            )
        },
        text = {
            Column {
                Text(
                    text = "This permanently destroys the entire Work Space — including every cloned app, work file, and work Google account inside it.\n\nYour personal photos, contacts, apps, and personal Google account will NOT be touched.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Type ${IsolateRules.WIPE_CONFIRMATION_WORD} to confirm:",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirmationText,
                    onValueChange = { confirmationText = it.uppercase() },
                    singleLine = true,
                    placeholder = { Text(IsolateRules.WIPE_CONFIRMATION_WORD, color = TextSecondary) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = DangerBorder,
                        unfocusedBorderColor = GlassBorderStrong.copy(alpha = 0.25f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        cursorColor = DangerRed
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                enabled = confirmed,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = DangerRed,
                    contentColor = PureBlack,
                    disabledContainerColor = Color.White.copy(alpha = 0.10f),
                    disabledContentColor = TextSecondary
                )
            ) {
                Text(text = "Destroy Profile", style = MaterialTheme.typography.labelMedium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
fun RemoveWorkAppDialog(
    app: AppEntry,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = if (app.isSystemApp) "Hide ${app.label}?" else "Uninstall ${app.label}?",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Text(
                text = if (app.isSystemApp) {
                    "System apps cannot be erased from the read-only OS partition. This disables and hides ${app.label} inside Work Space only."
                } else {
                    "Removes ${app.label} and its isolated data from Work Space only. Your personal copy (if installed) stays untouched."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                border = BorderStroke(0.5.dp, GlassBorderStrong),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TextPrimary,
                    contentColor = PureBlack
                )
            ) {
                Text(
                    text = if (app.isSystemApp) "Hide App" else "Uninstall",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
fun InstallErrorDialog(
    title: String,
    message: String,
    offerOpenWork: Boolean,
    onCopy: () -> Unit,
    onOpenWork: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (offerOpenWork) {
                        onDismiss()
                        onOpenWork()
                    } else {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(message))
                        onCopy()
                        onDismiss()
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TextPrimary,
                    contentColor = PureBlack
                )
            ) {
                Text(
                    text = if (offerOpenWork) "Open Work" else "Copy Error",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (offerOpenWork) {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(message))
                        onCopy()
                    }
                    onDismiss()
                }
            ) {
                Text(
                    text = if (offerOpenWork) "Copy & Close" else "Close",
                    color = TextSecondary
                )
            }
        }
    )
}
