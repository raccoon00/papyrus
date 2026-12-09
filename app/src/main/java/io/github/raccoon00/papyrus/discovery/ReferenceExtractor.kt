package io.github.raccoon00.papyrus.discovery

import android.util.Log
import io.github.raccoon00.papyrus.core.db.ReferenceRect
import io.github.raccoon00.papyrus.core.util.collapseWhitespace
import io.github.raccoon00.papyrus.pdf.MuPdfDocument
import io.github.raccoon00.papyrus.pdf.PdfLine
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExtractedReference(
    val orderIndex: Int,
    val citationNumber: Int? = null,
    val rawText: String,
    val pageIndex: Int,
    val rects: List<ReferenceRect>,
    val doi: String? = null,
    val arxivId: String? = null,
    val url: String? = null,
    val title: String? = null,
    val year: Int? = null,
)

@Singleton
class ReferenceExtractor @Inject constructor() {
    suspend fun extract(file: File): List<ExtractedReference> = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext emptyList()
        val document = runCatching { MuPdfDocument.open(file.absolutePath) }.getOrNull()
            ?: return@withContext emptyList()
        try {
            val pageCount = document.pageCount
            if (pageCount == 0) return@withContext emptyList()
            val scanStart = (pageCount - 30).coerceAtLeast(0)
            var startPage = -1
            var headingLineIndex = -1
            for (pageIndex in scanStart until pageCount) {
                val lines = document.pageLines(pageIndex)
                val heading = lines.indexOfFirst { isReferenceHeading(it.text) }
                if (heading >= 0) {
                    startPage = pageIndex
                    headingLineIndex = heading
                    break
                }
            }
            if (startPage < 0) {
                Log.d(TAG, "No reference heading in ${file.name}")
                return@withContext emptyList()
            }
            val numberedStyle = (startPage until pageCount).any { pageIndex ->
                document.pageLines(pageIndex).any { line ->
                    Regex("""^\s*\[\d+]""").containsMatchIn(line.text)
                }
            }

            val entries = ArrayList<ExtractedReference>()
            var currentText = StringBuilder()
            var currentPage = startPage
            var currentRects = ArrayList<ReferenceRect>()
            var order = 0

            fun flush() {
                val raw = currentText.toString().collapseWhitespace()
                if (raw.length < 10 || currentRects.isEmpty()) {
                    currentText = StringBuilder()
                    currentRects = ArrayList()
                    return
                }
                val identifiers = MetadataParsers.extractDoi(raw)
                val arxiv = MetadataParsers.extractArxivIdFromReference(raw)
                val url = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
                    .find(raw)?.value?.trimEnd('.', ',', ')', ']', '}')
                val year = Regex("""\b(19|20)\d{2}\b""").find(raw)?.value?.toIntOrNull()
                val title = raw
                    .replace(Regex("""^\s*(\[\d+\]|\d+\.)\s*"""), "")
                    .substringBefore(".")
                    .trim()
                    .takeIf { it.length in 8..240 }
                val citationNumber = Regex("""^\s*\[(\d+)]""")
                    .find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: Regex("""^\s*(\d+)\.\s""")
                        .find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                entries += ExtractedReference(
                    orderIndex = order++,
                    citationNumber = citationNumber,
                    rawText = raw.take(1600),
                    pageIndex = currentPage,
                    rects = currentRects.distinct(),
                    doi = identifiers,
                    arxivId = arxiv,
                    url = url,
                    title = title,
                    year = year,
                )
                currentText = StringBuilder()
                currentRects = ArrayList()
            }

            for (pageIndex in startPage until pageCount) {
                val pageWidth = document.pageSize(pageIndex).first
                var lines = document.pageLines(pageIndex)
                if (pageIndex == startPage && headingLineIndex >= 0) {
                    lines = lines.drop(headingLineIndex + 1)
                }
                if (pageIndex > startPage && entries.isNotEmpty()) {
                    val firstText = lines.firstOrNull { it.text.isNotBlank() }?.text?.trim().orEmpty()
                    if (Regex("""^[A-Z]\s+[A-Z][a-z]""").containsMatchIn(firstText)) {
                        break
                    }
                }
                lines = lines
                    .filter { it.text.isNotBlank() }
                    .filterNot { it.text.trim().matches(Regex("""^[\d\s.ivxIVX]+$""")) }
                if (lines.isEmpty()) continue

                val left = lines.filter { it.x0 < pageWidth * 0.5f }.sortedBy { it.y0 }
                val right = lines.filter { it.x0 >= pageWidth * 0.5f }.sortedBy { it.y0 }
                val columns = if (left.size >= 3 && right.size >= 3) {
                    listOf(left, right)
                } else {
                    listOf(lines.sortedWith(compareBy<PdfLine> { it.y0 }.thenBy { it.x0 }))
                }
                for (column in columns) {
                    val sorted = column.sortedBy { it.y0 }
                    val baseX = sorted.minOfOrNull { it.x0 } ?: 0f
                    for (line in sorted) {
                        val text = line.text.collapseWhitespace()
                        if (text.isBlank()) continue
                        if (isEntryStart(text, numberedStyle, line, baseX)) {
                            flush()
                            currentPage = pageIndex
                            currentText = StringBuilder(text)
                            currentRects = arrayListOf(normalizedRect(line, pageWidth))
                        } else if (currentText.isNotEmpty()) {
                            if (currentText.endsWith("-") && text.firstOrNull()?.isLowerCase() == true) {
                                currentText.deleteCharAt(currentText.length - 1)
                                currentText.append(text)
                            } else {
                                currentText.append(' ').append(text)
                            }
                            currentRects += normalizedRect(line, pageWidth)
                        }
                    }
                    // References normally stay within a column; do not merge columns.
                    flush()
                }
            }
            flush()
            val result = entries.take(250)
            Log.d(TAG, "file=${file.name} startPage=$startPage entries=${result.size}")
            result
        } finally {
            document.close()
        }
    }

    private fun normalizedRect(line: PdfLine, pageWidth: Float): ReferenceRect {
        val width = pageWidth.coerceAtLeast(1f)
        val height = line.pageHeight.coerceAtLeast(1f)
        return ReferenceRect(
            x0 = (line.x0 / width).coerceIn(0f, 1f),
            y0 = (line.y0 / height).coerceIn(0f, 1f),
            x1 = (line.x1 / width).coerceIn(0f, 1f),
            y1 = (line.y1 / height).coerceIn(0f, 1f),
        )
    }

    private fun isReferenceHeading(text: String): Boolean {
        val normalized = text.replace(Regex("""\s+"""), "").uppercase(Locale.ROOT)
        return normalized == "REFERENCES" ||
            normalized == "BIBLIOGRAPHY" ||
            normalized == "ЛИТЕРАТУРА" ||
            normalized.startsWith("СПИСОКЛИТЕРАТУРЫ")
    }

    private fun isEntryStart(
        text: String,
        numberedStyle: Boolean,
        line: PdfLine,
        baseX: Float,
    ): Boolean {
        if (Regex("""^\s*\[\d+]""").containsMatchIn(text)) return true
        if (Regex("""^\s*\d{1,3}\.\s+""").containsMatchIn(text)) return true
        if (numberedStyle) return false
        // Author-year reference lists use a hanging indent. Only a line at
        // the column's left margin can begin a new entry; continuation lines
        // often also start with an author name and previously split entries.
        if (line.x0 > baseX + 4f) return false
        val authorStart = Regex(
            """^\s*[A-Z][\p{L}'’\-]+(?:[\s-]+[A-Z]?[\p{L}'’\-]+){0,4},\s*([A-Z]\.|(?:19|20)\d{2})""",
        ).containsMatchIn(text)
        val organizationWithYear = Regex(
            """^\s*[A-Z][^\n]{2,100},\s*(?:19|20)\d{2}""",
        ).containsMatchIn(text)
        return authorStart || organizationWithYear
    }

    companion object {
        private const val TAG = "PapyrusReferences"
    }
}
