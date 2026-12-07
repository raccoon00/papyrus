package io.github.raccoon00.papyrus.library

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.raccoon00.papyrus.core.db.Decision
import io.github.raccoon00.papyrus.core.db.DiscoveryLogEntity
import io.github.raccoon00.papyrus.core.db.ScannedFileEntity
import java.text.DateFormat
import java.util.Date

@Composable
fun DiscoveryReportScreen(
    onBack: () -> Unit,
    onShare: (Intent) -> Unit,
    onMessage: (String) -> Unit,
    viewModel: DiscoveryReportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("All") }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ScreenHeaderInline(title = "Discovery report", onBack = onBack, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                viewModel.export { intent ->
                    if (intent != null) onShare(intent) else onMessage("Could not export report")
                }
            }) {
                Icon(Icons.Outlined.Share, contentDescription = "Share report")
            }
        }

        val counts = state.files.groupingBy { it.decision }.eachCount()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CountChip("Paper files", counts[Decision.PAPER] ?: 0, MaterialTheme.colorScheme.primary)
            CountChip("Forced", counts[Decision.FORCED] ?: 0, MaterialTheme.colorScheme.tertiary)
            CountChip("Rejected", counts[Decision.NOT_PAPER] ?: 0, MaterialTheme.colorScheme.onSurfaceVariant)
            CountChip("Errors", counts[Decision.ERROR] ?: 0, MaterialTheme.colorScheme.error)
        }

        TabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 10.dp)) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Files (${state.files.size})") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Log (${state.logs.size})") })
        }

        if (tab == 0) {
            if (state.files.isEmpty()) {
                Text(
                    "Run a scan to see discovered documents.",
                    modifier = Modifier.padding(20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                val filters = listOf("All", "Papers", "Rejected", "Uncertain", "Forced", "Errors")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    filters.forEach { label ->
                        FilterChip(
                            selected = filter == label,
                            onClick = { filter = label },
                            label = { Text(label) },
                        )
                    }
                }
                val filtered = state.files.filter { file ->
                    when (filter) {
                        "Papers" -> file.decision == Decision.PAPER
                        "Rejected" -> file.decision == Decision.NOT_PAPER
                        "Uncertain" -> file.decision == Decision.UNCERTAIN
                        "Forced" -> file.decision == Decision.FORCED || file.forced
                        "Errors" -> file.decision == Decision.ERROR
                        else -> true
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.uri }) { file ->
                        ScannedFileCard(
                            file = file,
                            onForceAdd = {
                                viewModel.forceAdd(file) { message -> onMessage(message) }
                            },
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(state.logs, key = { it.id }) { entry -> LogCard(entry) }
            }
        }
    }
}

@Composable
private fun ScreenHeaderInline(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CountChip(label: String, count: Int, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.13f),
        contentColor = color,
    ) {
        Text(
            "$label $count",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ScannedFileCard(file: ScannedFileEntity, onForceAdd: () -> Unit) {
    val (badgeColor, badgeText) = when (file.decision) {
        Decision.PAPER -> MaterialTheme.colorScheme.primary to "PAPER"
        Decision.FORCED -> MaterialTheme.colorScheme.tertiary to "FORCED"
        Decision.UNCERTAIN -> MaterialTheme.colorScheme.secondary to "UNCERTAIN"
        Decision.ERROR -> MaterialTheme.colorScheme.error to "ERROR"
        else -> MaterialTheme.colorScheme.onSurfaceVariant to "NOT A PAPER"
    }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(50), color = badgeColor.copy(alpha = 0.14f), contentColor = badgeColor) {
                    Text(
                        badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "score ${"%.1f".format(file.score)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (file.pageCount != null) {
                    Text("${file.pageCount} pp", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                file.displayName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            file.detectedTitle?.let { title ->
                Text(
                    title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (file.detectedAuthors.isNotEmpty()) {
                Text(
                    file.detectedAuthors.take(4).joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (file.reasons.isNotEmpty()) {
                Text(
                    file.reasons.joinToString("  "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            file.error?.let {
                Text(
                    "Error: $it",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (file.decision != Decision.FORCED) {
                TextButton(onClick = onForceAdd, modifier = Modifier.padding(top = 2.dp)) {
                    Icon(Icons.Outlined.AddCircleOutline, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (file.decision == Decision.PAPER) "Add to library" else "Add anyway")
                }
            }
        }
    }
}

@Composable
private fun LogCard(entry: DiscoveryLogEntity) {
    val time = remember(entry.timestamp) {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(entry.timestamp))
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(10.dp)) {
            Row {
                Text(
                    entry.event,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            entry.displayName?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            entry.decision?.let {
                Text(
                    "${it}${entry.score?.let { score -> " · ${"%.1f".format(score)}" } ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            entry.message?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (entry.reasons.isNotEmpty()) {
                Text(
                    entry.reasons.joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
