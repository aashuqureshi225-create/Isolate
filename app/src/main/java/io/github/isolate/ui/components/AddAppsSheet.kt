package io.github.isolate.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.isolate.R
import io.github.isolate.data.AppEntry
import io.github.isolate.data.AppFilter
import io.github.isolate.ui.theme.GlassBorderStrong
import io.github.isolate.ui.theme.ObsidianSurface
import io.github.isolate.ui.theme.PureBlack
import io.github.isolate.ui.theme.TextPrimary
import io.github.isolate.ui.theme.TextSecondary
import io.github.isolate.ui.theme.TextTertiary

/**
 * Dedicated pure-black glass bottom sheet for adding apps to Work Space:
 * - In Personal mode: multi-select installed Personal apps (+ disabled Work system apps) to clone in one tap.
 * - In Work Owner mode: enable disabled system apps (e.g. Play Store, Browser, Camera), jump to Personal
 *   to clone user apps, or pick any standalone .apk file via Android's Storage Access Framework.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddAppsSheet(
    isRunningInWorkProfile: Boolean,
    personalApps: List<AppEntry>,
    availableSystemApps: List<AppEntry>,
    selectedPackages: Set<String>,
    isBusy: Boolean,
    onToggleSelect: (String) -> Unit,
    onCloneSelected: (List<AppEntry>) -> Unit,
    onPickApkFile: () -> Unit,
    onPickFilesToCopy: () -> Unit,
    onOpenPersonalIsolate: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppFilter.ALL) }
    var showBackground by remember { mutableStateOf(false) }

    // Combine candidates without duplicates: Personal apps not yet active in Work + disabled Work system apps.
    val candidates = remember(isRunningInWorkProfile, personalApps, availableSystemApps) {
        val list = if (isRunningInWorkProfile) {
            availableSystemApps
        } else {
            val personalNotActive = personalApps.filter { !it.isSelf && (!it.isInstalledInWork || it.isFrozen) }
            val seen = personalNotActive.map { it.packageName }.toSet()
            val extraSystem = availableSystemApps.filter { !it.isSelf && it.packageName !in seen }
            personalNotActive + extraSystem
        }
        list.sortedWith(
            compareByDescending<AppEntry> { !it.isSystemApp }
                .thenByDescending { it.isLaunchable }
                .thenBy { it.label.lowercase() }
        )
    }

    val filtered = remember(candidates, query, filter, showBackground) {
        val q = query.trim().lowercase()
        candidates.filter { app ->
            val launchOk = showBackground || q.isNotEmpty() || app.isLaunchable || app.isFrozen
            val typeOk = when (filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystemApp
                AppFilter.SYSTEM -> app.isSystemApp
                AppFilter.FROZEN -> app.isFrozen
            }
            val queryOk = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            launchOk && typeOk && queryOk
        }
    }

    val selectedApps = remember(candidates, selectedPackages) {
        candidates.filter { it.packageName in selectedPackages }
    }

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
                .fillMaxHeight(0.86f)
                .padding(horizontal = 18.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Add Apps & Files to Work",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = if (isRunningInWorkProfile) {
                            "Enable system apps here, or open Personal Isolate to clone user apps & copy personal files."
                        } else {
                            "Select installed apps, an .apk file, or photos/docs to copy into Work Space."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick actions: Install .apk file + Copy File/Photo + (inside Work) Open Personal Isolate.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickApkFile,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    border = BorderStroke(0.75.dp, GlassBorderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_plus),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Install .apk",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onPickFilesToCopy,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    border = BorderStroke(0.75.dp, GlassBorderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_open),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Copy Files",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            }

            if (isRunningInWorkProfile) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenPersonalIsolate,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp),
                    shape = CircleShape,
                    border = BorderStroke(0.75.dp, GlassBorderStrong),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_open),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Open Personal Isolate to Clone Apps / Copy Personal Files",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Search bar
            GlassCard(
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_search),
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search installed apps…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextTertiary
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
                            cursorBrush = SolidColor(TextPrimary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, modifier = Modifier.size(18.dp)) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "Clear",
                                tint = TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassPillChip("All", filter == AppFilter.ALL, { filter = AppFilter.ALL })
                if (!isRunningInWorkProfile) {
                    GlassPillChip("User", filter == AppFilter.USER, { filter = AppFilter.USER })
                }
                GlassPillChip("System", filter == AppFilter.SYSTEM, { filter = AppFilter.SYSTEM })
                GlassPillChip("Background", showBackground, { showBackground = !showBackground })
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                if (filtered.isEmpty()) {
                    item(key = "empty_picker") {
                        GlassCard(
                            shape = RoundedCornerShape(18.dp),
                            contentPadding = PaddingValues(20.dp)
                        ) {
                            Text(
                                text = if (isRunningInWorkProfile) {
                                    "No disabled system apps found. Use \"Install .apk File\" or tap \"Clone Personal\" to copy installed user apps into Work Space."
                                } else {
                                    "No additional apps match your filter."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    items(items = filtered, key = { "add_${it.packageName}" }) { app ->
                        val checked = app.packageName in selectedPackages
                        SelectableAppRow(
                            app = app,
                            selected = checked,
                            onClick = { onToggleSelect(app.packageName) }
                        )
                    }
                }
            }

            Button(
                onClick = { onCloneSelected(selectedApps) },
                enabled = selectedApps.isNotEmpty() && !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TextPrimary,
                    contentColor = PureBlack,
                    disabledContainerColor = Color.White.copy(alpha = 0.12f),
                    disabledContentColor = TextSecondary
                )
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = PureBlack
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Adding Apps…",
                        style = MaterialTheme.typography.titleMedium,
                        color = PureBlack
                    )
                } else {
                    val verb = if (isRunningInWorkProfile) "Enable" else "Add to Work Space"
                    Text(
                        text = if (selectedApps.isEmpty()) {
                            "Select Apps to Add"
                        } else {
                            "$verb (${selectedApps.size})"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectableAppRow(
    app: AppEntry,
    selected: Boolean,
    onClick: () -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        highlighted = selected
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
                size = 38.dp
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
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (app.isSystemApp) MicroTag(label = "SYS")
                    if (app.isFrozen) MicroTag(label = "PAUSED")
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (selected) TextPrimary else Color.Transparent)
                    .border(
                        width = 1.25.dp,
                        color = if (selected) TextPrimary else GlassBorderStrong,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_check),
                        contentDescription = "Selected",
                        tint = PureBlack,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
