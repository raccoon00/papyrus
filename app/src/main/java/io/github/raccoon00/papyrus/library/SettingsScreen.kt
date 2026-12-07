package io.github.raccoon00.papyrus.library

import android.os.Environment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raccoon00.papyrus.BuildConfig
import io.github.raccoon00.papyrus.core.settings.SettingsRepository
import java.io.File

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onGrantAccess: () -> Unit,
    onOpenReport: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showFolderPicker by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Settings", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsSection("Storage access") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.LockOpen,
                            contentDescription = null,
                            tint = if (state.hasAllFilesAccess) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (state.hasAllFilesAccess) "All files access granted" else "All files access is required",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "Papyrus scans your chosen folders directly. It never uploads your files.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!state.hasAllFilesAccess) {
                            OutlinedButton(onClick = onGrantAccess) { Text("Grant") }
                        }
                    }
                }
            }

            item {
                SettingsSection("Folders to scan") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.settings.scanTargets.forEach { path ->
                            TargetRow(path = path, onRemove = { viewModel.removeTarget(path) })
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showFolderPicker = true }) {
                                Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add folder")
                            }
                            OutlinedButton(onClick = viewModel::resetTargets) { Text("Reset defaults") }
                        }
                        Text(
                            "Downloads, Downloads/Telegram and Documents are scanned by default. " +
                                "Subfolders are scanned recursively.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                SettingsSection("Discovery") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (state.progress != null) {
                            Text(
                                state.progress?.currentFile ?: state.progress?.phase.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val total = state.progress?.total ?: 0
                            if (total > 0) {
                                LinearProgressIndicator(
                                    progress = { (state.progress?.scanned ?: 0).toFloat() / total.coerceAtLeast(1) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        Button(onClick = viewModel::rescanAll, enabled = state.hasAllFilesAccess && state.progress == null) {
                            Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rescan all files")
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Online metadata", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Look up titles, authors and keywords on arXiv, Crossref and OpenAlex. " +
                                        "Only identifiers and titles are sent.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.onlineMetadata,
                                onCheckedChange = viewModel::setOnlineMetadata,
                            )
                        }
                    }
                }
            }

            item {
                SettingsSection("Debug") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenReport)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Search, null)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Discovery report", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "See why each file was classified as a paper and force-add documents.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                SettingsSection("About") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, null)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                "Papyrus ${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                "AGPL-3.0 · PDF rendering by MuPDF (AGPL-3.0) · OCR by Tesseract (Apache-2.0)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showFolderPicker) {
        FolderPickerDialog(
            startPath = Environment.getExternalStorageDirectory().absolutePath,
            onDismiss = { showFolderPicker = false },
            onSelect = { path ->
                viewModel.addTarget(path)
                showFolderPicker = false
            },
            validate = SettingsRepository::validateTarget,
        )
    }
}

@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun TargetRow(path: String, onRemove: () -> Unit) {
    val exists = remember(path) { File(path).isDirectory }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    path.replace(Environment.getExternalStorageDirectory().absolutePath, "").ifBlank { "/" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!exists) {
                    Text(
                        "Folder does not exist",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Outlined.Delete, contentDescription = "Remove folder", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun FolderPickerDialog(
    startPath: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    validate: (String) -> String?,
) {
    val rootPath = remember { Environment.getExternalStorageDirectory().absolutePath }
    var currentPath by rememberSaveable { mutableStateOf(startPath) }
    val entries = remember(currentPath) {
        val dir = File(currentPath)
        runCatching {
            dir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
        }.getOrDefault(emptyList())
    }
    val canUse = validate(currentPath) == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a folder") },
        text = {
            Column {
                Text(
                    currentPath.removePrefix(rootPath).ifBlank { "/" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = currentPath != rootPath && currentPath.startsWith(rootPath),
                        onClick = {
                            val parent = File(currentPath).parentFile
                            if (parent != null && parent.absolutePath.startsWith(rootPath)) {
                                currentPath = parent.absolutePath
                            }
                        },
                    ) { Text("Up") }
                    OutlinedButton(onClick = { currentPath = rootPath }) { Text("Storage root") }
                }
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    if (entries.isEmpty()) {
                        item { Text("No subfolders", Modifier.padding(12.dp)) }
                    }
                    items(entries, key = { it.absolutePath }) { dir ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { currentPath = dir.absolutePath }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(dir.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        }
                    }
                }
                HorizontalDivider()
            }
        },
        confirmButton = {
            TextButton(enabled = canUse, onClick = { onSelect(currentPath) }) { Text("Use this folder") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
