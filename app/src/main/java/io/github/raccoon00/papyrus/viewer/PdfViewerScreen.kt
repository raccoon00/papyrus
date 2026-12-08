package io.github.raccoon00.papyrus.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import android.content.Intent
import android.util.Log
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.raccoon00.papyrus.core.db.PaperReferenceEntity
import io.github.raccoon00.papyrus.core.db.ReferenceRects
import io.github.raccoon00.papyrus.data.LocalReferenceMatch
import io.github.raccoon00.papyrus.pdf.PdfNormalizedRect
import io.github.raccoon00.papyrus.pdf.PdfPageLink
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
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

private data class PinchStart(
    val zoom: Float,
    val panX: Int,
    val pageIndex: Int,
    val offset: Int,
    val centroid: Offset,
    val distance: Float,
    val aspect: Float,
)

private data class VerticalTarget(
    val pageIndex: Int,
    val offset: Int,
)

@Composable
private fun PdfReaderContent(
    state: ReaderUiState.Ready,
    viewModel: ReaderViewModel,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onHideChrome: () -> Unit,
    references: List<PaperReferenceEntity>,
    onOpenLocalPaper: (Long, Long) -> Unit,
) {
    val context = LocalContext.current
    var selectedReference by remember { mutableStateOf<PaperReferenceEntity?>(null) }
    var selectedCitationGroup by remember { mutableStateOf<CitationGroup?>(null) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.initialPage,
        initialFirstVisibleItemScrollOffset = state.initialOffset,
    )
    var panX by rememberSaveable(state.copyId) { mutableIntStateOf(state.initialPanX) }
    var zoom by rememberSaveable(state.copyId) { mutableStateOf(state.initialZoom) }
    var settledZoom by remember(state.copyId) { mutableFloatStateOf(state.initialZoom) }
    val verticalTargets = remember { MutableStateFlow<VerticalTarget?>(null) }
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

    LaunchedEffect(Unit) {
        verticalTargets.filterNotNull().collect { target ->
            withFrameNanos { }
            listState.scrollToItem(target.pageIndex, target.offset)
        }
    }

    LaunchedEffect(zoom) {
        delay(180)
        settledZoom = zoom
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
        val pageMatch = Regex("""[#?&]page=(\d+)""").find(uri)
        if (pageMatch != null) {
            val page = pageMatch.groupValues[1].toIntOrNull()
            if (page != null && page >= 1) {
                scope.launch { listState.scrollToItem((page - 1).coerceAtMost(state.pageCount - 1)) }
            }
            return
        }
        val normalized = when {
            uri.startsWith("http://", ignoreCase = true) ||
                uri.startsWith("https://", ignoreCase = true) ||
                uri.startsWith("mailto:", ignoreCase = true) -> uri
            uri.startsWith("www.", ignoreCase = true) -> "https://$uri"
            else -> return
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
        openUri(url)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        val density = LocalDensity.current
        val outerPadding = 12.dp
        val basePageWidth = (maxWidth - outerPadding * 2).coerceAtLeast(120.dp)
        val basePageWidthPx = with(density) { basePageWidth.toPx() }
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val outerPaddingPx = with(density) { outerPadding.toPx() }
        val displayWidth = basePageWidth * zoom
        val contentWidth = displayWidth + outerPadding * 2
        val renderWidthPx = with(density) {
            (basePageWidth * settledZoom).toPx()
        }.toInt().coerceIn(240, 2400)

        fun maxPanForWidth(pageWidthPx: Float): Int =
            (pageWidthPx + outerPaddingPx * 2f - viewportWidthPx)
                .roundToInt()
                .coerceAtLeast(0)

        LaunchedEffect(contentWidth) {
            val maxPan = maxPanForWidth(with(density) { contentWidth.toPx() })
            if (panX > maxPan) panX = maxPan
        }
        LaunchedEffect(zoom) {
            if (zoom <= 1.01f) panX = 0
        }

        LaunchedEffect(viewportWidthPx, viewportHeightPx) {
            val firstLayout = lastViewportWidth == 0
            val widthChanged = lastViewportWidth != 0 && lastViewportWidth != viewportWidthPx.toInt()
            val heightChanged = lastViewportHeight != 0 && lastViewportHeight != viewportHeightPx.toInt()
            Log.d(
                "PapyrusZoom",
                "event=layout first=$firstLayout viewport=${viewportWidthPx}x$viewportHeightPx " +
                    "content=${with(density) { contentWidth.toPx() }} zoom=$zoom pan=$panX " +
                    "page=${listState.firstVisibleItemIndex} offset=${listState.firstVisibleItemScrollOffset} " +
                    "widthChanged=$widthChanged heightChanged=$heightChanged",
            )
            val newPageWidth = basePageWidthPx * zoom
            if (firstLayout && zoom > 1.01f) {
                // Saved view state stores pan in pixels from a previous viewport
                // width. On a different fold/orientation that is meaningless;
                // open a zoomed document centered instead of at a stale edge.
                panX = maxPanForWidth(newPageWidth) / 2
            } else if (widthChanged) {
                val pageIndex = listState.firstVisibleItemIndex
                val aspect = state.pageAspectRatios.getOrNull(pageIndex) ?: 1.294f
                val oldPageHeight = lastBasePageWidthPx * zoom * aspect
                val newPageHeight = newPageWidth * aspect
                if (oldPageHeight > 0f) {
                    val newOffset = (
                        listState.firstVisibleItemScrollOffset *
                            (newPageHeight / oldPageHeight)
                        ).roundToInt()
                    verticalTargets.value = VerticalTarget(pageIndex, newOffset.coerceAtLeast(0))
                }
                panX = if (zoom > 1.01f) maxPanForWidth(newPageWidth) / 2 else 0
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
            val oldPageWidth = basePageWidthPx * zoom
            val newPageWidth = basePageWidthPx * coerced
            val aspect = state.pageAspectRatios
                .getOrNull(listState.firstVisibleItemIndex) ?: 1.294f
            // Button zoom is deliberately page-centered; do not derive it from
            // a possibly stale pan position (especially after fold/unfold).
            val contentX = 0.5f
            panX = (outerPaddingPx + contentX * newPageWidth - focusX)
                .roundToInt()
                .coerceIn(0, maxPanForWidth(newPageWidth))
            val contentY = ((listState.firstVisibleItemScrollOffset + focusY) /
                (oldPageWidth * aspect)).coerceIn(0f, 1f)
            verticalTargets.value = VerticalTarget(
                pageIndex = listState.firstVisibleItemIndex,
                offset = (contentY * newPageWidth * aspect - focusY)
                    .roundToInt()
                    .coerceAtLeast(0),
            )
            Log.d(
                "PapyrusZoom",
                "event=button target=$coerced oldZoom=$zoom oldPan=${currentPanX.value} " +
                    "newPan=$panX viewport=${viewportWidthPx}x$viewportHeightPx " +
                    "page=${listState.firstVisibleItemIndex} offset=${listState.firstVisibleItemScrollOffset}",
            )
            zoom = coerced
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.copyId) {
                    detectTapGestures { offset ->
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        if (offset.x in width * 0.2f..width * 0.8f &&
                            offset.y in height * 0.2f..height * 0.8f
                        ) {
                            onToggleChrome()
                        }
                    }
                }
                .pointerInput(state.copyId) {
                    awaitEachGesture {
                        var pinchStart: PinchStart? = null
                        var previousCentroid: Offset? = null
                        var pinchMode = ""
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                val first = pressed[0].position
                                val second = pressed[1].position
                                val centroid = (first + second) / 2f
                                val distance = (first - second).getDistance()
                                if (distance <= 1f) {
                                    if (event.changes.none { it.pressed }) break
                                    continue
                                }
                                val start = pinchStart ?: PinchStart(
                                    zoom = currentZoom.value,
                                    panX = currentPanX.value,
                                    pageIndex = listState.firstVisibleItemIndex,
                                    offset = listState.firstVisibleItemScrollOffset,
                                    centroid = centroid,
                                    distance = distance,
                                    aspect = state.pageAspectRatios
                                        .getOrNull(listState.firstVisibleItemIndex) ?: 1.294f,
                                ).also {
                                    pinchStart = it
                                    Log.d(
                                        "PapyrusZoom",
                                        "event=pinch_start zoom=${it.zoom} pan=${it.panX} " +
                                            "focus=${it.centroid} distance=${it.distance} " +
                                            "viewport=${viewportWidthPx}x$viewportHeightPx",
                                    )
                                }
                                val scaleDelta = abs(distance / start.distance - 1f)
                                if (scaleDelta > 0.02f) {
                                    pinchMode = "center_scale"
                                    // Zoom around the viewport center. Deliberately ignore
                                    // centroid movement while scaling; otherwise a natural
                                    // pinch that also drifts sideways makes the page run away.
                                    val targetZoom = (start.zoom * distance / start.distance)
                                        .coerceIn(1f, 6f)
                                    val oldPageWidth = basePageWidthPx * start.zoom
                                    val newPageWidth = basePageWidthPx * targetZoom
                                    if (oldPageWidth > 0f && newPageWidth > 0f) {
                                        val focusX = viewportWidthPx / 2f
                                        val focusY = viewportHeightPx / 2f
                                        val contentX = ((start.panX + focusX - outerPaddingPx) /
                                            oldPageWidth).coerceIn(0f, 1f)
                                        panX = (outerPaddingPx + contentX * newPageWidth - focusX)
                                            .roundToInt()
                                            .coerceIn(0, maxPanForWidth(newPageWidth))
                                        val oldPageHeight = oldPageWidth * start.aspect
                                        val newPageHeight = newPageWidth * start.aspect
                                        val contentY = ((start.offset + focusY) / oldPageHeight)
                                            .coerceIn(0f, 1f)
                                        verticalTargets.value = VerticalTarget(
                                            pageIndex = start.pageIndex,
                                            offset = (contentY * newPageHeight - focusY)
                                                .roundToInt()
                                                .coerceAtLeast(0),
                                        )
                                        if (abs(targetZoom - currentZoom.value) > 0.001f) {
                                            zoom = targetZoom
                                        }
                                    }
                                } else {
                                    // Two-finger pan without scaling.
                                    pinchMode = "pan"
                                    val previous = previousCentroid
                                    if (previous != null) {
                                        val pan = centroid - previous
                                        panX = (currentPanX.value - pan.x.roundToInt())
                                            .coerceIn(0, maxPanForWidth(basePageWidthPx * currentZoom.value))
                                        listState.dispatchRawDelta(-pan.y)
                                    }
                                }
                                previousCentroid = centroid
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            } else {
                                if (pinchStart != null) {
                                    Log.d(
                                        "PapyrusZoom",
                                        "event=pinch_end zoom=$zoom pan=$panX " +
                                            "page=${listState.firstVisibleItemIndex} " +
                                            "offset=${listState.firstVisibleItemScrollOffset} " +
                                            "mode=$pinchMode",
                                    )
                                }
                                pinchStart = null
                                previousCentroid = null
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
                        .offset { IntOffset(-panX, 0) },
                    contentPadding = PaddingValues(horizontal = outerPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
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
                            onOpenUri = ::openUri,
                            onReferenceClick = { selectedReference = it },
                            onCitationClick = { selectedCitationGroup = it },
                        )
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
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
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
            references = references,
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
            onSearchScholar = { searchScholar(reference) },
            onOpenUrl = ::openUri,
        )
    }
}

@Composable
private fun PdfPage(
    index: Int,
    displayWidth: Dp,
    renderWidthPx: Int,
    aspectRatio: Float,
    viewModel: ReaderViewModel,
    copyName: String,
    references: List<PaperReferenceEntity>,
    onOpenUri: (String) -> Unit,
    onReferenceClick: (PaperReferenceEntity) -> Unit,
    onCitationClick: (CitationGroup) -> Unit,
) {
    var bitmap by remember(index, renderWidthPx) { mutableStateOf<ImageBitmap?>(null) }
    var links by remember(index) { mutableStateOf<List<PdfPageLink>>(emptyList()) }
    var citationGroups by remember(index) { mutableStateOf<List<CitationGroup>>(emptyList()) }
    val referencePages = remember(references) { references.map { it.pageIndex }.toSet() }
    LaunchedEffect(index, renderWidthPx) {
        val rendered = viewModel.renderPage(index, renderWidthPx)
        bitmap = rendered?.asImageBitmap()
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
            .background(Color.White),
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
            val targets = group.numbers.mapNotNull { number ->
                references.firstOrNull { it.citationNumber == number }
            }
            if (targets.isEmpty()) return@forEach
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
                            contentDescription = "Citation ${group.numbers.joinToString(",") { "[$it]" }}"
                        }
                        .clickable {
                            if (targets.size == 1) {
                                onReferenceClick(targets.first())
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
    }
}

@Composable
private fun CitationGroupDialog(
    group: CitationGroup,
    references: List<PaperReferenceEntity>,
    onDismiss: () -> Unit,
    onSelect: (PaperReferenceEntity) -> Unit,
) {
    val choices = group.numbers.mapNotNull { number ->
        references.firstOrNull { it.citationNumber == number }
    }.distinctBy { it.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Citations") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                choices.forEach { reference ->
                    TextButton(
                        onClick = { onSelect(reference) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "[${reference.citationNumber}] ${reference.rawText}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun ReferenceDialog(
    reference: PaperReferenceEntity,
    viewModel: ReaderViewModel,
    excludePaperId: Long?,
    onDismiss: () -> Unit,
    onOpenLocal: (LocalReferenceMatch) -> Unit,
    onSearchScholar: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var localMatch by remember(reference.id) { mutableStateOf<LocalReferenceMatch?>(null) }
    var checked by remember(reference.id) { mutableStateOf(false) }
    LaunchedEffect(reference.id) {
        localMatch = viewModel.findLocalMatch(reference, excludePaperId)
        checked = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reference") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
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
                reference.url?.takeIf { it.isNotBlank() }?.let { url ->
                    TextButton(onClick = { onOpenUrl(url) }) {
                        Text("Open link")
                    }
                }
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(reference.rawText))
                }) {
                    Text("Copy reference")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
