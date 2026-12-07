package io.github.raccoon00.papyrus.discovery

import com.artifex.mupdf.fitz.Document
import io.github.raccoon00.papyrus.core.util.collapseWhitespace
import io.github.raccoon00.papyrus.core.util.normalizedTitleKey
import io.github.raccoon00.papyrus.core.util.sha256Hex
import io.github.raccoon00.papyrus.core.util.splitAuthorText
import io.github.raccoon00.papyrus.core.util.splitKeywordText
import io.github.raccoon00.papyrus.pdf.MuPdfDocument
import io.github.raccoon00.papyrus.pdf.OcrEngine
import io.github.raccoon00.papyrus.pdf.PdfAnalysis
import io.github.raccoon00.papyrus.pdf.PdfAnalysisException
import io.github.raccoon00.papyrus.pdf.PdfLine
import java.io.File
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class PdfAnalyzer @Inject constructor(
    private val ocrEngine: OcrEngine,
) {
    suspend fun analyze(file: File): PdfAnalysis = withContext(Dispatchers.IO) {
        if (!file.isFile) throw PdfAnalysisException("File does not exist")
        val handle = MuPdfDocument.open(file.absolutePath)
        try {
            val pageCount = handle.pageCount
            val metadataTitle = handle.metadata(Document.META_INFO_TITLE)?.collapseWhitespace()
            val metadataAuthors = splitAuthorText(handle.metadata(Document.META_INFO_AUTHOR))
            val metadataKeywords = splitKeywordText(handle.metadata(Document.META_INFO_KEYWORDS))
            val metadataSubject = handle.metadata(Document.META_INFO_SUBJECT)
            val metadataCreator = handle.metadata(Document.META_INFO_CREATOR)
            val metadataProducer = handle.metadata(Document.META_INFO_PRODUCER)

            var firstPageText = handle.pageText(0)
            var firstPageLines = handle.pageLines(0)
            var ocrUsed = false
            val hasTextLayer = firstPageText.length >= 80
            if (firstPageText.length < 80 || firstPageLines.isEmpty()) {
                val bitmap = runCatching { handle.renderPage(0, 1500) }.getOrNull()
                if (bitmap != null) {
                    val ocrText = ocrEngine.recognize(bitmap)
                    bitmap.recycle()
                    if (ocrText.length > firstPageText.length) {
                        firstPageText = ocrText
                        ocrUsed = true
                        firstPageLines = ocrText.lineSequence()
                            .map { it.collapseWhitespace() }
                            .filter { it.isNotEmpty() }
                            .mapIndexed { index, line ->
                                PdfLine(
                                    text = line,
                                    fontSize = 100f - index.coerceAtMost(40),
                                    fontName = "ocr",
                                    x0 = 0f,
                                    y0 = index * 10f,
                                    x1 = 0f,
                                    y1 = index * 10f + 8f,
                                    pageHeight = 1000f,
                                )
                            }
                            .toList()
                    }
                }
            }

            val metadataBlob = listOf(
                metadataTitle,
                metadataSubject,
                metadataKeywords.joinToString(" "),
            )
            val firstPagesText = buildString {
                append(firstPageText)
                for (index in 1 until minOf(3, pageCount)) {
                    append('\n')
                    append(handle.pageText(index))
                }
            }
            val tailStart = (pageCount - 5).coerceAtLeast(1)
            val tailText = buildString {
                for (index in tailStart until pageCount) {
                    if (length < 40000) {
                        append('\n')
                        append(handle.pageText(index))
                    }
                }
            }
            val arxivId = MetadataParsers.extractArxivId(
                text = firstPagesText,
                fileName = file.name,
                metadata = metadataBlob,
            )
            val doi = MetadataParsers.extractDoi(firstPagesText, metadataBlob)
            val parsed = TitleExtractor.extract(
                metadataTitle = metadataTitle,
                metadataAuthors = metadataAuthors,
                lines = firstPageLines,
                firstPageText = firstPageText,
                fileName = file.name,
            )
            val keywords = MetadataParsers.extractKeywords(firstPageText, metadataKeywords)
            val abstract = MetadataParsers.extractAbstract(firstPageText)

            val sizeLimit = 120
            val sizeCount = minOf(pageCount, sizeLimit)
            val sizes = if (pageCount <= sizeLimit) {
                handle.pageSizes(sizeCount)
            } else {
                emptyList()
            }
            val firstSize = sizes.firstOrNull() ?: handle.pageSize(0)
            val normalized = firstPagesText
                .lowercase(Locale.ROOT)
                .replace(Regex("\\s+"), " ")
                .trim()
            val fingerprint = if (normalized.length >= 100) {
                sha256Hex("$pageCount|$normalized")
            } else {
                sha256Hex("${file.length()}:${file.lastModified()}:${file.name}")
            }

            PdfAnalysis(
                pageCount = pageCount,
                pageWidth = firstSize.first,
                pageHeight = firstSize.second,
                pageWidths = sizes.map { it.first },
                pageHeights = sizes.map { it.second },
                metadataTitle = metadataTitle,
                metadataAuthors = metadataAuthors,
                metadataKeywords = metadataKeywords,
                metadataSubject = metadataSubject,
                metadataCreator = metadataCreator,
                metadataProducer = metadataProducer,
                firstPageText = firstPageText,
                firstThreePagesText = firstPagesText,
                tailText = tailText,
                lines = firstPageLines,
                title = parsed.title,
                authors = parsed.authors,
                keywords = keywords,
                abstractText = abstract,
                doi = doi,
                arxivId = arxivId,
                fingerprint = fingerprint,
                ocrUsed = ocrUsed,
                hasTextLayer = hasTextLayer,
                fileSize = file.length(),
                lastModified = file.lastModified(),
            )
        } finally {
            handle.close()
        }
    }

    fun titleKey(title: String): String = title.normalizedTitleKey()
}
