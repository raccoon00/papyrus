package io.github.raccoon00.papyrus.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
) {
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

private data class ZoomAnchor(
    val oldZoom: Float,
    val focusX: Float,
    val focusY: Float,
    val oldPan: Int,
    val pageIndex: Int,
    val oldOffset: Int,
)

@Composable
private fun PdfReaderContent(
    state: ReaderUiState.Ready,
    viewModel: ReaderViewModel,
    chromeVisible: Boolean,
    onToggleChrome: () -> Unit,
    onHideChrome: () -> Unit,
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.initialPage,
        initialFirstVisibleItemScrollOffset = state.initialOffset,
    )
    val horizontalState = rememberScrollState(initial = state.initialPanX)
    var zoom by rememberSaveable(state.copyId) { mutableStateOf(state.initialZoom) }
    var settledZoom by remember(state.copyId) { mutableFloatStateOf(state.initialZoom) }
    var pendingZoomAnchor by remember { mutableStateOf<ZoomAnchor?>(null) }
    var sliderDragging by remember { mutableStateOf(false) }
    var sliderPosition by remember(state.copyId) {
        mutableFloatStateOf((state.initialPage + 1).toFloat())
    }
    var suppressHideUntil by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentZoom = rememberUpdatedState(zoom)
    val scope = rememberCoroutineScope()

    LaunchedEffect(zoom) {
        delay(180)
        settledZoom = zoom
    }

    LaunchedEffect(state.copyId) {
        delay(60)
        horizontalState.scrollTo(state.initialPanX)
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
                panX = horizontalState.value,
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
                    horizontalState.value,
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
                horizontalState.value,
            )
        }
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

        LaunchedEffect(pendingZoomAnchor, zoom) {
            val anchor = pendingZoomAnchor ?: return@LaunchedEffect
            delay(70)
            val oldPageWidth = basePageWidthPx * anchor.oldZoom
            val newPageWidth = basePageWidthPx * zoom
            if (oldPageWidth > 0f && newPageWidth > 0f) {
                val focusX = anchor.focusX.coerceIn(0f, viewportWidthPx)
                val focusY = anchor.focusY.coerceIn(0f, viewportHeightPx)
                val contentX = ((anchor.oldPan + focusX - outerPaddingPx) / oldPageWidth)
                    .coerceIn(0f, 1f)
                val desiredPan = (outerPaddingPx + contentX * newPageWidth - focusX).roundToInt()
                horizontalState.scrollTo(desiredPan.coerceIn(0, horizontalState.maxValue))

                val aspect = state.pageAspectRatios.getOrNull(anchor.pageIndex) ?: 1.294f
                val oldPageHeight = oldPageWidth * aspect
                val newPageHeight = newPageWidth * aspect
                val contentY = ((anchor.oldOffset + focusY) / oldPageHeight).coerceIn(0f, 1f)
                val desiredOffset = (contentY * newPageHeight - focusY).roundToInt()
                listState.scrollToItem(anchor.pageIndex, desiredOffset.coerceAtLeast(0))
            }
            pendingZoomAnchor = null
        }

        fun requestZoom(target: Float, focusX: Float, focusY: Float) {
            val coerced = target.coerceIn(1f, 6f)
            if (abs(coerced - zoom) < 0.01f) return
            pendingZoomAnchor = ZoomAnchor(
                oldZoom = zoom,
                focusX = focusX,
                focusY = focusY,
                oldPan = horizontalState.value,
                pageIndex = listState.firstVisibleItemIndex,
                oldOffset = listState.firstVisibleItemScrollOffset,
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
                        var previousDistance = 0f
                        var previousCentroid = Offset.Zero
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                                val first = pressed[0].position
                                val second = pressed[1].position
                                val centroid = (first + second) / 2f
                                val distance = (first - second).getDistance()
                                if (previousDistance > 1f && distance > 1f) {
                                    val factor = distance / previousDistance
                                    if (factor.isFinite() && factor > 0f) {
                                        val oldZoom = currentZoom.value
                                        val newZoom = (oldZoom * factor).coerceIn(1f, 6f)
                                        if (abs(newZoom - oldZoom) > 0.001f) {
                                            pendingZoomAnchor = ZoomAnchor(
                                                oldZoom = oldZoom,
                                                focusX = centroid.x,
                                                focusY = centroid.y,
                                                oldPan = horizontalState.value,
                                                pageIndex = listState.firstVisibleItemIndex,
                                                oldOffset = listState.firstVisibleItemScrollOffset,
                                            )
                                            zoom = newZoom
                                        }
                                        if (oldZoom > 1.01f || newZoom > 1.01f) {
                                            val pan = centroid - previousCentroid
                                            listState.dispatchRawDelta(-pan.y)
                                        }
                                        event.changes.forEach { change ->
                                            if (change.positionChanged()) change.consume()
                                        }
                                    }
                                }
                                previousDistance = distance
                                previousCentroid = centroid
                            } else {
                                previousDistance = 0f
                                previousCentroid = Offset.Zero
                            }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(horizontalState),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .width(contentWidth)
                        .fillMaxHeight(),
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
}

@Composable
private fun PdfPage(
    index: Int,
    displayWidth: Dp,
    renderWidthPx: Int,
    aspectRatio: Float,
    viewModel: ReaderViewModel,
    copyName: String,
) {
    var bitmap by remember(index, renderWidthPx) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(index, renderWidthPx) {
        val rendered = viewModel.renderPage(index, renderWidthPx)
        bitmap = rendered?.asImageBitmap()
    }
    val height = displayWidth * aspectRatio.coerceIn(0.3f, 4f)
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
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
    }
}
