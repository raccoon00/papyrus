package io.github.raccoon00.papyrus.discovery

import io.github.raccoon00.papyrus.core.db.ReferenceRect
import io.github.raccoon00.papyrus.core.util.ReferenceUrl
import io.github.raccoon00.papyrus.core.util.collapseWhitespace
import io.github.raccoon00.papyrus.pdf.PdfLine
import java.util.Locale

internal fun findReferenceYear(text: String): Int? {
    val matches = Regex("""(?<!\d)(19|20)\d{2}(?!\d)""").findAll(text)
    var fallback: Int? = null
    for (match in matches) {
        val year = match.value.toIntOrNull() ?: continue
        if (fallback == null) fallback = year
        val end = match.range.last + 1
        val next = text.getOrNull(end)
        val afterNext = text.getOrNull(end + 1)
        // arXiv identifiers such as 2010.12527 contain a year-like prefix.
        if (next == '.' && afterNext?.isDigit() == true) continue
        val prefix = text.substring((match.range.first - 12).coerceAtLeast(0), match.range.first)
        if (prefix.contains("arxiv", ignoreCase = true) || prefix.endsWith("doi:")) continue
        return year
    }
    return fallback
}

internal data class ReferencePage(
    val index: Int,
    val width: Float,
    val height: Float,
    val lines: List<PdfLine>,
)

/**
 * Pure reference-section parser. Keeping this independent of MuPDF lets the
 * extraction heuristics be tested against synthetic layouts on the JVM.
 */
