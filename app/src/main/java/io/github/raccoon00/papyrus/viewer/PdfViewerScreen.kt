package io.github.raccoon00.papyrus.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import android.content.Intent
import android.util.Log
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import io.github.raccoon00.papyrus.core.db.ReferenceRects
import io.github.raccoon00.papyrus.core.util.ReferenceUrl
import io.github.raccoon00.papyrus.data.LocalReferenceMatch
import io.github.raccoon00.papyrus.metadata.ReferenceOnlineResult
import io.github.raccoon00.papyrus.pdf.PdfChar
import io.github.raccoon00.papyrus.pdf.PdfHighlight
import io.github.raccoon00.papyrus.pdf.PdfNormalizedRect
import io.github.raccoon00.papyrus.pdf.PdfPageLink
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

@Composable
fun PdfViewerScreen(
    state: ReaderUiState,
    viewModel: ReaderViewModel,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onHideChrome: () -> Unit,
    onRetry: (Long) -> Unit,
    onOpenLocalPaper: (Long, Long) -> Unit,
    onOpenWebTab: (String) -> Unit,
) {
    val references by viewModel.references.collectAsStateWithLifecycle()
    when (state) {
        ReaderUiState.Idle -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No document open", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ReaderUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Opening PDF…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        is ReaderUiState.Error -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(32.dp),
            ) {
                Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    state.message,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                state.copyId?.let { copyId ->
                    Button(onClick = { onRetry(copyId) }, modifier = Modifier.padding(top = 16.dp)) {
                        Text("Retry")
                    }
                }
            }
        }
        is ReaderUiState.Ready -> key(state.copyId) {
            PdfReaderContent(
                state = state,
                viewModel = viewModel,
                chromeVisible = chromeVisible,
                onToggleChrome = onToggleChrome,
                onHideChrome = onHideChrome,
                references = references,
                onOpenLocalPaper = onOpenLocalPaper,
                onOpenWebTab = onOpenWebTab,
            )
        }
    }
}

private data class ViewSnapshot(
    val page: Int,
    val offset: Int,
    val zoom: Float,
    val panX: Int,
)

private data class PinchSession(
    val zoom: Float,
    val panX: Int,
    val centroid: Offset,
    val distance: Float,
    val anchorXFrac: Float,
    val anchorPage: Int,
    val anchorYFrac: Float,
)

private enum class SingleGestureMode {
    Undecided,
    HorizontalPan,
    VerticalScroll,
    Ignore,
}

private val SelectionColor = Color(0x552196F3)

private data class PdfSelection(
    val pageIndex: Int,
    val rects: List<PdfNormalizedRect>,
    val text: String,
)

private class PdfSelectionState {
    var selection by mutableStateOf<PdfSelection?>(null)
        private set

    fun update(value: PdfSelection?) {
        selection = value
    }

    fun clear() {
        selection = null
    }
}

private fun PdfChar.contains(x: Float, y: Float): Boolean =
    x >= rect.x0 && x <= rect.x1 && y >= rect.y0 && y <= rect.y1

private fun charIndexAt(chars: List<PdfChar>, x: Float, y: Float): Int {
    if (chars.isEmpty()) return -1
    chars.indexOfFirst { it.contains(x, y) }.takeIf { it >= 0 }?.let { return it }
    return chars.indices.minByOrNull { index ->
        val rect = chars[index].rect
        val cx = (rect.x0 + rect.x1) / 2f
        val cy = (rect.y0 + rect.y1) / 2f
        (cx - x) * (cx - x) + (cy - y) * (cy - y)
    } ?: -1
}

private fun wordRangeAt(chars: List<PdfChar>, index: Int): IntRange {
    if (chars.isEmpty()) return IntRange.EMPTY
    var center = index.coerceIn(chars.indices)
    if (chars[center].isWhitespace) {
        val nonSpace = chars.indices
            .filter { !chars[it].isWhitespace }
            .minByOrNull { abs(it - center) }
        if (nonSpace == null) return center..center
        center = nonSpace
    }
    var start = center
    while (start > 0 && !chars[start - 1].isWhitespace) start--
    var end = center
    while (end < chars.lastIndex && !chars[end + 1].isWhitespace) end++
    return start..end
}

private fun buildSelection(
    pageIndex: Int,
    chars: List<PdfChar>,
    range: IntRange,
): PdfSelection? {
    if (chars.isEmpty() || range.isEmpty()) return null
    val lo = range.first.coerceIn(chars.indices)
    val hi = range.last.coerceIn(chars.indices)
    if (hi < lo) return null
    val selected = chars.subList(lo, hi + 1)
    val text = buildString {
        var lastLine = Int.MIN_VALUE
        selected.forEach { char ->
            if (lastLine != Int.MIN_VALUE && char.lineIndex != lastLine) append('\n')
            append(char.text)
            lastLine = char.lineIndex
        }
    }.trim()
    if (text.isEmpty()) return null
    val rects = selected
        .groupBy { it.lineIndex }
        .values
        .mapNotNull { line ->
            val x0 = line.minOf { it.rect.x0 }
            val y0 = line.minOf { it.rect.y0 }
            val x1 = line.maxOf { it.rect.x1 }
            val y1 = line.maxOf { it.rect.y1 }
            if (x1 <= x0 || y1 <= y0) null else PdfNormalizedRect(x0, y0, x1, y1)
        }
        .sortedBy { it.y0 }
    if (rects.isEmpty()) return null
    return PdfSelection(pageIndex, rects, text)
}

