package io.github.raccoon00.papyrus.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import io.github.raccoon00.papyrus.core.db.MetadataStatus
import io.github.raccoon00.papyrus.core.db.PaperCopyEntity
import io.github.raccoon00.papyrus.core.util.formatFileSize
import io.github.raccoon00.papyrus.data.LibraryPaper
import io.github.raccoon00.papyrus.discovery.DiscoveryProgress
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    onQueryChange: (String) -> Unit,
    onScan: (Boolean) -> Unit,
    onOpenPaper: (LibraryPaper, Long) -> Unit,
    onChangeIcon: (Long, Uri) -> Unit,
    onSetPreferredCopy: (Long, Long) -> Unit,
    onRefreshMetadata: (Long) -> Unit,
    onDeletePaper: (Long) -> Unit,
    onImportDocuments: (List<Uri>) -> Unit,
    onGrantAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReport: () -> Unit,
) {
    var copyDialogPaper by remember { mutableStateOf<LibraryPaper?>(null) }
    var deleteDialogPaper by remember { mutableStateOf<LibraryPaper?>(null) }
    var iconPaperId by rememberSaveable { mutableLongStateOf(-1L) }
    var menuOpen by remember { mutableStateOf(false) }

    val iconPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null && iconPaperId > 0) onChangeIcon(iconPaperId, uri)
        iconPaperId = -1
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> if (uris.isNotEmpty()) onImportDocuments(uris) }

    val libraryListState = rememberLazyListState()
    LaunchedEffect(state.query, state.papers.firstOrNull()?.paper?.id) {
        if (state.query.isBlank()) libraryListState.scrollToItem(0)
    }

    val openPaper: (LibraryPaper) -> Unit = { paper ->
        val preferred = paper.preferredCopy
        when {
            preferred != null -> onOpenPaper(paper, preferred.id)
            paper.copyCount > 1 -> copyDialogPaper = paper
            else -> paper.copies.firstOrNull { it.available }?.let { onOpenPaper(paper, it.id) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1100.dp)
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Papyrus", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = when {
                            state.papers.isEmpty() && state.hasAllFilesAccess -> "No papers discovered yet"
                            else -> "${state.papers.size} paper${if (state.papers.size == 1) "" else "s"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onScan(false) }, enabled = !state.isScanning) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Scan for new papers")
                }
                IconButton(onClick = { importPicker.launch(arrayOf("application/pdf")) }) {
                    Icon(Icons.Outlined.Add, contentDescription = "Import PDFs")
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                            onClick = { menuOpen = false; onOpenSettings() },
                        )
                        DropdownMenuItem(
                            text = { Text("Discovery report") },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            onClick = { menuOpen = false; onOpenReport() },
                        )
                        DropdownMenuItem(
                            text = { Text("Full rescan") },
                            leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                            onClick = { menuOpen = false; onScan(true) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                placeholder = { Text("Search title, authors, keywords") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        TextButton(onClick = { onQueryChange("") }) { Text("Clear") }
                    }
                },
            )

            if (state.progress != null) {
                Spacer(Modifier.height(10.dp))
                DiscoveryProgressCard(state.progress)
            } else if (state.pendingEnrichment > 0) {
                Spacer(Modifier.height(10.dp))
                MetadataProgressRow(state.pendingEnrichment)
            }

            if (!state.hasAllFilesAccess) {
                Spacer(Modifier.height(12.dp))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    ),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "All files access is off",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "Papyrus needs it to discover PDFs in Downloads, Documents and Telegram folders.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Button(onClick = onGrantAccess, modifier = Modifier.padding(top = 12.dp)) {
                            Text("Grant access")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            if (state.papers.isEmpty()) {
                EmptyLibrary(
                    hasAccess = state.hasAllFilesAccess,
                    hasQuery = state.query.isNotBlank(),
                    onScan = { onScan(true) },
                    onGrantAccess = onGrantAccess,
                )
            } else {
                LazyColumn(
                    state = libraryListState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
                ) {
                    items(state.papers, key = { it.paper.id }) { paper ->
                        LibraryCard(
                            item = paper,
                            onOpen = { openPaper(paper) },
                            onChooseCopy = { copyDialogPaper = paper },
                            onChangeIcon = {
                                iconPaperId = paper.paper.id
                                iconPicker.launch("image/*")
                            },
                            onRefreshMetadata = { onRefreshMetadata(paper.paper.id) },
                            onDelete = { deleteDialogPaper = paper },
                        )
                    }
                }
            }
        }
    }

    copyDialogPaper?.let { paper ->
        CopyChooserDialog(
            paper = paper,
            onDismiss = { copyDialogPaper = null },
            onConfirm = { copyId, rememberChoice ->
                if (rememberChoice) onSetPreferredCopy(paper.paper.id, copyId)
                onOpenPaper(paper, copyId)
                copyDialogPaper = null
            },
            onRemoveCopy = { copyId -> copyDialogPaper = null; onDeletePaper(paper.paper.id) },
        )
    }

    deleteDialogPaper?.let { paper ->
        AlertDialog(
            onDismissRequest = { deleteDialogPaper = null },
            title = { Text("Remove from library?") },
            text = { Text("The PDF file will stay on your device. Its tabs and reading position will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeletePaper(paper.paper.id)
                    deleteDialogPaper = null
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { deleteDialogPaper = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DiscoveryProgressCard(progress: DiscoveryProgress) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Folder,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = progress.currentFile ?: progress.phase,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (progress.total > 0) "${progress.scanned}/${progress.total}" else "",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (progress.total > 0) {
                LinearProgressIndicator(
                    progress = { progress.scanned.toFloat() / progress.total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = "${progress.phase} · ${progress.added} paper${if (progress.added == 1) "" else "s"} found",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun MetadataProgressRow(pending: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LinearProgressIndicator(modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Text(
            "Metadata: $pending",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyLibrary(
    hasAccess: Boolean,
    hasQuery: Boolean,
    onScan: () -> Unit,
    onGrantAccess: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.PictureAsPdf,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                hasQuery -> "No matching papers"
                hasAccess -> "No papers found yet"
                else -> "Grant access to find papers"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            when {
                hasQuery -> "Try a title, author or keyword."
                hasAccess -> "Papyrus scans Downloads, Telegram and Documents. Add PDFs there or import them."
                else -> "Then Papyrus can scan your folders automatically."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        Spacer(Modifier.height(14.dp))
        Button(onClick = if (hasAccess) onScan else onGrantAccess) {
            Text(if (hasAccess) "Scan now" else "Grant access")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun LibraryCard(
    item: LibraryPaper,
    onOpen: () -> Unit,
    onChooseCopy: () -> Unit,
    onChangeIcon: () -> Unit,
    onRefreshMetadata: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val paper = item.paper
    if (!item.copies.any { it.available }) return
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                PaperIcon(item = item, onChangeIcon = onChangeIcon)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (paper.keywords.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            paper.keywords.take(7).forEach { keyword ->
                                KeywordChip(keyword)
                            }
                            if (paper.keywords.size > 7) {
                                Text(
                                    "+${paper.keywords.size - 7}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (paper.authors.isEmpty()) "Authors not discovered yet"
                        else paper.authors.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.copyCount > 1) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(50),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Outlined.SwapHoriz, null, modifier = Modifier.size(12.dp))
                                Text(
                                    "${item.copyCount} copies",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "Paper actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Choose copy…") },
                            leadingIcon = { Icon(Icons.Outlined.Folder, null) },
                            onClick = { menuOpen = false; onChooseCopy() },
                        )
                        DropdownMenuItem(
                            text = { Text("Change icon…") },
                            leadingIcon = { Icon(Icons.Outlined.Image, null) },
                            onClick = { menuOpen = false; onChangeIcon() },
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh metadata") },
                            leadingIcon = { Icon(Icons.Outlined.CloudQueue, null) },
                            onClick = { menuOpen = false; onRefreshMetadata() },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Remove from library") },
                            leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = paper.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
            )
            if (paper.metadataStatus == MetadataStatus.PENDING || paper.metadataStatus == MetadataStatus.ENRICHING) {
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        Icons.Outlined.CloudQueue,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Discovering metadata",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PaperIcon(item: LibraryPaper, onChangeIcon: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 62.dp, height = 82.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onChangeIcon),
        contentAlignment = Alignment.Center,
    ) {
        val icon = item.iconPath
        if (icon != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(icon)).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Outlined.PictureAsPdf,
                contentDescription = null,
                modifier = Modifier.size(28.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val keywordPalette = listOf(
    Color(0xFFF4E3B2),
    Color(0xFFDDEBCF),
    Color(0xFFD8E7F5),
    Color(0xFFF3D9D4),
    Color(0xFFE8DCF3),
    Color(0xFFD6EDE9),
    Color(0xFFF0E1C9),
    Color(0xFFE3E8F0),
)

@Composable
private fun KeywordChip(keyword: String) {
    val color = keywordPalette[(keyword.hashCode() and 0x7fffffff) % keywordPalette.size]
    Surface(
        color = color,
        contentColor = Color(0xFF2B2F33),
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = keyword,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun CopyChooserDialog(
    paper: LibraryPaper,
    onDismiss: () -> Unit,
    onConfirm: (copyId: Long, rememberChoice: Boolean) -> Unit,
    onRemoveCopy: (Long) -> Unit,
) {
    val initial = paper.preferredCopy?.id ?: paper.copies.firstOrNull { it.available }?.id
    var selected by remember { mutableLongStateOf(initial ?: -1L) }
    var rememberChoice by remember { mutableStateOf(paper.preferredCopy == null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a copy") },
        text = {
            Column {
                Text(
                    "This paper exists in more than one place. Papyrus will open the copy you choose.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(paper.copies, key = { it.id }) { copy ->
                        CopyRow(
                            copy = copy,
                            selected = copy.id == selected,
                            isPreferred = paper.preferredCopy?.id == copy.id,
                            onClick = { selected = copy.id },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { rememberChoice = !rememberChoice },
                ) {
                    Checkbox(checked = rememberChoice, onCheckedChange = { rememberChoice = it })
                    Text("Use this copy by default", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected > 0,
                onClick = { onConfirm(selected, rememberChoice) },
            ) { Text("Open") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CopyRow(
    copy: PaperCopyEntity,
    selected: Boolean,
    isPreferred: Boolean,
    onClick: () -> Unit,
) {
    val modified = remember(copy.lastModified) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(copy.lastModified))
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = copy.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = File(copy.uri).parent.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(copy.pageCount).append(" pages · ").append(formatFileSize(copy.sizeBytes))
                        append(" · ").append(modified)
                        if (copy.metadataTitle == null && copy.metadataProducer == null) {
                            append(" · no embedded metadata")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
                if (isPreferred) {
                    Text(
                        "Preferred copy",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}
