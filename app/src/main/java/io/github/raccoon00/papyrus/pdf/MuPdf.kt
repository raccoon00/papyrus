package io.github.raccoon00.papyrus.pdf

import android.graphics.Bitmap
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
