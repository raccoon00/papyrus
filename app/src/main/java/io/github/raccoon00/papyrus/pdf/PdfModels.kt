package io.github.raccoon00.papyrus.pdf

data class PdfLine(
    val text: String,
    val fontSize: Float,
    val fontName: String?,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
    val pageHeight: Float,
)

data class PdfAnalysis(
    val pageCount: Int,
    val pageWidth: Float,
    val pageHeight: Float,
    val pageWidths: List<Float>,
    val pageHeights: List<Float>,
    val metadataTitle: String?,
    val metadataAuthors: List<String>,
    val metadataKeywords: List<String>,
    val metadataSubject: String?,
    val metadataCreator: String?,
    val metadataProducer: String?,
    val firstPageText: String,
    val firstThreePagesText: String,
    val tailText: String,
    val lines: List<PdfLine>,
    val title: String?,
    val authors: List<String>,
    val keywords: List<String>,
    val abstractText: String?,
    val doi: String?,
    val arxivId: String?,
    val fingerprint: String,
    val ocrUsed: Boolean,
    val hasTextLayer: Boolean,
    val fileSize: Long,
    val lastModified: Long,
) {
    val pageAspectRatio: Float
        get() = if (pageWidth > 0f) pageHeight / pageWidth else 1.294f
}

data class PdfNormalizedRect(
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
)

data class PdfPageLink(
    val uri: String,
    val external: Boolean,
    val rect: PdfNormalizedRect,
)

/** A character quad in PDF page coordinates (top-left origin). */
data class PdfQuad(
    val ulx: Float,
    val uly: Float,
    val urx: Float,
    val ury: Float,
    val llx: Float,
    val lly: Float,
    val lrx: Float,
    val lry: Float,
)

data class PdfChar(
    val text: String,
    val rect: PdfNormalizedRect,
    val quad: PdfQuad,
    val lineIndex: Int,
    val charIndex: Int,
    val isWhitespace: Boolean,
)

data class PdfHighlight(
    val pageIndex: Int,
    val annotationIndex: Int,
    val contents: String?,
    val rects: List<PdfNormalizedRect>,
)

data class PdfFigureRegion(
    val pageIndex: Int,
    val rect: PdfNormalizedRect,
)

class PdfAnalysisException(message: String, cause: Throwable? = null) : Exception(message, cause)
