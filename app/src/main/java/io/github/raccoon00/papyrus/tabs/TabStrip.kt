package io.github.raccoon00.papyrus.tabs

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.raccoon00.papyrus.core.db.TabRow
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val TabRailWidth = 264.dp

private sealed interface StripEntry {
    val key: String
    val pinned: Boolean

    data class Paper(val tab: TabRow) : StripEntry {
        override val key: String get() = "paper-${tab.copyId}"
        override val pinned: Boolean get() = tab.pinned
    }

    data class Web(val tab: WebTab) : StripEntry {
        override val key: String get() = "web-${tab.id}"
        override val pinned: Boolean get() = tab.pinned
    }
}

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
    onTabPin: (Long) -> Unit,
    onWebTabClick: (Long) -> Unit,
    onWebTabClose: (Long) -> Unit,
    onWebTabPin: (Long) -> Unit,
    onCloseAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = remember(tabs, webTabs) {
        tabs.map { StripEntry.Paper(it) } + webTabs.map { StripEntry.Web(it) }
    }
    val activeIndex = entries.indexOfFirst { entry ->
        when (entry) {
            is StripEntry.Paper -> entry.tab.copyId == activeCopyId
            is StripEntry.Web -> entry.tab.id == activeWebTabId
        }
    }
    var lastEntryCount by remember { mutableIntStateOf(entries.size) }
    LaunchedEffect(entries.size) {
        // Only reveal a newly opened tab. Selecting an existing tab keeps the
        // rail's current scroll position instead of scrolling it to the top.
        if (entries.size > lastEntryCount && activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
        lastEntryCount = entries.size
    }
    val hasClosable = tabs.any { !it.pinned } || webTabs.any { !it.pinned }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .width(TabRailWidth)
            .fillMaxHeight(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
        ) {
            LibraryTab(
                selected = activeCopyId == null && activeWebTabId == null,
                onClick = onLibraryClick,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Tabs",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onCloseAll,
                    enabled = hasClosable,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(max = 28.dp),
                ) {
                    Text("Close all", style = MaterialTheme.typography.labelSmall)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is StripEntry.Paper -> SwipeableTab(
                            pinned = entry.tab.pinned,
                            onClose = { onTabClose(entry.tab.copyId) },
                            onTogglePin = { onTabPin(entry.tab.copyId) },
                        ) {
                            PaperTab(
                                tab = entry.tab,
                                selected = activeCopyId == entry.tab.copyId,
                                onClick = { onTabClick(entry.tab.copyId) },
                                onClose = { onTabClose(entry.tab.copyId) },
                            )
                        }
                        is StripEntry.Web -> SwipeableTab(
                            pinned = entry.tab.pinned,
                            onClose = { onWebTabClose(entry.tab.id) },
                            onTogglePin = { onWebTabPin(entry.tab.id) },
                        ) {
                            WebPageTab(
                                tab = entry.tab,
                                selected = activeWebTabId == entry.tab.id,
                                onClick = { onWebTabClick(entry.tab.id) },
                                onClose = { onWebTabClose(entry.tab.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .heightIn(min = 38.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                "Library",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
        pinned = tab.pinned,
        onClick = onClick,
        onClose = onClose,
        closeDescription = "Close tab",
    ) {
        Text(
            text = tab.title.ifBlank { tab.copyName },
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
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
        pinned = tab.pinned,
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
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SwipeableTab(
    pinned: Boolean,
    onClose: () -> Unit,
    onTogglePin: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var dragX by remember { mutableFloatStateOf(0f) }
    val maxDragPx = with(density) { 88.dp.toPx() }
    val closeThresholdPx = with(density) { 60.dp.toPx() }
    val pinThresholdPx = with(density) { 52.dp.toPx() }
    val current = dragX
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape),
    ) {
        if (current < 0f && !pinned) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.errorContainer),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Close tab",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .padding(end = 10.dp)
                        .size(18.dp),
                )
            }
        } else if (current > 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.CenterStart,
            ) {
                Icon(
                    Icons.Outlined.PushPin,
                    contentDescription = if (pinned) "Unpin tab" else "Pin tab",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .padding(start = 10.dp)
                        .size(18.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(dragX.roundToInt(), 0) }
                .pointerInput(pinned, onClose, onTogglePin) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val minX = if (pinned) 0f else -maxDragPx
                            dragX = (dragX + dragAmount).coerceIn(minX, maxDragPx)
                        },
                        onDragEnd = {
                            scope.launch {
                                val value = dragX
                                when {
                                    !pinned && value <= -closeThresholdPx -> {
                                        animateDrag(value, -maxDragPx) { dragX = it }
                                        onClose()
                                        dragX = 0f
                                    }
                                    value >= pinThresholdPx -> {
                                        onTogglePin()
                                        animateDrag(value, 0f) { dragX = it }
                                    }
                                    else -> animateDrag(value, 0f) { dragX = it }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                animateDrag(dragX, 0f) { dragX = it }
                            }
                        },
                    )
                },
        ) {
            content()
        }
    }
}

@Composable
private fun TabSurface(
    selected: Boolean,
    pinned: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
    closeDescription: String,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (selected) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leading?.invoke()
            content()
            if (pinned) {
                Icon(
                    Icons.Outlined.PushPin,
                    contentDescription = "Pinned",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(26.dp)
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

private suspend fun animateDrag(start: Float, target: Float, onValue: (Float) -> Unit) {
    val animation = Animatable(start)
    animation.animateTo(target) { onValue(value) }
}