@Composable
private fun PdfReaderContent(
    state: ReaderUiState.Ready,
    viewModel: ReaderViewModel,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onHideChrome: () -> Unit,
    references: List<PaperReferenceEntity>,
    onOpenLocalPaper: (Long, Long) -> Unit,
    onOpenWebTab: (String) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val clipboard = LocalClipboardManager.current
    DisposableEffect(state.copyId) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var selectedReference by remember { mutableStateOf<PaperReferenceEntity?>(null) }
    var selectedCitationGroup by remember { mutableStateOf<CitationGroup?>(null) }
    val selectionState = remember { PdfSelectionState() }
    var highlightSaving by remember { mutableStateOf(false) }
    var highlightToRemove by remember { mutableStateOf<PdfHighlight?>(null) }
    var removingHighlight by remember { mutableStateOf(false) }
    val annotationRevision by viewModel.annotationRevision.collectAsStateWithLifecycle()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.initialPage,
        initialFirstVisibleItemScrollOffset = state.initialOffset,
    )
    var panX by rememberSaveable(state.copyId) { mutableIntStateOf(state.initialPanX) }
    var zoom by rememberSaveable(state.copyId) { mutableStateOf(state.initialZoom) }
    var settledZoom by remember(state.copyId) { mutableFloatStateOf(state.initialZoom) }
    var sliderDragging by remember { mutableStateOf(false) }
    var sliderPosition by remember(state.copyId) {
        mutableFloatStateOf((state.initialPage + 1).toFloat())
    }
    var suppressHideUntil by remember { mutableLongStateOf(0L) }
    var lastViewportWidth by remember { mutableIntStateOf(0) }
    var lastViewportHeight by remember { mutableIntStateOf(0) }
    var lastBasePageWidthPx by remember { mutableFloatStateOf(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentZoom = rememberUpdatedState(zoom)
    val currentPanX = rememberUpdatedState(panX)
    val scope = rememberCoroutineScope()

    LaunchedEffect(zoom) {
        delay(180)
        settledZoom = zoom
    }

    val hasSelection = selectionState.selection != null
    LaunchedEffect(hasSelection) {
        if (hasSelection) onHideChrome()
    }

    LaunchedEffect(state.copyId) {
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { index ->
                if (!sliderDragging) {
                    sliderPosition = (index + 1).toFloat()
                }
            }
    }

    LaunchedEffect(state.copyId) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { it }
            .collect {
                selectionState.clear()
                if (!sliderDragging && System.currentTimeMillis() >= suppressHideUntil) {
                    onHideChrome()
                }
            }
    }

    LaunchedEffect(state.copyId) {
        snapshotFlow {
            ViewSnapshot(
                page = listState.firstVisibleItemIndex,
                offset = listState.firstVisibleItemScrollOffset,
                zoom = zoom,
                panX = panX,
            )
        }.collectLatest { snapshot ->
            delay(650)
            viewModel.saveView(
                state.copyId,
                snapshot.page,
                snapshot.offset,
                snapshot.zoom,
                snapshot.panX,
            )
        }
    }

    DisposableEffect(state.copyId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.saveViewNow(
                    state.copyId,
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                    currentZoom.value,
                    panX,
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.saveViewNow(
                state.copyId,
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                currentZoom.value,
                panX,
            )
        }
    }

    fun openUri(uri: String) {
        val isWebUri = uri.startsWith("http://", ignoreCase = true) ||
            uri.startsWith("https://", ignoreCase = true) ||
            uri.startsWith("www.", ignoreCase = true)
        if (!isWebUri) {
            val pageMatch = Regex("""[#?&]page=(\d+)""").find(uri)
            if (pageMatch != null) {
                val page = pageMatch.groupValues[1].toIntOrNull()
                if (page != null && page >= 1) {
                    scope.launch {
                        listState.scrollToItem((page - 1).coerceAtMost(state.pageCount - 1))
                    }
                }
                return
            }
        }
        val normalized = when {
            uri.startsWith("http://", ignoreCase = true) ||
                uri.startsWith("https://", ignoreCase = true) ||
                uri.startsWith("mailto:", ignoreCase = true) -> uri
            uri.startsWith("www.", ignoreCase = true) -> "https://$uri"
            else -> return
        }
        if (normalized.startsWith("http://", ignoreCase = true) ||
            normalized.startsWith("https://", ignoreCase = true)
        ) {
            onOpenWebTab(normalized)
            return
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
        }.onFailure {
            Toast.makeText(context, "Could not open link", Toast.LENGTH_SHORT).show()
        }
    }

    fun searchScholar(reference: PaperReferenceEntity) {
        val query = reference.rawText
            .replace(Regex("""^\s*(\[\d+\]|\d+\.)\s*"""), "")
            .take(300)
        val url = "https://scholar.google.com/scholar?q=" + Uri.encode(query)
        onOpenWebTab(url)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        val density = LocalDensity.current
        val outerPadding = 12.dp
        val pageTopPadding = 12.dp
        val basePageWidth = (maxWidth - outerPadding * 2).coerceAtLeast(120.dp)
        val basePageWidthPx = with(density) { basePageWidth.toPx() }
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val outerPaddingPx = with(density) { outerPadding.toPx() }
        val displayWidth = basePageWidth * zoom
        val contentWidth = displayWidth + outerPadding * 2
        val contentWidthPx = basePageWidthPx * zoom + outerPaddingPx * 2f
        // A LazyColumn wider than its parent is centered by the layout system.
        // Cancel that centering so panX = 0 is the page's left edge.
        val columnCenteringShiftPx = (
            (contentWidthPx - viewportWidthPx) / 2f
            ).coerceAtLeast(0f)
        val pageAspects = state.pageAspectRatios
        val renderWidthPx = with(density) {
            (basePageWidth * settledZoom).toPx()
        }.toInt().coerceIn(240, 2400)

        fun maxPanForWidth(
            pageWidthPx: Float,
            viewportWidth: Float = viewportWidthPx,
        ): Int =
            (pageWidthPx + outerPaddingPx * 2f - viewportWidth)
                .roundToInt()
                .coerceAtLeast(0)

        fun visibleItemAt(y: Float): LazyListItemInfo? {
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return null
            return visible.firstOrNull { item ->
                y >= item.offset && y < item.offset + item.size
            } ?: visible.minByOrNull { item ->
                abs((item.offset + item.size / 2f) - y)
            }
        }

        fun aspectFor(pageIndex: Int): Float =
            pageAspects.getOrNull(pageIndex) ?: 1.294f

        // One continuous transform: scale and translate are applied together so
        // the content point under the finger midpoint never runs away. The page
        // and page-local anchor are fixed at gesture start; re-reading them from
        // the lagging scroll position would feed back into the zoom and drift.
        fun applyAnchoredZoom(
            session: PinchSession,
            targetZoom: Float,
            centroid: Offset,
        ) {
            if (targetZoom <= 0f) return
            val newPageWidth = basePageWidthPx * targetZoom
            if (newPageWidth <= 1f) return

            val newPan = (outerPaddingPx + session.anchorXFrac * newPageWidth -
                centroid.x)
                .roundToInt()
                .coerceIn(0, maxPanForWidth(newPageWidth))
            panX = newPan

            val newPageHeight = basePageWidthPx * targetZoom *
                aspectFor(session.anchorPage)
            val targetOffset = (
                session.anchorYFrac * newPageHeight - centroid.y
                ).roundToInt().coerceAtLeast(0)
            listState.requestScrollToItem(session.anchorPage, targetOffset)

            if (abs(targetZoom - currentZoom.value) > 0.0001f) {
                zoom = targetZoom
            }
        }

        fun pinchSession(centroid: Offset, distance: Float): PinchSession {
            val pageWidth = basePageWidthPx * currentZoom.value
            val anchorX = if (pageWidth > 0f) {
                ((currentPanX.value + centroid.x - outerPaddingPx) / pageWidth)
                    .coerceIn(0f, 1f)
            } else {
                0.5f
            }
            val item = visibleItemAt(centroid.y)
            val anchorPage = item?.index ?: listState.firstVisibleItemIndex
            val anchorY = item?.let {
                ((centroid.y - it.offset) / it.size.toFloat()).coerceIn(0f, 1f)
            } ?: 0.5f
            return PinchSession(
                zoom = currentZoom.value,
                panX = currentPanX.value,
                centroid = centroid,
                distance = distance,
                anchorXFrac = anchorX,
                anchorPage = anchorPage,
                anchorYFrac = anchorY,
            )
        }

        LaunchedEffect(displayWidth) {
            val maxPan = maxPanForWidth(with(density) { displayWidth.toPx() })
            if (panX > maxPan) panX = maxPan
        }

        LaunchedEffect(viewportWidthPx, viewportHeightPx) {
            val firstLayout = lastViewportWidth == 0
            val widthChanged = lastViewportWidth != 0 &&
                lastViewportWidth != viewportWidthPx.toInt()
            val heightChanged = lastViewportHeight != 0 &&
                lastViewportHeight != viewportHeightPx.toInt()
            Log.d(
                "PapyrusZoom",
                "event=layout first=$firstLayout viewport=${viewportWidthPx}x$viewportHeightPx " +
                    "content=${with(density) { contentWidth.toPx() }} zoom=$zoom pan=$panX " +
                    "page=${listState.firstVisibleItemIndex} offset=${listState.firstVisibleItemScrollOffset} " +
                    "widthChanged=$widthChanged heightChanged=$heightChanged",
            )
            val newPageWidth = basePageWidthPx * zoom
            if (widthChanged && lastBasePageWidthPx > 0f) {
                val oldPageWidth = lastBasePageWidthPx * zoom
                val oldMaxPan = maxPanForWidth(
                    oldPageWidth,
                    lastViewportWidth.toFloat(),
                )
                val newMaxPan = maxPanForWidth(newPageWidth)
                panX = if (oldMaxPan > 0) {
                    // Keep the content that was at the old viewport center in
                    // view. Do not snap the page to its own center on a fold.
                    val oldCenterX = (
                        panX + lastViewportWidth / 2f - outerPaddingPx
                        ).coerceIn(0f, oldPageWidth)
                    (outerPaddingPx + oldCenterX * (newPageWidth / oldPageWidth) -
                        viewportWidthPx / 2f)
                        .roundToInt()
                        .coerceIn(0, newMaxPan)
                } else {
                    0
                }
                val pageIndex = listState.firstVisibleItemIndex
                val aspect = state.pageAspectRatios.getOrNull(pageIndex) ?: 1.294f
                val oldPageHeight = lastBasePageWidthPx * zoom * aspect
                val newPageHeight = newPageWidth * aspect
                if (oldPageHeight > 0f) {
                    val newOffset = (
                        listState.firstVisibleItemScrollOffset *
                            (newPageHeight / oldPageHeight)
                        ).roundToInt()
                    listState.requestScrollToItem(pageIndex, newOffset.coerceAtLeast(0))
                }
            } else if (firstLayout) {
                if (zoom <= 1.01f) {
                    panX = 0
                } else {
                    val maxPan = maxPanForWidth(newPageWidth)
                    // A saved pixel pan from a different viewport can be out of
                    // range; fall back to the center instead of an edge.
                    panX = if (panX > maxPan) maxPan / 2 else panX
                }
            }
            if (firstLayout || widthChanged) {
                Log.d(
                    "PapyrusZoom",
                    "event=fold_layout first=$firstLayout newViewport=${viewportWidthPx.toInt()} " +
                        "zoom=$zoom newPan=$panX basePageWidthPx=$basePageWidthPx",
                )
            }
            lastViewportWidth = viewportWidthPx.toInt()
            lastViewportHeight = viewportHeightPx.toInt()
            lastBasePageWidthPx = basePageWidthPx
        }

        fun requestZoom(target: Float, focusX: Float, focusY: Float) {
            val coerced = target.coerceIn(1f, 6f)
            if (abs(coerced - zoom) < 0.01f) return
            Log.d(
                "PapyrusZoom",
                "event=button target=$coerced oldZoom=$zoom oldPan=${currentPanX.value} " +
                    "viewport=${viewportWidthPx}x$viewportHeightPx " +
                    "page=${listState.firstVisibleItemIndex} " +
                    "offset=${listState.firstVisibleItemScrollOffset}",
            )
            val focus = Offset(focusX, focusY)
            applyAnchoredZoom(
                session = pinchSession(focus, 1f),
                targetZoom = coerced,
                centroid = focus,
            )
            Log.d(
                "PapyrusZoom",
                "event=button_done zoom=$zoom pan=$panX " +
                    "page=${listState.firstVisibleItemIndex} " +
                    "offset=${listState.firstVisibleItemScrollOffset}",
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.copyId) {
                    detectTapGestures { offset ->
                        if (selectionState.selection != null) {
                            selectionState.clear()
                            return@detectTapGestures
                        }
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        if (offset.x in width * 0.2f..width * 0.8f &&
                            offset.y in height * 0.2f..height * 0.8f
                        ) {
                            onToggleChrome()
                        }
                    }
                }
                .pointerInput(
                    state.copyId,
                    basePageWidthPx,
                    viewportWidthPx,
                    viewportHeightPx,
                    outerPaddingPx,
                    pageAspects,
                ) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        var pinch: PinchSession? = null
                        var pinchFocus: Offset? = null
                        var lastPointerIds: List<Long> = emptyList()
                        var lastSingle: Offset? = null
                        var singleTravel = Offset.Zero
                        var singleMode = SingleGestureMode.Undecided

                        fun finishPinch() {
                            val session = pinch ?: return
                            pinch = null
                            val focus = pinchFocus ?: session.centroid
                            val pageWidth = basePageWidthPx * currentZoom.value
                            val anchorScreenX = outerPaddingPx - currentPanX.value +
                                session.anchorXFrac * pageWidth
                            val anchorItem = listState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == session.anchorPage }
                            val anchorScreenY = anchorItem?.let {
                                it.offset + session.anchorYFrac * it.size
                            }
                            val errorX = anchorScreenX - focus.x
                            val errorY = anchorScreenY?.minus(focus.y)
                            Log.d(
                                "PapyrusZoom",
                                "event=pinch_end zoom=$zoom pan=$panX " +
                                    "page=${listState.firstVisibleItemIndex} " +
                                    "offset=${listState.firstVisibleItemScrollOffset} " +
                                    "focus=$focus anchorPage=${session.anchorPage} " +
                                    "anchorScreenX=$anchorScreenX anchorScreenY=$anchorScreenY " +
                                    "errorX=$errorX errorY=$errorY",
                            )
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                finishPinch()
                                if (singleMode == SingleGestureMode.HorizontalPan) {
                                    Log.d(
                                        "PapyrusZoom",
                                        "event=pan_end zoom=$zoom pan=$panX " +
                                            "maxPan=${maxPanForWidth(
                                                basePageWidthPx * currentZoom.value,
                                            )}",
                                    )
                                }
                                break
                            }

                            if (pressed.size >= 2) {
                                selectionState.clear()
                                if (singleMode == SingleGestureMode.HorizontalPan) {
                                    Log.d(
                                        "PapyrusZoom",
                                        "event=pan_end zoom=$zoom pan=$panX " +
                                            "reason=pinch",
                                    )
                                }
                                lastSingle = null
                                singleTravel = Offset.Zero
                                singleMode = SingleGestureMode.Undecided
                                val pointerIds = pressed.map { it.id.value }
                                val first = pressed[0].position
                                val second = pressed[1].position
                                val centroid = (first + second) / 2f
                                val distance = (first - second).getDistance()
                                if (distance > 1f) {
                                    if (pinch == null) {
                                        val session = pinchSession(centroid, distance)
                                        pinch = session
                                        Log.d(
                                            "PapyrusZoom",
                                            "event=pinch_start zoom=${session.zoom} " +
                                                "pan=${session.panX} focus=${session.centroid} " +
                                                "distance=${session.distance} " +
                                                "viewport=${viewportWidthPx}x$viewportHeightPx " +
                                                "anchorPage=${session.anchorPage} " +
                                                "anchorX=${session.anchorXFrac} " +
                                                "anchorY=${session.anchorYFrac}",
                                        )
                                    } else if (pointerIds != lastPointerIds) {
                                        // A finger was replaced; restart the anchor from
                                        // the current fingers instead of jumping.
                                        val session = pinchSession(centroid, distance)
                                        pinch = session
                                        Log.d(
                                            "PapyrusZoom",
                                            "event=pinch_restart zoom=${session.zoom} " +
                                                "pan=${session.panX} focus=${session.centroid} " +
                                                "distance=${session.distance} " +
                                                "anchorPage=${session.anchorPage} " +
                                                "anchorX=${session.anchorXFrac} " +
                                                "anchorY=${session.anchorYFrac}",
                                        )
                                    } else {
                                        val session = pinch
                                        if (session != null && session.distance > 1f) {
                                            val targetZoom = (
                                                session.zoom * distance / session.distance
                                                ).coerceIn(1f, 6f)
                                            applyAnchoredZoom(session, targetZoom, centroid)
                                        }
                                    }
                                }
                                lastPointerIds = pointerIds
                                pinchFocus = centroid
                                event.changes.forEach { change -> change.consume() }
                            } else {
                                val change = pressed[0]
                                val position = change.position
                                finishPinch()
                                lastPointerIds = emptyList()
                                if (selectionState.selection != null) {
                                    // Text selection owns this gesture. Keep the
                                    // page fixed while the selection page handler
                                    // consumes the drag deltas.
                                    singleMode = SingleGestureMode.Ignore
                                    lastSingle = position
                                } else {
                                    val previousSingle = lastSingle
                                    if (previousSingle == null) {
                                        lastSingle = position
                                    } else {
                                        val delta = position - previousSingle
                                        when (singleMode) {
                                            SingleGestureMode.Undecided -> {
                                                singleTravel += delta
                                                if (singleTravel.getDistance() > touchSlop) {
                                                    singleMode =
                                                        if (abs(singleTravel.x) >
                                                            abs(singleTravel.y)
                                                        ) {
                                                            if (currentZoom.value > 1.01f) {
                                                                Log.d(
                                                                    "PapyrusZoom",
                                                                    "event=pan_start zoom=$zoom " +
                                                                        "pan=$panX",
                                                                )
                                                                onHideChrome()
                                                                SingleGestureMode.HorizontalPan
                                                            } else {
                                                                SingleGestureMode.Ignore
                                                            }
                                                        } else {
                                                            SingleGestureMode.VerticalScroll
                                                        }
                                                }
                                            }
                                            SingleGestureMode.HorizontalPan -> {
                                                if (!change.isConsumed) {
                                                    panX = (
                                                        currentPanX.value -
                                                            delta.x.roundToInt()
                                                        ).coerceIn(
                                                            0,
                                                            maxPanForWidth(
                                                                basePageWidthPx *
                                                                    currentZoom.value,
                                                            ),
                                                        )
                                                    change.consume()
                                                }
                                            }
                                            SingleGestureMode.VerticalScroll,
                                            SingleGestureMode.Ignore -> Unit
                                        }
                                        lastSingle = position
                                    }
                                }
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .requiredWidth(contentWidth)
                        .fillMaxHeight()
                        .offset {
                            IntOffset(
                                -panX + columnCenteringShiftPx.roundToInt(),
                                0,
                            )
                        },
                    contentPadding = PaddingValues(
                        horizontal = outerPadding,
                        vertical = pageTopPadding,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    items(state.pageCount) { index ->
                        PdfPage(
                            index = index,
                            displayWidth = displayWidth,
                            renderWidthPx = renderWidthPx,
                            aspectRatio = state.pageAspectRatios.getOrNull(index) ?: 1.294f,
                            viewModel = viewModel,
                            copyName = state.copyName,
                            references = references,
                            selectionState = selectionState,
                            annotationRevision = annotationRevision,
                            onOpenUri = ::openUri,
                            onReferenceClick = { selectedReference = it },
                            onCitationClick = { selectedCitationGroup = it },
                            onHighlightClick = { highlightToRemove = it },
                        )
                    }
                }
            }
        }

        val selection = selectionState.selection
        if (selection != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { selectionState.clear() }
                    },
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = if (chromeVisible) 132.dp else 24.dp,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(50),
                    shadowElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            enabled = !highlightSaving,
                            onClick = {
                                highlightSaving = true
                                scope.launch {
                                    val saved = viewModel.saveHighlight(
                                        selection.pageIndex,
                                        selection.rects,
                                        selection.text,
                                    )
                                    highlightSaving = false
                                    if (saved) {
                                        selectionState.clear()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Could not save highlight",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                }
                            },
                        ) {
                            Text(if (highlightSaving) "Saving…" else "Highlight")
                        }
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(selection.text))
                                selectionState.clear()
                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            },
                        ) {
                            Text("Copy")
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val displayPage = if (sliderDragging) {
                sliderPosition.roundToInt().coerceIn(1, state.pageCount)
            } else {
                (listState.firstVisibleItemIndex + 1).coerceIn(1, state.pageCount)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .widthIn(max = 620.dp)
                        .fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Page", style = MaterialTheme.typography.labelMedium)
                            Spacer(Modifier.weight(1f))
                            Text(
                                "$displayPage / ${state.pageCount}",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        Slider(
                            value = sliderPosition.coerceIn(1f, state.pageCount.coerceAtLeast(1).toFloat()),
                            onValueChange = {
                                sliderDragging = true
                                sliderPosition = it
                            },
                            onValueChangeFinished = {
                                val target = sliderPosition.roundToInt()
                                    .coerceIn(1, state.pageCount)
                                sliderDragging = false
                                suppressHideUntil = System.currentTimeMillis() + 800
                                scope.launch { listState.scrollToItem(target - 1) }
                            },
                            valueRange = 1f..state.pageCount.coerceAtLeast(1).toFloat(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(50),
                            ) {
                                TextButton(onClick = {
                                    val target = when {
                                        zoom < 1.5f -> 2f
                                        zoom < 2.5f -> 3f
                                        else -> 1f
                                    }
                                    requestZoom(target, viewportWidthPx / 2f, viewportHeightPx / 2f)
                                }) {
                                    Text(if (zoom < 1.05f) "1.0×" else String.format(Locale.US, "%.1f×", zoom))
                                }
                            }
                            if (zoom > 1.01f) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(50),
                                ) {
                                    TextButton(onClick = {
                                        requestZoom(1f, viewportWidthPx / 2f, viewportHeightPx / 2f)
                                    }) {
                                        Text("Fit width")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedCitationGroup?.let { group ->
        CitationGroupDialog(
            group = group,
            onDismiss = { selectedCitationGroup = null },
            onSelect = { reference ->
                selectedCitationGroup = null
                selectedReference = reference
            },
        )
    }

    selectedReference?.let { reference ->
        ReferenceDialog(
            reference = reference,
            viewModel = viewModel,
            excludePaperId = state.paperId,
            onDismiss = { selectedReference = null },
            onOpenLocal = { match ->
                selectedReference = null
                onOpenLocalPaper(match.paperId, match.copyId)
            },
            onOpenDownloaded = { paperId, copyId ->
                selectedReference = null
                onOpenLocalPaper(paperId, copyId)
            },
            onSearchScholar = { searchScholar(reference) },
            onOpenWebTab = onOpenWebTab,
        )
    }

    highlightToRemove?.let { highlight ->
        AlertDialog(
            onDismissRequest = {
                if (!removingHighlight) highlightToRemove = null
            },
            title = { Text("Highlight") },
            text = {
                Column {
                    highlight.contents?.let { contents ->
                        Text(
                            contents,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .heightIn(max = 180.dp)
                                .verticalScroll(rememberScrollState()),
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(
                        "Remove this highlight from the PDF?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !removingHighlight,
                    onClick = {
                        removingHighlight = true
                        scope.launch {
                            val removed = viewModel.removeHighlight(
                                highlight.pageIndex,
                                highlight.annotationIndex,
                            )
                            removingHighlight = false
                            if (removed) {
                                highlightToRemove = null
                            } else {
                                Toast.makeText(
                                    context,
                                    "Could not remove highlight",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                    },
                ) {
                    Text(if (removingHighlight) "Removing…" else "Remove")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !removingHighlight,
                    onClick = { highlightToRemove = null },
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PdfPage(
    index: Int,
    displayWidth: Dp,
    renderWidthPx: Int,
    aspectRatio: Float,
    viewModel: ReaderViewModel,
    copyName: String,
    references: List<PaperReferenceEntity>,
    selectionState: PdfSelectionState,
    annotationRevision: Int,
    onOpenUri: (String) -> Unit,
    onReferenceClick: (PaperReferenceEntity) -> Unit,
    onCitationClick: (CitationGroup) -> Unit,
    onHighlightClick: (PdfHighlight) -> Unit,
) {
    var bitmap by remember(index, renderWidthPx, annotationRevision) {
        mutableStateOf<ImageBitmap?>(null)
    }
    var links by remember(index) { mutableStateOf<List<PdfPageLink>>(emptyList()) }
    var citationGroups by remember(index) { mutableStateOf<List<CitationGroup>>(emptyList()) }
    var highlights by remember(index) { mutableStateOf<List<PdfHighlight>>(emptyList()) }
    var chars by remember(index) { mutableStateOf<List<PdfChar>>(emptyList()) }
    var anchorWord by remember(index) { mutableStateOf<IntRange?>(null) }
    var selectionFinger by remember(index) { mutableStateOf<Offset?>(null) }
    val referencePages = remember(references) { references.map { it.pageIndex }.toSet() }
    val selectionActive = selectionState.selection != null
    LaunchedEffect(selectionActive) {
        if (!selectionActive) selectionFinger = null
    }
    val magnifierModifier = if (selectionFinger != null) {
        Modifier.magnifier(
            sourceCenter = { selectionFinger ?: Offset.Zero },
            zoom = 1.75f,
            size = DpSize(150.dp, 90.dp),
            cornerRadius = 20.dp,
            elevation = 4.dp,
        )
    } else {
        Modifier
    }
    LaunchedEffect(index, renderWidthPx, annotationRevision) {
        val rendered = viewModel.renderPage(index, renderWidthPx)
        bitmap = rendered?.asImageBitmap()
    }
    LaunchedEffect(index) {
        chars = viewModel.pageChars(index)
    }
    LaunchedEffect(index, annotationRevision) {
        highlights = viewModel.pageHighlights(index)
    }
    LaunchedEffect(index) {
        links = viewModel.pageLinks(index)
    }
    LaunchedEffect(index, references) {
        citationGroups = if (index in referencePages || references.isEmpty()) {
            emptyList()
        } else {
            viewModel.citationGroups(index, references)
        }
    }
    val height = displayWidth * aspectRatio.coerceIn(0.3f, 4f)
    val pageReferences = references.filter { it.pageIndex == index }
    Box(
        modifier = Modifier
            .width(displayWidth)
            .height(height)
            .shadow(3.dp, RoundedCornerShape(3.dp))
            .background(Color.White)
            .pointerInput(index, chars) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        if (chars.isEmpty()) return@detectDragGesturesAfterLongPress
                        val x = offset.x / size.width.coerceAtLeast(1)
                        val y = offset.y / size.height.coerceAtLeast(1)
                        val hit = charIndexAt(chars, x, y)
                        if (hit < 0) return@detectDragGesturesAfterLongPress
                        val word = wordRangeAt(chars, hit)
                        anchorWord = word
                        selectionFinger = offset
                        Log.d(
                            "PapyrusSelection",
                            "start page=$index hit=$hit word=${word.first}-${word.last} " +
                                "chars=${chars.size} size=${size.width}x${size.height} " +
                                "pos=${offset.x},${offset.y}",
                        )
                        selectionState.update(buildSelection(index, chars, word))
                    },
                    onDrag = { change, _ ->
                        if (chars.isEmpty()) return@detectDragGesturesAfterLongPress
                        val anchor = anchorWord ?: return@detectDragGesturesAfterLongPress
                        selectionFinger = change.position
                        val x = change.position.x / size.width.coerceAtLeast(1)
                        val y = change.position.y / size.height.coerceAtLeast(1)
                        val hit = charIndexAt(chars, x, y)
                        if (hit < 0) return@detectDragGesturesAfterLongPress
                        val currentWord = wordRangeAt(chars, hit)
                        val range = minOf(anchor.first, currentWord.first)..
                            maxOf(anchor.last, currentWord.last)
                        Log.d(
                            "PapyrusSelection",
                            "drag word=${currentWord.first}-${currentWord.last} " +
                                "range=${range.first}-${range.last}",
                        )
                        buildSelection(index, chars, range)?.let(selectionState::update)
                        change.consume()
                    },
                    onDragEnd = {
                        selectionFinger = null
                    },
                    onDragCancel = {
                        selectionFinger = null
                    },
                )
            }
            .then(magnifierModifier),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "Page ${index + 1} of $copyName",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillWidth,
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.Center),
                strokeWidth = 2.dp,
            )
        }

        highlights.forEach { highlight ->
            highlight.rects.forEach { rect ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = displayWidth * rect.x0, y = height * rect.y0)
                        .size(
                            width = (displayWidth * (rect.x1 - rect.x0)).coerceAtLeast(1.dp),
                            height = (height * (rect.y1 - rect.y0)).coerceAtLeast(1.dp),
                        )
                        .semantics { contentDescription = "Highlight" }
                        .clickable { onHighlightClick(highlight) },
                )
            }
        }

        links.forEach { link ->
            val rect = link.rect
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = displayWidth * rect.x0, y = height * rect.y0)
                    .size(
                        width = (displayWidth * (rect.x1 - rect.x0)).coerceAtLeast(1.dp),
                        height = (height * (rect.y1 - rect.y0)).coerceAtLeast(1.dp),
                    )
                    .semantics { contentDescription = "Embedded link" }
                    .clickable { onOpenUri(link.uri) },
            )
        }

        citationGroups.forEach { group ->
            if (group.references.isEmpty()) return@forEach
            group.rects.forEach { rect ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = displayWidth * rect.x0, y = height * rect.y0)
                        .size(
                            width = (displayWidth * (rect.x1 - rect.x0)).coerceAtLeast(1.dp),
                            height = (height * (rect.y1 - rect.y0)).coerceAtLeast(1.dp),
                        )
                        .semantics {
                            contentDescription = "Citation ${group.label}"
                        }
                        .clickable {
                            if (group.references.size == 1) {
                                onReferenceClick(group.references.first())
                            } else {
                                onCitationClick(group)
                            }
                        },
                )
            }
        }

        pageReferences.forEach { reference ->
            ReferenceRects.decode(reference.rectsJson).forEach { rect ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset(x = displayWidth * rect.x0, y = height * rect.y0)
                        .size(
                            width = (displayWidth * (rect.x1 - rect.x0)).coerceAtLeast(1.dp),
                            height = (height * (rect.y1 - rect.y0)).coerceAtLeast(1.dp),
                        )
                        .semantics { contentDescription = "Reference ${reference.orderIndex}" }
                        .clickable { onReferenceClick(reference) },
                )
            }
        }

        val selection = selectionState.selection
        if (selection != null && selection.pageIndex == index) {
            Canvas(Modifier.fillMaxSize()) {
                selection.rects.forEach { rect ->
                    drawRect(
                        color = SelectionColor,
                        topLeft = Offset(rect.x0 * size.width, rect.y0 * size.height),
                        size = Size(
                            (rect.x1 - rect.x0) * size.width,
                            (rect.y1 - rect.y0) * size.height,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun CitationGroupDialog(
    group: CitationGroup,
    onDismiss: () -> Unit,
    onSelect: (PaperReferenceEntity) -> Unit,
) {
    val choices = group.references.distinctBy { it.id }
    ScrollableDialog(title = "Citations", onDismiss = onDismiss) {
        choices.forEach { reference ->
            TextButton(
                onClick = { onSelect(reference) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    citationReferenceText(reference.citationNumber, reference.rawText),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ScrollableDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 620.dp)
                .fillMaxHeight(0.94f),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxSize()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    content = content,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun ReferenceDialog(
    reference: PaperReferenceEntity,
    viewModel: ReaderViewModel,
    excludePaperId: Long?,
    onDismiss: () -> Unit,
    onOpenLocal: (LocalReferenceMatch) -> Unit,
    onOpenDownloaded: (Long, Long) -> Unit,
    onSearchScholar: () -> Unit,
    onOpenWebTab: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val referenceUrl = remember(reference.id) {
        ReferenceUrl.extract(reference.rawText)
            ?: reference.url?.let(ReferenceUrl::normalize)
    }
    val scope = rememberCoroutineScope()
    var localMatch by remember(reference.id) { mutableStateOf<LocalReferenceMatch?>(null) }
    var checked by remember(reference.id) { mutableStateOf(false) }
    var onlineMatch by remember(reference.id) { mutableStateOf<ReferenceOnlineResult?>(null) }
    var onlineChecked by remember(reference.id) { mutableStateOf(false) }
    var searchingOnline by remember(reference.id) { mutableStateOf(false) }
    var downloading by remember(reference.id) { mutableStateOf(false) }
    LaunchedEffect(reference.id) {
        localMatch = runCatching {
            viewModel.findLocalMatch(reference, excludePaperId)
        }.getOrNull()
        checked = true
        if (localMatch == null) {
            searchingOnline = true
            try {
                onlineMatch = runCatching {
                    viewModel.findOnlineMatch(reference)
                }.getOrNull()
            } finally {
                searchingOnline = false
                onlineChecked = true
            }
        }
    }
    ScrollableDialog(title = "Reference", onDismiss = onDismiss) {
        referenceUrl?.let { url ->
            TextButton(onClick = { onOpenWebTab(url) }) {
                Text("Open link")
            }
        }
        if (checked) {
            val match = localMatch
            if (match != null) {
                Text(
                    (if (match.exactIdentifier) "Local paper: " else "Possible local match: ") +
                        match.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 10.dp),
                )
                TextButton(onClick = { onOpenLocal(match) }) {
                    Text("Open in new tab")
                }
            } else {
                Text(
                    "Not found in the library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
                when {
                    searchingOnline -> {
                        Text(
                            "Searching for an open-access copy…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    onlineChecked -> {
                        val online = onlineMatch
                        if (online == null) {
                            Text(
                                "No open-access copy found online.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        } else {
                            Text(
                                "Online: ${online.title ?: reference.title ?: "match"} " +
                                    "(${online.source})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            online.doi?.let { doi ->
                                Text(
                                    "DOI: $doi",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (online.pdfUrl != null) {
                                TextButton(
                                    enabled = !downloading,
                                    onClick = {
                                        downloading = true
                                        scope.launch {
                                            val result = try {
                                                runCatching {
                                                    viewModel.downloadReference(
                                                        reference,
                                                        online,
                                                    )
                                                }.getOrNull()
                                            } finally {
                                                downloading = false
                                            }
                                            if (result != null) {
                                                onDismiss()
                                                onOpenDownloaded(
                                                    result.paperId,
                                                    result.copyId,
                                                )
                                            } else {
                                                Toast.makeText(
                                                    context,
                                                    "Could not download the PDF",
                                                    Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                    },
                                ) {
                                    Text(
                                        if (downloading) "Downloading…" else "Download and open",
                                    )
                                }
                            } else {
                                Text(
                                    "No open-access PDF found.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            online.landingUrl?.let { landing ->
                                TextButton(onClick = { onOpenWebTab(landing) }) {
                                    Text("Open online record")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                "Looking for a local match…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        TextButton(onClick = onSearchScholar) {
            Text("Search Google Scholar")
        }
        TextButton(onClick = {
            clipboard.setText(AnnotatedString(reference.rawText))
        }) {
            Text("Copy reference")
        }

        Text(
            reference.rawText,
            style = MaterialTheme.typography.bodyMedium,
        )
        reference.doi?.let {
            Text(
                "DOI: $it",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