internal object ReferenceParser {
    private val bracketStart = Regex("""^\s*\[(\d+)]""")
    private val numberDotStart = Regex("""^\s*(\d{1,3})\.\s+""")
    private val pageNumber = Regex("""^[\d\s.ivxIVX]+$""")
    private val yearPattern = Regex("""\b(19|20)\d{2}\b""")
    private val headingBreak = Regex("""^[A-Z](?:\.\d+)*\s+[A-Z]""")
    private val singleLetterHeading = Regex("""^[A-Z]$""")
    private val appendixHeading = Regex(
        """^(?:Appendix|Appendices|Acknowledg(?:e)?ments?|Supplementary|Supporting Information|Author Contributions?|Funding|Table\s+[A-Z]?\d|Figure\s+[A-Z]?\d)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(pages: List<ReferencePage>): List<ExtractedReference> {
        if (pages.isEmpty()) return emptyList()
        val scanStart = (pages.size - 30).coerceAtLeast(0)
        var startIndex = -1
        var headingLineIndex = -1
        for (index in scanStart until pages.size) {
            val heading = pages[index].lines.indexOfFirst { isReferenceHeading(it.text) }
            if (heading >= 0) {
                startIndex = index
                headingLineIndex = heading
                break
            }
        }
        if (startIndex < 0) return emptyList()

        val numberedStyle = run {
            var found = false
            var seen = 0
            loop@ for (pagePosition in startIndex until pages.size) {
                var lines = pages[pagePosition].lines
                if (pagePosition == startIndex && headingLineIndex >= 0) {
                    lines = lines.drop(headingLineIndex + 1)
                }
                for (line in lines) {
                    val text = line.text.trim()
                    if (text.isEmpty() || text.matches(pageNumber)) continue
                    if (bracketStart.containsMatchIn(text)) {
                        found = true
                        break@loop
                    }
                    seen++
                    if (seen >= 60) break@loop
                }
            }
            found
        }

        val entries = ArrayList<ExtractedReference>()
        var currentText = StringBuilder()
        var currentPage = pages[startIndex].index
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
            val url = ReferenceUrl.extract(raw)
            val year = findReferenceYear(raw)
            val citationNumber = bracketStart.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: numberDotStart.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
            entries += ExtractedReference(
                orderIndex = order++,
                citationNumber = citationNumber,
                rawText = raw.take(1600),
                pageIndex = currentPage,
                rects = currentRects.distinct(),
                doi = identifiers,
                arxivId = arxiv,
                url = url,
                title = extractTitle(raw),
                year = year,
            )
            currentText = StringBuilder()
            currentRects = ArrayList()
        }

        for (pagePosition in startIndex until pages.size) {
            val page = pages[pagePosition]
            val pageWidth = page.width
            var lines = page.lines
            if (pagePosition == startIndex && headingLineIndex >= 0) {
                lines = lines.drop(headingLineIndex + 1)
            }
            if (pagePosition > startIndex && entries.isNotEmpty()) {
                val firstText = lines.firstOrNull { it.text.isNotBlank() }?.text?.trim().orEmpty()
                if (headingBreak.containsMatchIn(firstText)) break
            }
            lines = lines
                .filter { it.text.isNotBlank() }
                .filter { it.x0 >= 0f && it.x0 < pageWidth }
                .filterNot { it.y1 <= it.pageHeight * 0.055f }
                .filterNot { line ->
                    val text = line.text.trim()
                    text.matches(pageNumber) &&
                        (line.y0 < line.pageHeight * 0.12f || line.y1 > line.pageHeight * 0.9f)
                }
            if (lines.isEmpty()) continue

            val left = lines.filter { it.x0 < pageWidth * 0.5f }
            val right = lines.filter { it.x0 >= pageWidth * 0.5f }
            val twoColumns = left.size >= 3 && right.size >= 3
            val columns = if (twoColumns) {
                listOf(mergeVisualRows(left), mergeVisualRows(right))
            } else {
                listOf(mergeVisualRows(lines))
            }
            var finished = false
            for (column in columns) {
                val sorted = column
                val baseX = sorted.minOfOrNull { it.x0 } ?: 0f
                val hasHangingIndent = sorted.any { it.x0 > baseX + INDENT_TOLERANCE } &&
                    sorted.any { it.x0 <= baseX + INDENT_TOLERANCE }
                for (line in sorted) {
                    val text = line.text.collapseWhitespace()
                    if (text.isBlank()) continue
                    if (entries.isNotEmpty() &&
                        line.x0 <= baseX + INDENT_TOLERANCE &&
                        isReferencesEnd(text)
                    ) {
                        flush()
                        finished = true
                        break
                    }
                    if (isEntryStart(text, numberedStyle, line, baseX, hasHangingIndent)) {
                        flush()
                        currentPage = page.index
                        currentText = StringBuilder(text)
                        currentRects = arrayListOf(normalizedRect(line, pageWidth))
                    } else if (currentText.isNotEmpty()) {
                        if (currentText.endsWith("-") && text.firstOrNull()?.isLowerCase() == true) {
                            currentText.deleteCharAt(currentText.length - 1)
                            currentText.append(text)
                        } else {
                            currentText.append(' ').append(text)
                        }
                        if (page.index == currentPage) {
                            currentRects += normalizedRect(line, pageWidth)
                        }
                    }
                }
                if (finished) break
            }
            if (finished) break
        }
        flush()
        return entries.take(250)
    }

    private fun mergeVisualRows(lines: List<PdfLine>): List<PdfLine> {
        // Lines that share a baseline can be emitted as separate fragments with
        // tiny y jitter (different fonts/links). Merge them into one line in
        // left-to-right order so author names, years, and titles stay together.
        val sorted = lines.sortedWith(compareBy<PdfLine> { it.y0 }.thenBy { it.x0 })
        val result = ArrayList<PdfLine>()
        var index = 0
        while (index < sorted.size) {
            val row = ArrayList<PdfLine>()
            val baseY = sorted[index].y0
            while (index < sorted.size && sorted[index].y0 - baseY <= VISUAL_LINE_TOLERANCE) {
                row += sorted[index]
                index++
            }
            if (row.size == 1) {
                result += row[0]
            } else {
                val ordered = row.sortedBy { it.x0 }
                val first = ordered.first()
                val text = ordered.joinToString(" ") { it.text.trim() }
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                result += PdfLine(
                    text = text,
                    fontSize = ordered.maxOf { it.fontSize },
                    fontName = ordered.firstNotNullOfOrNull { it.fontName },
                    x0 = ordered.minOf { it.x0 },
                    y0 = ordered.minOf { it.y0 },
                    x1 = ordered.maxOf { it.x1 },
                    y1 = ordered.maxOf { it.y1 },
                    pageHeight = first.pageHeight,
                )
            }
        }
        return result
    }

    private fun extractTitle(raw: String): String? {
        val withoutMarker = raw.replace(Regex("""^\s*(?:\[\d+]|\d+\.)\s*"""), "")
        val yearValue = findReferenceYear(withoutMarker)
        val year = if (yearValue != null) {
            Regex("""(?<!\d)$yearValue(?!\d)""").find(withoutMarker)
        } else null
        val afterYear = if (year != null) {
            withoutMarker.substring(year.range.last + 1)
                .replace(Regex("""^\s*[.,:;)\]]*\s*"""), "")
        } else {
            withoutMarker
        }
        val candidate = afterYear.substringBefore(".").trim()
        if (candidate.length in 8..240) return candidate
        return withoutMarker.substringBefore(".").trim().takeIf { it.length in 8..240 }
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

    private fun isReferencesEnd(text: String): Boolean =
        singleLetterHeading.matches(text) ||
            headingBreak.containsMatchIn(text) ||
            appendixHeading.containsMatchIn(text)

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
        hasHangingIndent: Boolean,
    ): Boolean {
        if (bracketStart.containsMatchIn(text)) return true
        if (numberDotStart.containsMatchIn(text)) return true
        if (numberedStyle) return false
        if (hasHangingIndent) {
            if (line.x0 > baseX + INDENT_TOLERANCE) return false
            // In a hanging-indent list every left-margin line starts an entry.
            // This handles ACL-style entries such as
            // "Morten H. Christiansen and Nick Chater. 2015. ..." where full
            // given names and a period precede the year instead of
            // "Surname, Initial." or "Surname, Year".
            val first = text.firstOrNull() ?: return false
            return first.isLetter() && first.isUpperCase()
        }
        if (line.x0 > baseX + INDENT_TOLERANCE) return false
        return looksLikeAuthorYearStart(text) || startsWithOrganizationYear(text)
    }

    private fun looksLikeAuthorYearStart(text: String): Boolean {
        if (LEGACY_AUTHOR_START.containsMatchIn(text)) return true
        if (ACL_AUTHOR_START.containsMatchIn(text)) return true
        val year = yearPattern.find(text) ?: return false
        if (year.range.first > 240) return false
        val prefix = text.substring(0, year.range.first).trimEnd(' ', '.', ',', ':', ';')
        if (prefix.isEmpty()) return false
        return AUTHOR_PREFIX.matches(prefix)
    }

    private fun startsWithOrganizationYear(text: String): Boolean =
        ORGANIZATION_YEAR.containsMatchIn(text)

    private const val INDENT_TOLERANCE = 4f
    private const val VISUAL_LINE_TOLERANCE = 3f

    private val LEGACY_AUTHOR_START = Regex(
        """^\s*[A-Z][\p{L}'’\-]+(?:[\s-]+[A-Z]?[\p{L}'’\-]+){0,4},\s*([A-Z]\.|(?:19|20)\d{2})""",
    )
    private val ORGANIZATION_YEAR = Regex(
        """^\s*[A-Z][^\n]{2,100},\s*(?:19|20)\d{2}""",
    )
    private val ACL_AUTHOR_START = Regex(
        """^\s*[A-Z][\p{L}'’\-]+(?:\s+[A-Z][\p{L}'’\-]*|\s+[A-Z]\.)+(?:\s*,\s*|\s+(?:and|&)\s+[A-Z][\p{L}'’\-]+(?:\s+[A-Z][\p{L}'’\-]*)*)*\.\s*(?:\(?(?:19|20)\d{2})""",
    )
    private val AUTHOR_PREFIX = Regex(
        """^[A-Z][\p{L}'’\-]+(?:(?:\s+|-\s*)[A-Z][\p{L}'’\-]*|\s+[A-Z]\.|\s*,\s*(?:and\s+)?[A-Z][\p{L}'’\-]+|\s+(?:and|&)\s+[A-Z][\p{L}'’\-]+)*$""",
    )
}
