package io.github.raccoon00.papyrus.discovery

import io.github.raccoon00.papyrus.core.util.collapseWhitespace
import io.github.raccoon00.papyrus.core.util.looksLikeBadTitle
import io.github.raccoon00.papyrus.core.util.splitAuthorText
import io.github.raccoon00.papyrus.pdf.PdfLine
import java.util.Locale

data class ParsedTitleAuthor(
    val title: String?,
    val authors: List<String>,
    val titleFromMetadata: Boolean,
)

object TitleExtractor {
    private val nonAuthorLineWords = setOf(
        "where", "supported", "support", "common", "alphabet", "problem", "abstract",
        "introduction", "distributed", "algorithm", "method", "results", "paper",
        "this", "these", "those", "the", "are", "were", "with", "from", "using",
        "between", "each", "sample", "data", "points", "appearing",
    )

    private val affiliationWords = listOf(
        "university", "department", "institute", "institut", "school", "college",
        "laboratory", "lab", "research", "faculty", "centre", "center", "academy",
        "corporation", "inc.", "ltd", "gmbh", "google", "microsoft", "meta",
        "rabbank", "asml", "eindhoven", "email", "@", "http",
    )

    fun extract(
        metadataTitle: String?,
        metadataAuthors: List<String>,
        lines: List<PdfLine>,
        firstPageText: String,
        fileName: String,
    ): ParsedTitleAuthor {
        val cleanMetadataTitle = metadataTitle
            ?.collapseWhitespace()
            ?.takeIf { !it.looksLikeBadTitle() }
            ?.takeIf { it.lowercase(Locale.ROOT) != fileNameWithoutExtension(fileName).lowercase(Locale.ROOT) }
        val parsed = parseFromLines(lines, firstPageText)
        val title = cleanMetadataTitle ?: parsed.title
        val authors = metadataAuthors
            .map { it.collapseWhitespace() }
            .filter { it.isNotBlank() }
            .ifEmpty { parsed.authors }
        return ParsedTitleAuthor(
            title = title?.collapseWhitespace()?.take(500),
            authors = authors.distinctBy { it.lowercase(Locale.ROOT) }.take(40),
            titleFromMetadata = cleanMetadataTitle != null,
        )
    }

    private fun parseFromLines(lines: List<PdfLine>, firstPageText: String): ParsedTitleAuthor {
        if (lines.isEmpty()) {
            return titleFromPlainText(firstPageText)
        }
        val meaningful = lines
            .filter { line -> line.text.length >= 3 }
            .filter { line -> line.fontSize > 0f }
            .filterNot { line ->
                val lower = line.text.lowercase(Locale.ROOT)
                lower.startsWith("arxiv:") || lower.startsWith("doi:") ||
                    lower.startsWith("http") || lower.contains("@") ||
                    lower.matches(Regex("^[\\d\\s.\\-/]+$"))
            }
            .sortedWith(compareBy<PdfLine> { it.y0 }.thenBy { it.x0 })
        if (meaningful.isEmpty()) return titleFromPlainText(firstPageText)
        val topHalf = meaningful.filter { it.y0 < it.pageHeight * 0.62f }
        val maxSize = (topHalf.ifEmpty { meaningful }).maxOf { it.fontSize }
        val titleCandidates = topHalf
            .filter { it.fontSize >= maxSize * 0.88f }
            .filterNot { it.text.contains("abstract", ignoreCase = true) }
        if (titleCandidates.isEmpty()) return titleFromPlainText(firstPageText)

        val firstTitle = titleCandidates.first()
        val titleLines = ArrayList<PdfLine>()
        titleLines += firstTitle
        var previous = firstTitle
        titleCandidates.drop(1).forEach { candidate ->
            val sameBlock = candidate.y0 - previous.y1 < maxSize * 1.2f &&
                candidate.fontSize >= maxSize * 0.88f
            if (sameBlock) {
                titleLines += candidate
                previous = candidate
            }
        }
        val title = titleLines.joinToString(" ") { it.text }.collapseWhitespace()
        if (title.length < 4 || title.looksLikeBadTitle()) return titleFromPlainText(firstPageText)

        val lastTitleY = titleLines.maxOf { it.y1 }
        val abstractLineY = meaningful.firstOrNull { line ->
            line.text.trimStart().lowercase(Locale.ROOT).matches(Regex("""^abstract\b.*"""))
        }?.y0 ?: (firstTitle.pageHeight * 0.36f)
        val authorCandidates = meaningful
            .filter { it.y0 > lastTitleY - 1f }
            .filter { it.y0 < abstractLineY - 1f }
            .filter { it.fontSize < maxSize * 0.92f }
            .filter { it.fontSize >= 5f }
            .filter { line -> line.text.length <= 170 }
            .filter { line -> line.text.split(Regex("""\s+""")).size <= 26 }
            .filterNot { line ->
                val words = line.text.lowercase(Locale.ROOT).split(Regex("""\s+"""))
                words.count { it in nonAuthorLineWords } >= 2
            }
            .filterNot { line -> affiliationWords.any { line.text.lowercase(Locale.ROOT).contains(it) } }
            .filterNot { line -> line.text.trimStart().startsWith("Abstract", ignoreCase = true) }
            .sortedWith(compareBy<PdfLine> { it.y0 }.thenBy { it.x0 })
            .take(4)
        val authorRaw = authorCandidates.joinToString(", ") { it.text }
            .replace(Regex("""(?<=[a-zA-Z])\d+"""), "")
            .replace(Regex("[*†‡]"), "")
        val authors = splitAuthorText(authorRaw)
            .filterNot { name -> affiliationWords.any { name.lowercase(Locale.ROOT).contains(it) } }
        return ParsedTitleAuthor(title, authors, titleFromMetadata = false)
    }

    private fun titleFromPlainText(text: String): ParsedTitleAuthor {
        val lines = text.lineSequence()
            .map { it.collapseWhitespace() }
            .filter { it.length >= 3 }
            .filterNot { it.lowercase(Locale.ROOT).startsWith("arxiv:") }
            .take(6)
            .toList()
        if (lines.isEmpty()) return ParsedTitleAuthor(null, emptyList(), false)
        val titleParts = ArrayList<String>()
        titleParts += lines.first()
        if (lines.size > 1 && lines[1].length < 120 && !lines[1].contains("@") &&
            lines[1].split(' ').size <= 14 && lines[1].lowercase(Locale.ROOT).contains(" and ") == false
        ) {
            // Keep first line only unless it looks like a wrapped title.
            if (lines.first().length < 45) titleParts += lines[1]
        }
        val title = titleParts.joinToString(" ").collapseWhitespace()
        val authorLine = lines.drop(titleParts.size).firstOrNull { it.length < 160 && !it.endsWith(".") }
        return ParsedTitleAuthor(
            title = title.takeIf { !it.looksLikeBadTitle() },
            authors = splitAuthorText(authorLine),
            titleFromMetadata = false,
        )
    }

    private fun fileNameWithoutExtension(name: String): String =
        name.substringBeforeLast('.', name)
}
