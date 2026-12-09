package io.github.raccoon00.papyrus.tabs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.raccoon00.papyrus.core.db.TabRow

@Composable
fun TabStrip(
    tabs: List<TabRow>,
    webTabs: List<WebTab>,
    listState: LazyListState,
    activeCopyId: Long?,
    activeWebTabId: Long?,
    onLibraryClick: () -> Unit,
    onTabClick: (Long) -> Unit,
    onTabClose: (Long) -> Unit,
    onWebTabClick: (Long) -> Unit,
    onWebTabClose: (Long) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibraryTab(
                selected = activeCopyId == null && activeWebTabId == null,
                onClick = onLibraryClick,
            )
            val activeIndex = when {
                activeCopyId != null -> tabs.indexOfFirst { it.copyId == activeCopyId }
                activeWebTabId != null -> {
                    val webIndex = webTabs.indexOfFirst { it.id == activeWebTabId }
                    if (webIndex >= 0) tabs.size + webIndex else -1
                }
                else -> -1
            }
            LaunchedEffect(activeIndex, tabs.size, webTabs.size) {
                if (activeIndex >= 0) {
                    listState.animateScrollToItem(activeIndex)
                }
            }
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(tabs, key = { "paper-${it.copyId}" }) { tab ->
                    PaperTab(
                        tab = tab,
                        selected = activeCopyId == tab.copyId,
                        onClick = { onTabClick(tab.copyId) },
                        onClose = { onTabClose(tab.copyId) },
                    )
                }
                items(webTabs, key = { "web-${it.id}" }) { tab ->
                    WebPageTab(
                        tab = tab,
                        selected = activeWebTabId == tab.id,
                        onClick = { onWebTabClick(tab.id) },
                        onClose = { onWebTabClose(tab.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryTab(selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .height(36.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Library", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PaperTab(
    tab: TabRow,
    selected: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    TabSurface(
        selected = selected,
        onClick = onClick,
        onClose = onClose,
        closeDescription = "Close tab",
    ) {
        Text(
            text = tab.title.ifBlank { tab.copyName },
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 176.dp),
        )
    }
}

@Composable
private fun WebPageTab(
    tab: WebTab,
    selected: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    TabSurface(
        selected = selected,
        onClick = onClick,
        onClose = onClose,
        closeDescription = "Close browser tab",
        leading = {
            Icon(
                Icons.Outlined.Language,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        },
    ) {
        Text(
            text = tab.displayTitle,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 176.dp),
        )
    }
}

@Composable
private fun TabSurface(
    selected: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
    closeDescription: String,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (selected) 0.dp else 1.dp,
        modifier = Modifier
            .height(36.dp)
            .widthIn(max = 220.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leading?.invoke()
            content()
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = closeDescription,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}
