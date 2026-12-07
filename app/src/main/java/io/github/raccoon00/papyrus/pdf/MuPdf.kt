package io.github.raccoon00.papyrus.pdf

import android.graphics.Bitmap
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.Font
import com.artifex.mupdf.fitz.Link
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.Quad
import com.artifex.mupdf.fitz.Rect
import com.artifex.mupdf.fitz.StructuredText
import com.artifex.mupdf.fitz.StructuredTextWalker
import com.artifex.mupdf.fitz.android.AndroidDrawDevice

class MuPdfDocument private constructor(
    private val document: Document,
    val pageCount: Int,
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
            AndroidDrawDevice.drawPageFitWidth(page, targetWidthPx)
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
                throw PdfAnalysisException("PDF has no pages")
            }
            return MuPdfDocument(document, count)
        }
    }
}
