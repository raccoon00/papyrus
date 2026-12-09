package io.github.raccoon00.papyrus.pdf

import android.graphics.Bitmap
import android.util.Log
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Font
import com.artifex.mupdf.fitz.Link
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.RectI
import com.artifex.mupdf.fitz.StructuredText
import com.artifex.mupdf.fitz.StructuredTextWalker
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import kotlin.math.roundToInt

class MuPdfDocument private constructor(
    private val document: Document,
    val pageCount: Int,
    val path: String,
) : AutoCloseable {
    private val lock = Any()
    private var closed = false

    fun metadata(key: String): String? {
        val value = document.getMetaData(key)
        return value?.takeIf { it.isNotBlank() }
    }

    fun pageSize(index: Int): Pair<Float, Float> = synchronized(lock) {
        checkOpen()
        val page = document.loadPage(index)
        try {
            val bounds = page.getBounds()
            (bounds.x1 - bounds.x0) to (bounds.y1 - bounds.y0)
        } finally {
            page.destroy()
        }
    }

    fun pageSizes(count: Int = pageCount): List<Pair<Float, Float>> = synchronized(lock) {
        checkOpen()
        (0 until count).map { index ->
            val page = document.loadPage(index)
            try {
                val bounds = page.getBounds()
                (bounds.x1 - bounds.x0) to (bounds.y1 - bounds.y0)
            } finally {
                page.destroy()
            }
        }
    }

    fun renderPage(index: Int, targetWidthPx: Int): Bitmap = synchronized(lock) {
        checkOpen()
        require(targetWidthPx > 0)
        val page = document.loadPage(index)
        try {
            val matrix = AndroidDrawDevice.fitPageWidth(page, targetWidthPx)
            val bounds = RectI(page.getBounds().transform(matrix))
            val bitmap = Bitmap.createBitmap(
                bounds.x1 - bounds.x0,
                bounds.y1 - bounds.y0,
                Bitmap.Config.ARGB_8888,
            )
            val device = AndroidDrawDevice(bitmap, bounds.x0, bounds.y0)
            try {
                page.runPageContents(device, matrix, null)
                page.runPageAnnots(device, matrix, null)
            } finally {
                device.close()
                device.destroy()
            }
            bitmap
        } finally {
            page.destroy()
        }
    }

    fun pageLinks(index: Int): List<PdfPageLink> = synchronized(lock) {
        checkOpen()
        val page = document.loadPage(index)
        try {
            val bounds = page.getBounds()
            val width = (bounds.x1 - bounds.x0).coerceAtLeast(1f)
            val height = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
            page.getLinks().mapNotNull { link ->
                mapLink(link, bounds, width, height)
            }
        } finally {
            page.destroy()
        }
    }

    private fun mapLink(link: Link, bounds: com.artifex.mupdf.fitz.Rect, width: Float, height: Float): PdfPageLink? {
        val uri = runCatching { link.uri }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val b = runCatching { link.bounds }.getOrNull() ?: return null
        val rect = PdfNormalizedRect(
            x0 = ((b.x0 - bounds.x0) / width).coerceIn(0f, 1f),
            y0 = ((b.y0 - bounds.y0) / height).coerceIn(0f, 1f),
            x1 = ((b.x1 - bounds.x0) / width).coerceIn(0f, 1f),
            y1 = ((b.y1 - bounds.y0) / height).coerceIn(0f, 1f),
        )
        if (rect.x1 <= rect.x0 || rect.y1 <= rect.y0) return null
        return PdfPageLink(
            uri = uri,
            external = runCatching { link.isExternal }.getOrDefault(false),
            rect = rect,
        )
    }

    fun searchPage(index: Int, needle: String): List<PdfNormalizedRect> = synchronized(lock) {
        checkOpen()
        val page = document.loadPage(index)
        try {
            val bounds = page.getBounds()
            val width = (bounds.x1 - bounds.x0).coerceAtLeast(1f)
            val height = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
            page.search(needle).flatMap { quadRow ->
                quadRow.mapNotNull { quad ->
                    val rect = quad.toRect()
                    if (!rect.isValid() || rect.isInfinite()) return@mapNotNull null
                    val normalized = PdfNormalizedRect(
                        x0 = ((rect.x0 - bounds.x0) / width).coerceIn(0f, 1f),
                        y0 = ((rect.y0 - bounds.y0) / height).coerceIn(0f, 1f),
                        x1 = ((rect.x1 - bounds.x0) / width).coerceIn(0f, 1f),
                        y1 = ((rect.y1 - bounds.y0) / height).coerceIn(0f, 1f),
                    )
                    normalized.takeIf { it.x1 > it.x0 && it.y1 > it.y0 }
                }
            }
        } finally {
            page.destroy()
        }
    }

    fun pageText(index: Int): String = synchronized(lock) {
        checkOpen()
        val page = document.loadPage(index)
        try {
            val structured = page.toStructuredText("preserve-whitespace")
            try {
                structured.asText() ?: ""
            } finally {
                structured.destroy()
            }
        } finally {
            page.destroy()
        }
    }

    fun pageLines(index: Int): List<PdfLine> = synchronized(lock) {
        checkOpen()
        val page = document.loadPage(index)
        try {
            val bounds = page.getBounds()
            val pageHeight = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
            val structured = page.toStructuredText("preserve-whitespace")
            try {
                val walker = LineWalker(pageHeight)
                structured.walk(walker)
                walker.lines
            } finally {
                structured.destroy()
            }
        } finally {
            page.destroy()
        }
    }

    fun pageChars(index: Int): List<PdfChar> = synchronized(lock) {
        checkOpen()
        val page = document.loadPage(index)
        try {
            val bounds = page.getBounds()
            val structured = page.toStructuredText("preserve-whitespace")
            try {
                val walker = CharWalker(bounds)
                structured.walk(walker)
                walker.chars
            } finally {
                structured.destroy()
            }
        } finally {
            page.destroy()
        }
    }

    /**
     * Adds a yellow highlight annotation and saves the PDF incrementally.
     * Rects are normalized page coordinates with a top-left origin.
     */
    fun addHighlight(
        index: Int,
        rects: List<PdfNormalizedRect>,
        text: String?,
    ): Boolean = synchronized(lock) {
        checkOpen()
        if (rects.isEmpty()) return false
        val pdf = document as? PDFDocument ?: return false
        val page = pdf.loadPage(index)
        try {
            val pdfPage = page as? PDFPage ?: return false
            val bounds = page.getBounds()
            val width = (bounds.x1 - bounds.x0).coerceAtLeast(1f)
            val height = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
            val annotation = pdfPage.createAnnotation(PDFAnnotation.TYPE_HIGHLIGHT)
            try {
                rects.forEach { rect ->
                    val x0 = bounds.x0 + rect.x0 * width
                    val x1 = bounds.x0 + rect.x1 * width
                    val y0 = bounds.y0 + rect.y0 * height
                    val y1 = bounds.y0 + rect.y1 * height
                    if (x1 <= x0 || y1 <= y0) return@forEach
                    val quad = Quad(Rect(x0, y0, x1, y1))
                    if (quad.isValid() && !quad.isInfinite()) {
                        annotation.addQuadPoint(quad)
                    }
                }
                if (annotation.getQuadPointCount() == 0) return false
                annotation.setColor(floatArrayOf(1f, 1f, 0f))
                annotation.setOpacity(0.45f)
                annotation.setAuthor("Papyrus")
                text?.takeIf { it.isNotBlank() }?.let { annotation.setContents(it) }
                annotation.update()
                pdfPage.update()
                pdf.save(path, "incremental")
                !pdf.hasUnsavedChanges()
            } finally {
                annotation.destroy()
            }
        } finally {
            page.destroy()
        }
    }

    fun firstFigureRegion(pageLimit: Int = 8): PdfFigureRegion? = synchronized(lock) {
        checkOpen()
        val limit = pageLimit.coerceIn(1, pageCount)
        for (index in 0 until limit) {
            val page = document.loadPage(index)
            try {
                val bounds = page.getBounds()
                val width = (bounds.x1 - bounds.x0).coerceAtLeast(1f)
                val height = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
                val bitmap = renderPage(index, 720) ?: continue
                try {
                    val region = detectFigureRegion(bitmap, pageLines(index), bounds)
                    Log.d("PapyrusThumbs", "page=$index region=$region")
                    if (region != null) {
                        return PdfFigureRegion(index, region)
                    }
                } finally {
                    bitmap.recycle()
                }
            } finally {
                page.destroy()
            }
        }
        null
    }

    private fun detectFigureRegion(
        bitmap: Bitmap,
        lines: List<PdfLine>,
        bounds: Rect,
    ): PdfNormalizedRect? {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 80 || height < 80) return null
        val pageWidth = (bounds.x1 - bounds.x0).coerceAtLeast(1f)
        val pageHeight = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val textMask = BooleanArray(width * height)
        lines.forEach { line ->
            val x0 = (((line.x0 - bounds.x0) / pageWidth) * width).toInt()
                .coerceIn(0, width - 1) - 2
            val x1 = (((line.x1 - bounds.x0) / pageWidth) * width).toInt()
                .coerceIn(0, width - 1) + 2
            val y0 = (((line.y0 - bounds.y0) / pageHeight) * height).toInt()
                .coerceIn(0, height - 1) - 2
            val y1 = (((line.y1 - bounds.y0) / pageHeight) * height).toInt()
                .coerceIn(0, height - 1) + 2
            for (y in y0.coerceAtLeast(0)..y1.coerceAtMost(height - 1)) {
                val row = y * width
                for (x in x0.coerceAtLeast(0)..x1.coerceAtMost(width - 1)) {
                    textMask[row + x] = true
                }
            }
        }

        val cell = (width / 48).coerceAtLeast(8)
        val cols = (width + cell - 1) / cell
        val rows = (height + cell - 1) / cell
        val ink = IntArray(cols * rows)
        for (y in 0 until height) {
            val row = y * width
            val gridRow = (y / cell) * cols
            for (x in 0 until width) {
                if (textMask[row + x]) continue
                val color = pixels[row + x]
                val r = (color shr 16) and 0xFF
                val g = (color shr 8) and 0xFF
                val b = color and 0xFF
                if (r < 242 || g < 242 || b < 242) {
                    ink[gridRow + x / cell]++
                }
            }
        }
        val active = BooleanArray(cols * rows) { index ->
            ink[index] >= 2
        }
        val visited = BooleanArray(cols * rows)
        val candidates = ArrayList<Rect>()
        val queue = ArrayDeque<Int>()
        for (start in active.indices) {
            if (!active[start] || visited[start]) continue
            queue.addLast(start)
            visited[start] = true
            var minCol = start % cols
            var maxCol = minCol
            var minRow = start / cols
            var maxRow = minRow
            var count = 0
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val c = current % cols
                val r = current / cols
                count++
                minCol = minOf(minCol, c)
                maxCol = maxOf(maxCol, c)
                minRow = minOf(minRow, r)
                maxRow = maxOf(maxRow, r)
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr
                        val nc = c + dc
                        if (nr !in 0 until rows || nc !in 0 until cols) continue
                        val next = nr * cols + nc
                        if (active[next] && !visited[next]) {
                            visited[next] = true
                            queue.addLast(next)
                        }
                    }
                }
            }
            if (count < 2) continue
            val rect = Rect(
                minCol * cell.toFloat(),
                minRow * cell.toFloat(),
                ((maxCol + 1) * cell).toFloat(),
                ((maxRow + 1) * cell).toFloat(),
            )
            val w = (rect.x1 - rect.x0) / width
            val h = (rect.y1 - rect.y0) / height
            val y0 = rect.y0 / height
            val y1 = rect.y1 / height
            val aspect = w / h.coerceAtLeast(0.001f)
            if (w >= 0.12f && h >= 0.10f && w * h >= 0.05f &&
                y0 >= 0.07f && y1 <= 0.97f && aspect in 0.15f..6f
            ) {
                candidates += rect
            }
        }
        if (candidates.isEmpty()) return null
        val chosen = candidates.sortedWith(
            compareBy<Rect> { it.y0 }.thenBy { it.x0 },
        ).first()
        val marginX = width * 0.012f
        val marginY = height * 0.012f
        return PdfNormalizedRect(
            x0 = ((chosen.x0 - marginX) / width).coerceIn(0f, 1f),
            y0 = ((chosen.y0 - marginY) / height).coerceIn(0f, 1f),
            x1 = ((chosen.x1 + marginX) / width).coerceIn(0f, 1f),
            y1 = ((chosen.y1 + marginY) / height).coerceIn(0f, 1f),
        )
    }

    fun renderRegion(
        pageIndex: Int,
        region: PdfNormalizedRect,
        targetWidthPx: Int,
    ): Bitmap? = synchronized(lock) {
        val fraction = (region.x1 - region.x0).coerceAtLeast(0.05f)
        val pageWidth = (targetWidthPx / fraction).roundToInt().coerceIn(600, 2400)
        val full = renderPage(pageIndex, pageWidth) ?: return null
        val x = (region.x0 * full.width).roundToInt().coerceIn(0, full.width - 1)
        val y = (region.y0 * full.height).roundToInt().coerceIn(0, full.height - 1)
        val w = ((region.x1 - region.x0) * full.width).roundToInt()
            .coerceIn(1, full.width - x)
        val h = ((region.y1 - region.y0) * full.height).roundToInt()
            .coerceIn(1, full.height - y)
        if (x == 0 && y == 0 && w == full.width && h == full.height) {
            return full
        }
        val cropped = Bitmap.createBitmap(full, x, y, w, h)
        full.recycle()
        cropped
    }

    fun pageHighlights(index: Int): List<PdfHighlight> = synchronized(lock) {
        checkOpen()
        val pdf = document as? PDFDocument ?: return emptyList()
        val page = pdf.loadPage(index) as? PDFPage ?: return emptyList()
        try {
            val bounds = page.getBounds()
            val width = (bounds.x1 - bounds.x0).coerceAtLeast(1f)
            val height = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
            val annotations = page.getAnnotations()
            val highlights = annotations.filter {
                runCatching { it.getType() == PDFAnnotation.TYPE_HIGHLIGHT }.getOrDefault(false)
            }
            val result = highlights.mapIndexedNotNull { highlightIndex, annotation ->
                val quads = runCatching { annotation.getQuadPoints() }.getOrDefault(emptyArray())
                val rects = quads.mapNotNull { quad ->
                    normalize(quad.toRect(), bounds, width, height)
                }.ifEmpty {
                    listOfNotNull(
                        normalize(
                            runCatching { annotation.getRect() }.getOrNull(),
                            bounds,
                            width,
                            height,
                        ),
                    )
                }
                if (rects.isEmpty()) {
                    null
                } else {
                    PdfHighlight(
                        pageIndex = index,
                        annotationIndex = highlightIndex,
                        contents = runCatching { annotation.getContents() }.getOrNull()
                            ?.takeIf { it.isNotBlank() },
                        rects = rects,
                    )
                }
            }
            annotations.forEach { it.destroy() }
            result
        } finally {
            page.destroy()
        }
    }

    fun removeHighlight(index: Int, annotationIndex: Int): Boolean = synchronized(lock) {
        checkOpen()
        val pdf = document as? PDFDocument ?: return false
        val page = pdf.loadPage(index) as? PDFPage ?: return false
        try {
            val annotations = page.getAnnotations()
            val highlights = annotations.filter {
                runCatching { it.getType() == PDFAnnotation.TYPE_HIGHLIGHT }.getOrDefault(false)
            }
            val target = highlights.getOrNull(annotationIndex) ?: return false
            page.deleteAnnotation(target)
            page.update()
            pdf.save(path, "incremental")
            highlights.forEach { if (it !== target) it.destroy() }
            !pdf.hasUnsavedChanges()
        } finally {
            page.destroy()
        }
    }

    private fun normalize(
        rect: Rect?,
        bounds: Rect,
        width: Float,
        height: Float,
    ): PdfNormalizedRect? {
        if (rect == null || !rect.isValid() || rect.isInfinite()) return null
        val normalized = PdfNormalizedRect(
            x0 = ((rect.x0 - bounds.x0) / width).coerceIn(0f, 1f),
            y0 = ((rect.y0 - bounds.y0) / height).coerceIn(0f, 1f),
            x1 = ((rect.x1 - bounds.x0) / width).coerceIn(0f, 1f),
            y1 = ((rect.y1 - bounds.y0) / height).coerceIn(0f, 1f),
        )
        return normalized.takeIf { it.x1 > it.x0 && it.y1 > it.y0 }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            document.destroy()
        }
    }

    private fun checkOpen() {
        check(!closed) { "MuPDF document is closed" }
    }

    private class LineWalker(private val pageHeight: Float) : StructuredTextWalker {
        private val result = ArrayList<PdfLine>()
        private val text = StringBuilder()
        private var lineBounds: Rect? = null
        private var maxSize = 0f
        private var fontName: String? = null
        private var lastCharWasSpace = false

        val lines: List<PdfLine> get() = result

        override fun onImageBlock(bbox: Rect, transform: Matrix, image: com.artifex.mupdf.fitz.Image) = Unit

        override fun beginTextBlock(bbox: Rect, flags: Int) = Unit

        override fun endTextBlock() = Unit

        override fun beginLine(bbox: Rect, wmode: Int, dir: com.artifex.mupdf.fitz.Point) {
            text.clear()
            lineBounds = bbox
            maxSize = 0f
            fontName = null
            lastCharWasSpace = false
        }

        override fun endLine() {
            val lineText = text.toString().trim()
            val bounds = lineBounds
            if (lineText.isNotEmpty() && bounds != null) {
                result += PdfLine(
                    text = lineText,
                    fontSize = maxSize,
                    fontName = fontName,
                    x0 = bounds.x0,
                    y0 = bounds.y0,
                    x1 = bounds.x1,
                    y1 = bounds.y1,
                    pageHeight = pageHeight,
                )
            }
            lineBounds = null
        }

        override fun onChar(c: Int, origin: com.artifex.mupdf.fitz.Point, font: Font, size: Float, q: Quad, argb: Int, flags: Int, bidi: Int) {
            if (c < 0 || !Character.isValidCodePoint(c)) return
            val value = String(Character.toChars(c))
            if (value.isBlank()) {
                if (!lastCharWasSpace) {
                    text.append(' ')
                    lastCharWasSpace = true
                }
            } else {
                text.append(value)
                lastCharWasSpace = false
            }
            if (size > maxSize) maxSize = size
            if (fontName == null) fontName = runCatching { font.name }.getOrNull()
        }

        override fun beginStruct(standard: String, raw: String, index: Int) = Unit

        override fun endStruct() = Unit

        override fun onVector(bbox: Rect, info: StructuredTextWalker.VectorInfo, argb: Int) = Unit
    }

    private class CharWalker(
        private val bounds: Rect,
    ) : StructuredTextWalker {
        private val width = (bounds.x1 - bounds.x0).coerceAtLeast(1f)
        private val height = (bounds.y1 - bounds.y0).coerceAtLeast(1f)
        private var lineIndex = 0
        val chars = ArrayList<PdfChar>()

        override fun onImageBlock(bbox: Rect, transform: Matrix, image: com.artifex.mupdf.fitz.Image) = Unit

        override fun beginTextBlock(bbox: Rect, flags: Int) = Unit

        override fun endTextBlock() = Unit

        override fun beginLine(bbox: Rect, wmode: Int, dir: com.artifex.mupdf.fitz.Point) {
            lineIndex++
        }

        override fun endLine() = Unit

        override fun onChar(
            c: Int,
            origin: com.artifex.mupdf.fitz.Point,
            font: Font,
            size: Float,
            q: Quad,
            argb: Int,
            flags: Int,
            bidi: Int,
        ) {
            if (c < 0 || !Character.isValidCodePoint(c)) return
            val text = String(Character.toChars(c))
            val rect = q.toRect().takeIf { it.isValid() && !it.isInfinite() }
                ?: run {
                    val fallbackSize = size.coerceAtLeast(1f)
                    Rect(
                        origin.x,
                        origin.y - fallbackSize,
                        origin.x + fallbackSize * 0.35f,
                        origin.y,
                    )
                }
            if (rect.x1 <= rect.x0) return
            val normalized = PdfNormalizedRect(
                x0 = ((rect.x0 - bounds.x0) / width).coerceIn(0f, 1f),
                y0 = ((rect.y0 - bounds.y0) / height).coerceIn(0f, 1f),
                x1 = ((rect.x1 - bounds.x0) / width).coerceIn(0f, 1f),
                y1 = ((rect.y1 - bounds.y0) / height).coerceIn(0f, 1f),
            )
            if (normalized.x1 <= normalized.x0 || normalized.y1 <= normalized.y0) return
            chars += PdfChar(
                text = text,
                rect = normalized,
                quad = PdfQuad(
                    ulx = q.ul_x,
                    uly = q.ul_y,
                    urx = q.ur_x,
                    ury = q.ur_y,
                    llx = q.ll_x,
                    lly = q.ll_y,
                    lrx = q.lr_x,
                    lry = q.lr_y,
                ),
                lineIndex = lineIndex,
                charIndex = chars.size,
                isWhitespace = text.isBlank(),
            )
        }

        override fun beginStruct(standard: String, raw: String, index: Int) = Unit

        override fun endStruct() = Unit

        override fun onVector(bbox: Rect, info: StructuredTextWalker.VectorInfo, argb: Int) = Unit
    }

    companion object {
        fun open(path: String): MuPdfDocument {
            val document = try {
                Document.openDocument(path)
            } catch (t: Throwable) {
                throw PdfAnalysisException("Could not open PDF", t)
            }
            if (document.needsPassword()) {
                document.destroy()
                throw PdfAnalysisException("PDF is password protected")
            }
            val count = document.countPages()
            if (count <= 0) {
                document.destroy()
                throw PdfAnalysisException("No pages in this PDF")
            }
            return MuPdfDocument(document, count, path)
        }
    }
}
